package com.lowkey.music.model

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class EraStyle(val id: String, val label: String, val seedWord: String) {
    ALL("all", "All Eras", ""),
    NINETIES("90s", "90s Classics", "90s"),
    TWO_THOUSANDS("2000s", "2000s Nostalgia", "2000s"),
    MODERN("modern", "Latest Modern", "latest");

    companion object {
        fun fromId(id: String?): EraStyle =
            entries.firstOrNull { it.id == id } ?: ALL
    }
}

enum class SearchPlatformId(val id: String, val label: String, val description: String) {
    YOUTUBE("youtube", "YouTube", "Restriction-free verified YouTube search"),
    SPOTUBE("spotube", "Spotube", "Hybrid open-provider audio stream aggregator"),
    AUDIUS("audius", "Audius", "Full-length decentralized audio & mixes"),
    ARCHIVE("archive", "Internet Archive", "Public domain & open live recordings"),
    RADIO("radio", "Open Radio", "24/7 live internet radio stations"),
    MUSICBRAINZ("musicbrainz", "MusicBrainz", "Open encyclopedia song & release catalog");

    companion object {
        val defaultIds: Set<String> = entries.map { it.id }.toSet()
    }
}

data class SearchPlatformFilterOption(
    val id: String,
    val label: String
)

object SearchFilterCatalog {
    val options: List<SearchPlatformFilterOption> = listOf(
        SearchPlatformFilterOption("all", "All platforms"),
        SearchPlatformFilterOption("youtube", "YouTube"),
        SearchPlatformFilterOption("spotube", "Spotube (All open)"),
        SearchPlatformFilterOption("audius", "Audius"),
        SearchPlatformFilterOption("archive", "Internet Archive"),
        SearchPlatformFilterOption("radio", "Open Radio"),
        SearchPlatformFilterOption("musicbrainz", "MusicBrainz")
    )

    fun labelFor(id: String): String = options.firstOrNull { it.id == id }?.label ?: "All platforms"
}

sealed interface UnifiedSearchEntry {
    val keyId: String

    data class Audio(val track: TrackItem) : UnifiedSearchEntry {
        override val keyId: String get() = "audio:${track.id}"
    }

    data class Video(val video: YouTubeItem) : UnifiedSearchEntry {
        override val keyId: String get() = "yt:${video.videoId}"
    }
}

data class QueueMutationResult<T>(
    val queue: List<T>,
    val currentIndex: Int,
    val removedActiveTrack: Boolean = false
)

/**
 * Pure queue-editing operations preserving current playback index safely across moves,
 * play-next promotions, and track removals.
 */
object QueueOperations {
    fun <T> moveItem(
        queue: List<T>,
        currentIndex: Int,
        fromIndex: Int,
        toIndex: Int
    ): QueueMutationResult<T> {
        if (queue.isEmpty() || fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) {
            return QueueMutationResult(queue, currentIndex)
        }
        val mutable = queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val nextCurrent = when {
            currentIndex !in queue.indices -> currentIndex
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
        return QueueMutationResult(mutable, nextCurrent)
    }

    fun <T> removeItem(
        queue: List<T>,
        currentIndex: Int,
        removeIndex: Int
    ): QueueMutationResult<T> {
        if (queue.isEmpty() || removeIndex !in queue.indices) {
            return QueueMutationResult(queue, currentIndex)
        }
        val mutable = queue.toMutableList()
        mutable.removeAt(removeIndex)
        if (mutable.isEmpty()) {
            return QueueMutationResult(emptyList(), -1, removedActiveTrack = removeIndex == currentIndex)
        }
        val removedActive = removeIndex == currentIndex
        val nextCurrent = when {
            currentIndex !in queue.indices -> -1
            removeIndex < currentIndex -> currentIndex - 1
            removedActive -> currentIndex.coerceIn(0, mutable.lastIndex)
            else -> currentIndex
        }
        return QueueMutationResult(mutable, nextCurrent, removedActiveTrack = removedActive)
    }

    fun stableQueueKeys(keyIds: List<String>): List<String> {
        val counts = HashMap<String, Int>(keyIds.size)
        return keyIds.map { id ->
            val count = (counts[id] ?: 0) + 1
            counts[id] = count
            "$id#$count"
        }
    }
}

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationText: String = "--:--",
    val streamUrl: String = "",
    val artworkUrl: String? = null,
    val provider: String = "Spotube",
    val providerId: String = "spotube",
    val sourceUrl: String? = null,
    val isOfflineCached: Boolean = false,
    val isPreviewOnly: Boolean = false,
    val isLive: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("durationText", durationText)
        put("streamUrl", streamUrl)
        put("artworkUrl", artworkUrl ?: "")
        put("provider", provider)
        put("providerId", providerId)
        put("sourceUrl", sourceUrl ?: "")
        put("isOfflineCached", isOfflineCached)
        put("isPreviewOnly", isPreviewOnly)
        put("isLive", isLive)
    }

    companion object {
        fun fromJson(obj: JSONObject): TrackItem = TrackItem(
            id = obj.optString("id", obj.optString("title", "track")),
            title = obj.optString("title", "Untitled"),
            artist = obj.optString("artist", "Unknown artist"),
            album = obj.optString("album", ""),
            durationText = obj.optString("durationText", "--:--"),
            streamUrl = obj.optString("streamUrl", ""),
            artworkUrl = obj.optString("artworkUrl", "").ifBlank { null },
            provider = obj.optString("provider", "Spotube"),
            providerId = obj.optString("providerId", "spotube"),
            sourceUrl = obj.optString("sourceUrl", "").ifBlank { null },
            isOfflineCached = obj.optBoolean("isOfflineCached", false),
            isPreviewOnly = obj.optBoolean("isPreviewOnly", false),
            isLive = obj.optBoolean("isLive", false)
        )
    }
}

