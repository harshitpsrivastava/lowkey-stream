package com.lowkey.music.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class GitHubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class ParsedGitHubRelease(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val publishedAt: String,
    val isPrerelease: Boolean,
    val apkAsset: GitHubReleaseAsset?
)

data class ParsedGitHubCommit(
    val shortSha: String,
    val message: String,
    val committedAt: String
)

data class GitHubUpdateInfo(
    val currentVersionName: String,
    val currentVersionCode: Int,
    val latestReleaseTag: String? = null,
    val latestReleaseTitle: String? = null,
    val latestReleaseNotes: String? = null,
    val latestReleaseUrl: String? = null,
    val releasePublishedAt: String? = null,
    val apkAsset: GitHubReleaseAsset? = null,
    val isPrerelease: Boolean = false,
    val mainVersionName: String? = null,
    val mainVersionCode: Int? = null,
    val mainWebVersion: String? = null,
    val mainCommitSha: String? = null,
    val mainCommitMessage: String? = null,
    val mainCommitDate: String? = null,
    val updateAvailable: Boolean = false,
    val updateSource: String = "none",
    val checkedAtMs: Long = 0L
)

sealed interface ApkInstallOutcome {
    data object Launched : ApkInstallOutcome
    data object NeedsUnknownSourcesPermission : ApkInstallOutcome
    data class Error(val message: String) : ApkInstallOutcome
}

object GitHubUpdateChecker {
    const val REPO_OWNER = "harshitpsrivastava"
    const val REPO_NAME = "lowkey-stream"
    const val REPO_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"
    const val RELEASES_URL = "$REPO_URL/releases"

    private const val API_RELEASES_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=8"
    private const val API_MAIN_COMMIT_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/commits/main"
    private const val RAW_ANDROID_GRADLE_URL = "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/android/app/build.gradle.kts"
    private const val RAW_WEB_CONFIG_URL = "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/src/config.js"

