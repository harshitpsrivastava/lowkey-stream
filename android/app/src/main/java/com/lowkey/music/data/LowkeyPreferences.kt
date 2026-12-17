package com.lowkey.music.data

import android.content.Context
import com.lowkey.music.model.EraStyle
import com.lowkey.music.model.PlaybackSnapshot
import com.lowkey.music.model.RegionCatalog
import com.lowkey.music.model.SearchPlatformId
import com.lowkey.music.model.TrackItem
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
}