enum class PlaylistSourceMode(val id: String, val label: String, val description: String) {
    YOUTUBE_MUSIC("youtube_music", "YouTube Music", "Official single songs & albums from YouTube Music"),
    OPEN_AUDIO("open_audio", "Open Audio", "Full-length open streams (Audius, Archive, MusicBrainz)"),
    HYBRID("hybrid", "Hybrid", "YouTube Music first with open-audio backup");

    companion object {
        fun fromId(id: String?): PlaylistSourceMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: YOUTUBE_MUSIC
    }
}

data class PlaylistCustomization(
    val playlistKey: String,
    val customName: String = "",
    val customSubtitle: String = "",
    val customMood: String = "",
    val customQuery: String = "",
    val sourceMode: PlaylistSourceMode = PlaylistSourceMode.YOUTUBE_MUSIC,
    val customTracks: List<UnifiedSearchEntry> = emptyList(),
    val hasCustomTrackList: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("playlistKey", playlistKey)
        put("customName", customName)
        put("customSubtitle", customSubtitle)
        put("customMood", customMood)
        put("customQuery", customQuery)
        put("sourceMode", sourceMode.id)
        put("hasCustomTrackList", hasCustomTrackList)
        val arr = JSONArray()
        customTracks.take(50).forEach { entry ->
            when (entry) {
                is UnifiedSearchEntry.Video -> arr.put(JSONObject().apply {
                    put("kind", "video")
                    put("video", entry.video.toJson())
                })
                is UnifiedSearchEntry.Audio -> arr.put(JSONObject().apply {
                    put("kind", "audio")
                    put("track", entry.track.toJson())
                })
            }
        }
        put("customTracks", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): PlaylistCustomization? {
            val key = obj.optString("playlistKey", "").trim()
            if (key.isBlank()) return null
            val arr = obj.optJSONArray("customTracks")
            val parsedTracks = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        when (item.optString("kind")) {
                            "video" -> item.optJSONObject("video")?.let { vj ->
                                val yt = YouTubeItem.fromJson(vj)
                                if (yt.videoId.isNotBlank()) add(UnifiedSearchEntry.Video(yt))
                            }
                            "audio" -> item.optJSONObject("track")?.let { tj ->
                                add(UnifiedSearchEntry.Audio(TrackItem.fromJson(tj)))
                            }
                        }
                    }
                }
            }
            return PlaylistCustomization(
                playlistKey = key,
                customName = obj.optString("customName", ""),
                customSubtitle = obj.optString("customSubtitle", ""),
                customMood = obj.optString("customMood", ""),
                customQuery = obj.optString("customQuery", ""),
                sourceMode = PlaylistSourceMode.fromId(obj.optString("sourceMode", "")),
                customTracks = parsedTracks,
                hasCustomTrackList = obj.optBoolean("hasCustomTrackList", parsedTracks.isNotEmpty())
            )
        }
    }
}

data class LocalMusicFolder(
    val treeUri: String,
    val displayName: String,
    val trackCount: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("treeUri", treeUri)
        put("displayName", displayName)
        put("trackCount", trackCount)
    }

    companion object {
        fun fromJson(obj: JSONObject): LocalMusicFolder? {
            val uri = obj.optString("treeUri", "").trim()
            if (uri.isBlank()) return null
            val label = obj.optString("displayName", "").trim().ifBlank { "Music folder" }
            return LocalMusicFolder(
                treeUri = uri,
                displayName = label,
                trackCount = obj.optInt("trackCount", 0).coerceAtLeast(0)
            )
        }
    }
}

