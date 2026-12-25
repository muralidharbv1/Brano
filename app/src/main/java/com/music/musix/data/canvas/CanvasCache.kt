package com.music.musix.data.canvas

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Canvas clips stream directly without writing video data to disk cache.
 * Any legacy `canvas` cache directory left by older builds is purged off
 * the main thread at startup.
 */
@UnstableApi
object CanvasCache {

    private const val CACHE_DIR_NAME = "canvas"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var legacyDir: File? = null

    fun init(context: Context) {
        val dir = File(context.cacheDir, CACHE_DIR_NAME)
        legacyDir = dir
        if (dir.exists()) {
            scope.launch { runCatching { dir.deleteRecursively() } }
        }
    }

    fun clear() {
        legacyDir?.let { if (it.exists()) runCatching { it.deleteRecursively() } }
    }

    fun dataSourceFactory(upstream: DataSource.Factory): DataSource.Factory = upstream
}
