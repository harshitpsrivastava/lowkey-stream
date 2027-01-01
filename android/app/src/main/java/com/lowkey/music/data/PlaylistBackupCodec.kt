package com.lowkey.music.data

import com.lowkey.music.model.PlaylistCustomization
import com.lowkey.music.model.SavedPlaylist
import org.json.JSONArray
import org.json.JSONObject

data class PlaylistBackupData(
    val playlists: List<SavedPlaylist>,
    val customizations: Map<String, PlaylistCustomization>
)

/**
 * Portable JSON backup/restore codec for user playlists and customizations.
 * Uses only org.json (zero extra dependencies) and enforces hard entry caps.
 */
object PlaylistBackupCodec {
    private const val FORMAT_VERSION = 1
    private const val MAX_PLAYLISTS = 500
    private const val MAX_CUSTOMIZATIONS = 500

    fun encode(
        playlists: List<SavedPlaylist>,
        customizations: Map<String, PlaylistCustomization>
    ): String {
        val playlistsArr = JSONArray().apply {
            playlists.take(MAX_PLAYLISTS).forEach { put(it.toJson()) }
        }
        val customArr = JSONArray().apply {
            customizations.values.take(MAX_CUSTOMIZATIONS).forEach { put(it.toJson()) }
        }
        return JSONObject().apply {
            put("app", "lowkey")
            put("version", FORMAT_VERSION)
            put("exportedAtMs", System.currentTimeMillis())
            put("playlists", playlistsArr)
            put("customizations", customArr)
        }.toString(2)
    }

    fun decode(rawJson: String): PlaylistBackupData {
        val root = JSONObject(rawJson)
        val version = root.optInt("version", 0)
        if (version !in 1..FORMAT_VERSION) {
            throw IllegalArgumentException("Unsupported Lowkey playlist backup version.")
        }
        val playlistsArr = root.optJSONArray("playlists") ?: JSONArray()
        val playlists = buildList {
            for (i in 0 until minOf(playlistsArr.length(), MAX_PLAYLISTS)) {
                playlistsArr.optJSONObject(i)?.let { obj ->
                    SavedPlaylist.fromJson(obj)?.let(::add)
                }
            }
        }
        val customArr = root.optJSONArray("customizations") ?: JSONArray()
        val customizations = buildMap {
            for (i in 0 until minOf(customArr.length(), MAX_CUSTOMIZATIONS)) {
                customArr.optJSONObject(i)?.let { obj ->
                    PlaylistCustomization.fromJson(obj)?.let { cust ->
                        put(cust.playlistKey.trim().lowercase(), cust)
                    }
                }
            }
        }
        return PlaylistBackupData(playlists = playlists, customizations = customizations)
    }

    fun mergePlaylists(
        existing: List<SavedPlaylist>,
        imported: List<SavedPlaylist>
    ): List<SavedPlaylist> {
        val byId = LinkedHashMap<String, SavedPlaylist>()
        existing.forEach { byId[it.id] = it }
        imported.forEach { byId[it.id] = it }
        return byId.values.toList()
    }
}