data class PlaylistMix(
    val id: String,
    val name: String,
    val subtitle: String,
    val query: String,
    val badge: String,
    val style: String = "",
    val seedQueries: List<String> = listOf(query)
)

data class SavedPlaylist(
    val id: String,
    val name: String,
    val query: String,
    val mood: String
) {
    fun toPlaylistMix(): PlaylistMix = PlaylistMix(
        id = id,
        name = name,
        subtitle = mood.ifBlank { "Your playlist" },
        query = query.ifBlank { name },
        badge = mood.ifBlank { "YOUR MIX" }.uppercase().take(16)
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("query", query)
        put("mood", mood)
    }

    companion object {
        fun fromJson(obj: JSONObject): SavedPlaylist = SavedPlaylist(
            id = obj.optString("id"),
            name = obj.optString("name"),
            query = obj.optString("query"),
            mood = obj.optString("mood")
        )
    }
}

data class YouTubeItem(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val duration: String,
    val thumbnailUrl: String,
    val sourceUrl: String,
    val isEmbedRestricted: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("videoId", videoId)
        put("title", title)
        put("channelTitle", channelTitle)
        put("duration", duration)
        put("thumbnailUrl", thumbnailUrl)
        put("sourceUrl", sourceUrl)
        put("isEmbedRestricted", isEmbedRestricted)
    }

    companion object {
        fun fromJson(obj: JSONObject): YouTubeItem = YouTubeItem(
            videoId = obj.optString("videoId", ""),
            title = obj.optString("title", "YouTube"),
            channelTitle = obj.optString("channelTitle", "YouTube"),
            duration = obj.optString("duration", "Video"),
            thumbnailUrl = obj.optString("thumbnailUrl", ""),
            sourceUrl = obj.optString("sourceUrl", ""),
            isEmbedRestricted = obj.optBoolean("isEmbedRestricted", false)
        )
    }
}

data class RegionPreset(
    val id: String,
    val label: String,
    val storeCode: String,
    val styles: List<String>,
    val defaultStyles: List<String>,
    val playlists: List<PlaylistMix>,
    val showcaseTracks: List<TrackItem>
)

data class PlaybackSnapshot(
    val playlistId: String = "",
    val playlistName: String = "",
    val queue: List<TrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0L
)

enum class LowkeyRepeatMode(val wireValue: String) {
    OFF("off"),
    ALL("all"),
    ONE("one");

    fun next(): LowkeyRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    companion object {
        fun fromJson(obj: JSONObject): LowkeyRepeatMode {
            val raw = obj.optString("repeatMode", "").lowercase()
            return when (raw) {
                "all" -> ALL
                "one" -> ONE
                "off" -> OFF
                else -> if (obj.optBoolean("repeatEnabled", false)) ONE else OFF
            }
        }
    }
}

data class UnifiedPlaybackSnapshot(
    val playlistId: String = "",
    val playlistName: String = "",
    val entries: List<UnifiedSearchEntry> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: LowkeyRepeatMode = LowkeyRepeatMode.OFF
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("playlistId", playlistId)
        put("playlistName", playlistName)
        put("currentIndex", currentIndex)
        put("positionMs", positionMs.coerceAtLeast(0L))
        put("shuffleEnabled", shuffleEnabled)
        put("repeatMode", repeatMode.wireValue)
        put("repeatEnabled", repeatMode != LowkeyRepeatMode.OFF)
        val arr = JSONArray()
        entries.take(50).forEach { entry ->
            when (entry) {
                is UnifiedSearchEntry.Audio -> arr.put(
                    JSONObject().apply {
                        put("kind", "audio")
                        put("track", entry.track.toJson())
                    }
                )
                is UnifiedSearchEntry.Video -> arr.put(
                    JSONObject().apply {
                        put("kind", "video")
                        put("video", entry.video.toJson())
                    }
                )
            }
        }
        put("entries", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): UnifiedPlaybackSnapshot? {
            val arr = obj.optJSONArray("entries") ?: return null
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    when (item.optString("kind")) {
                        "video" -> item.optJSONObject("video")?.let { vj ->
                            val yt = YouTubeItem.fromJson(vj)
                            if (yt.videoId.isNotBlank()) add(UnifiedSearchEntry.Video(yt))
                        }
                        "audio" -> item.optJSONObject("track")?.let { tj ->
                            add(UnifiedSearchEntry.Audio(TrackItem.fromJson(tj)))
                        }
                    }
                }
            }
            if (parsed.isEmpty()) return null
            return UnifiedPlaybackSnapshot(
                playlistId = obj.optString("playlistId", ""),
                playlistName = obj.optString("playlistName", "Saved Queue"),
                entries = parsed,
                currentIndex = obj.optInt("currentIndex", 0).coerceIn(0, parsed.lastIndex),
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                shuffleEnabled = obj.optBoolean("shuffleEnabled", false),
                repeatMode = LowkeyRepeatMode.fromJson(obj)
            )
        }
    }
}