    private val VERSION_CODE_REGEX = Regex("""versionCode\s*=\s*(\d+)""")
    private val VERSION_NAME_REGEX = Regex("""versionName\s*=\s*"([^"]+)"""")
    private val WEB_VERSION_REGEX = Regex("""APP_VERSION\s*=\s*"([^"]+)"""")
    private val SEMVER_PREFIX_REGEX = Regex("""(\d+(?:\.\d+){1,2})""")

    fun parseBuildGradleVersion(gradleText: String): Pair<Int?, String?> {
        val code = VERSION_CODE_REGEX.find(gradleText)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val name = VERSION_NAME_REGEX.find(gradleText)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        return code to name
    }

    fun parseWebConfigVersion(configText: String): String? {
        return WEB_VERSION_REGEX.find(configText)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun parseReleasesJson(rawJson: String): ParsedGitHubRelease? {
        val arr = JSONArray(rawJson)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val tagName = obj.optString("tag_name", "").trim()
            if (tagName.isBlank()) continue
            val title = obj.optString("name", tagName).ifBlank { tagName }
            val notes = obj.optString("body", "").trim()
            val htmlUrl = obj.optString("html_url", RELEASES_URL).ifBlank { RELEASES_URL }
            val publishedAt = obj.optString("published_at", "").trim()
            val isPrerelease = obj.optBoolean("prerelease", false)

            val assets = obj.optJSONArray("assets")
            val apkAssets = mutableListOf<GitHubReleaseAsset>()
            if (assets != null) {
                for (a in 0 until assets.length()) {
                    val asset = assets.optJSONObject(a) ?: continue
                    val name = asset.optString("name", "").trim()
                    val dlUrl = asset.optString("browser_download_url", "").trim()
                    if (name.endsWith(".apk", ignoreCase = true) && dlUrl.startsWith("https://")) {
                        apkAssets += GitHubReleaseAsset(
                            name = name,
                            downloadUrl = dlUrl,
                            sizeBytes = asset.optLong("size", 0L).coerceAtLeast(0L)
                        )
                    }
                }
            }
            val preferredApk = apkAssets.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
                ?: apkAssets.firstOrNull()

            return ParsedGitHubRelease(
                tagName = tagName,
                title = title,
                notes = notes,
                htmlUrl = htmlUrl,
                publishedAt = publishedAt,
                isPrerelease = isPrerelease,
                apkAsset = preferredApk
            )
        }
        return null
    }

    fun parseMainCommitJson(rawJson: String): ParsedGitHubCommit? {
        val obj = JSONObject(rawJson)
        val sha = obj.optString("sha", "").trim()
        if (sha.isBlank()) return null
        val commit = obj.optJSONObject("commit")
        val message = commit?.optString("message", "")?.lineSequence()?.firstOrNull()?.trim().orEmpty()
        val committer = commit?.optJSONObject("committer") ?: commit?.optJSONObject("author")
        val date = committer?.optString("date", "")?.trim().orEmpty()
        return ParsedGitHubCommit(
            shortSha = sha.take(7),
            message = message,
            committedAt = date
        )
    }

    fun extractSemverParts(version: String?): List<Int>? {
        if (version.isNullOrBlank()) return null
        val match = SEMVER_PREFIX_REGEX.find(version.trim()) ?: return null
        return match.groupValues[1].split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.isNotEmpty() }
    }

    fun updateIdentityKey(info: GitHubUpdateInfo): String {
        if (!info.updateAvailable) return ""
        return when (info.updateSource) {
            "release" -> {
                val tag = info.latestReleaseTag?.trim().orEmpty()
                if (tag.isNotBlank()) "release:$tag" else ""
            }
            "main" -> {
                val ver = info.mainVersionName?.trim().orEmpty()
                val code = info.mainVersionCode?.toString().orEmpty()
                val sha = info.mainCommitSha?.trim().orEmpty()
                // Ignore unrelated commit SHAs once versionCode/versionName identifies the build.
                val identity = listOf(code, ver).filter { it.isNotBlank() }.joinToString(":").ifBlank { sha }
                if (identity.isNotBlank()) "main:$identity" else ""
            }
            else -> ""
        }
    }

    fun shouldPromptAutomaticReminder(
        info: GitHubUpdateInfo?,
        dismissedVersionKey: String,
        autoRemindersEnabled: Boolean
    ): Boolean {
        if (!autoRemindersEnabled || info == null || !info.updateAvailable) return false
        val key = updateIdentityKey(info)
        return key.isNotBlank() && key != dismissedVersionKey.trim()
    }

    fun securityPatchNoticeMessage(info: GitHubUpdateInfo?): String? {
        if (info == null || !info.updateAvailable) return null
        val mainLabel = info.mainVersionName?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val version = if (raw.startsWith("v", ignoreCase = true)) raw else "v$raw"
            val code = info.mainVersionCode
            if (code != null && code > info.currentVersionCode && compareSemver(raw, info.currentVersionName) == 0) {
                "$version build $code"
            } else {
                version
            }
        }
        val mainCodeLabel = info.mainVersionCode?.takeIf { it > info.currentVersionCode }?.let { "build $it" }
        val releaseLabel = info.latestReleaseTag?.trim()?.takeIf { it.isNotEmpty() }
        val newerReleaseLabel = releaseLabel?.takeIf { compareSemver(it, info.currentVersionName) > 0 }
        val commitLabel = info.mainCommitSha?.trim()?.takeIf { it.isNotEmpty() }?.let { "main $it" }
        val latestLabel = when (info.updateSource) {
            "main" -> mainLabel ?: mainCodeLabel ?: commitLabel ?: newerReleaseLabel
            "release" -> newerReleaseLabel ?: releaseLabel ?: mainLabel ?: mainCodeLabel ?: commitLabel
            else -> newerReleaseLabel ?: releaseLabel ?: mainLabel ?: mainCodeLabel ?: commitLabel
        }
        return if (latestLabel != null) {
            "Update available ($latestLabel): Please update the app with the security patch."
        } else {
            "Update available: Please update the app with the security patch."
        }
    }

