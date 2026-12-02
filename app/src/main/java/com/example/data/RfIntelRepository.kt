package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.data.db.AegisDatabase
import com.example.data.db.RfObservationEntity
import com.example.hal.RawRfSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Pure-Kotlin rule-based RF anomaly detector (§5.5).
 * Surfaces transparent factual reasons only — never opaque scores.
 */
object RfAnomalyEvaluator {
    fun evaluate(
        sample: RawRfSample,
        ouiVendor: String?,
        knownCellTower: Boolean,
        previousLabelForSameId: String?,
    ): String? {
        return when (sample.type) {
            "cell" -> {
                if (!knownCellTower && sample.rssi >= -65) {
                    "New strong unknown cell tower (${sample.rssi} dBm, absent from local OpenCelliD DB)"
                } else {
                    null
                }
            }
            "wifi" -> {
                if (!previousLabelForSameId.isNullOrBlank() &&
                    !sample.label.isNullOrBlank() &&
                    previousLabelForSameId != sample.label
                ) {
                    "Same BSSID changing SSID ('$previousLabelForSameId' -> '${sample.label}')"
                } else {
                    null
                }
            }
            "ble" -> {
                if (ouiVendor == null && sample.rssi >= -55) {
                    "High-power unknown BLE beacon (${sample.rssi} dBm, no OUI match)"
                } else {
                    null
                }
            }
            else -> null
        }
    }

    fun normalizeOuiPrefix(macOrBssid: String): String? {
        val hex = macOrBssid.replace(":", "").replace("-", "").uppercase(Locale.US)
        if (hex.length < 6) return null
        return hex.substring(0, 6)
    }
}

class RfIntelRepository(
    private val context: Context,
    private val db: AegisDatabase?,
    private val provisioningRepo: ProvisioningRepository,
) {
    private val _fallbackObservations = MutableStateFlow<List<RfObservationEntity>>(emptyList())
    private val _rssiHistory = MutableStateFlow<Map<String, List<Int>>>(emptyMap())
    val rssiHistory: Flow<Map<String, List<Int>>> = _rssiHistory.asStateFlow()

    fun observeObservations(): Flow<List<RfObservationEntity>> {
        return db?.rfIntelDao()?.observeObservations() ?: _fallbackObservations.asStateFlow()
    }

    suspend fun ingestSamples(
        samples: List<RawRfSample>,
        retentionHours: Int = 24,
    ): List<RfObservationEntity> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existingByKey = _fallbackObservations.value.associateBy { "${it.type}:${it.identifier}" }
        val extFile = File(provisioningRepo.baseAssetDir(), "intel/aegis_intel.db")
        val extDb = if (extFile.exists() && extFile.isFile) {
            runCatching {
                SQLiteDatabase.openDatabase(extFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            }.getOrNull()
        } else {
            null
        }

        val updatedList = try {
            samples.map { sample ->
                val prefix = if (sample.type == "ble" || sample.type == "wifi") {
                    RfAnomalyEvaluator.normalizeOuiPrefix(sample.identifier)
                } else {
                    null
                }
                val vendor = prefix?.let { lookupOui(extDb, it) }
                val knownCell = if (sample.type == "cell" &&
                    sample.mcc != null && sample.mnc != null && sample.lac != null && sample.cid != null
                ) {
                    lookupCellKnown(extDb, sample.mcc, sample.mnc, sample.lac, sample.cid)
                } else {
                    false
                }

                val key = "${sample.type}:${sample.identifier}"
                val prev = existingByKey[key]
                val anomaly = RfAnomalyEvaluator.evaluate(
                    sample = sample,
                    ouiVendor = vendor,
                    knownCellTower = knownCell,
                    previousLabelForSameId = prev?.label,
                )

                val entity = RfObservationEntity(
                    id = prev?.id ?: 0L,
                    type = sample.type,
                    identifier = sample.identifier,
                    label = sample.label ?: prev?.label,
                    vendor = vendor ?: prev?.vendor,
                    rssi = sample.rssi,
                    anomalyReason = anomaly ?: prev?.anomalyReason,
                    firstSeenMs = prev?.firstSeenMs ?: now,
                    lastSeenMs = now,
                )

                runCatching { db?.rfIntelDao()?.insertObservation(entity) }

                val currentHist = _rssiHistory.value.toMutableMap()
                val samplesList = (currentHist[key].orEmpty() + sample.rssi).takeLast(12)
                currentHist[key] = samplesList
                _rssiHistory.value = currentHist

                entity
            }
        } finally {
            runCatching { extDb?.close() }
        }

        val cutoff = now - retentionHours.coerceIn(1, 168) * 3_600_000L
        purgeOlderThan(cutoff)
        _fallbackObservations.value = (
            updatedList + _fallbackObservations.value.filterNot { old ->
                updatedList.any { it.type == old.type && it.identifier == old.identifier }
            }
            ).filter { it.lastSeenMs >= cutoff }.sortedByDescending { it.lastSeenMs }

        updatedList
    }

    suspend fun purgeOlderThan(cutoffMs: Long) = withContext(Dispatchers.IO) {
        runCatching { db?.rfIntelDao()?.purgeOlderThan(cutoffMs) }
        _fallbackObservations.value = _fallbackObservations.value.filter { it.lastSeenMs >= cutoffMs }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        runCatching { db?.rfIntelDao()?.purgeOlderThan(Long.MAX_VALUE) }
        _fallbackObservations.value = emptyList()
        _rssiHistory.value = emptyMap()
    }

    private suspend fun lookupOui(extDb: SQLiteDatabase?, prefix6: String): String? {
        if (extDb != null) {
            val hit = runCatching {
                extDb.rawQuery(
                    "SELECT vendor FROM oui WHERE prefix = ? LIMIT 1",
                    arrayOf(prefix6),
                ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
            if (hit != null) return hit
        }
        return runCatching { db?.rfIntelDao()?.lookupOuiVendor(prefix6) }.getOrNull()
    }

    private suspend fun lookupCellKnown(
        extDb: SQLiteDatabase?,
        mcc: Int,
        mnc: Int,
        lac: Int,
        cid: Int,
    ): Boolean {
        if (extDb != null) {
            val hit = runCatching {
                extDb.rawQuery(
                    "SELECT 1 FROM cell_tower WHERE mcc = ? AND mnc = ? AND lac = ? AND cid = ? LIMIT 1",
                    arrayOf(mcc.toString(), mnc.toString(), lac.toString(), cid.toString()),
                ).use { c -> c.moveToFirst() }
            }.getOrDefault(false)
            if (hit) return true
        }
        return runCatching {
            db?.rfIntelDao()?.lookupCellTower(mcc, mnc, lac, cid) != null
        }.getOrDefault(false)
    }
}
