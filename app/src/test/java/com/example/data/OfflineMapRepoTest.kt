package com.example.data

import android.app.Application
import android.content.ContentValues
import android.database.Cursor
import android.os.CancellationSignal
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import com.example.data.db.AegisDatabase
import com.example.data.db.DocChunkDao
import com.example.data.db.MeshDao
import com.example.data.db.PoiDao
import com.example.data.db.RfIntelDao
import com.example.data.db.TrackPointDao
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointDao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

class OfflineMapRepoTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `validatePmTiles rejects missing truncated and invalid magic files and accepts v3`() {
        val fakeApp = Application()
        val repo = OfflineMapRepo(
            context = fakeApp,
            db = FakeAegisDatabase(),
            provisioningRepo = ProvisioningRepository(fakeApp),
        )

        val missing = File(tempFolder.root, "missing.pmtiles")
        assertTrue(repo.validatePmTiles(missing) is PmTilesValidation.Invalid)

        val truncated = File(tempFolder.root, "short.pmtiles").apply {
            writeBytes("PMTiles\u0003".toByteArray(Charsets.US_ASCII))
        }
        assertTrue(repo.validatePmTiles(truncated) is PmTilesValidation.Invalid)

        val badMagic = File(tempFolder.root, "bad.pmtiles").apply {
            writeBytes(ByteArray(256) { 0x41 })
        }
        assertTrue(repo.validatePmTiles(badMagic) is PmTilesValidation.Invalid)

