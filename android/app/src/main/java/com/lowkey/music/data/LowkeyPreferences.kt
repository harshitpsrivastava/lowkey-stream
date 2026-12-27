package com.lowkey.music.data

import android.content.Context
import com.lowkey.music.adblock.ShieldConfig
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.PlaybackSnapshot
import com.lowkey.music.model.RegionCatalog
import com.lowkey.music.model.SavedPlaylist
import com.lowkey.music.model.SearchPlatformId
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.UnifiedPlaybackSnapshot
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.toStringList
import org.json.JSONArray
import org.json.JSONObject

class LowkeyPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("lowkey_native_prefs", Context.MODE_PRIVATE)

    var usePcServer: Boolean
        get() = prefs.getBoolean("use_pc_server", false)
        set(value) {
            prefs.edit().putBoolean("use_pc_server", value).apply()
        }

    var serverBaseUrl: String
        get() = prefs.getString("server_base_url", "http://10.0.2.2:8000") ?: "http://10.0.2.2:8000"
        set(value) {
            prefs.edit().putString("server_base_url", value.trim().trimEnd('/')).apply()
        }

    var profileName: String
        get() = (prefs.getString("profile_name", "") ?: "").trim()
        set(value) {
            val clean = value.replace(Regex("\\s+"), " ").trim().take(32)
            prefs.edit().putString("profile_name", clean).apply()
        }

    var profilePrompted: Boolean
        get() = prefs.getBoolean("profile_prompted", false)
        set(value) {
            prefs.edit().putBoolean("profile_prompted", value).apply()
        }

    var tutorialCompleted: Boolean
        get() = prefs.getBoolean("tutorial_completed", false)
        set(value) {
            prefs.edit().putBoolean("tutorial_completed", value).apply()
        }

    var locationId: String
        get() = prefs.getString("location_id", "IN") ?: "IN"
        set(value) {
            prefs.edit().putString("location_id", value).apply()
        }

    var eraStyle: EraStyle
        get() = EraStyle.fromId(prefs.getString("era_style", "2000s"))
        set(value) {
            prefs.edit().putString("era_style", value.id).apply()
        }

    var regionalStyles: List<String>
        get() {
            val raw = prefs.getString("regional_styles", null) ?: return RegionCatalog.byId(locationId).defaultStyles
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }.getOrDefault(RegionCatalog.byId(locationId).defaultStyles)
        }
        set(value) {
            prefs.edit().putString("regional_styles", JSONArray(value).toString()).apply()
        }

    var volume: Float
        get() = prefs.getFloat("player_volume", 0.85f).coerceIn(0f, 1f)
        set(value) {
            prefs.edit().putFloat("player_volume", value.coerceIn(0f, 1f)).apply()
        }

    fun savePlaybackSnapshot(snapshot: PlaybackSnapshot) {
        val queueArr = JSONArray().apply {
            snapshot.queue.take(50).forEach { put(it.toJson()) }
        }
        val payload = JSONObject().apply {
            put("playlistId", snapshot.playlistId)
            put("playlistName", snapshot.playlistName)
            put("currentIndex", snapshot.currentIndex)
            put("positionMs", snapshot.positionMs.coerceAtLeast(0L))
            put("queue", queueArr)
        }
        prefs.edit().putString("playback_snapshot", payload.toString()).apply()
    }

    fun loadPlaybackSnapshot(): PlaybackSnapshot? {
        val raw = prefs.getString("playback_snapshot", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("queue") ?: JSONArray()
            val tracks = buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(TrackItem.fromJson(it)) }
                }
            }
            if (tracks.isEmpty()) return null
            PlaybackSnapshot(
                playlistId = obj.optString("playlistId", ""),
                playlistName = obj.optString("playlistName", "Saved Queue"),
                queue = tracks,
                currentIndex = obj.optInt("currentIndex", 0).coerceIn(0, tracks.lastIndex),
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L)
            )
        }.getOrNull()
    }

    fun saveUnifiedPlaybackSnapshot(snapshot: UnifiedPlaybackSnapshot?) {
        if (snapshot == null || snapshot.entries.isEmpty()) {
            prefs.edit().remove("unified_playback_snapshot").remove("playback_snapshot").apply()
            return
        }
        prefs.edit().putString("unified_playback_snapshot", snapshot.toJson().toString()).apply()
    }

    fun loadUnifiedPlaybackSnapshot(): UnifiedPlaybackSnapshot? {
        val raw = prefs.getString("unified_playback_snapshot", null)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching { UnifiedPlaybackSnapshot.fromJson(JSONObject(raw)) }.getOrNull()
            if (parsed != null) return parsed
        }
        val legacy = loadPlaybackSnapshot() ?: return null
        return UnifiedPlaybackSnapshot(
            playlistId = legacy.playlistId,
            playlistName = legacy.playlistName,
            entries = legacy.queue.map { UnifiedSearchEntry.Audio(it) },
            currentIndex = legacy.currentIndex,
            positionMs = legacy.positionMs
        )
    }

    fun updateUnifiedSnapshotPosition(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        val raw = prefs.getString("unified_playback_snapshot", null) ?: return
        runCatching {
            val obj = JSONObject(raw)
            obj.put("positionMs", clamped)
            prefs.edit().putString("unified_playback_snapshot", obj.toString()).apply()
        }
    }

    fun saveOfflineTracks(tracks: List<TrackItem>) {
        val arr = JSONArray().apply { tracks.forEach { put(it.toJson()) } }
        prefs.edit().putString("offline_tracks", arr.toString()).apply()
    }

    fun loadOfflineTracks(): List<TrackItem> {
        val raw = prefs.getString("offline_tracks", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(TrackItem.fromJson(it)) }
                }
            }
        }.getOrDefault(emptyList())
    }

    var enabledPlatformIds: Set<String>
        get() {
            val raw = prefs.getString("enabled_platform_ids", null) ?: return SearchPlatformId.defaultIds
            return runCatching {
                val arr = JSONArray(raw)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i)
                        if (id in SearchPlatformId.defaultIds) add(id)
                    }
                }
            }.getOrDefault(SearchPlatformId.defaultIds)
        }
        set(value) {
            prefs.edit().putString("enabled_platform_ids", JSONArray(value.toList()).toString()).apply()
        }

    var restrictionFreeOnly: Boolean
        get() = prefs.getBoolean("restriction_free_only", true)
        set(value) {
            prefs.edit().putBoolean("restriction_free_only", value).apply()
        }

    var showPreviewResults: Boolean
        get() = prefs.getBoolean("show_preview_results", true)
        set(value) {
            prefs.edit().putBoolean("show_preview_results", value).apply()
        }

    var youtubeVideoEnabled: Boolean
        get() = prefs.getBoolean("youtube_video_enabled", true)
        set(value) {
            prefs.edit().putBoolean("youtube_video_enabled", value).apply()
        }

    var appearanceThemeId: String
        get() = prefs.getString("appearance_theme_id", "dark") ?: "dark"
        set(value) {
            prefs.edit().putString("appearance_theme_id", value).apply()
        }

    var blockKnownTrackers: Boolean
        get() = prefs.getBoolean("block_known_trackers", true)
        set(value) {
            prefs.edit().putBoolean("block_known_trackers", value).apply()
        }

    var shieldBlockAds: Boolean
        get() = prefs.getBoolean("shield_block_ads", true)
        set(value) {
            prefs.edit().putBoolean("shield_block_ads", value).apply()
        }

    var shieldYouTubeScriptlets: Boolean
        get() = prefs.getBoolean("shield_youtube_scriptlets", true)
        set(value) {
            prefs.edit().putBoolean("shield_youtube_scriptlets", value).apply()
        }

    var shieldCosmeticHiding: Boolean
        get() = prefs.getBoolean("shield_cosmetic_hiding", true)
        set(value) {
            prefs.edit().putBoolean("shield_cosmetic_hiding", value).apply()
        }

    var shieldBlockThirdPartyCookies: Boolean
        get() = prefs.getBoolean("shield_block_third_party_cookies", true)
        set(value) {
            prefs.edit().putBoolean("shield_block_third_party_cookies", value).apply()
        }

    var shieldSkipSponsorSegments: Boolean
        get() = prefs.getBoolean("shield_skip_sponsor_segments", true)
        set(value) {
            prefs.edit().putBoolean("shield_skip_sponsor_segments", value).apply()
        }

    fun loadShieldConfig(): ShieldConfig = ShieldConfig(
        shieldsEnabled = blockKnownTrackers,
        blockTrackersAndAds = shieldBlockAds,
        youtubeScriptletsEnabled = shieldYouTubeScriptlets,
        cosmeticFilteringEnabled = shieldCosmeticHiding,
        blockThirdPartyCookies = shieldBlockThirdPartyCookies,
        skipSponsorSegments = shieldSkipSponsorSegments
    )

    fun loadSavedPlaylists(): List<SavedPlaylist> {
        val raw = prefs.getString("saved_playlists", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { obj ->
                        val playlist = SavedPlaylist.fromJson(obj)
                        if (playlist.id.isNotBlank() && playlist.name.isNotBlank()) add(playlist)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveSavedPlaylists(playlists: List<SavedPlaylist>) {
        val arr = JSONArray().apply {
            playlists.forEach { put(it.toJson()) }
        }
        prefs.edit().putString("saved_playlists", arr.toString()).apply()
    }

    fun loadLocalTracks(): List<TrackItem> {
        val raw = prefs.getString("local_tracks", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(TrackItem.fromJson(it)) }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveLocalTracks(tracks: List<TrackItem>) {
        val arr = JSONArray().apply { tracks.forEach { put(it.toJson()) } }
        prefs.edit().putString("local_tracks", arr.toString()).apply()
    }

    var recentSearches: List<String>
        get() {
            val raw = prefs.getString("recent_searches", null) ?: return emptyList()
            return runCatching { JSONArray(raw).toStringList().take(8) }.getOrDefault(emptyList())
        }
        set(value) {
            prefs.edit().putString("recent_searches", JSONArray(value.take(8)).toString()).apply()
        }

    var hiddenPlaylistNames: Set<String>
        get() {
            val raw = prefs.getString("hidden_playlist_names", null) ?: return emptySet()
            return runCatching {
                val arr = JSONArray(raw)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val name = arr.optString(i).trim().lowercase()
                        if (name.isNotBlank()) add(name)
                    }
                }
            }.getOrDefault(emptySet())
        }
        set(value) {
            prefs.edit().putString("hidden_playlist_names", JSONArray(value.toList()).toString()).apply()
        }

    fun loadPlaylistCollages(): Map<String, List<String>> {
        val raw = prefs.getString("playlist_collages", null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val urls = obj.optJSONArray(key)?.toStringList()
                        ?.map { it.trim() }
                        ?.filter { it.startsWith("https://") || it.startsWith("http://") }
                        ?.distinct()
                        ?.take(4)
                        .orEmpty()
                    if (key.isNotBlank() && urls.isNotEmpty()) {
                        put(key, urls)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun savePlaylistCollages(collages: Map<String, List<String>>) {
        val obj = JSONObject()
        collages.entries.toList().takeLast(40).forEach { (key, urls) ->
            val clean = urls
                .map { it.trim() }
                .filter { it.startsWith("https://") || it.startsWith("http://") }
                .distinct()
                .take(4)
            if (key.isNotBlank() && clean.isNotEmpty()) {
                obj.put(key, JSONArray(clean))
            }
        }
        prefs.edit().putString("playlist_collages", obj.toString()).apply()
    }
}
