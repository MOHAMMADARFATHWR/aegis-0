package com.example.hal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.example.agent.AgentHardwareBridge
import com.example.agent.ToolExecutionOutcome
import com.example.data.OfflineMapRepo
import com.example.data.ProvisioningRepository
import com.example.ui.state.TelemetrySnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/**
 * Phase 3 Hardware Bridge:
 * Wires live GNSS, Tilt-Compensated Compass, Barometer, Encrypted Waypoints,
 * and Offline SQLite R-Tree POI Search into the DoomsdayAgent tool registry.
 * Mesh (Phase 4) and Passive RF / Manuals RAG / Sun Times (Phase 5) remain
 * gated with honest hardware/provisioning status.
 */
class Phase3HardwareBridge(
    private val context: Context,
    private val provisioningRepo: ProvisioningRepository,
    private val isRfSilentProvider: () -> Boolean,
    private val telemetryProvider: () -> TelemetrySnapshot,
    private val gnssReadingProvider: () -> GnssReading?,
    private val compassReadingProvider: () -> CompassReading?,
    private val trueNorthProvider: () -> Boolean,
    private val offlineMapRepoProvider: () -> OfflineMapRepo?,
) : AgentHardwareBridge {

    private fun hasPermission(permission: String): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun readBatteryPct(): Int {
        return runCatching {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            if (pct in 0..100) pct else 100
        }.getOrDefault(100)
    }

    fun hasBarometer(): Boolean {
        return runCatching {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            sm?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
        }.getOrDefault(false)
    }

    override suspend fun getDeviceTelemetry(): ToolExecutionOutcome {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            return ToolExecutionOutcome.Failure(
                code = "permission_denied",
                message = "ACCESS_FINE_LOCATION not granted; cannot read GNSS telemetry.",
                fixAction = "Grant Fine Location permission in App Settings.",
            )
        }
        val gnss = gnssReadingProvider()
        val tel = telemetryProvider()
        val battery = readBatteryPct()
        if (gnss == null) {
            return ToolExecutionOutcome.Failure(
                code = "no_fix",
                message = "Waiting for GNSS satellite lock (in_view=${tel.satsInView}, battery=$battery%).",
                fixAction = "Move to open sky for satellite acquisition.",
            )
        }
        val payload = JSONObject().apply {
            put("lat", gnss.latitude)
            put("lon", gnss.longitude)
            put("accuracy_m", gnss.accuracyMeters.toDouble())
            put("altitude_m", gnss.altitudeMeters)
            put("fix_age_s", gnss.fixAgeSeconds())
            put("sats_used", gnss.satsUsed)
            put("sats_view", gnss.satsInView)
            put("battery_pct", battery)
            put("barometer_available", tel.barometerAvailable)
            tel.pressureHpa?.let { put("pressure_hpa", it.toDouble()) }
            tel.pressureTrend3hHpa?.let { put("pressure_trend_3h_hpa", it.toDouble()) }
            put("storm_drop_warning", tel.stormDropWarning)
        }
        return ToolExecutionOutcome.Success(payload)
    }

    override suspend fun getCompassHeading(reference: String): ToolExecutionOutcome {
        val sm = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val rotVector = runCatching {
            sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        }.getOrNull()
        if (rotVector == null) {
            return ToolExecutionOutcome.Failure(
                code = "sensor_unavailable",
                message = "TYPE_ROTATION_VECTOR sensor unavailable on this device.",
            )
        }
        val reading = compassReadingProvider()
            ?: return ToolExecutionOutcome.Failure(
                code = "sensor_unavailable",
                message = "Compass sensor initializing; hold device level for first reading.",
            )

        val deg = if (reference == "true") reading.trueDeg else reading.magDeg
        val payload = JSONObject().apply {
            put("reference", reference)
            put("heading_deg", deg.roundToInt() % 360)
            put("cardinal", GeoMath.cardinalDirection(deg))
            put("declination_deg", reading.declinationDeg.toDouble())
            put("declination_unknown", reading.declinationUnknown)
            put("calibration_needed", reading.calibrationNeeded)
            put("ui_true_north", trueNorthProvider())
        }
        return ToolExecutionOutcome.Success(payload)
    }

    override suspend fun queryOfflineMap(
        category: String,
        radiusMeters: Int,
        limit: Int,
        lat: Double?,
        lon: Double?,
    ): ToolExecutionOutcome {
        val gnss = gnssReadingProvider()
        val tel = telemetryProvider()
        val queryLat = lat ?: gnss?.latitude ?: tel.latitude
        val queryLon = lon ?: gnss?.longitude ?: tel.longitude
        if (queryLat == null || queryLon == null) {
            return ToolExecutionOutcome.Failure(
                code = "no_fix",
                message = "GNSS fix or explicit coordinates required for offline POI search.",
                fixAction = "Wait for GNSS lock or provide lat/lon.",
            )
        }
        val repo = offlineMapRepoProvider()
            ?: return ToolExecutionOutcome.Failure(
                code = "no_data_pack",
                message = "Offline map repository unavailable.",
            )
        val res = repo.queryNearbyPois(
            category = category,
            centerLat = queryLat,
            centerLon = queryLon,
            radiusMeters = radiusMeters,
            limit = limit,
        )
        return res.fold(
            onSuccess = { pois ->
                val arr = JSONArray().apply {
                    pois.forEach { poi ->
                        put(
                            JSONObject().apply {
                                put("name", poi.name)
                                put("category", poi.category)
                                put("dist_m", poi.distanceMeters.roundToInt())
                                put("bearing_deg", poi.bearingDeg.roundToInt() % 360)
                                put("cardinal", poi.cardinal)
                                put("lat", poi.lat)
                                put("lon", poi.lon)
                            },
                        )
                    }
                }
                ToolExecutionOutcome.Success(
                    JSONObject().apply {
                        put("category", category)
                        put("radius_m", radiusMeters)
                        put("count", pois.size)
                        put("results", arr)
                    },
                )
            },
            onFailure = { err ->
                ToolExecutionOutcome.Failure(
                    code = "no_data_pack",
                    message = err.message ?: "Offline POI database missing (intel/aegis_intel.db).",
                    fixAction = "Open Provisioning Checklist to push or pick aegis_intel.db.",
                )
            },
        )
    }

    override suspend fun recordWaypoint(name: String, note: String?): ToolExecutionOutcome {
        val gnss = gnssReadingProvider()
        val tel = telemetryProvider()
        val lat = gnss?.latitude ?: tel.latitude
        val lon = gnss?.longitude ?: tel.longitude
        if (lat == null || lon == null) {
            return ToolExecutionOutcome.Failure(
                code = "no_fix",
                message = "Cannot record waypoint without a valid GNSS position.",
                fixAction = "Wait for GNSS lock before saving a waypoint.",
            )
        }
        val repo = offlineMapRepoProvider()
            ?: return ToolExecutionOutcome.Failure(
                code = "db_unavailable",
                message = "Encrypted waypoint database unavailable.",
            )
        return runCatching {
            val id = repo.addWaypoint(name = name, note = note, lat = lat, lon = lon)
            ToolExecutionOutcome.Success(
                JSONObject().apply {
                    put("id", id)
                    put("name", name)
                    put("lat", lat)
                    put("lon", lon)
                },
            )
        }.getOrElse { err ->
            ToolExecutionOutcome.Failure(
                code = "db_error",
                message = "Failed to save encrypted waypoint: ${err.message}",
            )
        }
    }

    override suspend fun sendMeshMessage(
        channel: String,
        text: String,
        priority: String,
        includeLocation: Boolean,
    ): ToolExecutionOutcome {
        if (isRfSilentProvider()) {
            return ToolExecutionOutcome.Failure(
                code = "rf_silent",
                message = "RF-Silent is enabled.",
            )
        }
        if (!hasPermission(Manifest.permission.BLUETOOTH_ADVERTISE) ||
            !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        ) {
            return ToolExecutionOutcome.Failure(
                code = "permission_denied",
                message = "Bluetooth mesh permissions not granted.",
                fixAction = "Grant Nearby Devices / Bluetooth permissions.",
            )
        }
        return ToolExecutionOutcome.Failure(
            code = "no_peers",
            message = "Mesh DTN service activates in Phase 4.",
        )
    }

    override suspend fun scanLocalRfOsint(
        durationSeconds: Int,
        types: List<String>,
    ): ToolExecutionOutcome {
        if ("ble" in types && !hasPermission(Manifest.permission.BLUETOOTH_SCAN)) {
            return ToolExecutionOutcome.Failure(
                code = "permission_denied",
                message = "BLUETOOTH_SCAN permission required for BLE awareness.",
                fixAction = "Grant Nearby Devices permission.",
            )
        }
        if (("wifi" in types || "cell" in types) && !hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            return ToolExecutionOutcome.Failure(
                code = "permission_denied",
                message = "ACCESS_FINE_LOCATION required for Wi-Fi/Cell scanning.",
                fixAction = "Grant Fine Location permission.",
            )
        }
        return ToolExecutionOutcome.Success(
            JSONObject().apply {
                put("status", "rf_hal_phase_5")
                put("devices", JSONArray())
            },
        )
    }

    override suspend fun searchManuals(query: String, topK: Int): ToolExecutionOutcome {
        val manualsDir = File(provisioningRepo.baseAssetDir(), "manuals")
        val hasManuals = manualsDir.listFiles()?.any { it.isFile } == true
        if (!hasManuals) {
            return ToolExecutionOutcome.Failure(
                code = "vault_empty",
                message = "No survival manuals indexed in ${manualsDir.absolutePath}.",
                fixAction = "Open Provisioning Checklist to add PDF/ZIM manuals.",
            )
        }
        return ToolExecutionOutcome.Failure(
            code = "vault_empty",
            message = "Manual FTS5/RAG indexer activates in Phase 5.",
        )
    }

    override suspend fun getSunTimes(lat: Double?, lon: Double?, dateIso: String?): ToolExecutionOutcome {
        val effLat = lat ?: telemetryProvider().latitude
        val effLon = lon ?: telemetryProvider().longitude
        if (effLat == null || effLon == null) {
            return ToolExecutionOutcome.Failure(
                code = "no_fix",
                message = "Coordinates required for solar ephemeris calculation.",
            )
        }
        return ToolExecutionOutcome.Failure(
            code = "no_fix",
            message = "NOAA solar ephemeris module activates in Phase 5.",
        )
    }
}
