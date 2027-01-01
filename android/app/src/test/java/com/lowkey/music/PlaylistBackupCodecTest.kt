package com.lowkey.music

import com.lowkey.music.data.PlaylistBackupCodec
import com.lowkey.music.model.PlaylistCustomization
import com.lowkey.music.model.PlaylistSourceMode
import com.lowkey.music.model.SavedPlaylist
import com.lowkey.music.model.UnifiedSearchEntry
import com.lowkey.music.model.YouTubeItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistBackupCodecTest {
    @Test
    fun encodeAndDecodeRoundTripPreservesPlaylistsAndCustomizations() {
        val playlists = listOf(
            SavedPlaylist(id = "pl-1", name = "Late Night", query = "lofi hindi", mood = "Chill"),
            SavedPlaylist(id = "pl-2", name = "Road Trip", query = "bollywood hits", mood = "Upbeat")
        )
        val custom = PlaylistCustomization(
            playlistKey = "pl-1",
            customName = "Late Night Edit",
            customSubtitle = "Updated",
            customMood = "Calm",
            customQuery = "lofi",
            sourceMode = PlaylistSourceMode.YOUTUBE_MUSIC,
            customTracks = listOf(
                UnifiedSearchEntry.Video(
                    YouTubeItem(
                        videoId = "abc12345678",
                        title = "Kesariya",
                        channelTitle = "Sony Music India",
                        duration = "4:28",
                        thumbnailUrl = "",
                        sourceUrl = "https://www.youtube.com/watch?v=abc12345678"
                    )
                )
            ),
            hasCustomTrackList = true
        )

        val json = PlaylistBackupCodec.encode(playlists, mapOf("pl-1" to custom))
        val decoded = PlaylistBackupCodec.decode(json)

        assertEquals(2, decoded.playlists.size)
        assertEquals("Late Night", decoded.playlists[0].name)
        assertEquals("Late Night Edit", decoded.customizations["pl-1"]?.customName)
        assertEquals(1, decoded.customizations["pl-1"]?.customTracks?.size)

        val merged = PlaylistBackupCodec.mergePlaylists(
            existing = listOf(playlists[0]),
            imported = listOf(playlists[0].copy(name = "Late Night v2"), playlists[1])
        )
        assertEquals(2, merged.size)
        assertEquals("Late Night v2", merged.first { it.id == "pl-1" }.name)
        assertTrue(merged.any { it.id == "pl-2" })
    }

    @Test(expected = IllegalArgumentException::class)
    fun decodeRejectsUnsupportedVersion() {
        PlaylistBackupCodec.decode("""{"app":"lowkey","version":99,"playlists":[]}""")
    }
}
