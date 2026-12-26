package com.lowkey.music.data

import android.content.Context
import android.net.Uri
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
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

class SpotubeRepository(private val context: Context) {

    private val embedCache = ConcurrentHashMap<String, Boolean>()
    private val spotubeSearchCache = ConcurrentHashMap<String, Pair<Long, List<TrackItem>>>()
    private val youtubeSearchCache = ConcurrentHashMap<String, Pair<Long, List<YouTubeItem>>>()
    private val collageThumbCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()
    private val videoIdRegex = Regex("^[A-Za-z0-9_-]{11}$")
    private val compilationTitleRegex = Regex(
        "\\b(jukebox|non[- ]?stop|mega[- ]?mix|back to back|full album|hour mix|\\d+\\s*(?:min|mins|minute|minutes|hr|hrs|hour|hours)|songs collection|hits collection|mashup compilation|playlist)\\b",
        RegexOption.IGNORE_CASE
    )
    private val searchCacheTtlMs = 5 * 60 * 1000L

    fun parseDurationSeconds(duration: String): Int {
        val parts = duration.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> -1
        }
    }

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

    private fun httpSendJson(urlString: String, method: String, body: JSONObject, timeoutMs: Int = 7_000): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            doOutput = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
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
            val fromPc = runCatching {
                searchYouTubeViaPcServer(serverBaseUrl, clean, limit, embeddableOnly)
            }.getOrNull()?.let { items ->
                val marked = items.map { item ->
                    if (embedCache[item.videoId] == false) item.copy(isEmbedRestricted = true) else item
                }
                val embedFiltered = if (embeddableOnly) marked.filter { !it.isEmbedRestricted } else marked
                if (singleTracksOnly) embedFiltered.filter { isSingleMusicTrackVideo(it) } else embedFiltered
            }
            fromPc?.takeIf { it.isNotEmpty() } ?: searchYouTubeStandalone(
                query = clean,
                limit = limit,
                embeddableOnly = embeddableOnly,
                singleTracksOnly = singleTracksOnly
            )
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
                collectVideoRenderers(initialData, seen, parsed, maxCount * 4)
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
                        includePreviews = true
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
            singleTracksOnly -> minOf(32, maxOf(limit * 4, 24))
            embeddableOnly -> minOf(20, maxOf(limit * 2, 14))
            else -> limit
        }
        collectVideoRenderers(initialData, seenIds, candidates, candidateLimit)
        val filteredCandidates = if (singleTracksOnly) {
            val singles = candidates.filter { isSingleMusicTrackVideo(it) }
            if (singles.isNotEmpty()) singles else candidates
        } else {
            candidates
        }
        if (filteredCandidates.isEmpty()) {
            return@withContext emptyList()
        }

        val checks = filteredCandidates.map { item ->
            async {
                val ok = isYouTubeVideoEmbeddable(item.videoId)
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
        limit: Int
    ) {
        if (out.size >= limit || node == null) return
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
                            val thumbs = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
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
                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    collectVideoRenderers(node.opt(keys.next()), seenIds, out, limit)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectVideoRenderers(node.opt(i), seenIds, out, limit)
                }
            }
        }
    }

    private fun extractYtText(obj: Any?): String {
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

    suspend fun searchSpotubeTracks(
        query: String,
        storeCode: String = "",
        limit: Int = 14,
        enabledPlatforms: Set<String> = emptySet(),
        includePreviews: Boolean = true
    ): List<TrackItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()

        val active = enabledPlatforms.ifEmpty { setOf("audius", "archive", "catalog", "radio", "podcasts", "musicbrainz") }
        val cacheKey = "${clean.lowercase()}|$storeCode|${active.sorted().joinToString(",")}|$includePreviews|$limit"
        val now = System.currentTimeMillis()
        spotubeSearchCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < searchCacheTtlMs && cached.isNotEmpty()) return@withContext cached
        }

        val deferreds = buildList {
            if ("audius" in active) add(async { runCatching { searchAudius(clean, 7) }.getOrDefault(emptyList()) })
            if ("catalog" in active && includePreviews) add(async { runCatching { searchCatalog(clean, storeCode, 6) }.getOrDefault(emptyList()) })
            if ("radio" in active) add(async { runCatching { searchOpenRadio(clean, 5) }.getOrDefault(emptyList()) })
            if ("podcasts" in active) add(async { runCatching { searchPodcasts(clean, storeCode, 5) }.getOrDefault(emptyList()) })
            if ("archive" in active) add(async { runCatching { searchInternetArchive(clean, 4) }.getOrDefault(emptyList()) })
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

    private fun searchCatalog(query: String, storeCode: String, limit: Int): List<TrackItem> {
        val country = if (storeCode.isNotBlank()) "&country=${encode(storeCode)}" else ""
        val raw = httpGetJson("https://itunes.apple.com/search?term=${encode(query)}&media=music&entity=song&limit=$limit$country", 5_000)
        val results = JSONObject(raw).optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until results.length()) {
                val r = results.optJSONObject(i) ?: continue
                val preview = r.optString("previewUrl", "")
                if (preview.isBlank()) continue
                val ms = r.optLong("trackTimeMillis", 0L)
                val art = r.optString("artworkUrl100", "").replace("100x100", "300x300").ifBlank { null }
                add(
                    TrackItem(
                        id = "cat-${r.optLong("trackId", i.toLong())}",
                        title = r.optString("trackName", "Song"),
                        artist = r.optString("artistName", "Artist"),
                        album = r.optString("collectionName", "Catalog"),
                        durationText = formatSec((ms / 1000L).toInt()),
                        streamUrl = preview,
                        artworkUrl = art,
                        provider = "Catalog / 30-second preview",
                        providerId = "catalog",
                        sourceUrl = r.optString("trackViewUrl", ""),
                        isPreviewOnly = true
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
        val dir = File(context.filesDir, "lowkey_offline").apply { mkdirs() }
        val safeName = track.id.replace(Regex("[^a-zA-Z0-9_-]"), "_") + ".audio"
        val outFile = File(dir, safeName)
        val tmpFile = File(dir, "$safeName.part")
        val conn = (URL(track.streamUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "LowkeyMusicAndroid/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("Download HTTP ${conn.responseCode}")
            conn.inputStream.use { input ->
                tmpFile.outputStream().use { output -> input.copyTo(output, bufferSize = 32_768) }
            }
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
}
