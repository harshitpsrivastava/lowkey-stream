package com.lowkey.music

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lowkey.music.data.AppStorageCleaner

class LowkeyApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(AppStorageCleaner.IMAGE_CACHE_DIR_NAME))
                    .maxSizeBytes(60L * 1024L * 1024L) // Keeps ~2,000+ thumbnails hot without runaway growth
                    .build()
            }
            .build()
    }
}
