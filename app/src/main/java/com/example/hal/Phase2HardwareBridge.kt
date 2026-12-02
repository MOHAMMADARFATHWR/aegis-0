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
import com.example.data.ProvisioningRepository
import org.json.JSONObject
import java.io.File

/**
 * Phase 2 Hardware Bridge:
 * Reports authentic permission status, battery, barometer availability, and
 * provisioning asset absence without fabricating mock GPS/compass/mesh data.
 * Phases 3-5 replace each method with live HAL/Repository streams.
 */
class Phase2HardwareBridge(
    private val context: Context,
    private val provisioningRepo: ProvisioningRepository,
    private val isRfSilentProvider: () -> Boolean,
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
        return ToolExecutionOutcome.Failure(
            code = "no_fix",
            message = "GNSS HAL initializes in Phase 3; live satellite fix unavailable (battery=${readBatteryPct()}%).",
            fixAction = "Move to open sky once GNSS HAL is active.",
        )
    }

    override suspend fun getCompassHeading(reference: String): ToolExecutionOutcome {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotVector = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotVector == null) {
            return ToolExecutionOutcome.Failure(
                code = "sensor_unavailable",
                message = "Rotation vector sensor unavailable on this device.",
            )
        }
        return ToolExecutionOutcome.Failure(
            code = "sensor_unavailable",
            message = "Compass HAL initializes in Phase 3.",
        )
    }

    override suspend fun queryOfflineMap(
        category: String,
        radiusMeters: Int,
        limit: Int,
        lat: Double?,
        lon: Double?,
    ): ToolExecutionOutcome {
        val intelDb = File(provisioningRepo.baseAssetDir(), "intel/aegis_intel.db")
        if (!intelDb.exists()) {
            return ToolExecutionOutcome.Failure(
                code = "no_data_pack",
                message = "Offline POI database missing at ${intelDb.absolutePath}.",
                fixAction = "Open Provisioning Checklist to push or pick aegis_intel.db.",
            )
        }
        return ToolExecutionOutcome.Failure(
            code = "no_data_pack",
            message = "POI R-Tree query engine activates in Phase 3.",
        )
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
                put("devices", org.json.JSONArray())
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
        if (lat == null || lon == null) {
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

    override suspend fun recordWaypoint(name: String, note: String?): ToolExecutionOutcome {
        return ToolExecutionOutcome.Failure(
            code = "no_fix",
            message = "Encrypted waypoint DB & GNSS HAL activate in Phase 3.",
        )
    }
}
