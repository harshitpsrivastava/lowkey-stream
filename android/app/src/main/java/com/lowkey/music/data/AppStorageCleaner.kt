package com.lowkey.music.data

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.util.Locale

data class CacheUsageSummary(
    val updateApksBytes: Long = 0L,
    val audioCacheBytes: Long = 0L,
    val imageCacheBytes: Long = 0L,
    val webViewCacheBytes: Long = 0L
) {
    val totalBytes: Long
        get() = updateApksBytes + audioCacheBytes + imageCacheBytes + webViewCacheBytes
}

/**
 * Keeps Lowkey's storage clean with zero performance regression:
 * - Deletes downloaded update APKs after install (or once stale > 24 h / already installed).
 * - Removes legacy filesDir/lowkey_media_cache once moved into cacheDir.
 * - Preserves WebView cache on updates so YouTube embeds stay warm.
 * - Never touches files/lowkey_offline, databases, or shared_prefs.
 */
object AppStorageCleaner {
    const val UPDATES_DIR_NAME = "updates"
    const val MEDIA_CACHE_DIR_NAME = "lowkey_media_cache"
    const val IMAGE_CACHE_DIR_NAME = "image_cache"
    const val WEBVIEW_CACHE_DIR_NAME = "WebView"
    const val CRASH_REPORTS_DIR_NAME = "Crash Reports"

    const val PREFS_NAME = "lowkey_storage_prefs"
    const val KEY_LAST_CLEANED_VERSION_CODE = "last_cleaned_version_code"
    const val MAX_PENDING_APK_AGE_MS = 24L * 60L * 60L * 1000L

    fun shouldDeleteUpdateApk(
        fileName: String,
        fileAbsolutePath: String,
        lastModifiedMs: Long,
        nowMs: Long,
        preserveApkPath: String?,
        currentVersionCode: Long,
        apkVersionCode: Long?
    ): Boolean {
        if (fileName.endsWith(".part", ignoreCase = true)) return true
        if (!fileName.endsWith(".apk", ignoreCase = true)) return false
        if (apkVersionCode != null && apkVersionCode <= currentVersionCode) return true
        val isPreserved = !preserveApkPath.isNullOrBlank() && fileAbsolutePath == preserveApkPath
        if (!isPreserved) return true
        return (nowMs - lastModifiedMs) >= MAX_PENDING_APK_AGE_MS
    }

    fun dirSizeBytes(target: File?): Long {
        if (target == null) return 0L
        return runCatching {
            if (!target.exists()) return@runCatching 0L
            if (target.isFile) return@runCatching target.length().coerceAtLeast(0L)
            var total = 0L
            target.walkTopDown()
                .onFail { _, _ -> /* ignore concurrent cache eviction or unreadable entries */ }
                .forEach { entry ->
                    total += runCatching {
                        if (entry.isFile) entry.length().coerceAtLeast(0L) else 0L
                    }.getOrDefault(0L)
                }
            total
        }.getOrDefault(0L)
    }