        val validV3 = File(tempFolder.root, "region.pmtiles").apply {
            val bytes = ByteArray(256) { 0 }
            "PMTiles".toByteArray(Charsets.US_ASCII).copyInto(bytes, 0)
            bytes[7] = 3
            writeBytes(bytes)
        }
        val res = repo.validatePmTiles(validV3)
        assertTrue(res is PmTilesValidation.Valid)
        assertEquals(3, (res as PmTilesValidation.Valid).version)
    }

    @Test
    fun `shouldRecordBreadcrumb enforces 10m distance and 15 deg heading delta`() {
        val base = TrackPointEntity(
            id = 1,
            trackId = "t1",
            seq = 1,
            lat = 12.97160,
            lon = 77.59460,
            altM = 900.0,
            bearingDeg = 355.0,
        )

        // 2m move with 5° wrap-around delta -> should NOT record
        assertFalse(
            OfflineMapRepo.shouldRecordBreadcrumb(
                last = base,
                lat = 12.97161,
                lon = 77.59460,
                headingDeg = 0.0,
            ),
        )

        // Same spot, 20° heading turn across 0/360 boundary -> SHOULD record
        assertTrue(
            OfflineMapRepo.shouldRecordBreadcrumb(
                last = base,
                lat = 12.97160,
                lon = 77.59460,
                headingDeg = 15.0,
            ),
        )

        // > 15m move -> SHOULD record
        assertTrue(
            OfflineMapRepo.shouldRecordBreadcrumb(
                last = base,
                lat = 12.97180,
                lon = 77.59460,
                headingDeg = 355.0,
            ),
        )
    }

    @Test
    fun `querySupportDbRTree filters bounding box exact radius and sorts by distance`() {
        val centerLat = 12.9716
        val centerLon = 77.5946

        val syntheticPois = listOf(
            PoiRow(1L, "Far Water", "water", 13.0600, 77.5946),      // ~9.8 km north (outside 3 km)
            PoiRow(2L, "Mid Spring", "water", 12.9896, 77.5946),     // ~2.0 km north
            PoiRow(3L, "Hospital Alpha", "hospital", 12.9736, 77.5946), // wrong category
            PoiRow(4L, "Near Well", "water", 12.9756, 77.5946),      // ~445 m north
        )

        val db = FakeRTreeSupportDb(syntheticPois)
        val results = OfflineMapRepo.querySupportDbRTree(
            db = db,
            category = "water",
            centerLat = centerLat,
            centerLon = centerLon,
            radiusMeters = 3_000,
            limit = 5,
        )

        assertEquals(2, results.size)
        assertEquals("Near Well", results[0].name)
        assertEquals("Mid Spring", results[1].name)
        assertTrue(results[0].distanceMeters < results[1].distanceMeters)
        assertEquals("N", results[0].cardinal)
    }

    @Test
    fun `starter_pois json parses valid POIs across all survival categories and supports null All filter`() {
        val assetFile = File("src/main/assets/starter_pois.json").let {
            if (it.exists()) it else File("app/src/main/assets/starter_pois.json")
        }
        assertTrue("Expected starter_pois.json asset to exist", assetFile.exists())
        val parsed = OfflineMapRepo.parseStarterPoisJson(assetFile.readText())
        assertTrue("Expected starter POIs to parse cleanly", parsed.size >= 30)

        val categories = parsed.map { it.category }.toSet()
        assertTrue("water" in categories)
        assertTrue("hospital" in categories)
        assertTrue("shelter" in categories)
        assertTrue("ham_repeater" in categories)
        assertTrue("pharmacy" in categories)

        // Verify invalid entries are rejected gracefully
        val badFiltered = OfflineMapRepo.parseStarterPoisJson(
            """[{"name":"","category":"water","lat":10.0,"lon":10.0},{"name":"OutOfBounds","category":"water","lat":99.0,"lon":10.0},{"name":"Valid","category":"water","lat":39.2089,"lon":-123.1753}]""",
        )
        assertEquals(1, badFiltered.size)
        assertEquals("Valid", badFiltered[0].name)

        // Query around 39.23726, -123.15003 with category = null (All) via R-Tree helper
        val rows = parsed.mapIndexed { idx, p ->
            PoiRow(idx + 1L, p.name, p.category, p.lat, p.lon)
        }
        val ukiahPois = OfflineMapRepo.querySupportDbRTree(
            db = FakeRTreeSupportDb(rows),
            category = null,
            centerLat = 39.23726,
            centerLon = -123.15003,
            radiusMeters = 50_000,
            limit = 20,
        )
        assertTrue("Expected nearby POIs around 39.23726, -123.15003, got ${ukiahPois.size}", ukiahPois.size >= 8)
        assertTrue(ukiahPois.zipWithNext().all { (a, b) -> a.distanceMeters <= b.distanceMeters })
    }

    private data class PoiRow(
        val id: Long,
        val name: String,
        val category: String,
        val lat: Double,
        val lon: Double,
    )

    private class FakeRTreeSupportDb(private val rows: List<PoiRow>) : SupportSQLiteDatabase {
        override fun query(query: String, bindArgs: Array<out Any?>): Cursor {
            val maxLat = (bindArgs[0] as Number).toDouble()
            val minLat = (bindArgs[1] as Number).toDouble()
            val maxLon = (bindArgs[2] as Number).toDouble()
            val minLon = (bindArgs[3] as Number).toDouble()
            val category = bindArgs.getOrNull(4)?.toString()?.lowercase(Locale.US)

            val matched = rows.filter { row ->
                row.lat in minLat..maxLat &&
                    row.lon in minLon..maxLon &&
                    (category == null || row.category.lowercase(Locale.US) == category)
            }
            return object : Cursor {
                private val cols = arrayOf("id", "name", "category", "lat", "lon")
                private var pos = -1
                private var closed = false
                override fun getCount(): Int = matched.size
                override fun getPosition(): Int = pos
                override fun move(offset: Int): Boolean = moveToPosition(pos + offset)
                override fun moveToPosition(position: Int): Boolean {
                    if (position < -1 || position > matched.size) return false
                    pos = position
                    return pos in matched.indices
                }
                override fun moveToFirst(): Boolean = moveToPosition(0)
                override fun moveToLast(): Boolean = moveToPosition(matched.lastIndex)
                override fun moveToNext(): Boolean = moveToPosition(pos + 1)
                override fun moveToPrevious(): Boolean = moveToPosition(pos - 1)
                override fun isFirst(): Boolean = pos == 0 && matched.isNotEmpty()
                override fun isLast(): Boolean = pos == matched.lastIndex && matched.isNotEmpty()
                override fun isBeforeFirst(): Boolean = pos < 0 || matched.isEmpty()
                override fun isAfterLast(): Boolean = pos >= matched.size || matched.isEmpty()
                override fun getColumnIndex(columnName: String?): Int = cols.indexOf(columnName)
                override fun getColumnIndexOrThrow(columnName: String?): Int {
                    val idx = cols.indexOf(columnName)
                    if (idx < 0) throw IllegalArgumentException("Unknown column $columnName")
                    return idx
                }
                override fun getColumnName(columnIndex: Int): String = cols[columnIndex]
                override fun getColumnNames(): Array<String> = cols
                override fun getColumnCount(): Int = cols.size
                override fun getBlob(columnIndex: Int): ByteArray = ByteArray(0)
                override fun getString(columnIndex: Int): String = when (columnIndex) {
                    1 -> matched[pos].name
                    2 -> matched[pos].category
                    else -> matched[pos].id.toString()
                }
                override fun copyStringToBuffer(columnIndex: Int, buffer: android.database.CharArrayBuffer?) = Unit
                override fun getShort(columnIndex: Int): Short = getLong(columnIndex).toShort()
                override fun getInt(columnIndex: Int): Int = getLong(columnIndex).toInt()
                override fun getLong(columnIndex: Int): Long = matched[pos].id
                override fun getFloat(columnIndex: Int): Float = getDouble(columnIndex).toFloat()
                override fun getDouble(columnIndex: Int): Double = when (columnIndex) {
                    3 -> matched[pos].lat
                    4 -> matched[pos].lon
                    else -> 0.0
                }
                override fun getType(columnIndex: Int): Int = Cursor.FIELD_TYPE_STRING
                override fun isNull(columnIndex: Int): Boolean = false
                @Deprecated("Deprecated in Java")
                override fun deactivate() = Unit
                @Deprecated("Deprecated in Java")
                override fun requery(): Boolean = true
                override fun close() { closed = true }
                override fun isClosed(): Boolean = closed
                override fun registerContentObserver(observer: android.database.ContentObserver?) = Unit
                override fun unregisterContentObserver(observer: android.database.ContentObserver?) = Unit
                override fun registerDataSetObserver(observer: android.database.DataSetObserver?) = Unit
                override fun unregisterDataSetObserver(observer: android.database.DataSetObserver?) = Unit
                override fun setNotificationUri(cr: android.content.ContentResolver?, uri: android.net.Uri?) = Unit
                override fun getNotificationUri(): android.net.Uri? = null
                override fun getWantsAllOnMoveCalls(): Boolean = false
                override fun setExtras(extras: android.os.Bundle?) = Unit
                override fun getExtras(): android.os.Bundle = android.os.Bundle.EMPTY
                override fun respond(extras: android.os.Bundle?): android.os.Bundle = android.os.Bundle.EMPTY
            }
        }

        override fun compileStatement(sql: String): SupportSQLiteStatement = throw UnsupportedOperationException()
        override fun beginTransaction() = Unit
        override fun beginTransactionNonExclusive() = Unit
        override fun beginTransactionWithListener(transactionListener: android.database.sqlite.SQLiteTransactionListener) = Unit
        override fun beginTransactionWithListenerNonExclusive(transactionListener: android.database.sqlite.SQLiteTransactionListener) = Unit
        override fun endTransaction() = Unit
        override fun setTransactionSuccessful() = Unit
        override fun inTransaction(): Boolean = false
        override val isDbLockedByCurrentThread: Boolean = false
        override fun yieldIfContendedSafely(): Boolean = false
        override fun yieldIfContendedSafely(sleepAfterYieldDelayMillis: Long): Boolean = false
        override var version: Int = 1
        override val maximumSize: Long = 0L
        override fun setMaximumSize(numBytes: Long): Long = 0L
        override var pageSize: Long = 4096L
        override fun query(query: String): Cursor = throw UnsupportedOperationException()
        override fun query(query: SupportSQLiteQuery): Cursor = throw UnsupportedOperationException()
        override fun query(query: SupportSQLiteQuery, cancellationSignal: CancellationSignal?): Cursor = throw UnsupportedOperationException()
        override fun insert(table: String, conflictAlgorithm: Int, values: ContentValues): Long = 0L
        override fun delete(table: String, whereClause: String?, whereArgs: Array<out Any?>?): Int = 0
        override fun update(table: String, conflictAlgorithm: Int, values: ContentValues, whereClause: String?, whereArgs: Array<out Any?>?): Int = 0
        override fun execSQL(sql: String) = Unit
        override fun execSQL(sql: String, bindArgs: Array<out Any?>) = Unit
        override val isReadOnly: Boolean = true
        override val isOpen: Boolean = true
        override fun needUpgrade(newVersion: Int): Boolean = false
        override val path: String? = ":memory:"
        override fun setLocale(locale: Locale) = Unit
        override fun setMaxSqlCacheSize(cacheSize: Int) = Unit
        override fun setForeignKeyConstraintsEnabled(enabled: Boolean) = Unit
        override fun enableWriteAheadLogging(): Boolean = false
        override fun disableWriteAheadLogging() = Unit
        override val isWriteAheadLoggingEnabled: Boolean = false
        override val attachedDbs: List<android.util.Pair<String, String>>? = emptyList()
        override val isDatabaseIntegrityOk: Boolean = true
        override fun close() = Unit
    }

    private class FakeAegisDatabase : AegisDatabase() {
        override fun waypointDao(): WaypointDao = throw UnsupportedOperationException()
        override fun trackPointDao(): TrackPointDao = throw UnsupportedOperationException()
        override fun poiDao(): PoiDao = throw UnsupportedOperationException()
        override fun meshDao(): MeshDao = throw UnsupportedOperationException()
        override fun rfIntelDao(): RfIntelDao = throw UnsupportedOperationException()
        override fun docChunkDao(): DocChunkDao = throw UnsupportedOperationException()
        override fun clearAllTables() = Unit
        override fun createInvalidationTracker(): androidx.room.InvalidationTracker =
            throw UnsupportedOperationException()
    }
}
