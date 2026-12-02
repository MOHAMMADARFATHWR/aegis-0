package com.example.hal

import android.content.Context
import com.example.agent.AgentHardwareBridge
import com.example.agent.ToolExecutionOutcome
import com.example.agent.UntrustedDataSanitizer
import com.example.data.ManualVaultRepository
import com.example.data.OfflineMapRepo
import com.example.data.ProvisioningRepository
import com.example.data.RfIntelRepository
import com.example.mesh.MeshRepository
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Phase 5 Complete Hardware Bridge:
 * Activates all 8 §8 tools cleanly:
 * - get_device_telemetry (incl. Dead Reckoning ESTIMATED mode)
 * - get_compass_heading
 * - query_offline_map
 * - send_mesh_message
 * - scan_local_rf_osint (BLE passive, CellInfo, RF-Silent-blocked Wi-Fi)
 * - search_manuals (FTS5 + cosine similarity RAG with citations)
 * - get_sun_times (Offline NOAA ephemeris)
 * - record_waypoint
 */
class Phase5HardwareBridge(
    private val context: Context,
    private val provisioningRepo: ProvisioningRepository,
    private val isRfSilentProvider: () -> Boolean,
    private val telemetryProvider: () -> TelemetrySnapshot,
    private val gnssReadingProvider: () -> GnssReading?,
    private val compassReadingProvider: () -> CompassReading?,
    private val trueNorthProvider: () -> Boolean,
    private val offlineMapRepoProvider: () -> OfflineMapRepo?,
    private val meshRepositoryProvider: () -> MeshRepository?,
    private val rfScanHal: RfScanHal,
    private val rfIntelRepoProvider: () -> RfIntelRepository?,
    private val manualVaultRepoProvider: () -> ManualVaultRepository?,
    private val rfRetentionHoursProvider: () -> Int = { 24 },
) : AgentHardwareBridge {

    private val phase4Delegate = Phase4HardwareBridge(
        context = context,
        provisioningRepo = provisioningRepo,
        isRfSilentProvider = isRfSilentProvider,
        telemetryProvider = telemetryProvider,
        gnssReadingProvider = gnssReadingProvider,
        compassReadingProvider = compassReadingProvider,
        trueNorthProvider = trueNorthProvider,
        offlineMapRepoProvider = offlineMapRepoProvider,
        meshRepositoryProvider = meshRepositoryProvider,
    )

    fun readBatteryPct(): Int = phase4Delegate.readBatteryPct()
    fun hasBarometer(): Boolean = phase4Delegate.hasBarometer()

    override suspend fun getDeviceTelemetry(): ToolExecutionOutcome {
        val base = phase4Delegate.getDeviceTelemetry()
        val tel = telemetryProvider()
        if (base is ToolExecutionOutcome.Success) {
            base.data.put("mode", tel.mode.name)
            return base
        }
        // If GNSS fix is unavailable right now but Dead Reckoning ESTIMATED coordinates exist, return them transparently
        if (tel.mode == TelemetryMode.ESTIMATED && tel.latitude != null && tel.longitude != null) {
            return ToolExecutionOutcome.Success(
                JSONObject().apply {
                    put("lat", tel.latitude)
                    put("lon", tel.longitude)
                    put("accuracy_m", (tel.accuracyMeters ?: 25f).toDouble())
                    put("mode", TelemetryMode.ESTIMATED.name)
                    put("note", "Dead reckoning estimate from last GNSS fix (~5-10% error).")
                    put("battery_pct", readBatteryPct())
                    put("barometer_available", tel.barometerAvailable)
                    tel.pressureHpa?.let { put("pressure_hpa", it.toDouble()) }
                },
            )
        }
        return base
    }

    override suspend fun getCompassHeading(reference: String): ToolExecutionOutcome =
        phase4Delegate.getCompassHeading(reference)

    override suspend fun queryOfflineMap(
        category: String,
        radiusMeters: Int,
        limit: Int,
        lat: Double?,
        lon: Double?,
    ): ToolExecutionOutcome = phase4Delegate.queryOfflineMap(category, radiusMeters, limit, lat, lon)

    override suspend fun recordWaypoint(name: String, note: String?): ToolExecutionOutcome =
        phase4Delegate.recordWaypoint(name, note)

    override suspend fun sendMeshMessage(
        channel: String,
        text: String,
        priority: String,
        includeLocation: Boolean,
    ): ToolExecutionOutcome = phase4Delegate.sendMeshMessage(channel, text, priority, includeLocation)

    override suspend fun scanLocalRfOsint(
        durationSeconds: Int,
        types: List<String>,
    ): ToolExecutionOutcome {
        val rfSilent = isRfSilentProvider()
        if (rfSilent && "wifi" in types) {
            return ToolExecutionOutcome.Failure(
                code = "rf_silent",
                message = "Wi-Fi scan transmits probe requests and is blocked in RF-Silent mode.",
                fixAction = "Scan BLE/Cell only, or disable RF-Silent.",
            )
        }

        val samples = mutableListOf<RawRfSample>()
        var firstDenied: HalResult.PermissionDenied? = null
        var firstError: String? = null

        if ("ble" in types) {
            when (val r = rfScanHal.scanBle(durationSeconds = durationSeconds.coerceIn(1, 10))) {
                is HalResult.Ok -> samples.addAll(r.data)
                is HalResult.PermissionDenied -> firstDenied = r
                is HalResult.Unavailable -> firstError = r.reason
                is HalResult.Error -> firstError = r.throwable.message
            }
        }
        if ("cell" in types) {
            when (val r = rfScanHal.readCellTowers()) {
                is HalResult.Ok -> samples.addAll(r.data)
                is HalResult.PermissionDenied -> if (firstDenied == null) firstDenied = r
                is HalResult.Unavailable -> if (firstError == null) firstError = r.reason
                is HalResult.Error -> if (firstError == null) firstError = r.throwable.message
            }
        }
        if ("wifi" in types) {
            when (val r = rfScanHal.scanWifi(rfSilent)) {
                is HalResult.Ok -> samples.addAll(r.data)
                is HalResult.PermissionDenied -> if (firstDenied == null) firstDenied = r
                is HalResult.Unavailable -> if (firstError == null) firstError = r.reason
                is HalResult.Error -> if (firstError == null) firstError = r.throwable.message
            }
        }

        if (samples.isEmpty() && firstDenied != null) {
            return ToolExecutionOutcome.Failure(
                code = "permission_denied",
                message = "Permission ${firstDenied.permission} required.",
                fixAction = firstDenied.fix,
            )
        }

        val repo = rfIntelRepoProvider()
        val stored = repo?.ingestSamples(samples, rfRetentionHoursProvider()) ?: emptyList()

        val devicesArr = JSONArray().apply {
            stored.take(8).forEach { obs ->
                put(
                    JSONObject().apply {
                        put("type", obs.type)
                        put("id", obs.identifier)
                        obs.label?.let {
                            put("label", UntrustedDataSanitizer.wrap("rf_advertisement", it.take(48)))
                        }
                        obs.vendor?.let { put("vendor", it.take(32)) }
                        put("rssi", obs.rssi)
                        obs.anomalyReason?.let { put("anomaly", it.take(80)) }
                    },
                )
            }
        }
        return ToolExecutionOutcome.Success(
            JSONObject().apply {
                put("count", stored.size)
                put("devices", devicesArr)
                if (firstError != null && stored.isEmpty()) put("note", firstError)
            },
        )
    }

    override suspend fun searchManuals(query: String, topK: Int): ToolExecutionOutcome {
        val vault = manualVaultRepoProvider()
            ?: return ToolExecutionOutcome.Failure(
                code = "vault_empty",
                message = "Survival manual vault unavailable.",
            )
        val res = vault.searchManuals(query, topK)
        return res.fold(
            onSuccess = { hits ->
                val citationsArr = JSONArray().apply {
                    hits.forEach { hit ->
                        put(
                            JSONObject().apply {
                                put("source", hit.source)
                                put("section", hit.section)
                                put("page", hit.page)
                                put("score", hit.score)
                                put(
                                    "snippet",
                                    UntrustedDataSanitizer.wrap("manual_excerpt", hit.snippet.take(260)),
                                )
                            },
                        )
                    }
                }
                ToolExecutionOutcome.Success(
                    JSONObject().apply {
                        put("query", query)
                        put("count", hits.size)
                        put("citations", citationsArr)
                    },
                )
            },
            onFailure = {
                ToolExecutionOutcome.Failure(
                    code = "vault_empty",
                    message = "No survival manuals indexed yet.",
                    fixAction = "Open Intel > Vault or Provisioning Checklist to add manuals.",
                )
            },
        )
    }

    override suspend fun getSunTimes(lat: Double?, lon: Double?, dateIso: String?): ToolExecutionOutcome {
        val tel = telemetryProvider()
        val effLat = lat ?: gnssReadingProvider()?.latitude ?: tel.latitude
        val effLon = lon ?: gnssReadingProvider()?.longitude ?: tel.longitude
        if (effLat == null || effLon == null) {
            return ToolExecutionOutcome.Failure(
                code = "no_fix",
                message = "GNSS coordinates or explicit lat/lon required for NOAA sun calculation.",
                fixAction = "Wait for GNSS lock or specify lat/lon.",
            )
        }
        val date = if (!dateIso.isNullOrBlank()) {
            runCatching { LocalDate.parse(dateIso) }.getOrElse {
                return ToolExecutionOutcome.Failure("invalid_args", "Invalid ISO date '$dateIso'")
            }
        } else {
            LocalDate.now()
        }

        val solar = SolarEphemeris.calculate(effLat, effLon, date)
        return ToolExecutionOutcome.Success(
            JSONObject().apply {
                put("date", solar.dateIso)
                put("polar_status", solar.polarStatus)
                put("solar_noon_local", solar.solarNoonLocal)
                put("solar_noon_utc", solar.solarNoonUtc)
                solar.sunriseLocal?.let { put("sunrise_local", it) }
                solar.sunriseUtc?.let { put("sunrise_utc", it) }
                solar.sunsetLocal?.let { put("sunset_local", it) }
                solar.sunsetUtc?.let { put("sunset_utc", it) }
                solar.civilTwilightEndLocal?.let { put("civil_twilight_end_local", it) }
                solar.civilTwilightEndUtc?.let { put("civil_twilight_end_utc", it) }
                put("sun_az_deg", solar.sunAzimuthDeg.toInt())
                put("sun_el_deg", solar.sunElevationDeg.toInt())
            },
        )
    }
}
