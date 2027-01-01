package com.lowkey.music

import com.lowkey.music.data.AppStorageCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppStorageCleanerTest {
    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun shouldDeleteUpdateApkHandlesVersionsAgeAndPartFiles() {
        val now = 1_700_000_000_000L
        val fresh = now - 5_000L
        val expired = now - AppStorageCleaner.MAX_PENDING_APK_AGE_MS - 1_000L

        assertTrue(
            AppStorageCleaner.shouldDeleteUpdateApk(
                fileName = "lowkey-v1.5.0.apk.part",
                fileAbsolutePath = "/cache/updates/lowkey-v1.5.0.apk.part",
                lastModifiedMs = fresh,
                nowMs = now,
                preserveApkPath = "/cache/updates/lowkey-v1.5.0.apk.part",
                currentVersionCode = 10,
                apkVersionCode = null
            )
        )
        assertTrue(
            AppStorageCleaner.shouldDeleteUpdateApk(
                fileName = "lowkey-v1.4.0.apk",
                fileAbsolutePath = "/cache/updates/lowkey-v1.4.0.apk",
                lastModifiedMs = fresh,
                nowMs = now,
                preserveApkPath = "/cache/updates/lowkey-v1.4.0.apk",
                currentVersionCode = 10,
                apkVersionCode = 10
            )
        )
        assertTrue(
            AppStorageCleaner.shouldDeleteUpdateApk(
                fileName = "lowkey-v1.5.0.apk",
                fileAbsolutePath = "/cache/updates/lowkey-v1.5.0.apk",
                lastModifiedMs = expired,
                nowMs = now,
                preserveApkPath = "/cache/updates/lowkey-v1.5.0.apk",
                currentVersionCode = 10,
                apkVersionCode = 11
            )
        )
        assertTrue(
            AppStorageCleaner.shouldDeleteUpdateApk(
                fileName = "old.apk",
                fileAbsolutePath = "/cache/updates/old.apk",
                lastModifiedMs = fresh,
                nowMs = now,
                preserveApkPath = "/cache/updates/new.apk",
                currentVersionCode = 10,
                apkVersionCode = 11
            )
        )
        assertFalse(
            AppStorageCleaner.shouldDeleteUpdateApk(
                fileName = "lowkey-v1.5.0.apk",
                fileAbsolutePath = "/cache/updates/lowkey-v1.5.0.apk",
                lastModifiedMs = fresh,
                nowMs = now,
                preserveApkPath = "/cache/updates/lowkey-v1.5.0.apk",
                currentVersionCode = 10,
                apkVersionCode = 11
            )
        )
        assertFalse(
            AppStorageCleaner.shouldDeleteUpdateApk(
                fileName = "README.txt",
                fileAbsolutePath = "/cache/updates/README.txt",
                lastModifiedMs = expired,
                nowMs = now,
                preserveApkPath = null,
                currentVersionCode = 10,
                apkVersionCode = null
            )
        )
    }

    @Test
    fun cleanupUpdateArtifactsRemovesStaleFilesAndKeepsOfflineDirUntouched() {
        val updatesDir = tempDir.newFolder("updates")
        val offlineDir = tempDir.newFolder("lowkey_offline")
        val staleApk = File(updatesDir, "lowkey-v1.3.9.apk").apply { writeBytes(ByteArray(2048)) }
        val orphanPart = File(updatesDir, "lowkey-v1.4.1.apk.part").apply { writeBytes(ByteArray(512)) }
        val activeApk = File(updatesDir, "lowkey-v1.4.1.apk").apply { writeBytes(ByteArray(4096)) }
        val offlineSong = File(offlineDir, "saved_track.mp3").apply { writeBytes(ByteArray(1024)) }

        val reclaimed = AppStorageCleaner.cleanupUpdateArtifactsInDir(
            updatesDir = updatesDir,
            preserveApkPath = activeApk.absolutePath,
            currentVersionCode = 10,
            apkVersionResolver = { file -> if (file == activeApk) 11L else 9L }
        )

        assertEquals(2560L, reclaimed)
        assertFalse(staleApk.exists())
        assertFalse(orphanPart.exists())
        assertTrue(activeApk.exists())
        assertTrue(offlineSong.exists())
    }

    @Test
    fun dirSizeBytesAndFormatStorageSizeHandleNestedAndMissingTargets() {
        val root = tempDir.newFolder("measure")
        val nested = File(root, "sub").apply { mkdirs() }
        File(root, "a.bin").writeBytes(ByteArray(300))
        File(nested, "b.bin").writeBytes(ByteArray(724))

        assertEquals(1024L, AppStorageCleaner.dirSizeBytes(root))
        assertEquals(0L, AppStorageCleaner.dirSizeBytes(File(root, "missing")))
        assertEquals("512 B", AppStorageCleaner.formatStorageSize(512L))
        assertEquals("1 KB", AppStorageCleaner.formatStorageSize(1024L))
        assertEquals("2.5 MB", AppStorageCleaner.formatStorageSize((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun dirSizeBytesReturnsZeroSafelyWhenFileThrowsDuringInspection() {
        val throwingRoot = object : File("virtual_cache_root") {
            override fun exists(): Boolean = throw SecurityException("evicted concurrently")
        }
        val throwingChild = object : File(tempDir.newFolder("evicting"), "gone.bin") {
            override fun isFile(): Boolean = true
            override fun length(): Long = throw SecurityException("race condition")
        }
        assertEquals(0L, AppStorageCleaner.dirSizeBytes(null))
        assertEquals(0L, AppStorageCleaner.dirSizeBytes(throwingRoot))
        assertEquals(0L, AppStorageCleaner.dirSizeBytes(throwingChild))
    }

    @Test
    fun clearDisposableCacheDirsRespectsIncludeWebViewAndImageFlags() {
        val cacheDir = tempDir.newFolder("cache")
        val filesDir = tempDir.newFolder("files")
        val imageCache = File(cacheDir, AppStorageCleaner.IMAGE_CACHE_DIR_NAME).apply { mkdirs() }
        val webViewCache = File(cacheDir, AppStorageCleaner.WEBVIEW_CACHE_DIR_NAME).apply { mkdirs() }
        val crashReports = File(cacheDir, AppStorageCleaner.CRASH_REPORTS_DIR_NAME).apply { mkdirs() }
        val legacyMedia = File(filesDir, AppStorageCleaner.MEDIA_CACHE_DIR_NAME).apply { mkdirs() }
        val offlineDir = File(filesDir, "lowkey_offline").apply { mkdirs() }
        File(imageCache, "thumb.jpg").writeBytes(ByteArray(64))
        File(webViewCache, "entry.dat").writeBytes(ByteArray(64))
        File(crashReports, "dump.txt").writeBytes(ByteArray(32))
        File(legacyMedia, "old.mp3").writeBytes(ByteArray(128))
        val offlineSong = File(offlineDir, "keep.mp3").apply { writeBytes(ByteArray(256)) }

        AppStorageCleaner.clearDisposableCacheDirsInRoots(
            cacheDir = cacheDir,
            filesDir = filesDir,
            includeImageCacheDir = false,
            includeWebViewCacheDir = false
        )
        assertTrue(imageCache.exists())
        assertTrue(webViewCache.exists())
        assertFalse(crashReports.exists())
        assertFalse(legacyMedia.exists())
        assertTrue(offlineSong.exists())

        AppStorageCleaner.clearDisposableCacheDirsInRoots(
            cacheDir = cacheDir,
            filesDir = filesDir,
            includeImageCacheDir = true,
            includeWebViewCacheDir = true
        )
        assertFalse(imageCache.exists())
        assertFalse(webViewCache.exists())
        assertTrue(offlineSong.exists())
    }
}
