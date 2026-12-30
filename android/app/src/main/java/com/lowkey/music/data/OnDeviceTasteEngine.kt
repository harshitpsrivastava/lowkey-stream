package com.lowkey.music.data

import com.lowkey.music.model.GreetingMode
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.toStringList
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

enum class CandidateBucket {
    FAMILIAR,
    RADIO_MIX,
    RELATED_DISCOVERY,
    REGION_MOOD
}

enum class ListenEventKind {
    SAVED,
    REPLAYED,
    COMPLETED,
    PARTIAL_LISTEN,
    EARLY_SKIP
}

data class TrackSignal(
    val trackId: String,
    val title: String,
    val artistKey: String,
    val artistDisplay: String,
    val youtubeVideoId: String = "",
    val score: Double = 0.0,
    val completions: Int = 0,
    val earlySkips: Int = 0,
    val replays: Int = 0,
    val saved: Boolean = false,
    val preferredModes: Set<String> = emptySet(),
    val lastUpdatedMs: Long = 0L,
    val lastPlayedMs: Long = 0L,
    val lastSkippedMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("trackId", trackId)
        put("title", title)
        put("artistKey", artistKey)
        put("artistDisplay", artistDisplay)
        put("youtubeVideoId", youtubeVideoId)
        put("score", score)
        put("completions", completions)
        put("earlySkips", earlySkips)
        put("replays", replays)
        put("saved", saved)
        put("preferredModes", JSONArray(preferredModes.toList()))
        put("lastUpdatedMs", lastUpdatedMs)
        put("lastPlayedMs", lastPlayedMs)
        put("lastSkippedMs", lastSkippedMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): TrackSignal? {
            val id = obj.optString("trackId", "").trim()
            if (id.isBlank()) return null
            return TrackSignal(
                trackId = id,
                title = obj.optString("title", ""),
                artistKey = obj.optString("artistKey", ""),
                artistDisplay = obj.optString("artistDisplay", ""),
                youtubeVideoId = obj.optString("youtubeVideoId", ""),
                score = obj.optDouble("score", 0.0).coerceIn(-15.0, 40.0),
                completions = obj.optInt("completions", 0).coerceAtLeast(0),
                earlySkips = obj.optInt("earlySkips", 0).coerceAtLeast(0),
                replays = obj.optInt("replays", 0).coerceAtLeast(0),
                saved = obj.optBoolean("saved", false),
                preferredModes = obj.optJSONArray("preferredModes")?.toStringList()?.toSet().orEmpty(),
                lastUpdatedMs = obj.optLong("lastUpdatedMs", 0L).coerceAtLeast(0L),
                lastPlayedMs = obj.optLong("lastPlayedMs", 0L).coerceAtLeast(0L),
                lastSkippedMs = obj.optLong("lastSkippedMs", 0L).coerceAtLeast(0L)
            )
        }
    }
}

data class ArtistAffinity(
    val artistKey: String,
    val displayName: String,
    val score: Double = 0.0,
    val lastUpdatedMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("artistKey", artistKey)
        put("displayName", displayName)
        put("score", score)
        put("lastUpdatedMs", lastUpdatedMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): ArtistAffinity? {
            val key = obj.optString("artistKey", "").trim()
            if (key.isBlank()) return null
            return ArtistAffinity(
                artistKey = key,
                displayName = obj.optString("displayName", key),
                score = obj.optDouble("score", 0.0).coerceIn(-15.0, 40.0),
                lastUpdatedMs = obj.optLong("lastUpdatedMs", 0L).coerceAtLeast(0L)
            )
        }
    }
}

data class TasteSnapshot(
    val trackSignals: Map<String, TrackSignal> = emptyMap(),
    val artistAffinities: Map<String, ArtistAffinity> = emptyMap(),
    val recentPlayMs: Map<String, Long> = emptyMap()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        val trackArr = JSONArray()
        trackSignals.values
            .sortedByDescending { maxOf(it.lastUpdatedMs, it.lastPlayedMs) }
            .take(OnDeviceTasteEngine.MAX_TRACK_SIGNALS)
            .forEach { trackArr.put(it.toJson()) }
        put("trackSignals", trackArr)

        val artistArr = JSONArray()
        artistAffinities.values
            .sortedByDescending { it.lastUpdatedMs }
            .take(OnDeviceTasteEngine.MAX_ARTIST_AFFINITIES)
            .forEach { artistArr.put(it.toJson()) }
        put("artistAffinities", artistArr)

        val recentObj = JSONObject()
        recentPlayMs.entries
            .sortedByDescending { it.value }
            .take(OnDeviceTasteEngine.MAX_RECENT_PLAYS)
            .forEach { (id, ts) -> recentObj.put(id, ts) }
        put("recentPlayMs", recentObj)
    }

    companion object {
        fun fromJson(obj: JSONObject): TasteSnapshot {
            val tracks = buildMap {
                val arr = obj.optJSONArray("trackSignals") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)?.let { TrackSignal.fromJson(it) } ?: continue
                    put(item.trackId, item)
                }
            }
            val artists = buildMap {
                val arr = obj.optJSONArray("artistAffinities") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)?.let { ArtistAffinity.fromJson(it) } ?: continue
                    put(item.artistKey, item)
                }
            }
            val recent = buildMap {
                val recObj = obj.optJSONObject("recentPlayMs")
                if (recObj != null) {
                    val keys = recObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val ts = recObj.optLong(k, 0L)
                        if (k.isNotBlank() && ts > 0L) put(k, ts)
                    }
                }
            }
            return TasteSnapshot(
                trackSignals = tracks,
                artistAffinities = artists,
                recentPlayMs = recent
            )
        }
    }
}

