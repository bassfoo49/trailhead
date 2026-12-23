package com.trailhead.app.catalog.db

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers

/** The SQL for the full-text index, kept apart because Room has no annotation for FTS5 tables. */
object FtsSql {
    /**
     * An FTS5 table that indexes the name and the generated search text of every trail, reading them from the
     * `trails` table (external content). `prefix='2 3 4'` makes "mailb" style partial words fast, and the
     * `unicode61` tokenizer ignores accents.
     */
    const val CREATE =
        "CREATE VIRTUAL TABLE IF NOT EXISTS trail_fts USING fts5(" +
            "name, search_name, content='trails', content_rowid='id', " +
            "tokenize='unicode61 remove_diacritics 2', prefix='2 3 4')"
}

/**
 * The offline trail catalog. Everything in it comes from the CSV files in assets/catalog, so it can always be
 * rebuilt: if the schema ever changes it is simply dropped and imported again.
 */
@Database(
    entities = [TrailEntity::class, RegionEntity::class, GeometryEntity::class, TrailLinkEntity::class],
    // 2: trail_geometry gained the zoom-box columns. 3: it gained cluster columns, and trail_links was added.
    // The database is derived data and is rebuilt from the assets whenever this number changes.
    // 4: no table changes; forces one re-import so that connectors (ConnectorRule) are marked on existing installs.
    version = 4,
    exportSchema = false,
)
abstract class CatalogDatabase : RoomDatabase() {
    abstract fun trails(): TrailDao

    companion object {
        private const val TAG = "TrailCatalog"
        const val NAME = "trail_catalog.db"

        /** False if the full-text index could not be created, in which case searches fall back to a plain scan. */
        @Volatile
        var fullTextAvailable: Boolean = false
            private set

        /** True when the index table had to be created just now, so it is empty and must be filled from the trails. */
        @Volatile
        var searchIndexIsNew: Boolean = false
            private set

        fun build(context: Context): CatalogDatabase =
            // FTS5 is not in the SQLite that ships with Android; the bundled driver brings its own SQLite that has it.
            Room.databaseBuilder(context.applicationContext, CatalogDatabase::class.java, NAME)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .addCallback(object : RoomDatabase.Callback() {
                    // On every open, not only the first, so the index also comes back after the tables were dropped.
                    override fun onOpen(connection: SQLiteConnection) {
                        try {
                            val existed = connection
                                .prepare("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'trail_fts'")
                                .use { it.step() }
                            connection.execSQL(FtsSql.CREATE)
                            searchIndexIsNew = !existed
                            fullTextAvailable = true
                        } catch (e: Exception) {
                            Log.e(TAG, "FTS5 is not available; falling back to a plain scan", e)
                            fullTextAvailable = false
                        }
                    }
                })
                .fallbackToDestructiveMigration(true)
                .build()
    }
}