    fun compareSemver(remote: String?, current: String?): Int {
        val r = extractSemverParts(remote) ?: return 0
        val c = extractSemverParts(current) ?: return 0
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    fun isRemoteUpdateNewer(
        currentVersionName: String,
        currentVersionCode: Int,
        releaseTag: String?,
        mainVersionName: String?,
        mainVersionCode: Int?
    ): Pair<Boolean, String> {
        if (mainVersionCode != null && mainVersionCode > currentVersionCode) {
            return true to "main"
        }
        if (compareSemver(releaseTag, currentVersionName) > 0) {
            return true to "release"
        }
        if (compareSemver(mainVersionName, currentVersionName) > 0) {
            return true to "main"
        }
        return false to "none"
    }

    private fun httpGetText(urlString: String, acceptHeader: String, timeoutMs: Int = 8_000): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "LowkeyMusicAndroid/$REPO_NAME")
            setRequestProperty("Accept", acceptHeader)
            setRequestProperty("Cache-Control", "no-cache")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("GitHub HTTP $code")
            body
        } finally {
            conn.disconnect()
        }
    }

    suspend fun checkForUpdate(
        currentVersionName: String,
        currentVersionCode: Int
    ): GitHubUpdateInfo = withContext(Dispatchers.IO) {
        coroutineScope {
            val releasesDeferred = async {
                runCatching { parseReleasesJson(httpGetText(API_RELEASES_URL, "application/vnd.github+json")) }.getOrNull()
            }
            val commitDeferred = async {
                runCatching { parseMainCommitJson(httpGetText(API_MAIN_COMMIT_URL, "application/vnd.github+json")) }.getOrNull()
            }
            val gradleDeferred = async {
                runCatching { parseBuildGradleVersion(httpGetText(RAW_ANDROID_GRADLE_URL, "text/plain")) }.getOrNull()
            }
            val webConfigDeferred = async {
                runCatching { parseWebConfigVersion(httpGetText(RAW_WEB_CONFIG_URL, "text/plain")) }.getOrNull()
            }

            val release = releasesDeferred.await()
            val commit = commitDeferred.await()
            val gradlePair = gradleDeferred.await()
            val webVer = webConfigDeferred.await()

            if (release == null && commit == null && gradlePair == null && webVer == null) {
                throw IllegalStateException("Unable to reach GitHub. Check your internet connection.")
            }

            val (hasNewer, source) = isRemoteUpdateNewer(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                releaseTag = release?.tagName,
                mainVersionName = gradlePair?.second,
                mainVersionCode = gradlePair?.first
            )

            GitHubUpdateInfo(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                latestReleaseTag = release?.tagName,
                latestReleaseTitle = release?.title,
                latestReleaseNotes = release?.notes,
                latestReleaseUrl = release?.htmlUrl ?: RELEASES_URL,
                releasePublishedAt = release?.publishedAt,
                apkAsset = release?.apkAsset,
                isPrerelease = release?.isPrerelease ?: false,
                mainVersionName = gradlePair?.second,
                mainVersionCode = gradlePair?.first,
                mainWebVersion = webVer,
                mainCommitSha = commit?.shortSha,
                mainCommitMessage = commit?.message,
                mainCommitDate = commit?.committedAt,
                updateAvailable = hasNewer,
                updateSource = source,
                checkedAtMs = System.currentTimeMillis()
            )
        }
    }

    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private fun isAllowedApkDownloadUri(uri: URI?): Boolean {
        if (uri == null) return false
        if (uri.scheme?.lowercase() != "https" || !uri.userInfo.isNullOrBlank()) return false
        val host = uri.host?.lowercase()?.trim().orEmpty()
        return host in ALLOWED_DOWNLOAD_HOSTS
    }

    suspend fun downloadApkUpdate(
        context: Context,
        asset: GitHubReleaseAsset,
        onProgress: (Float?) -> Unit
    ): File = withContext(Dispatchers.IO) {
        var currentUri = runCatching { URI(asset.downloadUrl.trim()) }.getOrNull()
        if (!isAllowedApkDownloadUri(currentUri)) {
            throw IllegalArgumentException("Update asset URL must be an HTTPS GitHub release download link.")
        }
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeName = asset.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "lowkey-update.apk" }
        val outFile = File(updatesDir, safeName)
        val tmpFile = File(updatesDir, "$safeName.part")
        if (tmpFile.exists()) tmpFile.delete()

        var conn: HttpURLConnection? = null
        try {
            var redirects = 0
            while (true) {
                val activeUri = currentUri ?: throw IllegalStateException("Invalid redirect target.")
                if (!isAllowedApkDownloadUri(activeUri)) {
                    throw IllegalStateException("Blocked redirect to untrusted update host: ${activeUri.host}")
                }
                val nextConn = (activeUri.toURL().openConnection() as? HttpURLConnection
                    ?: throw IllegalStateException("Unsupported update download connection")).apply {
                    connectTimeout = 15_000
                    readTimeout = 45_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "LowkeyMusicAndroid/$REPO_NAME")
                }
                conn = nextConn
                val code = nextConn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    if (redirects >= 5) throw IllegalStateException("Too many update redirects.")
                    val location = nextConn.getHeaderField("Location").orEmpty().trim()
                    nextConn.disconnect()
                    conn = null
                    currentUri = if (location.isNotBlank()) activeUri.resolve(location) else null
                    redirects += 1
                    continue
                }
                if (code !in 200..299) {
                    throw IllegalStateException("GitHub download failed (HTTP $code)")
                }
                break
            }
            val activeConn = conn ?: throw IllegalStateException("Update connection lost.")
            val totalBytes = activeConn.contentLengthLong.takeIf { it > 0L } ?: asset.sizeBytes
            var downloaded = 0L
            onProgress(if (totalBytes > 0L) 0f else null)
            activeConn.inputStream.use { input ->
                tmpFile.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            AppStorageCleaner.cleanupSiblingUpdateFiles(
                updatesDir = updatesDir,
                keepFiles = setOf(outFile, tmpFile)
            )
            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
            if (!outFile.exists() || outFile.length() < 1024L) {
                throw IllegalStateException("Downloaded APK appears incomplete.")
            }
            onProgress(1f)
            outFile
        } catch (err: Throwable) {
            tmpFile.delete()
            throw err
        } finally {
            conn?.disconnect()
        }
    }

    fun installApkFile(context: Context, apkFile: File): ApkInstallOutcome {
        if (!apkFile.exists()) {
            return ApkInstallOutcome.Error("Downloaded update file is missing.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return ApkInstallOutcome.NeedsUnknownSourcesPermission
        }
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ApkInstallOutcome.Launched
        }.getOrElse { err ->
            ApkInstallOutcome.Error(err.message ?: "Unable to launch package installer.")
        }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
