package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        PoiEntity::class,
        WaypointEntity::class,
        TrackPointEntity::class,
        MeshMessageEntity::class,
        MeshPeerEntity::class,
        RfObservationEntity::class,
        OuiEntity::class,
        CellTowerEntity::class,
        DocChunkEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AegisDatabase : RoomDatabase() {
    abstract fun waypointDao(): WaypointDao
    abstract fun trackPointDao(): TrackPointDao
    abstract fun poiDao(): PoiDao
    abstract fun meshDao(): MeshDao
    abstract fun rfIntelDao(): RfIntelDao
    abstract fun docChunkDao(): DocChunkDao

    companion object {
        private const val DB_NAME = "aegis0_encrypted.db"

        @Volatile
        private var instance: AegisDatabase? = null

        fun getInstance(context: Context): AegisDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildEncryptedDatabase(context.applicationContext).also { instance = it }
            }
        }

        private fun buildEncryptedDatabase(context: Context): AegisDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = KeystorePassphraseManager(context).getOrCreatePassphrase()
            val factory = SupportOpenHelperFactory(passphrase)

            return Room.databaseBuilder(context, AegisDatabase::class.java, DB_NAME)
                .openHelperFactory(factory)
                .addCallback(
                    object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            ensureVirtualTables(db)
                        }

                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            ensureVirtualTables(db)
                        }
                    },
                )
                .build()
        }

        fun ensureVirtualTables(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS poi_rtree USING rtree(
                    id, minLat, maxLat, minLon, maxLon
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS doc_chunk_fts USING fts5(
                    sourceName, section, content,
                    content='doc_chunk',
                    content_rowid='id'
                )
                """.trimIndent(),
            )
        }

        fun wipeAll(context: Context) {
            synchronized(this) {
                instance?.close()
                instance = null
                context.applicationContext.deleteDatabase(DB_NAME)
                check(!context.applicationContext.getDatabasePath(DB_NAME).exists()) { "Encrypted database could not be removed" }
                check(KeystorePassphraseManager(context).wipeWrappedPassphrase()) { "Encrypted database key could not be removed" }
            }
        }
    }
}
