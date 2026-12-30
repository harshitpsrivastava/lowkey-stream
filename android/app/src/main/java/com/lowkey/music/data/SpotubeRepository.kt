package com.lowkey.music.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.PlaylistMix
import com.lowkey.music.model.SearchPlatformId
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.YouTubeItem
import com.lowkey.music.model.toStringList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class SongSeedInfo(
    val songCore: String,
    val artist: String,
    val albumOrMovie: String
)

class SpotubeRepository(private val context: Context) {

    private val embedCache = ConcurrentHashMap<String, Boolean>()
    private val spotubeSearchCache = ConcurrentHashMap<String, Pair<Long, List<TrackItem>>>()
    private val youtubeSearchCache = ConcurrentHashMap<String, Pair<Long, List<YouTubeItem>>>()
    private val youtubeMusicCache = ConcurrentHashMap<String, Pair<Long, List<YouTubeItem>>>()
    private val radioCandidateCache = ConcurrentHashMap<String, Pair<Long, List<YouTubeItem>>>()
    private val relatedArtistCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()
    private val songSeedCache = ConcurrentHashMap<String, Pair<Long, SongSeedInfo>>()
    private val collageThumbCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()
    private val openAudioMatchCache = ConcurrentHashMap<String, Pair<Long, TrackItem?>>()
    @Volatile private var cachedInnertubeApiKey: String? = null
    private val openAudioMatchTtlMs = 30 * 60 * 1000L
    private val videoIdRegex = Regex("^[A-Za-z0-9_-]{11}$")
    private val compilationTitleRegex = Regex(
        "\\b(jukebox|non[- ]?stop|mega[- ]?mix|back to back|full album|hour mix|\\d+\\s*(?:min|mins|minute|minutes|hr|hrs|hour|hours)|songs collection|hits collection|mashup compilation|playlist)\\b",
        RegexOption.IGNORE_CASE
    )
    private val searchCacheTtlMs = 5 * 60 * 1000L

    fun parseDurationSeconds(duration: String): Int = parseDurationSecondsStatic(duration)

    /**
     * Returns true for individual songs (~45s to 10 minutes), filtering out 30-40 minute
     * compilation/jukebox/nonstop mixes and sub-45s clips.
     */
    fun isSingleMusicTrackVideo(item: YouTubeItem): Boolean {
        if (compilationTitleRegex.containsMatchIn(item.title)) return false
        val secs = parseDurationSeconds(item.duration)
        if (secs > 0 && secs !in 45..600) return false
        return true
    }

    private fun encode(v: String): String = URLEncoder.encode(v, "UTF-8")