data class TasteCandidate(
    val entry: UnifiedSearchEntry,
    val bucket: CandidateBucket
)

data class ScoredCandidate(
    val candidate: TasteCandidate,
    val score: Double,
    val artistKey: String,
    val normalizedTitle: String
)

/**
 * Pure on-device Stage 2 (Ranking) and Stage 3 (Sequencing & Live Adaptation) recommendation engine.
 * Operates solely on local user listening signals without accounts or cloud tracking servers.
 */
object OnDeviceTasteEngine {
    const val MAX_TRACK_SIGNALS = 200
    const val MAX_ARTIST_AFFINITIES = 80
    const val MAX_RECENT_PLAYS = 40
    private const val HALF_LIFE_DAYS = 14.0
    private const val HOUR_MS = 60L * 60L * 1000L
    private const val DAY_MS = 24L * HOUR_MS
    private const val EARLY_SKIP_THRESHOLD_MS = 20_000L

    private val genericLabelRegex = Regex(
        "\\b(t-series|sony\\s*music|zee\\s*music|tips\\s*official|speed\\s*records|saregama|yrf|desi\\s*music\\s*factory|wave\\s*music|vevo|topic|official|records)\\b",
        RegexOption.IGNORE_CASE
    )
    private val titleSeparatorRegex = Regex("\\s+[-–—|•:]\\s+")
    private val releaseNoiseRegex = Regex(
        "\\b(official|audio|video|lyrics|lyric|mv|m/v|hd|4k|8k|full|song|songs|music|visualizer|feat\\.?|ft\\.?)\\b",
        RegexOption.IGNORE_CASE
    )
    private val variantNoiseRegex = Regex(
        "\\b(official|audio|video|lyrics|lyric|mv|m/v|hd|4k|8k|uhd|full|song|songs|music|visualizer|" +
            "version|film|mix|remix|dance|karaoke|lofi|lo-fi|slowed|reverb|unplugged|acoustic|" +
            "cover|instrumental|reprise|status|teaser|extended|radio|edit|8d|sped|bass|boosted|" +
            "male|female|feat\\.?|ft\\.?)\\b",
        RegexOption.IGNORE_CASE
    )
    private val bracketRegex = Regex("[\\(\\[\\{].*?[\\)\\]\\}]")
    private val fromMovieRegex = Regex("(?:\\(|\\[|\\b)from\\s+[\"“']?([^\"”'\\)\\]\\|\\-]{2,40})[\"”']?", RegexOption.IGNORE_CASE)
    private val albumEditionRegex = Regex(
        "(?:\\((?:Original\\s+(?:Motion\\s+Picture\\s+)?Soundtrack|Deluxe(?:\\s+Edition)?|From\\s+[^)]+|OST)\\)|" +
            "\\s*-\\s*(?:Single|EP|Original\\s+(?:Motion\\s+Picture\\s+)?Soundtrack))$",
        RegexOption.IGNORE_CASE
    )
    private val genericAlbumValues = setOf(
        "audius", "audius open stream", "catalog", "music catalog", "open podcasts",
        "open radio", "live radio stream", "internet archive", "musicbrainz", "local",
        "local library", "unknown", "unknown album", "single", "pop", "rock", "electronic",
        "hip-hop/rap", "hip-hop", "indie", "alternative", "classical", "jazz", "r&b/soul", "lofi"
    )
    private val versionTokens = setOf(
        "official", "audio", "video", "lyrics", "lyric", "mv", "hd", "4k", "8k", "uhd",
        "full", "song", "songs", "music", "visualizer", "version", "film", "mix", "remix",
        "dance", "karaoke", "lofi", "slowed", "reverb", "unplugged", "acoustic", "cover",
        "instrumental", "reprise", "status", "teaser", "extended", "radio", "edit", "8d",
        "sped", "bass", "boosted", "male", "female", "live", "mashup", "duet", "feat", "ft"
    )
    private val nonWordRegex = Regex("[^\\p{L}\\p{M}\\p{N}\\s]+")

