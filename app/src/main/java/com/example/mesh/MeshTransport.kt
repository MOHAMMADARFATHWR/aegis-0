package com.example.mesh

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.flow.Flow

data class MeshPeerInfo(
    val transportPeerId: String,
    val displayName: String,
    val rssiDbm: Int,
    val lastSeenMs: Long,
    val ttlCapable: Boolean = true,
)

data class RawMeshPacket(
    val fromTransportPeerId: String,
    val bytes: ByteArray,
    val rssiDbm: Int = -70,
    val receivedAtMs: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RawMeshPacket) return false
        return fromTransportPeerId == other.fromTransportPeerId &&
            bytes.contentEquals(other.bytes) &&
            rssiDbm == other.rssiDbm &&
            receivedAtMs == other.receivedAtMs
    }

    override fun hashCode(): Int {
        var result = fromTransportPeerId.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + rssiDbm
        result = 31 * result + receivedAtMs.hashCode()
        return result
    }
}

/**
 * §9.1 Hardware-agnostic mesh transport interface.
 * Implementations: NearbyTransport (Play Services P2P_CLUSTER) and BleGattTransport (pure AOSP BLE).
 */
interface MeshTransport {
    val transportName: String
    val peers: Flow<List<MeshPeerInfo>>
    val incoming: Flow<RawMeshPacket>

    suspend fun send(peerId: String, bytes: ByteArray): Result<Unit>
    fun start()
    fun stop()
}

object MeshTransportFactory {
    fun isPlayServicesAvailable(context: Context): Boolean {
        return runCatching {
            GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)
    }

    fun create(context: Context, localEndpointName: String): MeshTransport {
        return if (isPlayServicesAvailable(context)) {
            NearbyTransport(context.applicationContext, localEndpointName)
        } else {
            BleGattTransport(context.applicationContext, localEndpointName)
        }
    }
}