    suspend fun inspectLocalAudio(uri: Uri): TrackItem = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0) cursor.getString(column) else null
            } else {
                null
            }
        }?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Audio file"
        TrackItem(
            id = "local:${uri}",
            title = name.substringBeforeLast('.', name),
            artist = "On this device",
            streamUrl = uri.toString(),
            provider = "Local library",
            providerId = "local"
        )
    }

    /**
     * Recursively scans a user-selected Storage Access Framework folder tree for audio files
     * without requiring broad all-files storage permissions.
     */
    suspend fun scanLocalFolderAudio(
        treeUri: Uri,
        maxFiles: Int = 500,
        maxDepth: Int = 6
    ): List<TrackItem> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext emptyList()
        val rootLabel = formatFolderDisplayName(treeUri.toString())
        val tracks = mutableListOf<TrackItem>()
        val queue = ArrayDeque<Triple<String, String, Int>>()
        val visited = mutableSetOf<String>()
        queue.add(Triple(rootDocId, rootLabel, 0))
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val treePrefix = treeUri.toString()

        while (queue.isNotEmpty() && tracks.size < maxFiles) {
            ensureActive()
            val (dirDocId, dirLabel, depth) = queue.removeFirst()
            if (!visited.add(dirDocId)) continue
            val childrenUri = runCatching {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
            }.getOrNull() ?: continue

            try {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext() && tracks.size < maxFiles) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        if (docId.isBlank()) continue
                        val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < maxDepth && !displayName.startsWith(".")) {
                                queue.add(Triple(docId, displayName.ifBlank { dirLabel }, depth + 1))
                            }
                            continue
                        }
                        if (!isAudioDocument(displayName, mimeType)) continue
                        val docUri = runCatching {
                            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        }.getOrNull() ?: continue
                        val cleanTitle = displayName.substringBeforeLast('.', displayName)
                            .replace('_', ' ')
                            .trim()
                            .ifBlank { "Audio file" }
                        tracks.add(
                            TrackItem(
                                id = "folder:$treePrefix::$docId",
                                title = cleanTitle,
                                artist = dirLabel.ifBlank { "On this device" },
                                album = rootLabel,
                                streamUrl = docUri.toString(),
                                provider = "Local folder · $rootLabel",
                                providerId = "local"
                            )
                        )
                    }
                }
            } catch (sec: SecurityException) {
                if (depth == 0) throw sec
            } catch (_: Exception) {
                // Skip unreadable subdirectories without aborting the entire folder scan.
            }
        }
        tracks.sortedBy { it.title.lowercase() }
    }

    private fun httpGetText(urlString: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 9_000): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGetJson(urlString: String, timeoutMs: Int = 9_000): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", "LowkeyMusicAndroid/1.0")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun httpSendJson(
        urlString: String,
        method: String,
        body: JSONObject,
        timeoutMs: Int = 7_000,
        headers: Map<String, String> = emptyMap()
    ): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            doOutput = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchRecommendedMixes(serverBaseUrl: String): List<PlaylistMix> = withContext(Dispatchers.IO) {
        if (serverBaseUrl.isBlank()) return@withContext emptyList()
        runCatching {
            val obj = JSONObject(httpGetJson("$serverBaseUrl/api/recommendations", 5_000))
            val arr = obj.optJSONArray("playlists") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val seeds = p.optJSONArray("seedQueries")?.toStringList().orEmpty()
                    val query = p.optString("query", seeds.firstOrNull() ?: "")
                    if (query.isBlank()) continue
                    add(
                        PlaylistMix(
                            id = p.optString("id", "rec-$i"),
                            name = p.optString("name", "Just for you"),
                            subtitle = p.optString("subtitle", p.optString("count", "Personalized")),
                            query = query,
                            badge = p.optString("art", "FOR YOU"),
                            seedQueries = if (seeds.isNotEmpty()) seeds else listOf(query)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun syncLocationToServer(
        serverBaseUrl: String,
        locationId: String,
        styles: List<String>,
        era: EraStyle
    ) = withContext(Dispatchers.IO) {
        if (serverBaseUrl.isBlank()) return@withContext
        runCatching {
            val payload = JSONObject().apply {
                put("location", locationId)
                put("regionalStyles", JSONArray(styles))
                put("eraStyle", era.id)
            }
            httpSendJson("$serverBaseUrl/api/recommendations", "PATCH", payload, 4_500)
        }
    }

    suspend fun recordSearchEvent(serverBaseUrl: String, query: String, eventType: String = "search") =
        withContext(Dispatchers.IO) {
            if (serverBaseUrl.isBlank() || query.trim().length < 2) return@withContext
            runCatching {
                val payload = JSONObject().apply {
                    put("query", query.trim())
                    put("eventType", eventType)
                }
                httpSendJson("$serverBaseUrl/api/search-history", "POST", payload, 4_000)
            }
        }

    suspend fun checkPcServerHealth(serverBaseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val clean = serverBaseUrl.trim().trimEnd('/')
        if (clean.isBlank()) return@withContext false
        runCatching {
            val obj = JSONObject(httpGetJson("$clean/api/health", 3_000))
            obj.optBoolean("ok", false)
        }.getOrDefault(false)
    }

    fun markVideoEmbedRestricted(videoId: String) {
        if (!videoIdRegex.matches(videoId)) return
        embedCache[videoId] = false
        val snapshotKeys = youtubeSearchCache.keys.toList()
        for (key in snapshotKeys) {
            val pair = youtubeSearchCache[key] ?: continue
            val updated = pair.second.map { item ->
                if (item.videoId == videoId) item.copy(isEmbedRestricted = true) else item
            }
            if (key.contains("|true|")) {
                youtubeSearchCache[key] = pair.first to updated.filter { !it.isEmbedRestricted }
            } else {
                youtubeSearchCache[key] = pair.first to updated
            }
        }
    }

    /**
     * Searches YouTube using standalone on-phone scraping first, or optional PC server.py when enabled
     * (falling back cleanly to standalone on-phone search if the PC server is unreachable).
     */
    suspend fun searchYouTubeEmbeddable(
        serverBaseUrl: String,
        query: String,
        limit: Int = 8,
        embeddableOnly: Boolean = true,
        usePcServer: Boolean = false,
        singleTracksOnly: Boolean = false
    ): List<YouTubeItem> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        val cacheKey = "${clean.lowercase()}|$limit|$embeddableOnly|$usePcServer|$singleTracksOnly"
        val now = System.currentTimeMillis()
        youtubeSearchCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < searchCacheTtlMs && cached.isNotEmpty()) {
                val validated = cached.map { item ->
                    if (embedCache[item.videoId] == false) item.copy(isEmbedRestricted = true) else item
                }
                val filtered = if (embeddableOnly) validated.filter { !it.isEmbedRestricted } else validated
                if (filtered.isNotEmpty()) return filtered
            }
        }
        val fresh = if (usePcServer && serverBaseUrl.isNotBlank()) {
            val pcResult = runCatching {
                searchYouTubeViaPcServer(serverBaseUrl, clean, limit, embeddableOnly)
            }
            if (pcResult.isSuccess) {
                val items = pcResult.getOrDefault(emptyList())
                val marked = items.map { item ->
                    if (embedCache[item.videoId] == false) item.copy(isEmbedRestricted = true) else item
                }
                val embedFiltered = if (embeddableOnly) marked.filter { !it.isEmbedRestricted } else marked
                if (singleTracksOnly) embedFiltered.filter { isSingleMusicTrackVideo(it) } else embedFiltered
            } else {
                searchYouTubeStandalone(
                    query = clean,
                    limit = limit,
                    embeddableOnly = embeddableOnly,
                    singleTracksOnly = singleTracksOnly
                )
            }
        } else {
            searchYouTubeStandalone(
                query = clean,
                limit = limit,
                embeddableOnly = embeddableOnly,
                singleTracksOnly = singleTracksOnly
            )
        }
        val finalList = if (embeddableOnly) fresh.filter { !it.isEmbedRestricted } else fresh
        if (finalList.isNotEmpty()) {
            if (youtubeSearchCache.size > 64) youtubeSearchCache.clear()
            youtubeSearchCache[cacheKey] = now to finalList
        }
        return finalList
    }

    suspend fun fetchPlaylistCollageThumbnails(
        query: String,
        enabledPlatforms: Set<String>,
        storeCode: String = "US",
        maxCount: Int = 4,
        usePcServer: Boolean = false,
        serverBaseUrl: String = ""
    ): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val youtubeEnabled = SearchPlatformId.YOUTUBE.id in enabledPlatforms
        val platformSig = enabledPlatforms.sorted().joinToString(",")
        val cacheKey = "${clean.lowercase()}|$platformSig|$storeCode|$maxCount"
        val now = System.currentTimeMillis()
        collageThumbCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < searchCacheTtlMs && cached.isNotEmpty()) return@withContext cached
        }

        val collected = linkedSetOf<String>()
        if (youtubeEnabled) {
            val fastYtItems = if (usePcServer && serverBaseUrl.isNotBlank()) {
                runCatching {
                    searchYouTubeViaPcServer(serverBaseUrl, clean, maxCount * 2, embeddableOnly = false)
                }.getOrNull()
            } else null

            val ytItems = fastYtItems ?: runCatching {
                val html = httpGetText(
                    urlString = "https://www.youtube.com/results?search_query=${encode(clean)}&sp=EgIQAQ%3D%3D",
                    timeoutMs = 6_000
                )
                val initialJson = extractYtInitialDataJson(html) ?: return@runCatching emptyList()
                val initialData = JSONObject(initialJson)
                val parsed = mutableListOf<YouTubeItem>()
                val seen = mutableSetOf<String>()
                collectVideoRenderers(initialData, seen, parsed, maxCount * 4, musicOnly = true)
                val singleOnly = parsed.filter { isSingleMusicTrackVideo(it) }
                if (singleOnly.size >= maxCount) singleOnly else parsed
            }.getOrDefault(emptyList())

            ytItems.forEach { item ->
                val thumb = item.thumbnailUrl.trim()
                if ((thumb.startsWith("https://") || thumb.startsWith("http://")) && collected.size < maxCount) {
                    collected.add(thumb)
                }
            }
        }

        if (collected.size < maxCount) {
            val openAudioPlatforms = enabledPlatforms.filterNot { it == SearchPlatformId.YOUTUBE.id }.toSet()
            if (openAudioPlatforms.isNotEmpty()) {
                val tracks = runCatching {
                    searchSpotubeTracks(
                        query = clean,
                        storeCode = storeCode,
                        limit = 8,
                        enabledPlatforms = openAudioPlatforms,
                        includePreviews = false
                    )
                }.getOrDefault(emptyList())
                tracks.forEach { track ->
                    val art = track.artworkUrl?.trim().orEmpty()
                    if ((art.startsWith("https://") || art.startsWith("http://")) && collected.size < maxCount) {
                        collected.add(art)
                    }
                }
            }
        }

        val result = collected.toList().take(maxCount)
        if (result.isNotEmpty()) {
            if (collageThumbCache.size > 96) collageThumbCache.clear()
            collageThumbCache[cacheKey] = now to result
        }
        result
    }

    private suspend fun searchYouTubeViaPcServer(
        serverBaseUrl: String,
        query: String,
        limit: Int = 8,
        embeddableOnly: Boolean
    ): List<YouTubeItem> = withContext(Dispatchers.IO) {
        val cleanUrl = serverBaseUrl.trim().trimEnd('/')
        val embedFlag = if (embeddableOnly) "1" else "0"
        val obj = JSONObject(
            httpGetJson("$cleanUrl/api/youtube/search?q=${encode(query)}&limit=$limit&embeddable=$embedFlag", 7_000)
        )
        val arr = obj.optJSONArray("items") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val vid = item.optString("videoId", "")
                if (vid.isBlank()) continue
                add(
                    YouTubeItem(
                        videoId = vid,
                        title = item.optString("title", "YouTube video"),
                        channelTitle = item.optString("channelTitle", "YouTube"),
                        duration = item.optString("duration", "Video"),
                        thumbnailUrl = item.optString("thumbnailUrl", ""),
                        sourceUrl = item.optString("sourceUrl", "https://www.youtube.com/watch?v=$vid"),
                        isEmbedRestricted = !item.optBoolean("embeddable", true)
                    )
                )
            }
        }
    }

    /**
     * Searches YouTube Music (`music.youtube.com/youtubei/v1/search`, WEB_REMIX Songs filter)
     * so playlists pull real individual songs, albums, and audio tracks first, falling back cleanly
     * to standard YouTube music-filtered search if YouTube Music is unavailable.
     */
    suspend fun searchYouTubeMusic(
        query: String,
        limit: Int = 16,
        embeddableOnly: Boolean = true,
        singleTracksOnly: Boolean = true,
        regionCode: String = "US",
        usePcServer: Boolean = false,
        serverBaseUrl: String = ""
    ): List<YouTubeItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()
        val cacheKey = "${clean.lowercase()}|$limit|$embeddableOnly|$singleTracksOnly|$regionCode"
        val now = System.currentTimeMillis()
        youtubeMusicCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < searchCacheTtlMs && cached.isNotEmpty()) {
                val validated = cached.map { if (embedCache[it.videoId] == false) it.copy(isEmbedRestricted = true) else it }
                val filtered = if (embeddableOnly) validated.filter { !it.isEmbedRestricted } else validated
                if (filtered.isNotEmpty()) return@withContext filtered
            }
        }

        val ytmCandidates = runCatching {
            val payload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20250101.01.00")
                        put("hl", "en")
                        put("gl", regionCode.ifBlank { "US" })
                    })
                })
                put("query", clean)
                // YouTube Music "Songs" filter param
                put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D")
            }
            val raw = httpSendJson(
                urlString = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                method = "POST",
                body = payload,
                timeoutMs = 6_000,
                headers = mapOf(
                    "Origin" to "https://music.youtube.com",
                    "Referer" to "https://music.youtube.com/",
                    "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
            )
            parseYouTubeMusicItems(JSONObject(raw), limit = minOf(28, maxOf(limit * 2, 16)))
        }.getOrDefault(emptyList())

        val candidates = if (singleTracksOnly) {
            val singles = ytmCandidates.filter { isSingleMusicTrackVideo(it) }
            if (singles.isNotEmpty()) singles else ytmCandidates
        } else {
            ytmCandidates
        }

        val resolved = if (candidates.isNotEmpty()) {
            val sem = Semaphore(6)
            val checked = candidates.map { item ->
                async {
                    val ok = sem.withPermit { isYouTubeVideoEmbeddable(item.videoId) }
                    item.copy(isEmbedRestricted = !ok)
                }
            }.map { it.await() }
            if (embeddableOnly) checked.filter { !it.isEmbedRestricted }.take(limit) else checked.take(limit)
        } else {
            emptyList()
        }

        val finalList = if (resolved.isNotEmpty()) {
            resolved
        } else {
            searchYouTubeEmbeddable(
                serverBaseUrl = serverBaseUrl,
                query = clean,
                limit = limit,
                embeddableOnly = embeddableOnly,
                usePcServer = usePcServer,
                singleTracksOnly = singleTracksOnly
            )
        }
        if (finalList.isNotEmpty()) {
            if (youtubeMusicCache.size > 64) youtubeMusicCache.clear()
            youtubeMusicCache[cacheKey] = now to finalList
        }
        finalList
    }

    suspend fun searchYouTubeStandalone(
        query: String,
        limit: Int = 8,
        embeddableOnly: Boolean = true,
        singleTracksOnly: Boolean = false
    ): List<YouTubeItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()

        val searchHtml = httpGetText(
            urlString = "https://www.youtube.com/results?search_query=${encode(clean)}&sp=EgIQAQ%3D%3D",
            timeoutMs = 7_500
        )
        val initialJson = extractYtInitialDataJson(searchHtml) ?: return@withContext emptyList()
        val initialData = runCatching { JSONObject(initialJson) }.getOrNull() ?: return@withContext emptyList()

        val candidates = mutableListOf<YouTubeItem>()
        val seenIds = mutableSetOf<String>()
        val candidateLimit = when {
            singleTracksOnly -> minOf(24, maxOf(limit * 3, 12))
            embeddableOnly -> minOf(18, maxOf(limit * 2, 10))
            else -> limit
        }
        collectVideoRenderers(
            node = initialData,
            seenIds = seenIds,
            out = candidates,
            limit = candidateLimit,
            rawScanLimit = maxOf(40, candidateLimit * 2),
            musicOnly = true
        )
        val filteredCandidates = if (singleTracksOnly) {
            val singles = candidates.filter { isSingleMusicTrackVideo(it) }
            if (singles.isNotEmpty()) singles else candidates
        } else {
            candidates
        }
        if (filteredCandidates.isEmpty()) {
            return@withContext emptyList()
        }

        val embedSemaphore = Semaphore(6)
        val checks = filteredCandidates.map { item ->
            async {
                val ok = embedSemaphore.withPermit { isYouTubeVideoEmbeddable(item.videoId) }
                item.copy(isEmbedRestricted = !ok)
            }
        }
        val checked = checks.map { it.await() }
        if (embeddableOnly) {
            checked.filter { !it.isEmbedRestricted }.take(limit)
        } else {
            checked.take(limit)
        }
    }

    private fun isYouTubeVideoEmbeddable(videoId: String): Boolean {
        if (!videoIdRegex.matches(videoId)) return false
        embedCache[videoId]?.let { return it }

        val embeddable = runCatching {
            val encodedOrigin = URLEncoder.encode("https://harshitpsrivastava.github.io", "UTF-8")
            val html = httpGetText(
                urlString = "https://www.youtube-nocookie.com/embed/$videoId?enablejsapi=1&origin=$encodedOrigin",
                headers = mapOf("Referer" to "https://harshitpsrivastava.github.io/"),
                timeoutMs = 3_500
            )
            val match = Regex("\"embedded_player_response\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(html)
                ?: return@runCatching false
            val unescaped = JSONObject("{\"v\":\"${match.groupValues[1]}\"}").optString("v", "")
            val parsed = JSONObject(unescaped)
            val ps = parsed.optJSONObject("previewPlayabilityStatus") ?: return@runCatching false
            ps.optString("status") == "OK" && ps.optBoolean("playableInEmbed", false)
        }.getOrDefault(false)

        if (embedCache.size > 1500) embedCache.clear()
        embedCache[videoId] = embeddable
        return embeddable
    }

    private fun extractYtInitialDataJson(html: String): String? {
        for (marker in listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = ")) {
            val markerIdx = html.indexOf(marker)
            if (markerIdx < 0) continue
            val start = html.indexOf('{', markerIdx + marker.length)
            if (start < 0) continue
            var depth = 0
            var inString = false
            var escapeNext = false
            for (idx in start until html.length) {
                val ch = html[idx]
                if (escapeNext) {
                    escapeNext = false
                    continue
                }
                if (inString) {
                    if (ch == '\\') escapeNext = true
                    else if (ch == '"') inString = false
                    continue
                }
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return html.substring(start, idx + 1)
                    }
                }
            }
        }
        return null
    }

    private fun collectVideoRenderers(
        node: Any?,
        seenIds: MutableSet<String>,
        out: MutableList<YouTubeItem>,
        limit: Int,
        rawScanLimit: Int = maxOf(40, limit * 2),
        scannedCount: IntArray = intArrayOf(0),
        musicOnly: Boolean = true
    ) {
        if (out.size >= limit || scannedCount[0] >= rawScanLimit || node == null) return
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                if (renderer != null) {
                    val vid = renderer.optString("videoId", "")
                    if (videoIdRegex.matches(vid) && vid !in seenIds) {
                        val title = extractYtText(renderer.opt("title")).trim()
                        if (title.isNotBlank()) {
                            val channel = extractYtText(renderer.opt("ownerText")).ifBlank {
                                extractYtText(renderer.opt("longBylineText"))
                            }.trim().ifBlank { "YouTube" }
                            val duration = extractYtText(renderer.opt("lengthText")).trim().ifBlank { "Video" }
                            val navUrl = renderer.optJSONObject("navigationEndpoint")
                                ?.optJSONObject("commandMetadata")
                                ?.optJSONObject("webCommandMetadata")
                                ?.optString("url", "")
                                .orEmpty()
                            val snippets = renderer.optJSONArray("detailedMetadataSnippets")
                            val snippetText = if (snippets != null && snippets.length() > 0) {
                                extractYtText(snippets.optJSONObject(0)?.opt("snippetText")).trim()
                            } else ""
                            val ownerBadges = renderer.optJSONArray("ownerBadges")
                            seenIds.add(vid)
                            scannedCount[0] += 1
                            if (!musicOnly || isMusicYouTubeCandidate(
                                    title = title,
                                    channelTitle = channel,
                                    duration = duration,
                                    navUrl = navUrl,
                                    hasArtistBadge = hasMusicArtistBadge(ownerBadges),
                                    snippet = snippetText,
                                    requireAuthority = true
                                )
                            ) {
                                val thumbs = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                                var thumbUrl = if (thumbs != null && thumbs.length() > 0) {
                                    thumbs.optJSONObject(thumbs.length() - 1)?.optString("url", "").orEmpty()
                                } else {
                                    "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                                }
                                if (thumbUrl.startsWith("//")) thumbUrl = "https:$thumbUrl"
                                out.add(
                                    YouTubeItem(
                                        videoId = vid,
                                        title = title,
                                        channelTitle = channel,
                                        duration = duration,
                                        thumbnailUrl = thumbUrl.ifBlank { "https://i.ytimg.com/vi/$vid/hqdefault.jpg" },
                                        sourceUrl = "https://www.youtube.com/watch?v=$vid"
                                    )
                                )
                            }
                            if (out.size >= limit || scannedCount[0] >= rawScanLimit) return
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < limit && scannedCount[0] < rawScanLimit) {
                    collectVideoRenderers(node.opt(keys.next()), seenIds, out, limit, rawScanLimit, scannedCount, musicOnly)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit || scannedCount[0] >= rawScanLimit) break
                    collectVideoRenderers(node.opt(i), seenIds, out, limit, rawScanLimit, scannedCount, musicOnly)
                }
            }
        }
    }

    private fun extractYtText(obj: Any?): String = extractYtTextStatic(obj)

    /**
     * Stage 1 Serverless Alternative A:
     * Fetches YouTube's global co-visitation "RD" Watch Mix / related tracks for a seed video
     * directly from Innertube `/youtubei/v1/next` (falling back to watch HTML `ytInitialData`),
     * then applies single-track + embeddable safety gates.
     */
    suspend fun fetchYouTubeRadioCandidates(
        seedVideoId: String,
        limit: Int = 20,
        embeddableOnly: Boolean = true,
        singleTracksOnly: Boolean = true,
        regionCode: String = "US"
    ): List<YouTubeItem> = withContext(Dispatchers.IO) {
        if (!videoIdRegex.matches(seedVideoId)) return@withContext emptyList()
        val gl = regionCode.trim().uppercase().takeIf { it.length == 2 } ?: "US"
        val cacheKey = "$seedVideoId|$limit|$embeddableOnly|$singleTracksOnly|$gl"
        val now = System.currentTimeMillis()
        radioCandidateCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < searchCacheTtlMs && cached.isNotEmpty()) {
                val checked = cached.map { item ->
                    if (embedCache[item.videoId] == false) item.copy(isEmbedRestricted = true) else item
                }
                val filtered = if (embeddableOnly) checked.filter { !it.isEmbedRestricted } else checked
                if (filtered.isNotEmpty()) return@withContext filtered
            }
        }

        val candidateLimit = minOf(24, maxOf(limit + 6, 16))
        var rawItems: List<YouTubeItem> = emptyList()

        val existingKey = cachedInnertubeApiKey
        if (!existingKey.isNullOrBlank()) {
            rawItems = runCatching {
                val payload = JSONObject().apply {
                    put("context", JSONObject().apply {
                        put("client", JSONObject().apply {
                            put("clientName", "WEB")
                            put("clientVersion", "2.20260101.01.00")
                            put("hl", "en")
                            put("gl", gl)
                        })
                    })
                    put("videoId", seedVideoId)
                    put("playlistId", "RD$seedVideoId")
                    put("playlistIndex", 0)
                }
                val headers = mapOf(
                    "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                    "Origin" to "https://www.youtube.com",
                    "Referer" to "https://www.youtube.com/watch?v=$seedVideoId"
                )
                val responseText = httpSendJson(
                    urlString = "https://www.youtube.com/youtubei/v1/next?key=$existingKey",
                    method = "POST",
                    body = payload,
                    timeoutMs = 6_500,
                    headers = headers
                )
                parseInnertubeRadioRenderers(JSONObject(responseText), seedVideoId, candidateLimit)
            }.getOrElse {
                cachedInnertubeApiKey = null
                emptyList()
            }
        }

        if (rawItems.isEmpty()) {
            val watchHtml = runCatching {
                httpGetText(
                    urlString = "https://www.youtube.com/watch?v=$seedVideoId&list=RD$seedVideoId",
                    timeoutMs = 6_500
                )
            }.getOrNull().orEmpty()
            if (watchHtml.isNotBlank()) {
                parseInnertubeApiKey(watchHtml)?.let { cachedInnertubeApiKey = it }
                val initialJson = extractYtInitialDataJson(watchHtml)
                if (!initialJson.isNullOrBlank()) {
                    rawItems = runCatching {
                        parseInnertubeRadioRenderers(JSONObject(initialJson), seedVideoId, candidateLimit)
                    }.getOrDefault(emptyList())
                }
            }
        }

        val filtered = if (singleTracksOnly) {
            val singles = rawItems.filter { isSingleMusicTrackVideo(it) }
            if (singles.isNotEmpty()) singles else rawItems
        } else {
            rawItems
        }
        if (filtered.isEmpty()) return@withContext emptyList()

        val embedSemaphore = Semaphore(6)
        val verified = filtered.map { item ->
            async {
                val ok = embedSemaphore.withPermit { isYouTubeVideoEmbeddable(item.videoId) }
                item.copy(isEmbedRestricted = !ok)
            }
        }.map { it.await() }

        val finalList = (if (embeddableOnly) verified.filter { !it.isEmbedRestricted } else verified).take(limit)
        if (finalList.isNotEmpty()) {
            if (radioCandidateCache.size > 48) radioCandidateCache.clear()
            radioCandidateCache[cacheKey] = now to finalList
        }
        finalList
    }

    /**
     * Resolves clean song title, primary artist, and movie/album name for a track or video seed.
     * Uses title/channel/album metadata first, then falls back to one cached MusicBrainz metadata
     * lookup when artist or movie/album is still unknown (never querying the hidden Catalog platform).
     */
    suspend fun resolveSongSeedInfo(
        title: String,
        artistOrChannel: String,
        albumHint: String = "",
        storeCode: String = ""
    ): SongSeedInfo = withContext(Dispatchers.IO) {
        val songCore = OnDeviceTasteEngine.cleanDisplaySongName(title)
        val localArtist = if (!OnDeviceTasteEngine.isGenericLabelChannel(artistOrChannel)) {
            cleanArtistSeed(artistOrChannel).takeIf { it.length >= 2 }.orEmpty()
        } else {
            ""
        }
        val localAlbum = OnDeviceTasteEngine.cleanMovieOrAlbumName(albumHint, songCore)
            .ifBlank { OnDeviceTasteEngine.extractAlbumOrMovieFromTitle(title, songCore, localArtist) }

        if (localArtist.isNotBlank() && localAlbum.isNotBlank()) {
            return@withContext SongSeedInfo(songCore = songCore, artist = localArtist, albumOrMovie = localAlbum)
        }

        val lookupTitle = normalizeMatchTitle(
            title.split('|').firstOrNull().orEmpty().substringBefore(" - ")
        ).ifBlank { normalizeMatchTitle(songCore) }
        if (lookupTitle.length < 3) {
            return@withContext SongSeedInfo(songCore = songCore, artist = localArtist, albumOrMovie = localAlbum)
        }

        val cacheKey = "${lookupTitle}|${localArtist.lowercase()}|${storeCode.lowercase()}"
        val now = System.currentTimeMillis()
        songSeedCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < openAudioMatchTtlMs) {
                return@withContext SongSeedInfo(
                    songCore = songCore,
                    artist = localArtist.ifBlank { cached.artist },
                    albumOrMovie = localAlbum.ifBlank { cached.albumOrMovie }
                )
            }
        }

        val lookupQuery = listOf(lookupTitle, localArtist).filter { it.isNotBlank() }.joinToString(" ")
        val seedTokens = tokenizeForMatch(lookupTitle)
        val mbMatch = runCatching {
            val raw = httpGetJson(
                "https://musicbrainz.org/ws/2/recording/?query=${encode(lookupQuery)}&fmt=json&limit=4",
                3_500
            )
            val recordings = JSONObject(raw).optJSONArray("recordings") ?: JSONArray()
            buildList {
                for (i in 0 until recordings.length()) {
                    val rec = recordings.optJSONObject(i) ?: continue
                    val recTitle = rec.optString("title", "")
                    if (recTitle.isBlank()) continue
                    val credits = rec.optJSONArray("artist-credit")
                    val recArtist = buildString {
                        if (credits != null) {
                            for (c in 0 until credits.length()) {
                                val obj = credits.optJSONObject(c) ?: continue
                                append(obj.optString("name", obj.optJSONObject("artist")?.optString("name") ?: ""))
                                append(obj.optString("joinphrase", ""))
                            }
                        }
                    }.trim()
                    val recAlbum = rec.optJSONArray("releases")?.optJSONObject(0)?.optString("title", "").orEmpty()
                    add(Triple(recTitle, recArtist, recAlbum))
                }
            }.filter { (recTitle, _, _) ->
                val cTokens = tokenizeForMatch(recTitle)
                seedTokens.isEmpty() || cTokens.intersect(seedTokens).isNotEmpty()
            }.maxByOrNull { (recTitle, recArtist, recAlbum) ->
                val cTokens = tokenizeForMatch(recTitle)
                val titleHits = seedTokens.intersect(cTokens).size * 10
                val albumBonus = if (OnDeviceTasteEngine.cleanMovieOrAlbumName(recAlbum, songCore).isNotBlank()) 3 else 0
                val artistBonus = if (localArtist.isNotBlank() && recArtist.contains(localArtist, ignoreCase = true)) 4 else 0
                titleHits + albumBonus + artistBonus
            }
        }.getOrNull()

        val resolvedArtist = localArtist.ifBlank {
            mbMatch?.second?.let { cleanArtistSeed(it) }.takeIf { !it.isNullOrBlank() && it.length >= 2 }.orEmpty()
        }
        val resolvedAlbum = localAlbum.ifBlank {
            mbMatch?.third?.let { OnDeviceTasteEngine.cleanMovieOrAlbumName(it, songCore) }.orEmpty()
        }
        val result = SongSeedInfo(songCore = songCore, artist = resolvedArtist, albumOrMovie = resolvedAlbum)
        if (songSeedCache.size > 96) songSeedCache.clear()
        songSeedCache[cacheKey] = now to result
        result
    }

    /**
     * Resolves a true primary artist name for a YouTube song upload (handling generic label channels
     * like Sony Music India / T-Series via MusicBrainz metadata lookup when needed).
     */
    suspend fun resolveArtistForVideoSeed(
        video: YouTubeItem,
        storeCode: String = ""
    ): String? = resolveSongSeedInfo(
        title = video.title,
        artistOrChannel = video.channelTitle,
        storeCode = storeCode
    ).artist.takeIf { it.length >= 2 }

    /**
     * Stage 1 Serverless Alternative B:
     * Fetches related artists from Deezer's unauthenticated public API (`GET /artist/{id}/related`)
     * to expand discovery outside YouTube's repeat-artist bubble.
     */
    suspend fun fetchRelatedArtistNames(
        artistName: String,
        limit: Int = 4
    ): List<String> = withContext(Dispatchers.IO) {
        val seed = cleanArtistSeed(artistName)
        if (seed.length < 2) return@withContext emptyList()
        val key = "${seed.lowercase()}|$limit"
        val now = System.currentTimeMillis()
        relatedArtistCache[key]?.let { (ts, cached) ->
            if (now - ts < openAudioMatchTtlMs && cached.isNotEmpty()) return@withContext cached
        }

        val artistId = runCatching {
            val searchJson = httpGetJson("https://api.deezer.com/search/artist?q=${encode(seed)}&limit=3", 4_500)
            val arr = JSONObject(searchJson).optJSONArray("data") ?: return@runCatching -1L
            var matchedId = -1L
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.equals(seed, ignoreCase = true) || name.lowercase().contains(seed.lowercase())) {
                    matchedId = obj.optLong("id", -1L)
                    break
                }
            }
            matchedId
        }.getOrDefault(-1L)
        if (artistId <= 0L) return@withContext emptyList()

        val related = runCatching {
            val relatedJson = httpGetJson("https://api.deezer.com/artist/$artistId/related?limit=${maxOf(limit * 2, 8)}", 4_500)
            parseDeezerRelatedArtistNames(relatedJson, excludeName = seed, limit = limit)
        }.getOrDefault(emptyList())

        if (related.isNotEmpty()) {
            if (relatedArtistCache.size > 64) relatedArtistCache.clear()
            relatedArtistCache[key] = now to related
        }
        related
    }

    suspend fun searchSpotubeTracks(
        query: String,
        storeCode: String = "",
        limit: Int = 14,
        enabledPlatforms: Set<String> = emptySet(),
        includePreviews: Boolean = true
    ): List<TrackItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()

        val active = enabledPlatforms
            .filterNot { it.equals("catalog", ignoreCase = true) || it.equals("podcasts", ignoreCase = true) || it.equals("local", ignoreCase = true) }
            .toSet()
            .ifEmpty { setOf("audius", "archive", "radio", "musicbrainz") }
        val cacheKey = "${clean.lowercase()}|$storeCode|${active.sorted().joinToString(",")}|$limit"
        val now = System.currentTimeMillis()
        spotubeSearchCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < searchCacheTtlMs && cached.isNotEmpty()) return@withContext cached
        }

        val deferreds = buildList {
            if ("audius" in active) add(async { runCatching { searchAudius(clean, 7) }.getOrDefault(emptyList()) })
            if ("archive" in active) add(async { runCatching { searchInternetArchive(clean, 4) }.getOrDefault(emptyList()) })
            if ("radio" in active) add(async { runCatching { searchOpenRadio(clean, 5) }.getOrDefault(emptyList()) })
            if ("musicbrainz" in active) add(async { runCatching { searchMusicBrainz(clean, 4) }.getOrDefault(emptyList()) })
        }

        val combined = deferreds.flatMap { it.await() }
        val result = combined.distinctBy { "${it.providerId}::${it.title.lowercase()}::${it.artist.lowercase()}" }.take(limit)
        if (result.isNotEmpty()) {
            if (spotubeSearchCache.size > 64) spotubeSearchCache.clear()
            spotubeSearchCache[cacheKey] = now to result
        }
        result
    }

    private fun searchAudius(query: String, limit: Int): List<TrackItem> {
        val raw = httpGetJson("https://discoveryprovider.audius.co/v1/tracks/search?query=${encode(query)}&limit=$limit&app_name=lowkey", 5_000)
        val data = JSONObject(raw).optJSONArray("data") ?: return emptyList()
        return buildList {
            for (i in 0 until data.length()) {
                val t = data.optJSONObject(i) ?: continue
                val id = t.optString("id", "")
                if (id.isBlank()) continue
                val artworkObj = t.optJSONObject("artwork")
                val artwork = artworkObj?.optString("480x480")?.ifBlank { null }
                    ?: artworkObj?.optString("150x150")?.ifBlank { null }
                val userObj = t.optJSONObject("user")
                val sec = t.optInt("duration", 0)
                add(
                    TrackItem(
                        id = "audius-$id",
                        title = t.optString("title", "Untitled"),
                        artist = userObj?.optString("name", "Audius Artist") ?: "Audius Artist",
                        album = t.optString("genre", "Audius"),
                        durationText = formatSec(sec),
                        streamUrl = "https://discoveryprovider.audius.co/v1/tracks/$id/stream?app_name=lowkey",
                        artworkUrl = artwork,
                        provider = "Audius",
                        providerId = "audius",
                        sourceUrl = t.optString("permalink", "")
                    )
                )
            }
        }
    }

    private suspend fun searchInternetArchive(query: String, limit: Int): List<TrackItem> = coroutineScope {
        val q = encode("($query) AND mediatype:(audio) AND format:(VBR MP3 OR Ogg Vorbis OR MP3)")
        val raw = httpGetJson("https://archive.org/advancedsearch.php?q=$q&fl[]=identifier,title,creator&rows=$limit&output=json", 4_500)
        val docs = JSONObject(raw).optJSONObject("response")?.optJSONArray("docs") ?: return@coroutineScope emptyList()
        val tasks = (0 until docs.length()).mapNotNull { i ->
            val doc = docs.optJSONObject(i) ?: return@mapNotNull null
            val identifier = doc.optString("identifier", "")
            if (identifier.isBlank()) return@mapNotNull null
            val title = doc.optString("title", identifier)
            val creator = doc.opt("creator")?.let { c ->
                if (c is JSONArray) c.optString(0, "Internet Archive") else c.toString()
            } ?: "Internet Archive"
            async {
                val streamUrl = runCatching { resolveArchiveAudioUrl(identifier) }.getOrNull() ?: return@async null
                TrackItem(
                    id = "ia-$identifier",
                    title = title,
                    artist = creator,
                    album = "Internet Archive",
                    durationText = "Full audio",
                    streamUrl = streamUrl,
                    artworkUrl = "https://archive.org/services/img/$identifier",
                    provider = "Archive",
                    providerId = "archive",
                    sourceUrl = "https://archive.org/details/$identifier"
                )
            }
        }
        tasks.mapNotNull { it.await() }
    }

    private fun searchOpenRadio(query: String, limit: Int): List<TrackItem> {
        val mirrors = listOf("https://de1.api.radio-browser.info", "https://fr1.api.radio-browser.info")
        val raw = mirrors.firstNotNullOfOrNull { base ->
            runCatching {
                httpGetJson("$base/json/stations/search?name=${encode(query)}&limit=${limit * 2}&hidebroken=true&order=votes&reverse=true", 5_000)
            }.getOrNull()
        } ?: return emptyList()
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val st = arr.optJSONObject(i) ?: continue
                val streamUrl = st.optString("url_resolved").ifBlank { st.optString("url") }
                if (!streamUrl.startsWith("https://") || st.optInt("lastcheckok", 1) == 0) continue
                val name = st.optString("name", "Open Radio").trim()
                val country = st.optString("countrycode", "").ifBlank { st.optString("country", "Global") }
                add(
                    TrackItem(
                        id = "radio-${st.optString("stationuuid", i.toString())}",
                        title = name,
                        artist = "$country · Live Station",
                        album = "Open Radio",
                        durationText = "LIVE",
                        streamUrl = streamUrl,
                        artworkUrl = st.optString("favicon").takeIf { it.startsWith("https://") },
                        provider = "Open Radio · LIVE",
                        providerId = "radio",
                        sourceUrl = st.optString("homepage").takeIf { it.startsWith("http") } ?: streamUrl,
                        isLive = true
                    )
                )
                if (size >= limit) break
            }
        }
    }

    private fun searchPodcasts(query: String, storeCode: String, limit: Int): List<TrackItem> {
        val country = if (storeCode.isNotBlank()) "&country=${encode(storeCode)}" else ""
        val raw = httpGetJson("https://itunes.apple.com/search?term=${encode(query)}&media=podcast&entity=podcastEpisode&limit=$limit$country", 5_000)
        val results = JSONObject(raw).optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val episodeUrl = item.optString("episodeUrl", "")
                if (!episodeUrl.startsWith("https://")) continue
                val ms = item.optLong("trackTimeMillis", 0L)
                val art = item.optString("artworkUrl600").ifBlank { item.optString("artworkUrl160") }.ifBlank { null }
                add(
                    TrackItem(
                        id = "podcast-${item.optLong("trackId", i.toLong())}",
                        title = item.optString("trackName", "Podcast Episode"),
                        artist = item.optString("collectionName", "Open Podcast"),
                        album = "Open Podcasts",
                        durationText = formatSec((ms / 1000L).toInt()),
                        streamUrl = episodeUrl,
                        artworkUrl = art,
                        provider = "Podcast",
                        providerId = "podcasts",
                        sourceUrl = item.optString("trackViewUrl", episodeUrl)
                    )
                )
            }
        }
    }

    private suspend fun searchMusicBrainz(query: String, limit: Int): List<TrackItem> = coroutineScope {
        val raw = httpGetJson("https://musicbrainz.org/ws/2/recording/?query=${encode(query)}&fmt=json&limit=$limit", 4_500)
        val recordings = JSONObject(raw).optJSONArray("recordings") ?: return@coroutineScope emptyList()
        val tasks = (0 until recordings.length()).mapNotNull { i ->
            val rec = recordings.optJSONObject(i) ?: return@mapNotNull null
            val id = rec.optString("id", "")
            val title = rec.optString("title", "")
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            val credits = rec.optJSONArray("artist-credit")
            val artist = buildString {
                if (credits != null) {
                    for (c in 0 until credits.length()) {
                        val obj = credits.optJSONObject(c) ?: continue
                        append(obj.optString("name", obj.optJSONObject("artist")?.optString("name") ?: ""))
                        append(obj.optString("joinphrase", ""))
                    }
                }
            }.trim().ifBlank { "Unknown artist" }
            val firstRelease = rec.optJSONArray("releases")?.optJSONObject(0)
            val releaseId = firstRelease?.optString("id", "") ?: ""
            val lengthMs = rec.optLong("length", 0L)
            val albumTitle = firstRelease?.optString("title", "MusicBrainz") ?: "MusicBrainz"
            async {
                val matchedStream = runCatching { searchAudius("$title $artist", 1).firstOrNull() }.getOrNull()
                    ?: return@async null
                TrackItem(
                    id = "mb-$id",
                    title = title,
                    artist = artist,
                    album = albumTitle,
                    durationText = formatSec((lengthMs / 1000L).toInt()),
                    streamUrl = matchedStream.streamUrl,
                    artworkUrl = releaseId.takeIf { it.isNotBlank() }?.let { "https://coverartarchive.org/release/$it/front-250" } ?: matchedStream.artworkUrl,
                    provider = "MusicBrainz",
                    providerId = "musicbrainz",
                    sourceUrl = "https://musicbrainz.org/recording/$id"
                )
            }
        }
        tasks.mapNotNull { it.await() }
    }

    private fun resolveArchiveAudioUrl(identifier: String): String? {
        val raw = httpGetJson("https://archive.org/metadata/$identifier/files", 4_500)
        val files = JSONObject(raw).optJSONArray("result") ?: return null
        var fallback: String? = null
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name", "")
            val fmt = f.optString("format", "").lowercase()
            if (name.endsWith(".mp3", ignoreCase = true) || fmt.contains("mp3")) {
                return "https://archive.org/download/$identifier/${Uri.encode(name, "/")}"
            }
            if (fallback == null && (name.endsWith(".ogg", ignoreCase = true) || name.endsWith(".m4a", ignoreCase = true))) {
                fallback = "https://archive.org/download/$identifier/${Uri.encode(name, "/")}"
            }
        }
        return fallback
    }

    suspend fun downloadTrackOffline(track: TrackItem): TrackItem = withContext(Dispatchers.IO) {
        val parsed = runCatching { java.net.URI(track.streamUrl.trim()) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase().orEmpty()
        if ((scheme != "https" && scheme != "http") || !parsed?.userInfo.isNullOrBlank() || parsed?.host.isNullOrBlank()) {
            throw IllegalArgumentException("Track stream is not an eligible remote audio URL.")
        }
        val dir = File(context.filesDir, "lowkey_offline").apply { mkdirs() }
        val safeName = track.id.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "track" } + ".audio"
        val outFile = File(dir, safeName)
        val tmpFile = File(dir, "$safeName.part")
        val conn = (parsed.toURL().openConnection() as? HttpURLConnection
            ?: throw IllegalStateException("Unsupported stream connection")).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "LowkeyMusicAndroid/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("Download HTTP ${conn.responseCode}")
            var written = 0L
            conn.inputStream.use { input ->
                tmpFile.outputStream().use { output ->
                    val buffer = ByteArray(32_768)
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            output.write(buffer, 0, read)
                            written += read
                        }
                    }
                }
            }
            if (written <= 0L) throw IllegalStateException("Downloaded audio file was empty.")
            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (err: Throwable) {
            tmpFile.delete()
            throw err
        } finally {
            conn.disconnect()
        }
        track.copy(
            streamUrl = Uri.fromFile(outFile).toString(),
            provider = "Offline",
            isOfflineCached = true
        )
    }

    private fun formatSec(totalSec: Int): String {
        if (totalSec <= 0) return "--:--"
        val m = totalSec / 60
        val s = totalSec % 60
        return "%d:%02d".format(m, s)
    }

    /** Synchronous zero-latency lookup against cached/local/offline tracks for Hybrid Gapless mode. */
    fun findCachedOrLocalOpenAudioMatch(
        video: YouTubeItem,
        localTracks: List<TrackItem>,
        offlineTracks: List<TrackItem>
    ): TrackItem? {
        val now = System.currentTimeMillis()
        openAudioMatchCache[video.videoId]?.let { (ts, cached) ->
            if (now - ts < openAudioMatchTtlMs) return cached
        }
        val onDevice = (offlineTracks + localTracks)
            .asSequence()
            .filter { !it.isPreviewOnly && it.streamUrl.isNotBlank() }
            .map { it to scoreOpenAudioCandidate(video.title, video.channelTitle, it) }
            .maxByOrNull { it.second }
        if (onDevice != null && onDevice.second >= MIN_HYBRID_MATCH_SCORE) {
            openAudioMatchCache[video.videoId] = now to onDevice.first
            return onDevice.first
        }
        return null
    }

    /**
     * Finds a verified full-length open-audio substitute (Audius / Archive / Local / Offline),
     * strictly rejecting 30s previews, podcasts, and live radio streams.
     */
    suspend fun findOpenAudioSubstitute(
        video: YouTubeItem,
        localTracks: List<TrackItem>,
        offlineTracks: List<TrackItem>,
        enabledPlatforms: Set<String>
    ): TrackItem? = withContext(Dispatchers.IO) {
        if (video.isEmbedRestricted) return@withContext null
        val now = System.currentTimeMillis()
        openAudioMatchCache[video.videoId]?.let { (ts, cached) ->
            if (now - ts < openAudioMatchTtlMs) return@withContext cached
        }
        findCachedOrLocalOpenAudioMatch(video, localTracks, offlineTracks)?.let { return@withContext it }

        val cleanQuery = normalizeMatchTitle(video.title)
        if (cleanQuery.length < 3) {
            openAudioMatchCache[video.videoId] = now to null
            return@withContext null
        }

        val candidates = buildList {
            if ("audius" in enabledPlatforms) {
                addAll(runCatching { searchAudius(cleanQuery, 5) }.getOrDefault(emptyList()))
            }
            if (isEmpty() && "archive" in enabledPlatforms) {
                addAll(runCatching { searchInternetArchive(cleanQuery, 3) }.getOrDefault(emptyList()))
            }
        }
        val best = candidates
            .asSequence()
            .map { it to scoreOpenAudioCandidate(video.title, video.channelTitle, it) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= MIN_HYBRID_MATCH_SCORE }
            ?.first

        if (openAudioMatchCache.size > 180) openAudioMatchCache.clear()
        openAudioMatchCache[video.videoId] = now to best
        best
    }

    companion object {
        const val MIN_HYBRID_MATCH_SCORE = 0.72
        private val companionVideoIdRegex = Regex("^[A-Za-z0-9_-]{11}$")
        private val innertubeApiKeyRegex = Regex("\"INNERTUBE_API_KEY\"\\s*:\\s*\"([A-Za-z0-9_\\-]+)\"")
        private val artistSuffixNoiseRegex = Regex("\\b(official|vevo|topic|music|records|channel)\\b", RegexOption.IGNORE_CASE)
        private val artistJoinSplitRegex = Regex("\\s*(?:,|&|\\bx\\b|\\bfeat\\.?\\b|\\bft\\.?\\b|\\|)\\s*", RegexOption.IGNORE_CASE)
        private val bracketNoiseRegex = Regex("[\\(\\[\\{].*?[\\)\\]\\}]")
        private val releaseNoiseRegex = Regex(
            "\\b(official|video|audio|lyrics|lyric|mv|hd|4k|8k|full\\s*song|slowed|reverb|lofi|lo-fi|visualizer|feat\\.?|ft\\.?)\\b",
            RegexOption.IGNORE_CASE
        )
        private val nonWordRegex = Regex("[^\\p{L}\\p{M}\\p{N}\\s]+")
        private val stopTokens = setOf("the", "and", "for", "with", "from", "song", "mix", "ost", "by")
        private val eligibleProviders = setOf("audius", "archive", "local", "offline")

        private val ytShortsClipRegex = Regex(
            "(?:#shorts?|#short)\\b|" +
                "\\b(?:youtube shorts?|short clip|shorts? video|whatsapp status|status video|" +
                "lyric status|love status|sad status|30 sec(?:onds?)?(?:\\s+status)?|" +
                "reels compilation|tiktok compilation|funny clips?|try not to laugh|" +
                "official teaser|movie teaser|teaser trailer|official trailer|movie trailer|film trailer)\\b",
            RegexOption.IGNORE_CASE
        )
        private val ytHardNonMusicRegex = Regex(
            "\\b(?:diy|do it yourself|5-?minute crafts?|life hacks?|" +
                "how to (?:make|build|fix|draw|create|cook|install|use|lagaye|banaye)|" +
                "kaise (?:banaye|lagaye)|tutorial|unboxing|" +
                "(?:tech|product|honest|hands[- ]?on)\\s+review|gameplay|walkthrough|playthrough|speedrun|" +
                "(?:valorant|gaming)\\s+montage|podcast|full episode|documentary|downfall of|" +
                "storytime|daily vlog|vlogs?|recipes?|cooking|kitchen|makeup tutorial|skincare|" +
                "webinar|coding|python tutorial|programming|" +
                "breaking news|latest news|live news|today news|daily news|news today|news bulletin|" +
                "news update|newsroom|headlines?|samachar|khabar|khobor|aaj tak|zee news|ndtv|" +
                "abp news|bbc news|fox news|cnn|wion|republic tv|al jazeera|atn bangla news|news ganga|" +
                "press conference|weather report|weather forecast|stock market|share market|" +
                "(?:match|cricket|football|sports|nba|ipl|news)\\s+highlights|" +
                "live wallpaper|screensaver|wallpapers?|visuals? only|visual purpose|no sound|no music|" +
                "without music|silent|abstract liquid|satisfy?ing video|satisfaying|" +
                "stock footage|drone footage|aerial views?|astro[- ]?lapse|time[- ]?lapse|walking tour|virtual walk|" +
                "scenic relaxation|relaxation film|fantastic views|views of nature|scenic view|" +
                "nature film|nature relaxation|calm horizon|relaxation time|" +
                "(?:4k|8k)\\s*[•|\\-]?(?:uhd|hdr|scenic|nature|earth|europe|norway|views|ambience)|" +
                "unreal places|dolby vision|fireplace\\s+\\d+\\s+hours?)\\b",
            RegexOption.IGNORE_CASE
        )
        private val ytVisualMediaRegex = Regex(
            "\\b(?:4k|8k)\\s*(?:uhd|hdr|ultra\\s*hd|60\\s*fps|video|nature|scenic|relaxation|film)\\b|" +
                "\\b(?:60\\s*fps|uhd|ultra\\s*hd|relaxation film|scenic view|nature film|nature relaxation|" +
                "background video|live background)\\b",
            RegexOption.IGNORE_CASE
        )
        private val ytMusicTitleRegex = Regex(
            "\\b(?:song|songs|music|album|full album|playlist|audio|jukebox|lyrics|lyric|" +
                "mv|m/v|music video|official video|track|soundtrack|ost|lofi|lo-fi|beats?|" +
                "mix|remix|unplugged|acoustic|cover|mashup|instrumental|symphony|concerto|" +
                "ghazal|qawwali|bhajan|rap|freestyle|cipher|dj mix|megamix|ep|lp)\\b",
            RegexOption.IGNORE_CASE
        )
        private val ytMusicPositiveTitleRegex = Regex(
            "\\b(?:official\\s+(?:music\\s+)?video|official\\s+audio|official\\s+(?:lyric|lyrics)\\s+video|" +
                "lyric\\s+video|lyrics\\s+video|official\\s+song|full\\s+song|full\\s+album|" +
                "audio\\s+jukebox|jukebox|music\\s+album|music\\s+playlist|lofi\\s+(?:mix|beats|playlist|hip\\s*hop|radio)|" +
                "soundtrack|ost|instrumental|unplugged|acoustic\\s+(?:version|cover|session)|" +
                "remix|mashup|ghazal|qawwali)\\b",
            RegexOption.IGNORE_CASE
        )
        private val ytMusicChannelRegex = Regex("(?:-\\s*topic|\\bvevo)$", RegexOption.IGNORE_CASE)
        private val ytBareNewsRegex = Regex("\\bnews\\b", RegexOption.IGNORE_CASE)

        fun parseDurationSecondsStatic(duration: String): Int {
            val parts = duration.trim().split(":").mapNotNull { it.toIntOrNull() }
            return when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> -1
            }
        }

        fun hasMusicArtistBadge(ownerBadges: JSONArray?): Boolean {
            if (ownerBadges == null) return false
            for (i in 0 until ownerBadges.length()) {
                val mbr = ownerBadges.optJSONObject(i)?.optJSONObject("metadataBadgeRenderer") ?: continue
                val style = mbr.optString("style", "").uppercase()
                val tooltip = mbr.optString("tooltip", "").lowercase()
                if ("ARTIST" in style || "AUDIO" in style || "artist" in tooltip) return true
            }
            return false
        }

        /**
         * Keeps only songs, music albums, and music playlists; rejects DIY, news,
         * tutorials, visual-only 4K/wallpaper videos, and short clips (<45s / Shorts).
         */
        fun isMusicYouTubeCandidate(
            title: String,
            channelTitle: String = "",
            duration: String = "Video",
            navUrl: String = "",
            hasArtistBadge: Boolean = false,
            snippet: String = "",
            isShort: Boolean = false,
            requireAuthority: Boolean = true
        ): Boolean {
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) return false
            val cleanNav = navUrl.trim()
            val lowerNav = cleanNav.lowercase()
            if (isShort || "/shorts/" in lowerNav) return false
            if (ytShortsClipRegex.containsMatchIn("$cleanTitle $cleanNav")) return false

            val secs = parseDurationSecondsStatic(duration)
            if (secs in 1 until 45) return false

            val cleanChannel = channelTitle.trim()
            val cleanSnippet = snippet.trim()
            val combined = "$cleanTitle $cleanChannel $cleanSnippet"
            if (ytHardNonMusicRegex.containsMatchIn(combined)) return false

            val hasTitleMusic = ytMusicTitleRegex.containsMatchIn(cleanTitle)
            if (ytVisualMediaRegex.containsMatchIn(combined) && !hasTitleMusic) return false

            val isMusicChannel = ytMusicChannelRegex.containsMatchIn(cleanChannel)
            val hasExplicitMusic = ytMusicPositiveTitleRegex.containsMatchIn(cleanTitle)
            val hasRdList = "list=rd" in lowerNav

            if (ytBareNewsRegex.containsMatchIn(combined) && !(
                    hasArtistBadge ||
                        isMusicChannel ||
                        hasExplicitMusic ||
                        (hasRdList && hasTitleMusic)
                    )
            ) {
                return false
            }

            if (secs <= 0) {
                return (hasRdList || hasArtistBadge || isMusicChannel) && hasTitleMusic
            }
            if (!requireAuthority) return true
            return hasRdList || hasArtistBadge || isMusicChannel || hasExplicitMusic
        }

        fun normalizeMatchTitle(raw: String): String = raw
            .replace(bracketNoiseRegex, " ")
            .replace(releaseNoiseRegex, " ")
            .lowercase()
            .replace(nonWordRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        fun tokenizeForMatch(raw: String): Set<String> = normalizeMatchTitle(raw)
            .split(' ')
            .filter { it.length >= 2 && it !in stopTokens }
            .toSet()

        fun scoreOpenAudioCandidate(
            queryTitle: String,
            queryArtist: String,
            candidate: TrackItem
        ): Double {
            if (candidate.isPreviewOnly || candidate.streamUrl.isBlank()) return 0.0
            val providerKey = candidate.providerId.ifBlank { candidate.provider }.lowercase()
            if (providerKey !in eligibleProviders && !candidate.isOfflineCached) return 0.0

            val qTokens = tokenizeForMatch(queryTitle)
            val cTokens = tokenizeForMatch(candidate.title)
            if (qTokens.isEmpty() || cTokens.isEmpty()) return 0.0

            val candArtistTokens = tokenizeForMatch(candidate.artist)
            val effectiveQTokens = (qTokens - candArtistTokens).ifEmpty { qTokens }
            val overlap = effectiveQTokens.intersect(cTokens).size.toDouble()
            if (overlap == 0.0) return 0.0

            val queryRecall = overlap / effectiveQTokens.size.toDouble()
            val candPrecision = overlap / cTokens.size.toDouble()
            val titleScore = 0.65 * queryRecall + 0.35 * candPrecision
            if (titleScore < 0.65) return titleScore * 0.8

            val artistTokens = tokenizeForMatch(queryArtist) + qTokens
            val artistBonus = if (artistTokens.isNotEmpty() && candArtistTokens.isNotEmpty()) {
                val aOverlap = artistTokens.intersect(candArtistTokens).size.toDouble()
                if (aOverlap > 0.0) 0.14 else 0.0
            } else 0.0

            return (titleScore + artistBonus).coerceIn(0.0, 1.0)
        }

        private fun extractYtTextStatic(obj: Any?): String {
            if (obj !is JSONObject) return ""
            val simple = obj.optString("simpleText", "")
            if (simple.isNotBlank()) return simple
            val runs = obj.optJSONArray("runs") ?: return ""
            return buildString {
                for (i in 0 until runs.length()) {
                    append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
                }
            }
        }

        fun parseYouTubeMusicItems(root: Any?, limit: Int = 24): List<YouTubeItem> {
            val out = mutableListOf<YouTubeItem>()
            val seen = mutableSetOf<String>()
            walkYouTubeMusicNode(root, seen, out, limit)
            return out
        }

        private fun walkYouTubeMusicNode(
            node: Any?,
            seenIds: MutableSet<String>,
            out: MutableList<YouTubeItem>,
            limit: Int
        ) {
            if (out.size >= limit || node == null) return
            when (node) {
                is JSONObject -> {
                    val mrlir = node.optJSONObject("musicResponsiveListItemRenderer")
                    if (mrlir != null) {
                        val vid = mrlir.optJSONObject("playlistItemData")?.optString("videoId", "")
                            ?.takeIf { companionVideoIdRegex.matches(it) }
                            ?: mrlir.optJSONObject("overlay")
                                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                                ?.optJSONObject("content")
                                ?.optJSONObject("musicPlayButtonRenderer")
                                ?.optJSONObject("playNavigationEndpoint")
                                ?.optJSONObject("watchEndpoint")
                                ?.optString("videoId", "")
                                ?.takeIf { companionVideoIdRegex.matches(it) }
                        if (!vid.isNullOrBlank() && vid !in seenIds) {
                            val flexCols = mrlir.optJSONArray("flexColumns")
                            val title = flexCols?.optJSONObject(0)
                                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                ?.optJSONObject("text")
                                ?.let { extractYtTextStatic(it) }
                                ?.trim()
                                .orEmpty()
                            if (title.isNotBlank()) {
                                val metaLine = flexCols?.optJSONObject(1)
                                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                                    ?.optJSONObject("text")
                                    ?.let { extractYtTextStatic(it) }
                                    ?.trim()
                                    .orEmpty()
                                val parts = metaLine.split("•").map { it.trim() }.filter { it.isNotBlank() }
                                val duration = parts.lastOrNull { it.contains(":") } ?: "Video"
                                val artist = parts.firstOrNull {
                                    !it.contains(":") && !it.equals("Song", ignoreCase = true) && !it.equals("Video", ignoreCase = true)
                                } ?: "YouTube Music"
                                val thumbs = mrlir.optJSONObject("thumbnail")
                                    ?.optJSONObject("musicThumbnailRenderer")
                                    ?.optJSONObject("thumbnail")
                                    ?.optJSONArray("thumbnails")
                                var thumbUrl = if (thumbs != null && thumbs.length() > 0) {
                                    thumbs.optJSONObject(thumbs.length() - 1)?.optString("url", "").orEmpty()
                                } else {
                                    "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                                }
                                if (thumbUrl.startsWith("//")) thumbUrl = "https:$thumbUrl"
                                seenIds.add(vid)
                                out.add(
                                    YouTubeItem(
                                        videoId = vid,
                                        title = title,
                                        channelTitle = artist,
                                        duration = duration,
                                        thumbnailUrl = thumbUrl.ifBlank { "https://i.ytimg.com/vi/$vid/hqdefault.jpg" },
                                        sourceUrl = "https://music.youtube.com/watch?v=$vid"
                                    )
                                )
                                if (out.size >= limit) return
                            }
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && out.size < limit) {
                        walkYouTubeMusicNode(node.opt(keys.next()), seenIds, out, limit)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (out.size >= limit) break
                        walkYouTubeMusicNode(node.opt(i), seenIds, out, limit)
                    }
                }
            }
        }

        private val AUDIO_EXT_REGEX = Regex(
            "\\.(mp3|m4a|aac|wav|ogg|oga|flac|opus|aiff|aif|weba|amr|3gp)$",
            RegexOption.IGNORE_CASE
        )

        fun isAudioDocument(displayName: String, mimeType: String?): Boolean {
            if (!mimeType.isNullOrBlank() && mimeType.startsWith("audio/", ignoreCase = true)) {
                return true
            }
            return AUDIO_EXT_REGEX.containsMatchIn(displayName.trim())
        }

        fun formatFolderDisplayName(rawTreeUri: String): String {
            val decoded = runCatching { java.net.URLDecoder.decode(rawTreeUri, "UTF-8") }.getOrDefault(rawTreeUri)
            val afterTree = decoded.substringAfter("/tree/", decoded)
            val afterVolume = afterTree.substringAfter(':', afterTree).trim('/')
            return afterVolume.ifBlank { "Music folder" }
        }

        fun parseInnertubeApiKey(html: String): String? =
            innertubeApiKeyRegex.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

        fun parseInnertubeRadioRenderers(
            root: Any?,
            seedVideoId: String = "",
            limit: Int = 24
        ): List<YouTubeItem> {
            val out = mutableListOf<YouTubeItem>()
            val seen = mutableSetOf<String>()
            if (seedVideoId.isNotBlank()) seen.add(seedVideoId)
            walkInnertubeRadioNode(root, seen, out, limit)
            return out
        }

        private fun walkInnertubeRadioNode(
            node: Any?,
            seenIds: MutableSet<String>,
            out: MutableList<YouTubeItem>,
            limit: Int
        ) {
            if (out.size >= limit || node == null) return
            when (node) {
                is JSONObject -> {
                    val renderer = node.optJSONObject("playlistPanelVideoRenderer")
                        ?: node.optJSONObject("compactVideoRenderer")
                    if (renderer != null) {
                        val vid = renderer.optString("videoId", "")
                        if (companionVideoIdRegex.matches(vid) && vid !in seenIds) {
                            val title = extractYtTextStatic(renderer.opt("title")).trim()
                            if (title.isNotBlank()) {
                                val channel = extractYtTextStatic(renderer.opt("longBylineText"))
                                    .ifBlank { extractYtTextStatic(renderer.opt("shortBylineText")) }
                                    .ifBlank { extractYtTextStatic(renderer.opt("ownerText")) }
                                    .trim()
                                    .ifBlank { "YouTube" }
                                val duration = extractYtTextStatic(renderer.opt("lengthText"))
                                    .trim()
                                    .ifBlank { "Video" }
                                val thumbs = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                                var thumbUrl = if (thumbs != null && thumbs.length() > 0) {
                                    thumbs.optJSONObject(thumbs.length() - 1)?.optString("url", "").orEmpty()
                                } else {
                                    "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                                }
                                if (thumbUrl.startsWith("//")) thumbUrl = "https:$thumbUrl"
                                seenIds.add(vid)
                                val navUrl = renderer.optJSONObject("navigationEndpoint")
                                    ?.optJSONObject("commandMetadata")
                                    ?.optJSONObject("webCommandMetadata")
                                    ?.optString("url", "")
                                    .orEmpty()
                                val ownerBadges = renderer.optJSONArray("ownerBadges")
                                if (isMusicYouTubeCandidate(
                                        title = title,
                                        channelTitle = channel,
                                        duration = duration,
                                        navUrl = navUrl,
                                        hasArtistBadge = hasMusicArtistBadge(ownerBadges),
                                        requireAuthority = false
                                    )
                                ) {
                                    out.add(
                                        YouTubeItem(
                                            videoId = vid,
                                            title = title,
                                            channelTitle = channel,
                                            duration = duration,
                                            thumbnailUrl = thumbUrl.ifBlank { "https://i.ytimg.com/vi/$vid/hqdefault.jpg" },
                                            sourceUrl = "https://www.youtube.com/watch?v=$vid"
                                        )
                                    )
                                    if (out.size >= limit) return
                                }
                            }
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && out.size < limit) {
                        walkInnertubeRadioNode(node.opt(keys.next()), seenIds, out, limit)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (out.size >= limit) break
                        walkInnertubeRadioNode(node.opt(i), seenIds, out, limit)
                    }
                }
            }
        }

        fun cleanArtistSeed(raw: String): String {
            val noBrackets = raw.replace(bracketNoiseRegex, " ")
                .replace(" - Topic", " ", ignoreCase = true)
                .replace(artistSuffixNoiseRegex, " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val primary = artistJoinSplitRegex.split(noBrackets).firstOrNull().orEmpty().trim()
            return primary.take(48)
        }

        fun parseDeezerRelatedArtistNames(
            json: String,
            excludeName: String = "",
            limit: Int = 5
        ): List<String> = runCatching {
            val data = JSONObject(json).optJSONArray("data") ?: return emptyList()
            val excludeNorm = excludeName.trim().lowercase()
            val seen = mutableSetOf<String>()
            buildList {
                for (i in 0 until data.length()) {
                    val name = data.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                    val norm = name.lowercase()
                    if (name.length >= 2 && norm != excludeNorm && seen.add(norm)) {
                        add(name)
                        if (size >= limit) break
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}
