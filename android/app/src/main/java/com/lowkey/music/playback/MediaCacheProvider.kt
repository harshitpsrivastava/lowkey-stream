package com.lowkey.music.playback

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.lowkey.music.data.AppStorageCleaner
import java.io.File

@OptIn(UnstableApi::class)
object MediaCacheProvider {
    private const val MAX_CACHE_BYTES = 128L * 1024L * 1024L // 128 MB rolling audio cache (zero playback loss)

    @Volatile
    private var cache: SimpleCache? = null

    fun getCache(context: Context): SimpleCache {
        return cache ?: synchronized(this) {
            cache ?: SimpleCache(
                File(context.applicationContext.cacheDir, AppStorageCleaner.MEDIA_CACHE_DIR_NAME),
                LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                StandaloneDatabaseProvider(context.applicationContext)
            ).also { cache = it }
        }
    }

    /**
     * Releases SimpleCache safely and removes both current (cacheDir) and legacy (filesDir) audio cache folders.
     * Must be called off the main thread.
     */
    fun releaseAndClear(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            runCatching { cache?.release() }
            cache = null
            runCatching { File(appContext.cacheDir, AppStorageCleaner.MEDIA_CACHE_DIR_NAME).deleteRecursively() }
            runCatching { File(appContext.filesDir, AppStorageCleaner.MEDIA_CACHE_DIR_NAME).deleteRecursively() }
        }
    }

    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val appContext = context.applicationContext
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("LowkeyMusicAndroid/1.0 (Media3)")
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)

        val upstreamFactory = DefaultDataSource.Factory(appContext, httpFactory)

        // Defer SimpleCache SQLite/directory initialization off Main Thread to prevent service ANRs.
        return DataSource.Factory {
            val readyCache = if (Looper.myLooper() == Looper.getMainLooper()) {
                cache
            } else {
                getCache(appContext)
            }
            if (readyCache != null) {
                CacheDataSource.Factory()
                    .setCache(readyCache)
                    .setUpstreamDataSourceFactory(upstreamFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
            } else {
                upstreamFactory.createDataSource()
            }
        }
    }
}
