package com.example.hal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.example.agent.AgentHardwareBridge
import com.example.agent.ToolExecutionOutcome
import com.example.data.OfflineMapRepo
import com.example.data.ProvisioningRepository
import com.example.mesh.MeshChannel
import com.example.mesh.MeshForegroundService
import com.example.mesh.MeshRepository
import com.example.ui.state.TelemetrySnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Phase 4 Hardware Bridge:
 * Delegates GNSS/Compass/Map/Waypoint tools to Phase3HardwareBridge AND activates
 * live encrypted DTN mesh transmission (`send_mesh_message`) via MeshRepository + MeshForegroundService.
 * RF-OSINT scan & Manuals RAG activate in Phase 5.
 */
class Phase4HardwareBridge(
    private val context: Context,
    private val provisioningRepo: ProvisioningRepository,
    private val isRfSilentProvider: () -> Boolean,
    private val telemetryProvider: () -> TelemetrySnapshot,
    private val gnssReadingProvider: () -> GnssReading?,
    private val compassReadingProvider: () -> CompassReading?,
    private val trueNorthProvider: () -> Boolean,
    private val offlineMapRepoProvider: () -> OfflineMapRepo?,
    private val meshRepositoryProvider: () -> MeshRepository?,
) : AgentHardwareBridge {

    private val phase3Delegate = Phase3HardwareBridge(
        context = context,
        provisioningRepo = provisioningRepo,
        isRfSilentProvider = isRfSilentProvider,
        telemetryProvider = telemetryProvider,
        gnssReadingProvider = gnssReadingProvider,
        compassReadingProvider = compassReadingProvider,
        trueNorthProvider = trueNorthProvider,
        offlineMapRepoProvider = offlineMapRepoProvider,
    )

    private fun hasPermission(permission: String): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun readBatteryPct(): Int = phase3Delegate.readBatteryPct()
    fun hasBarometer(): Boolean = phase3Delegate.hasBarometer()

    override suspend fun getDeviceTelemetry(): ToolExecutionOutcome =
        phase3Delegate.getDeviceTelemetry()

    override suspend fun getCompassHeading(reference: String): ToolExecutionOutcome =
        phase3Delegate.getCompassHeading(reference)

    override suspend fun queryOfflineMap(
        category: String,
        radiusMeters: Int,
        limit: Int,
        lat: Double?,
        lon: Double?,
    ): ToolExecutionOutcome = phase3Delegate.queryOfflineMap(category, radiusMeters, limit, lat, lon)

    override suspend fun recordWaypoint(name: String, note: String?): ToolExecutionOutcome =
        phase3Delegate.recordWaypoint(name, note)

    override suspend fun sendMeshMessage(
        channel: String,
        text: String,
        priority: String,
        includeLocation: Boolean,
    ): ToolExecutionOutcome {
        if (isRfSilentProvider()) {
            return ToolExecutionOutcome.Failure(
                code = "rf_silent",
                message = "RF-Silent is enabled; mesh transmit blocked.",
                fixAction = "Hold RF-SILENT toggle for 0.8s to re-enable radio.",
            )
        }
        if (!hasPermission(Manifest.permission.BLUETOOTH_ADVERTISE) ||
            !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        ) {
            return ToolExecutionOutcome.Failure(
                code = "permission_denied",
                message = "Bluetooth mesh permissions (BLUETOOTH_ADVERTISE / BLUETOOTH_CONNECT) not granted.",
                fixAction = "Grant Nearby Devices permission in App Settings.",
            )
        }

        val repo = meshRepositoryProvider()
            ?: return ToolExecutionOutcome.Failure(
                code = "mesh_unavailable",
                message = "Mesh repository unavailable.",
            )

        val tel = telemetryProvider()
        val gnss = gnssReadingProvider()
        val lat = if (includeLocation) gnss?.latitude ?: tel.latitude else null
        val lon = if (includeLocation) gnss?.longitude ?: tel.longitude else null
        val acc = if (includeLocation) gnss?.accuracyMeters ?: tel.accuracyMeters else null

        val msg = repo.queueOutboundMessage(
            channel = MeshChannel.fromWire(channel),
            text = text,
            priority = priority,
            lat = lat,
            lon = lon,
            accuracyM = acc,
            batteryPct = readBatteryPct(),
        )
        runCatching { MeshForegroundService.syncWithRfState(context) }

        val peersReachable = repo.livePeers.value.size
        return ToolExecutionOutcome.Success(
            JSONObject().apply {
                put("message_id", msg.msgId)
                put("state", msg.state)
                put("peers_reachable", peersReachable)
                if (peersReachable == 0) {
                    put("note", "no_peers currently in range; packet queued in DTN store for opportunistic relay")
                }
            },
        )
    }

    override suspend fun scanLocalRfOsint(
        durationSeconds: Int,
        types: List<String>,
    ): ToolExecutionOutcome = phase3Delegate.scanLocalRfOsint(durationSeconds, types)

    override suspend fun searchManuals(query: String, topK: Int): ToolExecutionOutcome =
        phase3Delegate.searchManuals(query, topK)

    override suspend fun getSunTimes(lat: Double?, lon: Double?, dateIso: String?): ToolExecutionOutcome =
        phase3Delegate.getSunTimes(lat, lon, dateIso)
}
