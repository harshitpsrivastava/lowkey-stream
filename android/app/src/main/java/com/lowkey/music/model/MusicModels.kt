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
    SPOTUBE("spotube", "Spotube", "Hybrid open-provider audio stream aggregator"),
    AUDIUS("audius", "Audius", "Full-length decentralized audio & mixes"),
    ARCHIVE("archive", "Internet Archive", "Public domain & open live recordings"),
    RADIO("radio", "Open Radio", "24/7 live internet radio stations"),
    PODCASTS("podcasts", "Open Podcasts", "Full-length podcast & ambient episodes"),
    MUSICBRAINZ("musicbrainz", "MusicBrainz", "Open encyclopedia song & release catalog"),
    CATALOG("catalog", "Music Catalog", "Song metadata & 30-second previews"),
    YOUTUBE("youtube", "YouTube", "Restriction-free verified YouTube search");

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
        SearchPlatformFilterOption("spotube", "Spotube (All open)"),
        SearchPlatformFilterOption("audius", "Audius"),
        SearchPlatformFilterOption("archive", "Internet Archive"),
        SearchPlatformFilterOption("radio", "Open Radio"),
        SearchPlatformFilterOption("podcasts", "Open Podcasts"),
        SearchPlatformFilterOption("musicbrainz", "MusicBrainz"),
        SearchPlatformFilterOption("catalog", "Music Catalog"),
        SearchPlatformFilterOption("youtube", "YouTube"),
        SearchPlatformFilterOption("local", "Local library")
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
)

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
