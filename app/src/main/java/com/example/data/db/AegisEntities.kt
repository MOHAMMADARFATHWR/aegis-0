package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "poi")
data class PoiEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val category: String,
    val lat: Double,
    val lon: Double,
    val elevationM: Double? = null,
    val metadata: String? = null,
)

@Entity(tableName = "waypoint")
data class WaypointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val note: String? = null,
    val lat: Double,
    val lon: Double,
    val photoPath: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "track_point",
    indices = [Index(value = ["trackId", "seq"])],
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: String,
    val seq: Int,
    val lat: Double,
    val lon: Double,
    val altM: Double,
    val bearingDeg: Double,
    val recordedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "mesh_message")
data class MeshMessageEntity(
    @PrimaryKey val msgId: String,
    val channel: String,
    val srcId: String,
    val dstId: String,
    val payloadText: String,
    val ttl: Int,
    val hopCount: Int,
    val state: String,
    val includeLocation: Boolean,
    val lat: Double? = null,
    val lon: Double? = null,
    val createdAtMs: Long,
    val expiresAtMs: Long,
)

@Entity(tableName = "mesh_peer")
data class MeshPeerEntity(
    @PrimaryKey val peerId: String,
    val displayName: String,
    val publicKeyHex: String,
    val verified: Boolean,
    val lastRssi: Int,
    val lastSeenMs: Long,
)

@Entity(
    tableName = "rf_observation",
    indices = [Index(value = ["type", "identifier"])],
)
data class RfObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: String,
    val identifier: String,
    val label: String?,
    val vendor: String?,
    val rssi: Int,
    val anomalyReason: String?,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
)

@Entity(tableName = "oui")
data class OuiEntity(
    @PrimaryKey val prefix: String,
    val vendor: String,
)

@Entity(
    tableName = "cell_tower",
    indices = [Index(value = ["mcc", "mnc", "lac", "cid"])],
)
data class CellTowerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val radio: String,
    val mcc: Int,
    val mnc: Int,
    val lac: Int,
    val cid: Int,
    val lat: Double,
    val lon: Double,
)

@Entity(tableName = "doc_chunk")
data class DocChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sourceName: String,
    val section: String,
    val page: Int,
    val content: String,
    val embeddingBlob: ByteArray? = null,
)
