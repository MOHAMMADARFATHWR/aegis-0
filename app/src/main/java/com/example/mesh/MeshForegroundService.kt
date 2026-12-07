package com.example.mesh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.data.AndroidShellPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service (`foregroundServiceType="connectedDevice"`) owning the active
 * MeshTransport (Nearby P2P_CLUSTER or pure BLE GATT) and the DTN Spray-and-Wait relay loop (§7.5).
 * Runs independently of whether Gemma 4 is loaded and immediately silences all radios when RF-Silent toggles ON.
 */
class MeshForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var transport: MeshTransport? = null
    private var relayJob: Job? = null
    private var meshRepo: MeshRepository? = null
    private lateinit var prefs: AndroidShellPreferences
    private var nearbyBeaconManager: NearbySosBeaconManager? = null

    @Volatile
    private var lastPeerCount: Int = 0

    @Volatile
    private var sosBroadcastActive: Boolean = false

    override fun onCreate() {
        super.onCreate()
        prefs = AndroidShellPreferences(applicationContext)
        meshRepo = runCatching { MeshRepository.getOrCreate(applicationContext) }.getOrNull()
        nearbyBeaconManager = runCatching { NearbySosBeaconManager.getInstance(applicationContext) }.getOrNull()
        meshRepo?.onIncomingSosDetected = { packet ->
            nearbyBeaconManager?.recordMeshSosAlert(packet, sourceTransport = "BluetoothMesh")
        }
        runCatching { createNotificationChannel() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_ENABLE_RF_SILENT -> {
                prefs.setRfSilent(true)
                sosBroadcastActive = false
                runCatching { nearbyBeaconManager?.stopAllForRfSilent() }
                stopMeshTransport()
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_SOS_BROADCAST -> {
                sosBroadcastActive = false
                runCatching { nearbyBeaconManager?.stopPublishing() }
                if (prefs.isRfSilent() || !hasConnectedDevicePermissions(applicationContext)) {
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    stopSelf()
                    return START_NOT_STICKY
                }
                runCatching { updateNotification(rfSilent = false, peerCount = lastPeerCount) }
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                sosBroadcastActive = false
                runCatching { nearbyBeaconManager?.stopAllForRfSilent() }
                stopMeshTransport()
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val rfSilent = prefs.isRfSilent()
        if (rfSilent || !hasConnectedDevicePermissions(applicationContext)) {
            sosBroadcastActive = false
            runCatching { nearbyBeaconManager?.stopAllForRfSilent() }
            stopMeshTransport()
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }

        val fgStarted = runCatching {
            startForegroundCompat(buildNotification(rfSilent = false, peerCount = lastPeerCount))
            true
        }.getOrDefault(false)

        if (!fgStarted) {
            stopMeshTransport()
            stopSelf()
            return START_NOT_STICKY
        }

        if (action == ACTION_START_SOS_BROADCAST) {
            sosBroadcastActive = true
            val rawBytes = intent.getByteArrayExtra(EXTRA_SOS_PACKET_BYTES)
            val sosPacket = rawBytes?.let { SosEmergencyPacket.fromWireBytes(it).getOrNull() }
            if (sosPacket != null) {
                runCatching { nearbyBeaconManager?.publishEmergencyPacket(sosPacket) }
            }
        }

        runCatching { startMeshTransport() }
        runCatching { nearbyBeaconManager?.ensureSubscriptionsActive() }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startMeshTransport() {
        if (transport != null) return
        val repo = meshRepo ?: return
        val localName = repo.crypto.identity.shortCallsign()
        val activeTransport = MeshTransportFactory.create(applicationContext, localName)
        transport = activeTransport
        activeTransport.start()

        relayJob?.cancel()
        relayJob = serviceScope.launch {
            launch {
                runCatching {
                    activeTransport.peers.collect { peerList ->
                        lastPeerCount = peerList.size
                        repo.recordTransportPeers(peerList)
                        runCatching { updateNotification(rfSilent = prefs.isRfSilent(), peerCount = peerList.size) }
                        val announceBytes = repo.buildKeyAnnouncePacket().encode()
                        peerList.forEach { peer ->
                            runCatching { activeTransport.send(peer.transportPeerId, announceBytes) }
                        }
                    }
                }
            }
            launch {
                runCatching {
                    activeTransport.incoming.collect { raw ->
                        val ackOrNull = repo.handleIncomingBytes(
                            rawBytes = raw.bytes,
                            fromTransportPeerId = raw.fromTransportPeerId,
                            rssiDbm = raw.rssiDbm,
                        )
                        if (ackOrNull != null && !prefs.isRfSilent()) {
                            runCatching { activeTransport.send(raw.fromTransportPeerId, ackOrNull.encode()) }
                        }
                    }
                }
            }
            launch {
                while (isActive) {
                    runCatching {
                        if (!prefs.isRfSilent()) {
                            val connectedIds = repo.livePeers.value.map { it.peerId }
                            for (peerId in connectedIds) {
                                val due = repo.router.selectPacketsForPeer(peerId)
                                for (env in due) {
                                    val frames = FragmentReassembler.fragmentAndSign(
                                        basePacket = env.packet,
                                        signer = repo.crypto::signBytes,
                                    )
                                    var allOk = true
                                    for (frame in frames) {
                                        if (activeTransport.send(peerId, frame.encode()).isFailure) {
                                            allOk = false
                                            break
                                        }
                                    }
                                    if (allOk) {
                                        val updated = repo.router.markForwarded(env.storageKey, peerId)
                                        if (updated != null && updated.packet.type != MeshPacketType.ACK) {
                                            repo.updateMessageState(
                                                updated.msgIdHex,
                                                updated.deliveryState.label,
                                                updated.hopCount,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val activeProfile = runCatching { prefs.getPowerProfile() }.getOrNull()
                        ?: com.example.ui.state.PowerProfile.NORMAL
                    val tickDelayMs = com.example.hal.BatteryReliabilityPolicy
                        .buildBleDutyCycle(activeProfile, sosBroadcastActive)
                        .relayTickIntervalMs
                    delay(tickDelayMs)
                }
            }
        }
    }

    private fun stopMeshTransport() {
        relayJob?.cancel()
        relayJob = null
        runCatching { transport?.stop() }
        transport = null
        lastPeerCount = 0
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AEGIS-0 DTN Mesh Relay",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Persistent status for zero-net encrypted BLE/Nearby mesh relay."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(rfSilent: Boolean, peerCount: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val rfSilentIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MeshForegroundService::class.java).apply { action = ACTION_ENABLE_RF_SILENT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val statusText = when {
            rfSilent -> "RF-SILENT ACTIVE — All mesh radios hardware-stopped"
            sosBroadcastActive -> "SOS BROADCAST ACTIVE • Nearby BLE + $peerCount mesh peer${if (peerCount == 1) "" else "s"}"
            else -> "Mesh Relay + BG SOS Listen • $peerCount peer${if (peerCount == 1) "" else "s"} nearby"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("AEGIS-0 Tactical Mesh")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)

        if (!rfSilent) {
            builder.addAction(
                android.R.drawable.ic_lock_silent_mode,
                "RF-SILENT",
                rfSilentIntent,
            )
        }
        return builder.build()
    }

    private fun updateNotification(rfSilent: Boolean, peerCount: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.notify(NOTIFICATION_ID, buildNotification(rfSilent, peerCount)) }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        sosBroadcastActive = false
        runCatching { nearbyBeaconManager?.stopPublishing() }
        stopMeshTransport()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    override fun onDestroy() {
        meshRepo?.onIncomingSosDetected = null
        stopMeshTransport()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "aegis_mesh_relay"
        private const val NOTIFICATION_ID = 4001
        const val ACTION_SYNC_RF_STATE = "com.example.mesh.SYNC_RF_STATE"
        const val ACTION_ENABLE_RF_SILENT = "com.example.mesh.ENABLE_RF_SILENT"
        const val ACTION_START_SOS_BROADCAST = "com.example.mesh.START_SOS_BROADCAST"
        const val ACTION_STOP_SOS_BROADCAST = "com.example.mesh.STOP_SOS_BROADCAST"
        const val ACTION_STOP = "com.example.mesh.STOP"
        const val EXTRA_SOS_PACKET_BYTES = "extra_sos_packet_bytes"

        fun hasConnectedDevicePermissions(context: Context): Boolean {
            return runCatching {
                val scan = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.BLUETOOTH_SCAN,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val adv = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.BLUETOOTH_ADVERTISE,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val conn = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.BLUETOOTH_CONNECT,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                scan && adv && conn
            }.getOrDefault(false)
        }

        fun stopForRfSilent(context: Context) {
            runCatching {
                context.stopService(Intent(context, MeshForegroundService::class.java))
            }
        }

        fun syncWithRfState(context: Context) {
            val rfSilent = runCatching { AndroidShellPreferences(context.applicationContext).isRfSilent() }
                .getOrDefault(true)
            if (rfSilent) {
                stopForRfSilent(context)
                return
            }
            if (!hasConnectedDevicePermissions(context)) {
                return
            }
            val intent = Intent(context, MeshForegroundService::class.java).apply {
                action = ACTION_SYNC_RF_STATE
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun startSosBroadcast(context: Context, packet: SosEmergencyPacket) {
            val rfSilent = runCatching { AndroidShellPreferences(context.applicationContext).isRfSilent() }
                .getOrDefault(true)
            if (rfSilent || !hasConnectedDevicePermissions(context)) return
            val intent = Intent(context, MeshForegroundService::class.java).apply {
                action = ACTION_START_SOS_BROADCAST
                putExtra(EXTRA_SOS_PACKET_BYTES, packet.toWireBytes())
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stopSosBroadcast(context: Context) {
            val intent = Intent(context, MeshForegroundService::class.java).apply {
                action = ACTION_STOP_SOS_BROADCAST
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            return runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            }.getOrDefault(true)
        }

        fun batteryExemptionIntent(context: Context): Intent {
            return Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            )
        }
    }
}
