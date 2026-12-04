package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.db.AegisDatabase
import com.example.data.db.PoiEntity
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import com.example.hal.GeoMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

sealed interface PmTilesValidation {
    data class Valid(val path: String, val version: Int) : PmTilesValidation
    data class Invalid(val reason: String) : PmTilesValidation
}

data class NearbyPoiResult(
    val id: Long,
    val name: String,
    val category: String,
    val distanceMeters: Double,
    val bearingDeg: Double,
    val cardinal: String,
    val lat: Double,
    val lon: Double,
)

class OfflineMapRepo(
    private val context: Context,
    private val db: AegisDatabase,
    private val provisioningRepo: ProvisioningRepository,
) {
    private val seedMutex = Mutex()

    @Volatile
    private var starterPackChecked = false

    fun validatePmTiles(file: File = File(provisioningRepo.baseAssetDir(), "maps/region.pmtiles")): PmTilesValidation {
        if (!file.exists() || !file.isFile) {
            return PmTilesValidation.Invalid("PMTiles map missing at ${file.absolutePath}")
        }
        if (file.length() < 127L) {
            return PmTilesValidation.Invalid("PMTiles file truncated (<127 bytes)")
        }
        return runCatching {
            val header = ByteArray(8)
            file.inputStream().use { input ->
                val read = input.read(header)
                if (read < 8) return PmTilesValidation.Invalid("PMTiles header unreadable")
            }
            val magic = String(header, 0, 7, Charsets.US_ASCII)
            if (magic != "PMTiles") {
                return PmTilesValidation.Invalid("Invalid PMTiles magic header '$magic'")
            }
            val version = header[7].toInt() and 0xFF
            if (version !in 1..3) {
                return PmTilesValidation.Invalid("Unsupported PMTiles version $version")
            }
            PmTilesValidation.Valid(file.absolutePath, version)
        }.getOrElse { t ->
            PmTilesValidation.Invalid(t.message ?: "PMTiles validation error")
        }
    }

    fun loadStyleJson(pmtilesPath: String, nightRedMode: Boolean): String {
        val assetName = if (nightRedMode) "map_style_night_red.json" else "map_style_dark.json"
        val template = context.assets.open(assetName).bufferedReader().use { it.readText() }
        val normalizedPath = if (pmtilesPath.startsWith("/")) pmtilesPath else "/$pmtilesPath"
        return template.replace("{{PMTILES_URL}}", "pmtiles://file://$normalizedPath")
    }

    fun observeWaypoints(): Flow<List<WaypointEntity>> = db.waypointDao().observeAll()

    suspend fun addWaypoint(
        name: String,
        note: String?,
        lat: Double,
        lon: Double,
    ): Long = withContext(Dispatchers.IO) {
        db.waypointDao().insert(
            WaypointEntity(name = name, note = note, lat = lat, lon = lon),
        )
    }

    suspend fun deleteWaypoint(id: Long) = withContext(Dispatchers.IO) {
        db.waypointDao().deleteById(id)
    }

    fun observeTrack(trackId: String): Flow<List<TrackPointEntity>> =
        db.trackPointDao().observeTrack(trackId)

    suspend fun maybeRecordTrackPoint(
        trackId: String,
        lat: Double,
        lon: Double,
        altM: Double,
        bearingDeg: Double,
    ): Boolean = withContext(Dispatchers.IO) {
        val latest = db.trackPointDao().getLatestPoint(trackId)
        val shouldRecord = shouldRecordBreadcrumb(latest, lat, lon, bearingDeg)
        if (shouldRecord) {
            val nextSeq = (latest?.seq ?: 0) + 1
            db.trackPointDao().insert(
                TrackPointEntity(
                    trackId = trackId,
                    seq = nextSeq,
                    lat = lat,
                    lon = lon,
                    altM = altM,
                    bearingDeg = bearingDeg,
                ),
            )
        }
        shouldRecord
    }

    suspend fun insertPoiWithRTree(poi: PoiEntity): Long = withContext(Dispatchers.IO) {
        val writable = db.openHelper.writableDatabase
        AegisDatabase.ensureVirtualTables(writable)
        val id = db.poiDao().insert(poi)
        writable.execSQL(
            "INSERT OR REPLACE INTO poi_rtree(id, minLat, maxLat, minLon, maxLon) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>(id, poi.lat, poi.lat, poi.lon, poi.lon),
        )
        id
    }

    suspend fun addCustomPoi(
        name: String,
        category: String,
        lat: Double,
        lon: Double,
        metadata: String? = null,
    ): Long = insertPoiWithRTree(
        PoiEntity(
            name = name,
            category = category,
            lat = lat,
            lon = lon,
            metadata = metadata,
        ),
    )

    /**
     * Seeds bundled `assets/starter_pois.json` into the local encrypted Room + R-Tree database
     * if no POIs have been indexed yet. Safe to invoke multiple times.
     */
    suspend fun ensureStarterPoisSeeded(): Int = withContext(Dispatchers.IO) {
        if (starterPackChecked) return@withContext 0
        seedMutex.withLock {
            if (starterPackChecked) return@withContext 0
            val countResult = runCatching { db.poiDao().count() }
            if (countResult.isFailure) {
                starterPackChecked = true
                return@withContext 0
            }
            val existingCount = countResult.getOrDefault(0)
            if (existingCount > 0) {
                starterPackChecked = true
                return@withContext 0
            }
            val starterJson = runCatching {
                context.assets.open(STARTER_POIS_ASSET).bufferedReader().use { it.readText() }
            }.getOrNull()
            if (starterJson.isNullOrBlank()) {
                starterPackChecked = true
                return@withContext 0
            }
            val parsed = parseStarterPoisJson(starterJson)
            var inserted = 0
            val writable = db.openHelper.writableDatabase
            AegisDatabase.ensureVirtualTables(writable)
            writable.beginTransaction()
            try {
                for (poi in parsed) {
                    val id = db.poiDao().insert(poi)
                    writable.execSQL(
                        "INSERT OR REPLACE INTO poi_rtree(id, minLat, maxLat, minLon, maxLon) VALUES (?, ?, ?, ?, ?)",
                        arrayOf<Any>(id, poi.lat, poi.lat, poi.lon, poi.lon),
                    )
                    inserted++
                }
                writable.setTransactionSuccessful()
            } finally {
                writable.endTransaction()
            }
            starterPackChecked = true
            inserted
        }
    }

    /**
     * Queries POIs via SQLite R-Tree bounding-box prefilter + exact Haversine distance/bearing.
     * Checks external provisioned `intel/aegis_intel.db` first if present, else local encrypted DB
     * (auto-seeding bundled starter POIs if local DB is empty).
     */
    suspend fun queryNearbyPois(
        category: String?,
        centerLat: Double,
        centerLon: Double,
        radiusMeters: Int,
        limit: Int = 5,
    ): Result<List<NearbyPoiResult>> = withContext(Dispatchers.IO) {
        val clampedLimit = limit.coerceIn(1, 30)
        val externalFile = File(provisioningRepo.baseAssetDir(), "intel/aegis_intel.db")
        if (externalFile.exists() && externalFile.isFile) {
            val extResult = runCatching {
                SQLiteDatabase.openDatabase(
                    externalFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY,
                ).use { extDb ->
                    if (sqliteTableExists(extDb, "poi")) {
                        queryRawSqlitePois(extDb, category, centerLat, centerLon, radiusMeters, clampedLimit)
                    } else {
                        null
                    }
                }
            }
            val extList = extResult.getOrNull()
            if (extList != null && extList.isNotEmpty()) {
                return@withContext Result.success(extList)
            }
        }

        // Seed bundled starter POIs into local encrypted DB on first run if empty
        runCatching { ensureStarterPoisSeeded() }

        val localCount = runCatching { db.poiDao().count() }.getOrDefault(0)
        if (localCount == 0 && !externalFile.exists()) {
            return@withContext Result.failure(IllegalStateException("no_data_pack"))
        }
        runCatching {
            val readable = db.openHelper.readableDatabase
            AegisDatabase.ensureVirtualTables(readable)
            querySupportDbRTree(
                db = readable,
                category = category,
                centerLat = centerLat,
                centerLon = centerLon,
                radiusMeters = radiusMeters,
                limit = clampedLimit,
            )
        }
    }

    companion object {
        const val STARTER_POIS_ASSET = "starter_pois.json"

        fun parseStarterPoisJson(json: String): List<PoiEntity> {
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim()
                        val category = obj.optString("category").trim().lowercase()
                        val lat = obj.optDouble("lat", Double.NaN)
                        val lon = obj.optDouble("lon", Double.NaN)
                        if (name.isEmpty() || category.isEmpty() || lat.isNaN() || lon.isNaN()) continue
                        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                        val elevation = if (obj.has("elevationM") && !obj.isNull("elevationM")) {
                            obj.optDouble("elevationM")
                        } else {
                            null
                        }
                        val metadata = obj.optString("metadata").takeIf { it.isNotBlank() }
                        add(
                            PoiEntity(
                                name = name,
                                category = category,
                                lat = lat,
                                lon = lon,
                                elevationM = elevation,
                                metadata = metadata,
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun shouldRecordBreadcrumb(
            last: TrackPointEntity?,
            lat: Double,
            lon: Double,
            headingDeg: Double,
            minDistanceMeters: Double = 10.0,
            minHeadingDeltaDeg: Double = 15.0,
        ): Boolean {
            if (last == null) return true
            val dist = GeoMath.haversineDistanceMeters(last.lat, last.lon, lat, lon)
            if (dist >= minDistanceMeters) return true
            val angleDelta = GeoMath.circularAngleDeltaDegrees(last.bearingDeg, headingDeg)
            return angleDelta >= minHeadingDeltaDeg
        }

        fun querySupportDbRTree(
            db: SupportSQLiteDatabase,
            category: String?,
            centerLat: Double,
            centerLon: Double,
            radiusMeters: Int,
            limit: Int,
        ): List<NearbyPoiResult> {
            val bounds = GeoMath.boundingBox(centerLat, centerLon, radiusMeters.toDouble())
            val sql = buildString {
                append(
                    """
                    SELECT p.id, p.name, p.category, p.lat, p.lon
                    FROM poi p
                    INNER JOIN poi_rtree r ON p.id = r.id
                    WHERE r.minLat <= ? AND r.maxLat >= ?
                      AND r.minLon <= ? AND r.maxLon >= ?
                    """.trimIndent(),
                )
                if (!category.isNullOrBlank()) {
                    append(" AND LOWER(p.category) = LOWER(?)")
                }
            }
            val bindArgs = mutableListOf<Any>(
                bounds.maxLat,
                bounds.minLat,
                bounds.maxLon,
                bounds.minLon,
            )
            if (!category.isNullOrBlank()) {
                bindArgs.add(category)
            }

            val candidates = mutableListOf<NearbyPoiResult>()
            db.query(sql, bindArgs.toTypedArray()).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1)
                    val cat = cursor.getString(2)
                    val pLat = cursor.getDouble(3)
                    val pLon = cursor.getDouble(4)
                    val dist = GeoMath.haversineDistanceMeters(centerLat, centerLon, pLat, pLon)
                    if (dist <= radiusMeters) {
                        val bearing = GeoMath.initialBearingDegrees(centerLat, centerLon, pLat, pLon)
                        candidates.add(
                            NearbyPoiResult(
                                id = id,
                                name = name,
                                category = cat,
                                distanceMeters = dist,
                                bearingDeg = bearing,
                                cardinal = GeoMath.cardinalDirection(bearing),
                                lat = pLat,
                                lon = pLon,
                            ),
                        )
                    }
                }
            }
            return candidates.sortedBy { it.distanceMeters }.take(limit)
        }

        private fun sqliteTableExists(db: SQLiteDatabase, tableName: String): Boolean {
            return runCatching {
                db.rawQuery(
                    "SELECT 1 FROM sqlite_master WHERE type IN ('table', 'view') AND name = ? LIMIT 1",
                    arrayOf(tableName),
                ).use { cursor -> cursor.moveToFirst() }
            }.getOrDefault(false)
        }

        private fun queryRawSqlitePois(
            db: SQLiteDatabase,
            category: String?,
            centerLat: Double,
            centerLon: Double,
            radiusMeters: Int,
            limit: Int,
        ): List<NearbyPoiResult> {
            val bounds = GeoMath.boundingBox(centerLat, centerLon, radiusMeters.toDouble())
            val hasRTree = sqliteTableExists(db, "poi_rtree")
            val sql = buildString {
                if (hasRTree) {
                    append(
                        """
                        SELECT p.id, p.name, p.category, p.lat, p.lon
                        FROM poi p
                        INNER JOIN poi_rtree r ON p.id = r.id
                        WHERE r.minLat <= CAST(? AS REAL) AND r.maxLat >= CAST(? AS REAL)
                          AND r.minLon <= CAST(? AS REAL) AND r.maxLon >= CAST(? AS REAL)
                        """.trimIndent(),
                    )
                } else {
                    append(
                        """
                        SELECT p.id, p.name, p.category, p.lat, p.lon
                        FROM poi p
                        WHERE p.lat <= CAST(? AS REAL) AND p.lat >= CAST(? AS REAL)
                          AND p.lon <= CAST(? AS REAL) AND p.lon >= CAST(? AS REAL)
                        """.trimIndent(),
                    )
                }
                if (!category.isNullOrBlank()) {
                    append(" AND LOWER(p.category) = LOWER(?)")
                }
            }
            val args = mutableListOf(
                bounds.maxLat.toString(),
                bounds.minLat.toString(),
                bounds.maxLon.toString(),
                bounds.minLon.toString(),
            )
            if (!category.isNullOrBlank()) args.add(category)

            val candidates = mutableListOf<NearbyPoiResult>()
            db.rawQuery(sql, args.toTypedArray()).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1)
                    val cat = cursor.getString(2)
                    val pLat = cursor.getDouble(3)
                    val pLon = cursor.getDouble(4)
                    val dist = GeoMath.haversineDistanceMeters(centerLat, centerLon, pLat, pLon)
                    if (dist <= radiusMeters) {
                        val bearing = GeoMath.initialBearingDegrees(centerLat, centerLon, pLat, pLon)
                        candidates.add(
                            NearbyPoiResult(
                                id = id,
                                name = name,
                                category = cat,
                                distanceMeters = dist,
                                bearingDeg = bearing,
                                cardinal = GeoMath.cardinalDirection(bearing),
                                lat = pLat,
                                lon = pLon,
                            ),
                        )
                    }
                }
            }
            return candidates.sortedBy { it.distanceMeters }.take(limit)
        }
    }
}
