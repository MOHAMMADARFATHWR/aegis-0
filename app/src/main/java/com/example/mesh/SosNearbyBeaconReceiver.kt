package com.example.mesh

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.AndroidShellPreferences
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.messages.Message
import com.google.android.gms.nearby.messages.MessageListener
import com.google.android.gms.nearby.messages.MessagesOptions
import com.google.android.gms.nearby.messages.NearbyPermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives Nearby Messages API BLE SOS packets via PendingIntent even when the app
 * is backgrounded or its UI is closed, feeding verified packets into the Bluetooth DTN mesh
 * and triggering a high-priority SOS alert notification.
 */
class SosNearbyBeaconReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_NEARBY_SOS_MESSAGE) return
        val prefs = AndroidShellPreferences(context.applicationContext)
        if (prefs.isRfSilent()) return

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        val beaconManager = NearbySosBeaconManager.getInstance(appCtx)

        receiverScope.launch {
            try {
                if (!NearbySosBeaconManager.hasConfiguredNearbyMessagesApiKey(appCtx)) {
                    return@launch
                }
                val options = MessagesOptions.Builder()
                    .setPermissions(NearbyPermissions.BLE)
                    .build()
                val client = Nearby.getMessagesClient(appCtx, options)
                client.handleIntent(
                    intent,
                    object : MessageListener() {
                        override fun onFound(message: Message) {
                            beaconManager.handleIncomingNearbyMessage(
                                rawBytes = message.content,
                                messageType = message.type,
                                sourceTransport = "NearbyMessages-BG",
                            )
                        }
                    },
                )
            } catch (_: Throwable) {
                // Ignore malformed intents or unavailable Play Services gracefully
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_NEARBY_SOS_MESSAGE = "com.example.mesh.NEARBY_SOS_MESSAGE"
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