    fun entryTrackId(entry: UnifiedSearchEntry): String = when (entry) {
        is UnifiedSearchEntry.Video -> "yt:${entry.video.videoId}"
        is UnifiedSearchEntry.Audio -> entry.track.id
    }

    fun entryTitle(entry: UnifiedSearchEntry): String = when (entry) {
        is UnifiedSearchEntry.Video -> entry.video.title
        is UnifiedSearchEntry.Audio -> entry.track.title
    }

    fun normalizeSongTitle(raw: String): String {
        val noBrackets = raw.replace(bracketRegex, " ")
        val head = noBrackets.lowercase().split(Regex("\\s*[|\\-–—•]\\s*")).firstOrNull().orEmpty()
        return head
            .replace(releaseNoiseRegex, " ")
            .replace(nonWordRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(32)
    }

    private fun normalizeVariantSegment(rawSegment: String): String = rawSegment
        .replace(bracketRegex, " ")
        .lowercase()
        .replace(variantNoiseRegex, " ")
        .replace(nonWordRegex, " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun cleanDisplaySongName(rawTitle: String, fallback: String = ""): String {
        val noBrackets = rawTitle.replace(bracketRegex, " ").trim()
        val firstSeg = noBrackets.split(Regex("\\s*[|\\-–—•]\\s*"))
            .map { it.replace(variantNoiseRegex, " ").replace(Regex("\\s+"), " ").trim(' ', '-', '|', ':', ',') }
            .firstOrNull { it.length >= 2 }
        return (firstSeg ?: fallback.trim()).take(40).ifBlank { "Now Playing" }
    }

    fun cleanMovieOrAlbumName(rawAlbum: String, songCore: String = ""): String {
        val stripped = rawAlbum.trim()
            .replace(albumEditionRegex, "")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '|', ':', '"', '\'')
        if (stripped.length < 2) return ""
        val lower = stripped.lowercase()
        if (lower in genericAlbumValues) return ""
        val coreNorm = normalizeVariantSegment(songCore)
        val albumNorm = normalizeVariantSegment(stripped)
        if (albumNorm.length < 2 || (coreNorm.isNotBlank() && albumNorm == coreNorm)) return ""
        return stripped
    }

    fun extractAlbumOrMovieFromTitle(
        rawTitle: String,
        songCore: String = "",
        artistHint: String = ""
    ): String {
        fromMovieRegex.find(rawTitle)?.groupValues?.getOrNull(1)?.let { found ->
            val cleaned = cleanMovieOrAlbumName(found, songCore)
            if (cleaned.isNotBlank()) return cleaned
        }
        val artistNorm = normalizeVariantSegment(artistHint)
        val coreNorm = normalizeVariantSegment(songCore)
        val segments = rawTitle.replace(bracketRegex, " ")
            .split(Regex("\\s*[|\\-–—•]\\s*"))
            .drop(1)
            .take(2)
        for (seg in segments) {
            val trimmed = seg.trim()
            if (trimmed.isBlank() || trimmed.startsWith("@") || ',' in trimmed) continue
            val norm = normalizeVariantSegment(trimmed)
            if (norm.length !in 3..34 || trimmed.count { it == ' ' } > 3) continue
            if (isGenericLabelChannel(trimmed)) continue
            if (artistNorm.isNotBlank() && (norm == artistNorm || artistNorm.contains(norm) || norm.contains(artistNorm))) continue
            if (coreNorm.isNotBlank() && (norm == coreNorm || norm.startsWith("$coreNorm "))) continue
            val cleaned = cleanMovieOrAlbumName(trimmed, songCore)
            if (cleaned.isNotBlank()) return cleaned
        }
        return ""
    }

    private fun extractSongCoreCandidates(rawTitle: String, artistHint: String = ""): Set<String> {
        val noBrackets = rawTitle.replace(bracketRegex, " ")
        val artistNorm = normalizeVariantSegment(artistHint)
        val cores = linkedSetOf<String>()
        val segments = noBrackets.split(Regex("\\s*[|\\-–—•]\\s*")).take(3)
        segments.forEachIndexed { idx, seg ->
            val norm = normalizeVariantSegment(seg)
            if (norm.length >= 2 && !(idx == 0 && artistNorm.isNotBlank() && norm == artistNorm)) {
                if (idx == 0 || idx == 1) {
                    cores.add(norm)
                }
            }
        }
        normalizeSongTitle(rawTitle).takeIf { it.length >= 2 }?.let { cores.add(it) }
        return cores
    }

