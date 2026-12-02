package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WaypointDao {
    @Query("SELECT * FROM waypoint ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<WaypointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(waypoint: WaypointEntity): Long

    @Query("DELETE FROM waypoint WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TrackPointDao {
    @Query("SELECT * FROM track_point WHERE trackId = :trackId ORDER BY seq ASC")
    fun observeTrack(trackId: String): Flow<List<TrackPointEntity>>

    @Query("SELECT * FROM track_point WHERE trackId = :trackId ORDER BY seq ASC")
    suspend fun getTrackSnapshot(trackId: String): List<TrackPointEntity>

    @Query("SELECT * FROM track_point WHERE trackId = :trackId ORDER BY seq DESC LIMIT 1")
    suspend fun getLatestPoint(trackId: String): TrackPointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(point: TrackPointEntity): Long

    @Query("DELETE FROM track_point WHERE trackId = :trackId")
    suspend fun deleteTrack(trackId: String)
}

@Dao
interface PoiDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(poi: PoiEntity): Long

    @Query("SELECT COUNT(*) FROM poi")
    suspend fun count(): Int
}

@Dao
interface MeshDao {
    @Query("SELECT * FROM mesh_message ORDER BY createdAtMs DESC")
    fun observeMessages(): Flow<List<MeshMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MeshMessageEntity)

    @Query("SELECT * FROM mesh_peer ORDER BY lastSeenMs DESC")
    fun observePeers(): Flow<List<MeshPeerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: MeshPeerEntity)
}

@Dao
interface RfIntelDao {
    @Query("SELECT * FROM rf_observation ORDER BY lastSeenMs DESC")
    fun observeObservations(): Flow<List<RfObservationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObservation(obs: RfObservationEntity): Long

    @Query("DELETE FROM rf_observation WHERE lastSeenMs < :cutoffMs")
    suspend fun purgeOlderThan(cutoffMs: Long)

    @Query("SELECT vendor FROM oui WHERE prefix = :prefix LIMIT 1")
    suspend fun lookupOuiVendor(prefix: String): String?

    @Query("SELECT * FROM cell_tower WHERE mcc = :mcc AND mnc = :mnc AND lac = :lac AND cid = :cid LIMIT 1")
    suspend fun lookupCellTower(mcc: Int, mnc: Int, lac: Int, cid: Int): CellTowerEntity?
}

@Dao
interface DocChunkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunk(chunk: DocChunkEntity): Long

    @Query("SELECT COUNT(*) FROM doc_chunk")
    suspend fun count(): Int

    @Query("DELETE FROM doc_chunk WHERE sourceName = :sourceName")
    suspend fun deleteBySource(sourceName: String)
}