object RegionCatalog {
    val presets: List<RegionPreset> = listOf(
        RegionPreset(
            id = "global",
            label = "Global",
            storeCode = "",
            styles = emptyList(),
            defaultStyles = emptyList(),
            playlists = listOf(
                PlaylistMix("g-slow", "Slow mornings", "Global · Calm & Acoustic", "slow morning acoustic", "SUNDAY MIX"),
                PlaylistMix("g-road", "The long way home", "Global · Road Trip", "indie road trip chill", "TAKE YOUR TIME"),
                PlaylistMix("g-love", "Little love notes", "Global · Soft Folk", "acoustic love songs", "FOR THE FEELING"),
                PlaylistMix("g-night", "After hours", "Global · Late Night", "after hours chillhop", "AFTER HOURS")
            ),
            showcaseTracks = emptyList()
        ),
        RegionPreset(
            id = "IN",
            label = "India",
            storeCode = "IN",
            styles = listOf("Bollywood", "Tollywood", "Bhojpuri", "Punjabi", "Kollywood", "Hindi Indie"),
            defaultStyles = listOf("Bollywood", "Tollywood", "Bhojpuri"),
            playlists = listOf(
                PlaylistMix("in-bolly-lofi", "Bollywood Lofi", "India · Chill", "bollywood hindi lofi", "BOLLYWOOD LOFI", "Bollywood"),
                PlaylistMix("in-bolly-love", "Bollywood Romance", "India · Romantic", "bollywood hindi romantic", "BOLLYWOOD LOVE", "Bollywood"),
                PlaylistMix("in-tolly", "Tollywood Hits", "South India · Telugu", "tollywood telugu hits", "TOLLYWOOD", "Tollywood"),
                PlaylistMix("in-bhoj", "Bhojpuri Vibes", "India · Regional", "bhojpuri hits", "BHOJPURI", "Bhojpuri"),
                PlaylistMix("in-punj", "Punjabi & Indi-Pop", "North India · Beats", "punjabi hindi hits", "PUNJABI", "Punjabi"),
                PlaylistMix("in-indie", "Hindi Indie & Sufi", "India · Acoustic", "hindi indie unplugged", "HINDI INDIE", "Hindi Indie")
            ),
            showcaseTracks = emptyList()
        ),
        RegionPreset(
            id = "US",
            label = "United States",
            storeCode = "US",
            styles = listOf("Pop & R&B", "Hip-Hop", "Indie Rock", "Country", "US Lo-Fi"),
            defaultStyles = listOf("Pop & R&B", "Indie Rock"),
            playlists = listOf(
                PlaylistMix("us-indie", "US Indie Mornings", "United States · Indie", "us indie rock morning", "US INDIE", "Indie Rock"),
                PlaylistMix("us-rnb", "American R&B & Soul", "United States · Soul", "american r&b soul", "US R&B", "Pop & R&B"),
                PlaylistMix("us-hiphop", "US Hip-Hop & Rap", "United States · Beats", "american hip hop rap", "US HIP-HOP", "Hip-Hop"),
                PlaylistMix("us-lofi", "West Coast Lo-Fi", "United States · Chill", "west coast lofi beats", "WEST COAST", "US Lo-Fi")
            ),
            showcaseTracks = emptyList()
        ),
        RegionPreset(
            id = "GB",
            label = "United Kingdom",
            storeCode = "GB",
            styles = listOf("UK Indie", "Britpop", "UK Garage", "London Lo-Fi"),
            defaultStyles = listOf("UK Indie", "UK Garage"),
            playlists = listOf(
                PlaylistMix("gb-lofi", "London Rainy Lo-Fi", "UK · Chill", "uk chillhop lofi", "LONDON LOFI", "London Lo-Fi"),
                PlaylistMix("gb-britpop", "Britpop Guitars", "UK · Anthem", "britpop british rock", "BRITPOP", "Britpop"),
                PlaylistMix("gb-garage", "UK Garage & Two-Step", "UK · Beats", "uk garage electronic", "UK GARAGE", "UK Garage"),
                PlaylistMix("gb-indie", "British Acoustic", "UK · Indie", "british indie acoustic", "UK INDIE", "UK Indie")
            ),
            showcaseTracks = emptyList()
        ),
        RegionPreset(
            id = "KR",
            label = "South Korea",
            storeCode = "KR",
            styles = listOf("K-Pop", "K-R&B", "K-Indie", "K-Drama OST"),
            defaultStyles = listOf("K-Pop", "K-R&B"),
            playlists = listOf(
                PlaylistMix("kr-rnb", "Seoul Midnight K-R&B", "South Korea · Night", "korean r&b chill", "SEOUL K-R&B", "K-R&B"),
                PlaylistMix("kr-pop", "K-Pop Rotation", "South Korea · Pop", "korean kpop hits", "K-POP", "K-Pop"),
                PlaylistMix("kr-ost", "K-Drama OST Ballads", "South Korea · Romantic", "kdrama ost ballad", "K-DRAMA OST", "K-Drama OST"),
                PlaylistMix("kr-indie", "K-Indie & Acoustic", "South Korea · Indie", "korean indie acoustic", "K-INDIE", "K-Indie")
            ),
            showcaseTracks = emptyList()
        ),
        RegionPreset(
            id = "JP",
            label = "Japan",
            storeCode = "JP",
            styles = listOf("J-Pop", "City Pop", "Anime Lo-Fi", "Japanese Indie"),
            defaultStyles = listOf("City Pop", "Anime Lo-Fi"),
            playlists = listOf(
                PlaylistMix("jp-city", "Tokyo City Pop", "Japan · Groove", "japanese city pop", "CITY POP", "City Pop"),
                PlaylistMix("jp-anime", "Anime Study Lo-Fi", "Japan · Focus", "anime lofi japanese chill", "ANIME LOFI", "Anime Lo-Fi"),
                PlaylistMix("jp-jpop", "J-Pop Wave", "Japan · Pop", "japanese jpop hits", "J-POP", "J-Pop"),
                PlaylistMix("jp-indie", "Shimokita Indie", "Japan · Indie", "japanese indie rock", "J-INDIE", "Japanese Indie")
            ),
            showcaseTracks = emptyList()
        ),
        RegionPreset(
            id = "LATAM",
            label = "Latin America",
            storeCode = "MX",
            styles = listOf("Latin Pop", "Reggaeton", "Bossa Nova", "Latin Rock"),
            defaultStyles = listOf("Latin Pop", "Bossa Nova"),
            playlists = listOf(
                PlaylistMix("la-bossa", "Rio Bossa Mornings", "LatAm · Acoustic", "bossa nova brazilian chill", "BOSSA NOVA", "Bossa Nova"),
                PlaylistMix("la-pop", "Latin Pop Romántico", "LatAm · Romantic", "latin pop romantic", "LATIN POP", "Latin Pop"),
                PlaylistMix("la-urbano", "Reggaeton & Urbano", "LatAm · Urbano", "reggaeton urbano latino", "URBANO", "Reggaeton"),
                PlaylistMix("la-rock", "Rock en Español", "LatAm · Rock", "rock en espanol", "ROCK LATINO", "Latin Rock")
            ),
            showcaseTracks = emptyList()
        )
    )