    /**
     * Detects whether `candidateTitle` is another upload, lyrics clip, remix, 8K cut,
     * karaoke version, or cover of the same song (`seedTitle` / `searchQuery`).
     */
    fun isSameSongVariant(
        seedTitle: String,
        candidateTitle: String,
        seedArtist: String = "",
        searchQuery: String = ""
    ): Boolean {
        val seedCores = extractSongCoreCandidates(seedTitle, seedArtist).toMutableSet()
        val cleanQuery = normalizeVariantSegment(searchQuery)
        if (cleanQuery.length >= 3 && seedCores.any { it.contains(cleanQuery) || cleanQuery.contains(it) }) {
            seedCores.add(cleanQuery)
        }
        if (seedCores.isEmpty()) return false

        val candCores = extractSongCoreCandidates(candidateTitle, seedArtist)
        if (candCores.any { it in seedCores }) return true

        val allSeedTokens = normalizeVariantSegment(seedTitle).split(' ').filter { it.length >= 2 }.toSet()
        val candPrimaryTokens = (candCores.firstOrNull() ?: "").split(' ').filter { it.length >= 2 }.toSet()
        if (candPrimaryTokens.isEmpty()) return false

        for (seedCore in seedCores) {
            val seedTokens = seedCore.split(' ').filter { it.length >= 2 }.toSet()
            if (seedTokens.isEmpty()) continue
            if (seedTokens.all { it in candPrimaryTokens }) {
                val extra = candPrimaryTokens - seedTokens
                if (extra.isEmpty() || extra.all { it in versionTokens || it in allSeedTokens }) {
                    return true
                }
            }
        }
        return false
    }

    fun isGenericLabelChannel(channelTitle: String): Boolean =
        genericLabelRegex.containsMatchIn(channelTitle)

    fun extractArtistIdentity(entry: UnifiedSearchEntry): Pair<String, String> {
        val rawDisplay = when (entry) {
            is UnifiedSearchEntry.Audio -> entry.track.artist
            is UnifiedSearchEntry.Video -> {
                val channel = SpotubeRepository.cleanArtistSeed(entry.video.channelTitle)
                val cleanTitle = entry.video.title.replace(bracketRegex, " ").trim()
                val hasPipeCredits = cleanTitle.count { it == '|' } >= 1
                val titleParts = titleSeparatorRegex.split(cleanTitle, limit = 2)
                val titleArtist = titleParts.firstOrNull()?.let { SpotubeRepository.cleanArtistSeed(it) }.orEmpty()
                when {
                    !isGenericLabelChannel(entry.video.channelTitle) && channel.length >= 2 -> channel
                    !hasPipeCredits &&
                        titleParts.size == 2 &&
                        titleArtist.length in 2..32 &&
                        !releaseNoiseRegex.containsMatchIn(titleArtist) -> titleArtist
                    hasPipeCredits -> {
                        val pipeSegments = cleanTitle.split('|').map { it.trim() }.filter { it.length in 2..40 }
                        // Bollywood/label titles list "Song - Movie | Actors | Composer | Singer | 4K";
                        // drop slot 0 (song/movie) and generic trailing promo tokens, picking a plausible credit or label fallback.
                        val plausibleCredit = pipeSegments.drop(1)
                            .lastOrNull { seg ->
                                !releaseNoiseRegex.containsMatchIn(seg) &&
                                    !isGenericLabelChannel(seg) &&
                                    !seg.startsWith("@") &&
                                    !seg.contains("4k", ignoreCase = true) &&
                                    !seg.contains("full ", ignoreCase = true)
                            }
                            ?.let { SpotubeRepository.cleanArtistSeed(it) }
                            ?.takeIf { it.length in 2..32 }
                        plausibleCredit ?: "label:${channel.lowercase().ifBlank { "youtube" }}"
                    }
                    else -> channel.ifBlank { entry.video.channelTitle }
                }
            }
        }
        val cleanDisplay = if (rawDisplay.startsWith("label:")) {
            rawDisplay
        } else {
            SpotubeRepository.cleanArtistSeed(rawDisplay).ifBlank { rawDisplay.trim() }.ifBlank { "unknown" }
        }
        val key = cleanDisplay.lowercase()
            .replace(nonWordRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "unknown" }
        return key to cleanDisplay
    }

    fun decayFactor(lastUpdatedMs: Long, nowMs: Long): Double {
        if (lastUpdatedMs <= 0L || nowMs <= lastUpdatedMs) return 1.0
        val days = (nowMs - lastUpdatedMs).toDouble() / DAY_MS.toDouble()
        return 0.5.pow(days / HALF_LIFE_DAYS)
    }

    fun classifyDwellEvent(
        playedMs: Long,
        durationMs: Long,
        isNaturalEnd: Boolean
    ): ListenEventKind {
        if (isNaturalEnd) return ListenEventKind.COMPLETED
        if (durationMs > 0L) {
            val ratio = playedMs.toDouble() / durationMs.toDouble()
            if (ratio >= 0.75) return ListenEventKind.COMPLETED
            if (playedMs < EARLY_SKIP_THRESHOLD_MS || ratio < 0.20) return ListenEventKind.EARLY_SKIP
            return ListenEventKind.PARTIAL_LISTEN
        }
        return when {
            playedMs < EARLY_SKIP_THRESHOLD_MS -> ListenEventKind.EARLY_SKIP
            playedMs >= 90_000L -> ListenEventKind.COMPLETED
            else -> ListenEventKind.PARTIAL_LISTEN
        }
    }

