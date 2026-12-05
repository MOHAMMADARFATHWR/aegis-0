package com.example.mesh

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.AndroidShellPreferences
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.messages.Message
import com.google.android.gms.nearby.messages.MessageFilter
import com.google.android.gms.nearby.messages.MessageListener
import com.google.android.gms.nearby.messages.MessagesClient
import com.google.android.gms.nearby.messages.MessagesOptions
import com.google.android.gms.nearby.messages.NearbyPermissions
import com.google.android.gms.nearby.messages.PublishCallback
import com.google.android.gms.nearby.messages.PublishOptions
import com.google.android.gms.nearby.messages.Strategy
import com.google.android.gms.nearby.messages.SubscribeCallback
import com.google.android.gms.nearby.messages.SubscribeOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.Locale

/**
 * Coordinates Google Play Services Nearby Messages API (`Strategy.BLE_ONLY`) for broadcasting
 * pre-defined [SosEmergencyPacket] emergency payloads and detecting incoming SOS packets from
 * nearby devices in both foreground and background (`PendingIntent` -> [SosNearbyBeaconReceiver]).
 */
class NearbySosBeaconManager private constructor(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val prefs by lazy { AndroidShellPreferences(appContext) }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(NearbySosBeaconState())
    val state: StateFlow<NearbySosBeaconState> = _state.asStateFlow()

    private val seenEmergencyIds: MutableSet<String> = Collections.synchronizedSet(
        LinkedHashSet(),
    )

    @Volatile
    private var activePublishedMessage: Message? = null

    @Volatile
    private var fgSubscribed = false

    @Volatile
    private var bgSubscribed = false

    @Volatile
    private var nearbyMessagesUnsupported = false

    private val messagesClient: MessagesClient? by lazy {
        runCatching {
            if (nearbyMessagesUnsupported || !hasConfiguredNearbyMessagesApiKey(appContext)) {
                return@runCatching null
            }
            val available = GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(appContext) == ConnectionResult.SUCCESS
            if (!available) return@runCatching null
            val options = MessagesOptions.Builder()
                .setPermissions(NearbyPermissions.BLE)
                .build()
            Nearby.getMessagesClient(appContext, options)
        }.getOrNull()
    }

    private val foregroundMessageListener = object : MessageListener() {
        override fun onFound(message: Message) {
            handleIncomingNearbyMessage(
                rawBytes = message.content,
                messageType = message.type,
                sourceTransport = "NearbyMessages-BLE",
            )
        }
    }

    fun hasBlePermissions(): Boolean {
        return runCatching {
            val scan = ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
            val adv = ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_ADVERTISE) ==
                PackageManager.PERMISSION_GRANTED
            val conn = ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
            scan && adv && conn
        }.getOrDefault(false)
    }

    fun publishEmergencyPacket(packet: SosEmergencyPacket) {
        if (prefs.isRfSilent()) {
            _state.update {
                it.copy(
                    isPublishingNearby = false,
                    statusMessage = "RF-Silent ON — Nearby Messages SOS blocked.",
                )
            }
            return
        }

        val client = if (nearbyMessagesUnsupported) null else messagesClient
        if (client == null) {
            val bleReady = hasBlePermissions()
            _state.update {
                it.copy(
                    nearbyApiAvailable = bleReady,
                    isPublishingNearby = bleReady,
                    lastPublishedAtMs = if (bleReady) System.currentTimeMillis() else it.lastPublishedAtMs,
                    statusMessage = if (bleReady) {
                        "Offline BLE GATT + P2P Mesh SOS broadcasting (${packet.emergencyType.label})"
                    } else {
                        "Grant Bluetooth permissions to broadcast offline BLE Mesh SOS."
                    },
                )
            }
            return
        }

        if (!hasBlePermissions()) {
            _state.update {
                it.copy(
                    isPublishingNearby = false,
                    statusMessage = "Grant Bluetooth permissions to broadcast Nearby Messages SOS.",
                )
            }
            return
        }

        // Unpublish previous emergency snapshot before publishing updated coordinates/attempt
        activePublishedMessage?.let { oldMsg ->
            runCatching { client.unpublish(oldMsg) }
        }

        val message = Message(packet.toWireBytes(), SosEmergencyPacket.NEARBY_MESSAGE_TYPE)
        activePublishedMessage = message

        val options = PublishOptions.Builder()
            .setStrategy(Strategy.BLE_ONLY)
            .setCallback(
                object : PublishCallback() {
                    override fun onExpired() {
                        _state.update {
                            it.copy(
                                isPublishingNearby = false,
                                statusMessage = "Nearby SOS beacon cycle expired — retrying…",
                            )
                        }
                    }
                },
            )
            .build()

        runCatching {
            client.publish(message, options)
                .addOnSuccessListener {
                    _state.update {
                        it.copy(
                            nearbyApiAvailable = true,
                            isPublishingNearby = true,
                            lastPublishedAtMs = System.currentTimeMillis(),
                            statusMessage = "Nearby Messages BLE + BT Mesh broadcasting (${packet.emergencyType.label})",
                        )
                    }
                }
                .addOnFailureListener { err ->
                    recordIfUnsupportedStatus(err)
                    _state.update {
                        it.copy(
                            isPublishingNearby = false,
                            statusMessage = "${describeNearbyFailure(err)} — BT Mesh SOS active.",
                        )
                    }
                }
        }.onFailure { err ->
            recordIfUnsupportedStatus(err)
            _state.update {
                it.copy(
                    isPublishingNearby = false,
                    statusMessage = "${describeNearbyFailure(err)} — BT Mesh SOS active.",
                )
            }
        }
    }

    fun ensureSubscriptionsActive() {
        if (prefs.isRfSilent()) {
            stopAllForRfSilent()
            return
        }
        val client = if (nearbyMessagesUnsupported) null else messagesClient
        if (client == null) {
            val bleReady = hasBlePermissions()
            _state.update {
                it.copy(
                    nearbyApiAvailable = bleReady,
                    isForegroundSubscribed = bleReady,
                    isBackgroundScanArmed = bleReady,
                    statusMessage = if (bleReady) {
                        "Offline BLE GATT + P2P Mesh listening (background ready)"
                    } else {
                        "Bluetooth permission needed for background SOS detection."
                    },
                )
            }
            return
        }
        if (!hasBlePermissions()) {
            _state.update {
                it.copy(
                    isForegroundSubscribed = false,
                    isBackgroundScanArmed = false,
                    statusMessage = "Bluetooth permission needed for background SOS detection.",
                )
            }
            return
        }

        val filter = MessageFilter.Builder()
            .includeAllMyTypes()
            .build()

        if (!fgSubscribed) {
            val fgOpts = SubscribeOptions.Builder()
                .setStrategy(Strategy.BLE_ONLY)
                .setFilter(filter)
                .setCallback(
                    object : SubscribeCallback() {
                        override fun onExpired() {
                            fgSubscribed = false
                            _state.update { it.copy(isForegroundSubscribed = false) }
                        }
                    },
                )
                .build()
            runCatching {
                client.subscribe(foregroundMessageListener, fgOpts)
                    .addOnSuccessListener {
                        fgSubscribed = true
                        _state.update {
                            it.copy(
                                nearbyApiAvailable = true,
                                isForegroundSubscribed = true,
                            )
                        }
                    }
                    .addOnFailureListener { err ->
                        recordIfUnsupportedStatus(err)
                        fgSubscribed = false
                        _state.update {
                            it.copy(statusMessage = "${describeNearbyFailure(err)} — BT Mesh listening.")
                        }
                    }
            }
        }

        if (!bgSubscribed) {
            val bgOpts = SubscribeOptions.Builder()
                .setStrategy(Strategy.BLE_ONLY)
                .setFilter(filter)
                .build()
            runCatching {
                client.subscribe(buildBackgroundPendingIntent(), bgOpts)
                    .addOnSuccessListener {
                        bgSubscribed = true
                        _state.update {
                            it.copy(
                                nearbyApiAvailable = true,
                                isBackgroundScanArmed = true,
                                statusMessage = if (it.isPublishingNearby) {
                                    it.statusMessage
                                } else {
                                    "Nearby Messages BLE + BT Mesh listening (background ready)"
                                },
                            )
                        }
                    }
                    .addOnFailureListener { err ->
                        recordIfUnsupportedStatus(err)
                        bgSubscribed = false
                        _state.update {
                            it.copy(
                                isBackgroundScanArmed = false,
                                statusMessage = "${describeNearbyFailure(err)} — Foreground Service BT Mesh listening.",
                            )
                        }
                    }
            }
        }
    }

    fun stopPublishing() {
        val client = if (nearbyMessagesUnsupported) null else messagesClient
        val msg = activePublishedMessage
        activePublishedMessage = null
        if (client != null && msg != null) {
            runCatching { client.unpublish(msg) }
        }
        _state.update {
            it.copy(
                isPublishingNearby = false,
                statusMessage = if (it.isBackgroundScanArmed) {
                    "Offline BLE GATT + P2P Mesh listening (background ready)"
                } else {
                    "Bluetooth mesh listening"
                },
            )
        }
    }

    fun stopAllForRfSilent() {
        stopPublishing()
        val client = if (nearbyMessagesUnsupported) null else messagesClient
        if (client != null) {
            if (fgSubscribed) {
                runCatching { client.unsubscribe(foregroundMessageListener) }
            }
            if (bgSubscribed) {
                runCatching { client.unsubscribe(buildBackgroundPendingIntent()) }
            }
        }
        fgSubscribed = false
        bgSubscribed = false
        _state.update {
            it.copy(
                isPublishingNearby = false,
                isForegroundSubscribed = false,
                isBackgroundScanArmed = false,
                statusMessage = "RF-Silent active — Nearby Messages & Bluetooth silenced.",
            )
        }
    }

    fun handleIncomingNearbyMessage(
        rawBytes: ByteArray,
        messageType: String = SosEmergencyPacket.NEARBY_MESSAGE_TYPE,
        sourceTransport: String = "NearbyMessages-BLE",
    ): DetectedSosAlert? {
        if (prefs.isRfSilent()) return null
        if (messageType != SosEmergencyPacket.NEARBY_MESSAGE_TYPE) return null

        val sos = SosEmergencyPacket.fromWireBytes(rawBytes).getOrNull() ?: return null
        val repo = runCatching { MeshRepository.getOrCreate(appContext) }.getOrNull()
        if (repo != null && sos.senderNodeIdHex == repo.crypto.identity.nodeIdHex) {
            return null
        }

        val added = synchronized(seenEmergencyIds) {
            if (sos.msgIdHex in seenEmergencyIds) {
                false
            } else {
                if (seenEmergencyIds.size >= 512) {
                    val first = seenEmergencyIds.firstOrNull()
                    if (first != null) seenEmergencyIds.remove(first)
                }
                seenEmergencyIds.add(sos.msgIdHex)
                true
            }
        }
        if (!added) return null

        val alert = sos.toDetectedAlert(sourceTransport = sourceTransport)
        _state.update { curr ->
            curr.copy(
                detectedAlerts = (listOf(alert) + curr.detectedAlerts).take(20),
            )
        }

        ioScope.launch {
            repo?.ingestExternalSosPacket(sos)
            MeshForegroundService.syncWithRfState(appContext)
        }
        postSosAlertNotification(alert)
        return alert
    }

    /**
     * Records and notifies on an incoming SOS emergency packet discovered over the direct
     * Bluetooth mesh transport (`BLE GATT` / `Nearby Connections`) without re-queuing it in DTN.
     */
    fun recordMeshSosAlert(
        sos: SosEmergencyPacket,
        sourceTransport: String = "BluetoothMesh",
    ): DetectedSosAlert? {
        if (prefs.isRfSilent()) return null
        val repo = runCatching { MeshRepository.getOrCreate(appContext) }.getOrNull()
        if (repo != null && sos.senderNodeIdHex == repo.crypto.identity.nodeIdHex) {
            return null
        }
        val added = synchronized(seenEmergencyIds) {
            if (sos.msgIdHex in seenEmergencyIds) {
                false
            } else {
                if (seenEmergencyIds.size >= 512) {
                    val first = seenEmergencyIds.firstOrNull()
                    if (first != null) seenEmergencyIds.remove(first)
                }
                seenEmergencyIds.add(sos.msgIdHex)
                true
            }
        }
        if (!added) return null

        val alert = sos.toDetectedAlert(sourceTransport = sourceTransport)
        _state.update { curr ->
            curr.copy(detectedAlerts = (listOf(alert) + curr.detectedAlerts).take(20))
        }
        postSosAlertNotification(alert)
        return alert
    }

    fun dismissAlert(msgIdHex: String) {
        _state.update { curr ->
            curr.copy(detectedAlerts = curr.detectedAlerts.filterNot { it.msgIdHex == msgIdHex })
        }
    }

    private fun buildBackgroundPendingIntent(): PendingIntent {
        val intent = Intent(appContext, SosNearbyBeaconReceiver::class.java).apply {
            action = SosNearbyBeaconReceiver.ACTION_NEARBY_SOS_MESSAGE
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(appContext, PENDING_INTENT_REQ_CODE, intent, flags)
    }

    private fun postSosAlertNotification(alert: DetectedSosAlert) {
        runCatching {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_SOS_ALERTS,
                    "AEGIS-0 Emergency SOS Alerts",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "High-priority alerts for nearby Bluetooth/Nearby SOS emergency beacons."
                    enableVibration(true)
                }
                nm.createNotificationChannel(channel)
            }

            val openIntent = PendingIntent.getActivity(
                appContext,
                2,
                Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

            val locPart = if (alert.lat != null && alert.lon != null) {
                " • %.4f, %.4f".format(Locale.US, alert.lat, alert.lon)
            } else {
                ""
            }
            val notification = NotificationCompat.Builder(appContext, CHANNEL_SOS_ALERTS)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("SOS DETECTED: ${alert.callsign} (${alert.emergencyType.label})")
                .setContentText("${alert.note}$locPart")
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("${alert.note}$locPart\nBattery ${alert.batteryPct}% • Via ${alert.sourceTransport}"),
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()

            nm.notify(ALERT_NOTIF_BASE_ID + (alert.msgIdHex.hashCode() and 0xFF), notification)
        }
    }

    private fun recordIfUnsupportedStatus(err: Throwable) {
        val code = (err as? ApiException)?.statusCode
        if (code == 2802 || code == 2803 || code == 2807) {
            nearbyMessagesUnsupported = true
        }
    }

    private fun describeNearbyFailure(err: Throwable): String {
        val code = (err as? ApiException)?.statusCode
        return when (code) {
            2802 -> "Offline BLE Mesh mode (Nearby Messages cloud opt-in bypassed)"
            null -> "Nearby BLE standby (${err.message ?: "init"})"
            else -> "Nearby BLE status $code"
        }
    }

    companion object {
        private const val PENDING_INTENT_REQ_CODE = 9411
        private const val CHANNEL_SOS_ALERTS = "aegis_sos_alerts"
        private const val ALERT_NOTIF_BASE_ID = 7100
        private const val META_NEARBY_API_KEY = "com.google.android.nearby.messages.API_KEY"

        /**
         * Google Play Services Nearby Messages API logs `E/GoogleApiAvailability: Unexpected error code 2802`
         * (`NearbyMessagesStatusCodes.APP_NOT_OPTED_IN`) whenever `Nearby.getMessagesClient` is invoked
         * without a provisioned `com.google.android.nearby.messages.API_KEY` in `AndroidManifest.xml`.
         * Checking metadata first keeps zero-cloud offline builds error-free while using local BLE GATT
         * and Nearby Connections (`P2P_CLUSTER`).
         */
        fun hasConfiguredNearbyMessagesApiKey(context: Context): Boolean {
            return runCatching {
                val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getApplicationInfo(
                        context.packageName,
                        PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getApplicationInfo(
                        context.packageName,
                        PackageManager.GET_META_DATA,
                    )
                }
                val apiKey = appInfo.metaData?.getString(META_NEARBY_API_KEY)?.trim()
                !apiKey.isNullOrEmpty()
            }.getOrDefault(false)
        }

        @Volatile
        private var instance: NearbySosBeaconManager? = null

        fun getInstance(context: Context): NearbySosBeaconManager {
            return instance ?: synchronized(this) {
                instance ?: NearbySosBeaconManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