    fun byId(id: String?): RegionPreset =
        presets.firstOrNull { it.id == id } ?: presets.first()

    fun buildRegionPlaylists(
        preset: RegionPreset,
        selectedStyles: List<String>,
        era: EraStyle
    ): List<PlaylistMix> {
        val activeStyles = if (selectedStyles.isNotEmpty()) selectedStyles else preset.defaultStyles
        val baseList = if (preset.id == "global" || activeStyles.isEmpty()) {
            preset.playlists
        } else {
            val matched = preset.playlists.filter { it.style.isBlank() || activeStyles.contains(it.style) }
            if (matched.isNotEmpty()) matched else preset.playlists
        }

        val eraPrefix = when (era) {
            EraStyle.NINETIES -> "90s"
            EraStyle.TWO_THOUSANDS -> "2000s"
            EraStyle.MODERN -> "Latest"
            EraStyle.ALL -> ""
        }

        val adapted = baseList.map { mix ->
            val cleanName = mix.name.replace(Regex("^(90s|2000s|latest|modern)\\s+", RegexOption.IGNORE_CASE), "")
            val cleanQuery = mix.query.replace(Regex("\\b(90s|2000s|latest|modern)\\b", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            val finalName = if (eraPrefix.isNotEmpty()) "$eraPrefix $cleanName" else mix.name
            val finalQuery = if (era.seedWord.isNotEmpty()) "${era.seedWord} $cleanQuery" else cleanQuery
            val finalSubtitle = if (era != EraStyle.ALL) "${preset.label} · ${era.label}" else mix.subtitle
            mix.copy(
                id = "${mix.id}-${era.id}",
                name = finalName,
                subtitle = finalSubtitle,
                query = finalQuery,
                seedQueries = listOf(finalQuery)
            )
        }.toMutableList()

        // Ensure at least 4 cards strictly inside selected styles & era when fewer styles were picked.
        val flavors = listOf("Classics" to "hits", "Lofi Chill" to "lofi chill", "Romance" to "romantic acoustic", "Favorites" to "top songs")
        var idx = 0
        while (preset.id != "global" && adapted.size < 4 && activeStyles.isNotEmpty() && idx < 8) {
            val style = activeStyles[idx % activeStyles.size]
            val (tag, hint) = flavors[idx % flavors.size]
            idx++
            val name = listOf(eraPrefix, style, tag).filter { it.isNotEmpty() }.joinToString(" ")
            if (adapted.any { it.name.equals(name, ignoreCase = true) }) continue
            val query = listOf(era.seedWord, style.lowercase(), hint).filter { it.isNotEmpty() }.joinToString(" ")
            adapted.add(
                PlaylistMix(
                    id = "gen-${preset.id.lowercase()}-${era.id}-$idx",
                    name = name,
                    subtitle = "${preset.label} · ${if (era != EraStyle.ALL) era.label else style}",
                    query = query,
                    badge = style.uppercase().take(14),
                    style = style,
                    seedQueries = listOf(query)
                )
            )
        }
        return adapted.take(6)
    }
}

object SearchTasteCatalog {
    const val SEARCH_MIX_ID = "search-based-for-you"

    private data class GenreRule(
        val label: String,
        val seed: String,
        val pattern: Regex
    )

    private val genreRules = listOf(
        GenreRule("Bollywood", "hindi bollywood hit songs", Regex("\\b(hindi|bollywood|arijit|pritam|kesariya|tum|tera|ishq|dil|shreya|atif|jubin|armaan|sufi|tseries|kk|sonu)\\b", RegexOption.IGNORE_CASE)),
        GenreRule("Punjabi", "punjabi romantic hit songs", Regex("\\b(punjabi|galsun|gal sun|jass|manak|diljit|sidhu|moosewala|ap dhillon|karan aujla|shubh|gurinder|bhangra)\\b", RegexOption.IGNORE_CASE)),
        GenreRule("Tollywood", "telugu tollywood hit songs", Regex("\\b(telugu|tollywood|anirudh|sid sriram|dsp|thaman|pushpa|rrr|baahubali|tamil|kollywood)\\b", RegexOption.IGNORE_CASE)),
        GenreRule("K-Pop", "kpop hit songs", Regex("\\b(kpop|k-pop|bts|dynamite|blackpink|jungkook|newjeans|stray kids|twice|ive|seventeen)\\b", RegexOption.IGNORE_CASE)),
        GenreRule("Pop Hits", "pop hit songs", Regex("\\b(taylor|swift|ed sheeran|weeknd|dua lipa|ariana|billie|shawn|justin|coldplay|shape of you|blank space|pop)\\b", RegexOption.IGNORE_CASE)),
        GenreRule("Hip-Hop", "hip hop rap songs", Regex("\\b(rap|hip hop|hiphop|drake|kendrick|eminem|travis|kanye|divine|raftaar|krsna|badshah)\\b", RegexOption.IGNORE_CASE)),
        GenreRule("Lo-Fi", "lofi chill single tracks", Regex("\\b(lofi|lo-fi|chill|sukoon|reverb|slowed|study|night|ambient)\\b", RegexOption.IGNORE_CASE)),
        GenreRule("Romantic", "romantic love songs", Regex("\\b(love|romantic|heart|pyaar|mohabbat|ballad|acoustic|sad)\\b", RegexOption.IGNORE_CASE))
    )

    private fun normalizeSearchTopic(raw: String): String =
        raw.lowercase()
            .replace(Regex("\\b(official|audio|video|lyrics|full|song|songs|music|hd|4k|track|tracks)\\b"), " ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun buildSearchRecommendationMix(
        recentSearches: List<String>,
        region: RegionPreset
    ): PlaylistMix? {
        val cleaned = recentSearches
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length >= 2 }
            .distinctBy { normalizeSearchTopic(it).ifBlank { it.lowercase() } }
        if (cleaned.isEmpty()) return null

        val matchedRule = genreRules
            .map { rule ->
                var weightedScore = 0
                cleaned.take(6).forEachIndexed { idx, term ->
                    val recencyWeight = maxOf(1, 5 - idx)
                    val hits = rule.pattern.findAll(term).count()
                    weightedScore += hits * recencyWeight
                }
                rule to weightedScore
            }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first

        val genreLabel = matchedRule?.label
            ?: region.defaultStyles.firstOrNull()
            ?: "Your Vibe"
        val genreSeed = matchedRule?.seed
            ?: if (region.id != "global") "${region.label.lowercase()} ${genreLabel.lowercase()} single songs" else "${cleaned.first()} similar songs"

        val seeds = mutableListOf<String>()
        val seenSeeds = mutableSetOf<String>()
        fun addSeed(raw: String) {
            val cleanSeed = raw.trim().replace(Regex("\\s+"), " ")
            if (cleanSeed.length >= 2 && seenSeeds.add(cleanSeed.lowercase())) {
                seeds.add(cleanSeed)
            }
        }

        cleaned.take(2).forEach { q ->
            val singleTerm = q.replace(Regex("\\b(full album|jukebox|nonstop|non-stop|30 min|40 min|1 hour|playlist)\\b", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .ifBlank { q }
            addSeed(singleTerm)
        }
        addSeed("trending $genreSeed")
        addSeed("best ${genreLabel.lowercase()} romantic hit songs")
        if (seeds.size < 4) {
            addSeed("${cleaned.first()} similar artist songs")
        }

        val summaryTerms = cleaned.take(3).joinToString(", ")
        return PlaylistMix(
            id = SEARCH_MIX_ID,
            name = "For Your Searches · $genreLabel",
            subtitle = "From: $summaryTerms · $genreLabel YouTube picks",
            query = seeds.first(),
            badge = "YOUR SEARCHES",
            style = genreLabel,
            seedQueries = seeds.take(4)
        )
    }
}

fun JSONArray.toStringList(): List<String> = buildList {
    for (i in 0 until length()) {
        val v = optString(i)
        if (v.isNotBlank()) add(v)
    }
}

enum class GreetingMode {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT
}

data class GreetingSlot(
    val mode: GreetingMode,
    val period: String,
    val icon: String,
    val eyebrow: String,
    val subtitle: String,
    val formattedDateTime: String = ""
) {
    val isNightVibes: Boolean
        get() = mode == GreetingMode.NIGHT
}

/**
 * Strict local-clock greeting resolver using the user's phone time:
 * - 04:00 AM – 11:59 AM (hour 4..11)  -> Good Morning
 * - 12:00 PM – 03:59 PM (hour 12..15) -> Good Afternoon
 * - 04:00 PM – 09:59 PM (hour 16..21) -> Good Evening
 * - 10:00 PM – 03:59 AM (hour 22..23, 0..3) -> Night Vibes
 */
object GreetingSchedule {
    const val DEFAULT_PROFILE_NAME: String = "Jamie"

    fun resolve(calendar: Calendar = Calendar.getInstance()): GreetingSlot {
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val dateLabel = SimpleDateFormat("EEEE, MMMM d · h:mm a", Locale.getDefault())
            .format(calendar.time)
            .uppercase(Locale.getDefault())
        return resolveForHour(hour, dateLabel)
    }

    fun resolveForHour(hourOfDay: Int, formattedDateTime: String = ""): GreetingSlot {
        val hour = ((hourOfDay % 24) + 24) % 24
        return when {
            hour in 4..11 -> GreetingSlot(
                mode = GreetingMode.MORNING,
                period = "Good Morning",
                icon = "✳",
                eyebrow = "YOUR MORNING MIX",
                subtitle = "Ease into the day with warm sounds and nowhere to be.",
                formattedDateTime = formattedDateTime
            )
            hour in 12..15 -> GreetingSlot(
                mode = GreetingMode.AFTERNOON,
                period = "Good Afternoon",
                icon = "☀",
                eyebrow = "YOUR AFTERNOON MIX",
                subtitle = "Keep the day moving with steady rhythms and favorites.",
                formattedDateTime = formattedDateTime
            )
            hour in 16..21 -> GreetingSlot(
                mode = GreetingMode.EVENING,
                period = "Good Evening",
                icon = "✦",
                eyebrow = "YOUR EVENING MIX",
                subtitle = "Slow the pace down as the evening settles in.",
                formattedDateTime = formattedDateTime
            )
            else -> GreetingSlot(
                mode = GreetingMode.NIGHT,
                period = "Night Vibes",
                icon = "☾",
                eyebrow = "NIGHT VIBES · 10:00 PM – 4:00 AM",
                subtitle = "Quiet hours, low lights, and late-night tracks tuned for you.",
                formattedDateTime = formattedDateTime
            )
        }
    }
}

enum class TutorialDestination(val badgeLabel: String) {
    HOME("HOME"),
    SEARCH("SEARCH"),
    LIBRARY("LIBRARY"),
    LOCAL("LOCAL"),
    PLAYER("PLAYER & GESTURES"),
    SETTINGS("SETTINGS & SHIELD")
}

data class AppTutorialStep(
    val id: String,
    val destination: TutorialDestination,
    val title: String,
    val subtitle: String,
    val highlights: List<String>
)

object AppTutorialCatalog {
    val steps: List<AppTutorialStep> = listOf(
        AppTutorialStep(
            id = "home",
            destination = TutorialDestination.HOME,
            title = "Welcome to Lowkey",
            subtitle = "Your ad-light music player combining YouTube & open-audio catalogs.",
            highlights = listOf(
                "Time-aware greeting & playlists tailored to your region and era, with a compact top-bar search icon (v1.4.1).",
                "For Your Searches builds a single-song playlist automatically from what you search.",
                "Long-press any playlist card anytime to reveal the quick delete (×) option."
            )
        ),
        AppTutorialStep(
            id = "search",
            destination = TutorialDestination.SEARCH,
            title = "Unified Search & Inline Voice",
            subtitle = "Find full tracks by typing or voice across YouTube, Spotube, and open audio.",
            highlights = listOf(
                "Tap the mic inside the search bar for popup-free inline voice search with live “Listening…” and instant typing fallback on errors (v1.4.1).",
                "Use the platform dropdown (YouTube & Spotube first) — cluttered Discover, Catalog & Podcasts feeds are removed (v1.4.0).",
                "Keep Restriction-free ON for uninterrupted in-player streaming, or turn it OFF to open blocked tracks in Shield Browser."
            )
        ),
        AppTutorialStep(
            id = "library",
            destination = TutorialDestination.LIBRARY,
            title = "Library & Editable Mixes",
            subtitle = "Create and customize YouTube Music or open-audio playlists with live 2×2 collages.",
            highlights = listOf(
                "Tap + New Playlist to create custom mixes by mood, artist query, or YouTube Music source mode (v1.4.0).",
                "Edit saved playlists anytime to rename them, change moods, or update the tracks inside.",
                "Add direct HTTPS artist audio links to stream cleanly inside the shared queue."
            )
        ),
        AppTutorialStep(
            id = "local",
            destination = TutorialDestination.LOCAL,
            title = "Local Folders & Offline Playback",
            subtitle = "Link whole music folders and keep favorites ready offline.",
            highlights = listOf(
                "Tap Add folder to link a music folder from your phone storage and fetch audio tracks automatically (v1.4.0).",
                "Download eligible open-audio tracks directly into Local for offline listening.",
                "Pick individual audio files anytime and mix them into any play queue."
            )
        ),
        AppTutorialStep(
            id = "player",
            destination = TutorialDestination.PLAYER,
            title = "Zero-Gap Player, Queue & Gestures",
            subtitle = "Smooth crossfades, Repeat All playback, wobble-free volume, and live queue editing.",
            highlights = listOf(
                "Enjoy smooth track-to-track crossfades, reliable Repeat All transitions, and a steady volume slider with tabular percentages (v1.4.1).",
                "Drag the = handle to reorder songs, tap × to remove, rename your queue, or tap + Add inside the player (v1.4.0).",
                "Swipe up/down to expand or minimize, toggle Video vs. Album Art focus, and keep playing in the background with saved queue state."
            )
        ),
        AppTutorialStep(
            id = "settings",
            destination = TutorialDestination.SETTINGS,
            title = "Audio EQ, Shield & Storage",
            subtitle = "Tune sound quality, privacy shields, themes, updates, and cache cleanup.",
            highlights = listOf(
                "Open Audio Quality & EQ for Balanced, Warm Bass, Vocal Clear, or Flat profiles with anti-distortion headroom, plus Prefer Open-Audio Gapless Engine (v1.4.0).",
                "Storage & cache auto-deletes downloaded update APKs after install (keeping playlists & offline songs safe) and includes a one-tap Clear button (v1.4.1).",
                "Lowkey Shield runs 5 privacy layers alongside 6 dark & light themes, GitHub App Updates, and Replay Tutorial in your Profile card."
            )
        )
    )
}