    fun recordSignal(
        snapshot: TasteSnapshot,
        entry: UnifiedSearchEntry,
        kind: ListenEventKind,
        mode: GreetingMode,
        nowMs: Long
    ): TasteSnapshot {
        val trackId = entryTrackId(entry)
        val (artistKey, artistDisplay) = extractArtistIdentity(entry)
        val title = when (entry) {
            is UnifiedSearchEntry.Video -> entry.video.title
            is UnifiedSearchEntry.Audio -> entry.track.title
        }
        val ytId = (entry as? UnifiedSearchEntry.Video)?.video?.videoId.orEmpty()

        val (trackDelta, artistDelta) = when (kind) {
            ListenEventKind.SAVED -> 3.5 to 2.0
            ListenEventKind.REPLAYED -> 3.0 to 1.5
            ListenEventKind.COMPLETED -> 2.5 to 1.5
            ListenEventKind.PARTIAL_LISTEN -> 0.5 to 0.2
            ListenEventKind.EARLY_SKIP -> -2.5 to -1.0
        }

        val existingTrack = snapshot.trackSignals[trackId]
        val decayedTrackScore = (existingTrack?.score ?: 0.0) * decayFactor(existingTrack?.lastUpdatedMs ?: 0L, nowMs)
        val nextTrackScore = (decayedTrackScore + trackDelta).coerceIn(-15.0, 40.0)
        val nextModes = if (trackDelta > 1.0) {
            (existingTrack?.preferredModes.orEmpty()) + mode.name
        } else {
            existingTrack?.preferredModes.orEmpty()
        }
        val updatedTrack = TrackSignal(
            trackId = trackId,
            title = title,
            artistKey = artistKey,
            artistDisplay = artistDisplay,
            youtubeVideoId = ytId.ifBlank { existingTrack?.youtubeVideoId.orEmpty() },
            score = nextTrackScore,
            completions = (existingTrack?.completions ?: 0) + if (kind == ListenEventKind.COMPLETED) 1 else 0,
            earlySkips = (existingTrack?.earlySkips ?: 0) + if (kind == ListenEventKind.EARLY_SKIP) 1 else 0,
            replays = (existingTrack?.replays ?: 0) + if (kind == ListenEventKind.REPLAYED) 1 else 0,
            saved = (existingTrack?.saved ?: false) || kind == ListenEventKind.SAVED,
            preferredModes = nextModes,
            lastUpdatedMs = nowMs,
            lastPlayedMs = if (kind != ListenEventKind.SAVED) nowMs else (existingTrack?.lastPlayedMs ?: 0L),
            lastSkippedMs = if (kind == ListenEventKind.EARLY_SKIP) nowMs else (existingTrack?.lastSkippedMs ?: 0L)
        )

        val nextTracks = snapshot.trackSignals.toMutableMap().apply { put(trackId, updatedTrack) }
        val prunedTracks = if (nextTracks.size > MAX_TRACK_SIGNALS) {
            nextTracks.entries
                .sortedByDescending { maxOf(it.value.lastUpdatedMs, it.value.lastPlayedMs) }
                .take(MAX_TRACK_SIGNALS)
                .associate { it.key to it.value }
        } else nextTracks

        val nextArtists = snapshot.artistAffinities.toMutableMap()
        if (artistKey != "unknown" && !artistKey.startsWith("label ") && artistKey.length >= 2) {
            val existingArtist = nextArtists[artistKey]
            val decayedArtistScore = (existingArtist?.score ?: 0.0) * decayFactor(existingArtist?.lastUpdatedMs ?: 0L, nowMs)
            nextArtists[artistKey] = ArtistAffinity(
                artistKey = artistKey,
                displayName = artistDisplay,
                score = (decayedArtistScore + artistDelta).coerceIn(-15.0, 40.0),
                lastUpdatedMs = nowMs
            )
        }
        val prunedArtists = if (nextArtists.size > MAX_ARTIST_AFFINITIES) {
            nextArtists.entries
                .sortedByDescending { it.value.lastUpdatedMs }
                .take(MAX_ARTIST_AFFINITIES)
                .associate { it.key to it.value }
        } else nextArtists

        val nextRecent = if (kind != ListenEventKind.SAVED) {
            snapshot.recentPlayMs.toMutableMap().apply {
                put(trackId, nowMs)
            }.entries.sortedByDescending { it.value }.take(MAX_RECENT_PLAYS).associate { it.key to it.value }
        } else {
            snapshot.recentPlayMs
        }

        return TasteSnapshot(
            trackSignals = prunedTracks,
            artistAffinities = prunedArtists,
            recentPlayMs = nextRecent
        )
    }

