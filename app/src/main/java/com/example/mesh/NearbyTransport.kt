package com.example.mesh

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Google Play Services Nearby Connections transport (`Strategy.P2P_CLUSTER`).
 * Auto-selected when Play Services are present; falls back cleanly if permissions missing
 * or stopped immediately on RF-Silent.
 */
class NearbyTransport(
    private val context: Context,
    private val localEndpointName: String,
) : MeshTransport {

    override val transportName: String = "Nearby P2P_CLUSTER"

    private val _peers = MutableStateFlow<List<MeshPeerInfo>>(emptyList())
    override val peers: Flow<List<MeshPeerInfo>> = _peers.asStateFlow()

    private val _incoming = MutableSharedFlow<RawMeshPacket>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val incoming: Flow<RawMeshPacket> = _incoming.asSharedFlow()

    private val connectedEndpoints = ConcurrentHashMap<String, MeshPeerInfo>()
    private val discoveredNames = ConcurrentHashMap<String, String>()

    @Volatile
    private var running = false

    private val connectionsClient: ConnectionsClient by lazy {
        Nearby.getConnectionsClient(context)
    }

    private fun hasRequiredPermissions(): Boolean {
        val scan = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
            PackageManager.PERMISSION_GRANTED
        val adv = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) ==
            PackageManager.PERMISSION_GRANTED
        val conn = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        return scan && adv && conn
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type == Payload.Type.BYTES) {
                val bytes = payload.asBytes() ?: return
                connectedEndpoints[endpointId]?.let { prev ->
                    connectedEndpoints[endpointId] = prev.copy(lastSeenMs = System.currentTimeMillis())
                    publishPeers()
                }
                _incoming.tryEmit(
                    RawMeshPacket(
                        fromTransportPeerId = endpointId,
                        bytes = bytes,
                        rssiDbm = -62,
                    ),
                )
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            discoveredNames[endpointId] = connectionInfo.endpointName
            runCatching { connectionsClient.acceptConnection(endpointId, payloadCallback) }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                val name = discoveredNames[endpointId] ?: "Node-${endpointId.take(4)}"
                connectedEndpoints[endpointId] = MeshPeerInfo(
                    transportPeerId = endpointId,
                    displayName = name,
                    rssiDbm = -60,
                    lastSeenMs = System.currentTimeMillis(),
                )
                publishPeers()
            } else {
                connectedEndpoints.remove(endpointId)
                publishPeers()
            }
        }

        override fun onDisconnected(endpointId: String) {
            connectedEndpoints.remove(endpointId)
            publishPeers()
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            discoveredNames[endpointId] = info.endpointName
            if (!connectedEndpoints.containsKey(endpointId)) {
                runCatching {
                    connectionsClient.requestConnection(
                        localEndpointName,
                        endpointId,
                        connectionLifecycleCallback,
                    )
                }
            }
        }

        override fun onEndpointLost(endpointId: String) {
            discoveredNames.remove(endpointId)
        }
    }

    override fun start() {
        if (running || !hasRequiredPermissions()) return
        running = true
        val advOptions = AdvertisingOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()
        val discOptions = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        runCatching {
            connectionsClient.startAdvertising(
                localEndpointName,
                SERVICE_ID,
                connectionLifecycleCallback,
                advOptions,
            )
            connectionsClient.startDiscovery(
                SERVICE_ID,
                discoveryCallback,
                discOptions,
            )
        }
    }

    override fun stop() {
        running = false
        runCatching {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            connectionsClient.stopAllEndpoints()
        }
        connectedEndpoints.clear()
        discoveredNames.clear()
        publishPeers()
    }

    override suspend fun send(peerId: String, bytes: ByteArray): Result<Unit> {
        if (!running) {
            return Result.failure(IllegalStateException("NearbyTransport stopped or RF-Silent active"))
        }
        if (!connectedEndpoints.containsKey(peerId)) {
            return Result.failure(IllegalStateException("Peer $peerId not connected"))
        }
        return suspendCancellableCoroutine { cont ->
            connectionsClient.sendPayload(peerId, Payload.fromBytes(bytes))
                .addOnSuccessListener {
                    if (cont.isActive) cont.resume(Result.success(Unit))
                }
                .addOnFailureListener { exc ->
                    if (cont.isActive) cont.resume(Result.failure(exc))
                }
        }
    }

    private fun publishPeers() {
        _peers.value = connectedEndpoints.values.sortedByDescending { it.lastSeenMs }
    }

    companion object {
        const val SERVICE_ID = "com.example.aegis0.mesh.v1"
    }
}
