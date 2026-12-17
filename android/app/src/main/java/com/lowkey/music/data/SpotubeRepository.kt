package com.lowkey.music.data

import android.content.Context
import android.net.Uri
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.PlaylistMix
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

class SpotubeRepository(private val context: Context) {

    private fun encode(v: String): String = URLEncoder.encode(v, "UTF-8")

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

    suspend fun searchYouTubeEmbeddable(
        serverBaseUrl: String,
        query: String,
        embeddableOnly: Boolean = true
    ): List<YouTubeItem> =
        withContext(Dispatchers.IO) {
            if (serverBaseUrl.isBlank() || query.isBlank()) return@withContext emptyList()
            val embedFlag = if (embeddableOnly) "1" else "0"
            val obj = JSONObject(
                httpGetJson("$serverBaseUrl/api/youtube/search?q=${encode(query)}&limit=8&embeddable=$embedFlag", 9_000)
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
                            sourceUrl = item.optString("sourceUrl", "https://www.youtube.com/watch?v=$vid")
                        )
                    )
                }
            }
        }

    suspend fun searchSpotubeTracks(
        query: String,
        storeCode: String = "",
        limit: Int = 14,
        enabledPlatforms: Set<String> = emptySet(),
        includePreviews: Boolean = true
    ): List<TrackItem> = coroutineScope {
        val clean = query.trim()
        if (clean.isBlank()) return@coroutineScope emptyList()

        val active = enabledPlatforms.ifEmpty { setOf("audius", "archive", "catalog", "radio", "podcasts", "musicbrainz") }
        val deferreds = buildList {
            if ("audius" in active) add(async(Dispatchers.IO) { runCatching { searchAudius(clean, 7) }.getOrDefault(emptyList()) })
            if ("catalog" in active && includePreviews) add(async(Dispatchers.IO) { runCatching { searchCatalog(clean, storeCode, 6) }.getOrDefault(emptyList()) })
            if ("radio" in active) add(async(Dispatchers.IO) { runCatching { searchOpenRadio(clean, 5) }.getOrDefault(emptyList()) })
            if ("podcasts" in active) add(async(Dispatchers.IO) { runCatching { searchPodcasts(clean, storeCode, 5) }.getOrDefault(emptyList()) })
            if ("archive" in active) add(async(Dispatchers.IO) { runCatching { searchInternetArchive(clean, 4) }.getOrDefault(emptyList()) })
            if ("musicbrainz" in active) add(async(Dispatchers.IO) { runCatching { searchMusicBrainz(clean, 4) }.getOrDefault(emptyList()) })
        }

        val combined = deferreds.flatMap { it.await() }
        combined.distinctBy { "${it.providerId}::${it.title.lowercase()}::${it.artist.lowercase()}" }.take(limit)
    }

    private fun searchAudius(query: String, limit: Int): List<TrackItem> {
        val raw = httpGetJson("https://discoveryprovider.audius.co/v1/tracks/search?query=${encode(query)}&limit=$limit&app_name=lowkey")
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
        val raw = httpGetJson("https://itunes.apple.com/search?term=${encode(query)}&media=music&entity=song&limit=$limit$country")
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

    private fun searchInternetArchive(query: String, limit: Int): List<TrackItem> {
        val q = encode("($query) AND mediatype:(audio) AND format:(VBR MP3 OR Ogg Vorbis OR MP3)")
        val raw = httpGetJson("https://archive.org/advancedsearch.php?q=$q&fl[]=identifier,title,creator&rows=$limit&output=json", 7_000)
        val docs = JSONObject(raw).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        return buildList {
            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                val identifier = doc.optString("identifier", "")
                if (identifier.isBlank()) continue
                val title = doc.optString("title", identifier)
                val creator = doc.opt("creator")?.let { c ->
                    if (c is JSONArray) c.optString(0, "Internet Archive") else c.toString()
                } ?: "Internet Archive"
                val streamUrl = runCatching { resolveArchiveAudioUrl(identifier) }.getOrNull() ?: continue
                add(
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
                )
            }
        }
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

    private fun searchMusicBrainz(query: String, limit: Int): List<TrackItem> {
        val raw = httpGetJson("https://musicbrainz.org/ws/2/recording/?query=${encode(query)}&fmt=json&limit=$limit", 5_000)
        val recordings = JSONObject(raw).optJSONArray("recordings") ?: return emptyList()
        return buildList {
            for (i in 0 until recordings.length()) {
                val rec = recordings.optJSONObject(i) ?: continue
                val id = rec.optString("id", "")
                val title = rec.optString("title", "")
                if (id.isBlank() || title.isBlank()) continue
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
                val matchedStream = runCatching { searchAudius("$title $artist", 1).firstOrNull() }.getOrNull()
                if (matchedStream == null) continue
                add(
                    TrackItem(
                        id = "mb-$id",
                        title = title,
                        artist = artist,
                        album = firstRelease?.optString("title", "MusicBrainz") ?: "MusicBrainz",
                        durationText = formatSec((rec.optLong("length", 0L) / 1000L).toInt()),
                        streamUrl = matchedStream.streamUrl,
                        artworkUrl = releaseId.takeIf { it.isNotBlank() }?.let { "https://coverartarchive.org/release/$it/front-250" } ?: matchedStream.artworkUrl,
                        provider = "MusicBrainz",
                        providerId = "musicbrainz",
                        sourceUrl = "https://musicbrainz.org/recording/$id"
                    )
                )
            }
        }
    }

    private fun resolveArchiveAudioUrl(identifier: String): String? {
        val raw = httpGetJson("https://archive.org/metadata/$identifier/files", 6_000)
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
        val conn = (URL(track.streamUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "LowkeyMusicAndroid/1.0")
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("Download HTTP ${conn.responseCode}")
            conn.inputStream.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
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