    /**
     * Picks the best local seed YouTube video IDs for Stage 1 Innertube RD mix retrieval.
     */
    fun pickTopSeedVideoIds(
        snapshot: TasteSnapshot,
        maxCount: Int = 2,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> = snapshot.trackSignals.values
        .asSequence()
        .filter { it.youtubeVideoId.isNotBlank() && it.earlySkips <= it.completions + it.replays + 1 }
        .map { sig ->
            val decayed = sig.score * decayFactor(sig.lastUpdatedMs, nowMs)
            sig.youtubeVideoId to decayed
        }
        .filter { it.second > 0.0 }
        .sortedByDescending { it.second }
        .map { it.first }
        .distinct()
        .take(maxCount)
        .toList()

    /**
     * Picks the highest-affinity local artists for Stage 1 Deezer related-artist discovery.
     */
    fun pickTopSeedArtists(
        snapshot: TasteSnapshot,
        maxCount: Int = 2,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> = snapshot.artistAffinities.values
        .asSequence()
        .filter { it.artistKey != "unknown" && !it.artistKey.startsWith("label ") && it.displayName.length >= 2 && !it.displayName.startsWith("label:") }
        .map { aff -> aff.displayName to (aff.score * decayFactor(aff.lastUpdatedMs, nowMs)) }
        .filter { it.second > 0.0 }
        .sortedByDescending { it.second }
        .map { it.first }
        .distinctBy { it.lowercase() }
        .take(maxCount)
        .toList()

    /**
     * Stage 2: Score every Stage 1 candidate using decayed affinities, time-of-day alignment,
     * discovery novelty, recent playback cooldowns, and skip suppression.
     */
    fun scoreCandidates(
        snapshot: TasteSnapshot,
        candidates: List<TasteCandidate>,
        mode: GreetingMode,
        preferOpenAudioGapless: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): List<ScoredCandidate> = candidates.map { item ->
        val trackId = entryTrackId(item.entry)
        val (artistKey, _) = extractArtistIdentity(item.entry)
        val trackSig = snapshot.trackSignals[trackId]
        val artistAff = snapshot.artistAffinities[artistKey]

        val artistScore = if (artistAff != null) {
            artistAff.score * decayFactor(artistAff.lastUpdatedMs, nowMs) * 1.2
        } else 0.0
        val trackScore = if (trackSig != null) {
            trackSig.score * decayFactor(trackSig.lastUpdatedMs, nowMs)
        } else 0.0
        val modeBonus = if (trackSig != null && mode.name in trackSig.preferredModes) 1.5 else 0.0
        val gaplessBonus = if (
            preferOpenAudioGapless &&
            item.entry is UnifiedSearchEntry.Audio &&
            !item.entry.track.isPreviewOnly
        ) 1.2 else 0.0
        val radioBonus = if (item.bucket == CandidateBucket.RADIO_MIX) 0.6 else 0.0
        val neverPlayed = (trackSig == null || trackSig.lastPlayedMs == 0L) && trackId !in snapshot.recentPlayMs
        val noveltyBonus = if (
            neverPlayed &&
            (item.bucket == CandidateBucket.RELATED_DISCOVERY || item.bucket == CandidateBucket.RADIO_MIX)
        ) 1.0 else 0.0

        val lastPlayed = maxOf(trackSig?.lastPlayedMs ?: 0L, snapshot.recentPlayMs[trackId] ?: 0L)
        val cooldownPenalty = when {
            lastPlayed > 0L && (nowMs - lastPlayed) < 2L * HOUR_MS -> 10.0
            lastPlayed > 0L && (nowMs - lastPlayed) < DAY_MS -> 3.0
            else -> 0.0
        }
        val lastSkipped = trackSig?.lastSkippedMs ?: 0L
        val skipPenalty = if (lastSkipped > 0L && (nowMs - lastSkipped) < 2L * DAY_MS) 4.0 else 0.0

        val totalScore = artistScore + trackScore + modeBonus + gaplessBonus + radioBonus + noveltyBonus - cooldownPenalty - skipPenalty
        val rawTitle = when (item.entry) {
            is UnifiedSearchEntry.Video -> item.entry.video.title
            is UnifiedSearchEntry.Audio -> item.entry.track.title
        }
        ScoredCandidate(
            candidate = item,
            score = totalScore,
            artistKey = artistKey,
            normalizedTitle = normalizeSongTitle(rawTitle)
        )
    }.sortedByDescending { it.score }

    /**
     * Stage 3: Deduplicate titles, enforce a sliding artist-spacing window (`minArtistGap`),
     * and interleave Comfort/Radio (~70%), Related Discovery (~20%), and Region/Mood (~10%).
     */
    fun sequenceCandidates(
        scored: List<ScoredCandidate>,
        targetSize: Int = 18,
        minArtistGap: Int = 3
    ): List<UnifiedSearchEntry> {
        if (scored.isEmpty() || targetSize <= 0) return emptyList()

        val seenIds = mutableSetOf<String>()
        val seenTitles = mutableSetOf<String>()
        val deduped = mutableListOf<ScoredCandidate>()
        for (item in scored) {
            val id = entryTrackId(item.candidate.entry)
            if (!seenIds.add(id)) continue
            if (item.normalizedTitle.length >= 4 && !seenTitles.add(item.normalizedTitle)) continue
            deduped.add(item)
        }

        val comfortPool = deduped.filter {
            it.candidate.bucket == CandidateBucket.FAMILIAR || it.candidate.bucket == CandidateBucket.RADIO_MIX
        }.toMutableList()
        val discoveryPool = deduped.filter {
            it.candidate.bucket == CandidateBucket.RELATED_DISCOVERY
        }.toMutableList()
        val regionPool = deduped.filter {
            it.candidate.bucket == CandidateBucket.REGION_MOOD
        }.toMutableList()

        val slotPattern = listOf(
            SlotType.COMFORT,
            SlotType.COMFORT,
            SlotType.DISCOVERY,
            SlotType.COMFORT,
            SlotType.COMFORT,
            SlotType.COMFORT,
            SlotType.DISCOVERY,
            SlotType.COMFORT,
            SlotType.COMFORT,
            SlotType.REGION
        )

        val picked = mutableListOf<ScoredCandidate>()
        val recentArtists = ArrayDeque<String>()

        fun popEligible(pool: MutableList<ScoredCandidate>, enforceGap: Boolean): ScoredCandidate? {
            val idx = if (!enforceGap) {
                if (pool.isEmpty()) -1 else 0
            } else {
                pool.indexOfFirst { cand ->
                    cand.artistKey == "unknown" || cand.artistKey !in recentArtists
                }
            }
            return if (idx >= 0) pool.removeAt(idx) else null
        }

        fun pickNextForSlot(slot: SlotType): ScoredCandidate? {
            val pools = when (slot) {
                SlotType.COMFORT -> listOf(comfortPool, regionPool, discoveryPool)
                SlotType.DISCOVERY -> listOf(discoveryPool, comfortPool, regionPool)
                SlotType.REGION -> listOf(regionPool, comfortPool, discoveryPool)
            }
            for (pool in pools) {
                popEligible(pool, enforceGap = true)?.let { return it }
            }
            for (pool in pools) {
                popEligible(pool, enforceGap = false)?.let { return it }
            }
            return null
        }

        var slotIdx = 0
        while (picked.size < targetSize) {
            val next = pickNextForSlot(slotPattern[slotIdx % slotPattern.size]) ?: break
            picked.add(next)
            recentArtists.addLast(next.artistKey)
            if (recentArtists.size > minArtistGap) {
                recentArtists.removeFirst()
            }
            slotIdx++
        }
        return picked.map { it.candidate.entry }
    }

    /**
     * Stage 3 Live Session Adaptation:
     * When a listener skips twice early in the same session, demotes remaining tracks in the queue
     * sharing the skipped artists so the rest of the session recovers immediately.
     */
    fun adaptQueueOnRepeatedSkip(
        queue: List<UnifiedSearchEntry>,
        currentIndex: Int,
        skippedArtistKeys: Set<String>
    ): List<UnifiedSearchEntry> {
        if (queue.isEmpty() || currentIndex !in queue.indices || skippedArtistKeys.isEmpty()) return queue
        if (currentIndex >= queue.lastIndex) return queue
        val prefix = queue.subList(0, currentIndex + 1)
        val tail = queue.subList(currentIndex + 1, queue.size)
        val promoted = mutableListOf<UnifiedSearchEntry>()
        val demoted = mutableListOf<UnifiedSearchEntry>()
        for (item in tail) {
            val (artistKey, _) = extractArtistIdentity(item)
            if (artistKey != "unknown" && artistKey in skippedArtistKeys) {
                demoted.add(item)
            } else {
                promoted.add(item)
            }
        }
        return if (promoted.isEmpty() || demoted.isEmpty()) queue else prefix + promoted + demoted
    }

    /**
     * Assembles a non-homogeneous upcoming tail after a user clicks any search result:
     * removes duplicate uploads/remixes/versions of `seedTitle`, weaves in up to 3 tracks from the
     * same movie or album alongside YouTube Radio, Related Artists, Genre/Region picks, and
     * open-audio variety with artist spacing.
     */
    fun composeSearchMixQueueTail(
        clickedEntry: UnifiedSearchEntry,
        snapshot: TasteSnapshot,
        seedTitle: String,
        seedArtist: String = "",
        searchQuery: String = "",
        sameAlbumEntries: List<UnifiedSearchEntry> = emptyList(),
        radioEntries: List<UnifiedSearchEntry> = emptyList(),
        relatedArtistEntries: List<UnifiedSearchEntry> = emptyList(),
        genreMoodEntries: List<UnifiedSearchEntry> = emptyList(),
        openAudioEntries: List<UnifiedSearchEntry> = emptyList(),
        preferOpenAudioGapless: Boolean = false,
        mode: GreetingMode = GreetingMode.EVENING,
        targetTailSize: Int = 15,
        nowMs: Long = System.currentTimeMillis()
    ): List<UnifiedSearchEntry> {
        if (targetTailSize <= 0) return emptyList()
        val clickedId = entryTrackId(clickedEntry)
        val seenIds = mutableSetOf(clickedId)
        val seenTitles = mutableSetOf<String>()
        normalizeSongTitle(seedTitle).takeIf { it.length >= 2 }?.let { seenTitles.add(it) }

        fun isEligible(entry: UnifiedSearchEntry): Boolean {
            val id = entryTrackId(entry)
            if (id == clickedId || id in seenIds) return false
            val title = entryTitle(entry)
            if (isSameSongVariant(seedTitle, title, seedArtist, searchQuery)) return false
            val normTitle = normalizeSongTitle(title)
            if (normTitle.length >= 4 && normTitle in seenTitles) return false
            return true
        }

        val uniqueAlbum = mutableListOf<UnifiedSearchEntry>()
        for (entry in sameAlbumEntries) {
            if (!isEligible(entry)) continue
            seenIds.add(entryTrackId(entry))
            normalizeSongTitle(entryTitle(entry)).takeIf { it.length >= 4 }?.let { seenTitles.add(it) }
            uniqueAlbum.add(entry)
            if (uniqueAlbum.size >= 4) break
        }
        val primaryAlbumPicks = uniqueAlbum.take(3).toMutableList()

        val remainingCandidates = buildList {
            radioEntries.filter { isEligible(it) }.forEach {
                add(TasteCandidate(it, CandidateBucket.RADIO_MIX))
            }
            openAudioEntries.filter { isEligible(it) }.forEach {
                add(TasteCandidate(it, CandidateBucket.FAMILIAR))
            }
            relatedArtistEntries.filter { isEligible(it) }.forEach {
                add(TasteCandidate(it, CandidateBucket.RELATED_DISCOVERY))
            }
            genreMoodEntries.filter { isEligible(it) }.forEach {
                add(TasteCandidate(it, CandidateBucket.REGION_MOOD))
            }
            uniqueAlbum.drop(3).filter { isEligible(it) }.forEach {
                add(TasteCandidate(it, CandidateBucket.FAMILIAR))
            }
        }

        val scoredRest = scoreCandidates(
            snapshot = snapshot,
            candidates = remainingCandidates,
            mode = mode,
            preferOpenAudioGapless = preferOpenAudioGapless,
            nowMs = nowMs
        )
        val sequencedRest = sequenceCandidates(
            scored = scoredRest,
            targetSize = targetTailSize,
            minArtistGap = 3
        ).toMutableList()

        val finalTail = mutableListOf<UnifiedSearchEntry>()
        val finalIds = mutableSetOf(clickedId)
        val finalTitles = mutableSetOf<String>()

        fun tryPush(entry: UnifiedSearchEntry): Boolean {
            val id = entryTrackId(entry)
            if (id in finalIds) return false
            val norm = normalizeSongTitle(entryTitle(entry))
            if (norm.length >= 4 && norm in finalTitles) return false
            finalIds.add(id)
            if (norm.length >= 4) finalTitles.add(norm)
            finalTail.add(entry)
            return true
        }

        fun popWithDifferentArtist(pool: MutableList<UnifiedSearchEntry>, lastArtist: String): UnifiedSearchEntry? {
            if (pool.isEmpty()) return null
            val idx = pool.indexOfFirst { cand ->
                val (ak, _) = extractArtistIdentity(cand)
                lastArtist == "unknown" || ak == "unknown" || ak != lastArtist
            }.let { if (it >= 0) it else 0 }
            return pool.removeAt(idx)
        }

        val albumSlotPositions = setOf(0, 2, 5)
        var lastArtist = extractArtistIdentity(clickedEntry).first
        var slot = 0
        while (finalTail.size < targetTailSize && (primaryAlbumPicks.isNotEmpty() || sequencedRest.isNotEmpty())) {
            val candidate = if (slot in albumSlotPositions && primaryAlbumPicks.isNotEmpty()) {
                popWithDifferentArtist(primaryAlbumPicks, lastArtist)
            } else if (sequencedRest.isNotEmpty()) {
                popWithDifferentArtist(sequencedRest, lastArtist)
            } else {
                popWithDifferentArtist(primaryAlbumPicks, lastArtist)
            }
            if (candidate != null && tryPush(candidate)) {
                lastArtist = extractArtistIdentity(candidate).first
            }
            slot++
        }
        return finalTail
    }

    private enum class SlotType { COMFORT, DISCOVERY, REGION }
}
