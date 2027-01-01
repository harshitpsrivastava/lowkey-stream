package com.lowkey.music.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class SkipSegment(
    val startSec: Double,
    val endSec: Double,
    val category: String
)

/**
 * Fetches crowdsourced SponsorBlock non-music/sponsor timestamps using k-anonymous
 * 4-hex SHA-256 videoID prefixes (`https://sponsor.ajay.app/api/skipSegments/{prefix}`).
 * Failures or offline conditions resolve silently to an empty list without ever delaying playback.
 */
object SponsorBlockRepository {
    private val cache = ConcurrentHashMap<String, Pair<Long, List<SkipSegment>>>()
    private const val MAX_CACHE_ENTRIES = 200
    private const val CACHE_TTL_MS = 30 * 60 * 1000L
    private const val REQUEST_TIMEOUT_MS = 2_500
    private val videoIdRegex = Regex("^[A-Za-z0-9_-]{11}$")

    fun hashPrefix4(videoId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray(Charsets.UTF_8))
        return buildString(4) {
            for (i in 0 until 2) {
                val b = digest[i].toInt() and 0xFF
                append(((b ushr 4) and 0xF).toString(16))
                append((b and 0xF).toString(16))
            }
        }
    }

    suspend fun fetchSkipSegments(videoId: String): List<SkipSegment> = withContext(Dispatchers.IO) {
        if (!videoIdRegex.matches(videoId)) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val cached = cache[videoId]
        if (cached != null && now - cached.first < CACHE_TTL_MS) {
            return@withContext cached.second
        }

        val fetched = runCatching {
            val prefix = hashPrefix4(videoId)
            val categoriesParam = URLEncoder.encode(
                "[\"music_offtopic\",\"sponsor\",\"selfpromo\",\"intro\"]",
                "UTF-8"
            )
            val url = URL("https://sponsor.ajay.app/api/skipSegments/$prefix?categories=$categoriesParam")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = REQUEST_TIMEOUT_MS
                readTimeout = REQUEST_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "LowkeyMusicAndroid/1.4")
                setRequestProperty("Accept", "application/json")
            }
            try {
                when (conn.responseCode) {
                    200 -> {
                        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        parseHashPrefixResponse(videoId, body)
                    }
                    404 -> emptyList()
                    else -> emptyList()
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())

        if (cache.size > MAX_CACHE_ENTRIES) {
            cache.entries.removeIf { now - it.value.first >= CACHE_TTL_MS }
            if (cache.size > MAX_CACHE_ENTRIES) cache.clear()
        }
        cache[videoId] = now to fetched
        fetched
    }

    fun parseHashPrefixResponse(videoId: String, jsonBody: String): List<SkipSegment> {
        if (jsonBody.isBlank()) return emptyList()
        val rawArr = runCatching { JSONArray(jsonBody) }.getOrNull() ?: return emptyList()
        val segments = buildList {
            for (i in 0 until rawArr.length()) {
                val videoEntry = rawArr.optJSONObject(i) ?: continue
                if (videoEntry.optString("videoID") != videoId) continue
                val segArr = videoEntry.optJSONArray("segments") ?: continue
                for (j in 0 until segArr.length()) {
                    val segObj = segArr.optJSONObject(j) ?: continue
                    val category = segObj.optString("category", "")
                    val pair = segObj.optJSONArray("segment") ?: continue
                    if (pair.length() < 2) continue
                    val start = pair.optDouble(0, -1.0)
                    val end = pair.optDouble(1, -1.0)
                    if (start.isFinite() && end.isFinite() && start >= 0.0 && end - start >= 0.5) {
                        add(SkipSegment(startSec = start, endSec = end, category = category))
                    }
                }
            }
        }
        return mergeSegments(segments)
    }

    fun mergeSegments(segments: List<SkipSegment>): List<SkipSegment> {
        if (segments.size <= 1) return segments.sortedBy { it.startSec }
        val sorted = segments.sortedBy { it.startSec }
        val merged = mutableListOf<SkipSegment>()
        for (seg in sorted) {
            val prev = merged.lastOrNull()
            if (prev != null && seg.startSec <= prev.endSec + 0.35) {
                merged[merged.lastIndex] = prev.copy(
                    endSec = maxOf(prev.endSec, seg.endSec),
                    category = if (prev.category == seg.category) prev.category else "${prev.category},${seg.category}"
                )
            } else {
                merged.add(seg)
            }
        }
        return merged
    }

    fun toJsArrayString(segments: List<SkipSegment>): String {
        val arr = JSONArray()
        for (seg in segments) {
            arr.put(JSONArray().put(seg.startSec).put(seg.endSec))
        }
        return arr.toString()
    }
}