    fun formatStorageSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        }
    }

    fun cleanupSiblingUpdateFiles(updatesDir: File, keepFiles: Set<File>) {
        if (!updatesDir.isDirectory) return
        updatesDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing !in keepFiles &&
                (existing.name.endsWith(".apk", ignoreCase = true) ||
                    existing.name.endsWith(".part", ignoreCase = true))
            ) {
                runCatching { existing.delete() }
            }
        }
    }

    fun cleanupUpdateArtifactsInDir(
        updatesDir: File,
        preserveApkPath: String?,
        currentVersionCode: Long,
        nowMs: Long = System.currentTimeMillis(),
        apkVersionResolver: (File) -> Long? = { null }
    ): Long {
        if (!updatesDir.isDirectory) return 0L
        var reclaimed = 0L
        updatesDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val apkVer = if (file.name.endsWith(".apk", ignoreCase = true)) {
                apkVersionResolver(file)
            } else {
                null
            }
            val shouldDelete = shouldDeleteUpdateApk(
                fileName = file.name,
                fileAbsolutePath = file.absolutePath,
                lastModifiedMs = file.lastModified(),
                nowMs = nowMs,
                preserveApkPath = preserveApkPath,
                currentVersionCode = currentVersionCode,
                apkVersionCode = apkVer
            )
            if (shouldDelete) {
                val len = file.length().coerceAtLeast(0L)
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    reclaimed += len
                }
            }
        }
        return reclaimed
    }

    fun currentAppVersionCode(context: Context): Long {
        return runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
            else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
        }.getOrDefault(0L)
    }

    private fun readApkVersionCode(context: Context, apkFile: File): Long? {
        return runCatching {
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            } ?: return@runCatching null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archiveInfo.longVersionCode
            else @Suppress("DEPRECATION") archiveInfo.versionCode.toLong()
        }.getOrNull()
    }

    /**
     * Runs once after any version upgrade (both from MY_PACKAGE_REPLACED and on startup).
     * Deletes downloaded update APKs and removes the legacy filesDir stream cache folder.
     * Deliberately keeps cache/WebView intact so YouTube embeds stay warm.
     */
    fun onAppVersionChanged(
        context: Context,
        currentVersionCode: Long = currentAppVersionCode(context),
        prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        force: Boolean = false
    ): Boolean {
        val lastCleaned = prefs.getLong(KEY_LAST_CLEANED_VERSION_CODE, -1L)
        val legacyMediaCache = File(context.filesDir, MEDIA_CACHE_DIR_NAME)
        val upgraded = force || currentVersionCode > lastCleaned
        if (!upgraded && !legacyMediaCache.exists()) return false

        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME)
        cleanupSiblingUpdateFiles(updatesDir, keepFiles = emptySet())
        if (legacyMediaCache.exists()) {
            runCatching { legacyMediaCache.deleteRecursively() }
        }
        val crashReports = File(context.cacheDir, CRASH_REPORTS_DIR_NAME)
        if (crashReports.exists()) {
            runCatching { crashReports.deleteRecursively() }
        }
        prefs.edit().putLong(KEY_LAST_CLEANED_VERSION_CODE, currentVersionCode).apply()
        return true
    }

    fun cleanupUpdateArtifacts(
        context: Context,
        preserveApkPath: String? = null,
        currentVersionCode: Long = currentAppVersionCode(context)
    ): Long {
        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME)
        return cleanupUpdateArtifactsInDir(
            updatesDir = updatesDir,
            preserveApkPath = preserveApkPath,
            currentVersionCode = currentVersionCode,
            apkVersionResolver = { readApkVersionCode(context, it) }
        )
    }

    fun measureCacheUsage(context: Context): CacheUsageSummary {
        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME)
        val audioCacheDir = File(context.cacheDir, MEDIA_CACHE_DIR_NAME)
        val legacyAudioCacheDir = File(context.filesDir, MEDIA_CACHE_DIR_NAME)
        val imageCacheDir = File(context.cacheDir, IMAGE_CACHE_DIR_NAME)
        val webViewCacheDir = File(context.cacheDir, WEBVIEW_CACHE_DIR_NAME)
        return CacheUsageSummary(
            updateApksBytes = dirSizeBytes(updatesDir),
            audioCacheBytes = dirSizeBytes(audioCacheDir) + dirSizeBytes(legacyAudioCacheDir),
            imageCacheBytes = dirSizeBytes(imageCacheDir),
            webViewCacheBytes = dirSizeBytes(webViewCacheDir)
        )
    }

    /**
     * Deletes disposable caches only; never touches files/lowkey_offline, databases, or prefs.
     */
    fun clearDisposableCacheDirs(
        context: Context,
        includeImageCacheDir: Boolean = true,
        includeWebViewCacheDir: Boolean = true
    ) {
        clearDisposableCacheDirsInRoots(
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            includeImageCacheDir = includeImageCacheDir,
            includeWebViewCacheDir = includeWebViewCacheDir
        )
    }

    fun clearDisposableCacheDirsInRoots(
        cacheDir: File,
        filesDir: File,
        includeImageCacheDir: Boolean = true,
        includeWebViewCacheDir: Boolean = true
    ) {
        cleanupSiblingUpdateFiles(File(cacheDir, UPDATES_DIR_NAME), keepFiles = emptySet())
        if (includeImageCacheDir) {
            runCatching { File(cacheDir, IMAGE_CACHE_DIR_NAME).deleteRecursively() }
        }
        if (includeWebViewCacheDir) {
            runCatching { File(cacheDir, WEBVIEW_CACHE_DIR_NAME).deleteRecursively() }
        }
        runCatching { File(cacheDir, CRASH_REPORTS_DIR_NAME).deleteRecursively() }
        runCatching { File(filesDir, MEDIA_CACHE_DIR_NAME).deleteRecursively() }
    }
}
