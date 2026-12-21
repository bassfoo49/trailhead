package com.trailhead.app.catalog

import android.content.Context
import android.util.Log
import com.trailhead.app.catalog.db.CatalogDatabase
import com.trailhead.core.catalog.TrailCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface CatalogState {
    data object Idle : CatalogState
    data class Preparing(val fraction: Float, val message: String) : CatalogState
    data class Ready(val trailCount: Int) : CatalogState
    data class Failed(val message: String) : CatalogState
}

/**
 * Owns the catalog database for the life of the app. [start] is called once when the app opens; the first run
 * imports the CSV (a couple of seconds), every later run finds it already loaded and is ready immediately.
 */
object TrailCatalogs {
    private const val TAG = "TrailCatalog"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<CatalogState>(CatalogState.Idle)
    val state: StateFlow<CatalogState> = _state

    private var database: CatalogDatabase? = null
    private var catalog: RoomTrailCatalog? = null

    @Synchronized
    fun start(context: Context) {
        val current = _state.value
        if (current is CatalogState.Preparing || current is CatalogState.Ready) return
        _state.value = CatalogState.Preparing(0f, "Opening the trail catalog\u2026")
        val app = context.applicationContext
        scope.launch {
            try {
                val db = database ?: CatalogDatabase.build(app).also { database = it }
                val dao = db.trails()
                val total = CatalogImporter.importTrails(app, dao) { fraction, message ->
                    _state.value = CatalogState.Preparing(fraction, message)
                }
                catalog = RoomTrailCatalog(dao)
                _state.value = CatalogState.Ready(total)
                // Lines and links are optional and slower: the catalog is already usable while they load, and a problem
                // with either must never take search away.
                runCatching { CatalogImporter.importGeometry(app, dao) }.onFailure { Log.e(TAG, "Could not import the trail lines", it) }
                runCatching { CatalogImporter.importLinks(app, dao) }.onFailure { Log.e(TAG, "Could not import the trail links", it) }
            } catch (e: Exception) {
                Log.e(TAG, "Could not prepare the trail catalog", e)
                _state.value = CatalogState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun retry(context: Context) {
        if (_state.value is CatalogState.Failed) {
            _state.value = CatalogState.Idle
            start(context)
        }
    }

    /** Waits for the catalog to be ready (the first launch only) and returns it, or null if it could not be prepared. */
    suspend fun await(context: Context): TrailCatalog? {
        start(context)
        _state.first { it is CatalogState.Ready || it is CatalogState.Failed }
        return catalog
    }
}
