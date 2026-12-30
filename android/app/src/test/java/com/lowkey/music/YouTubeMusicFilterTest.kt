package com.lowkey.music

import com.lowkey.music.data.SpotubeRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeMusicFilterTest {

    @Test
    fun allowsSongsAlbumsAndMusicPlaylists() {
        assertTrue(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Kesariya - Official Audio",
                channelTitle = "Sony Music India",
                duration = "4:28",
                navUrl = "/watch?v=BddP6PYo2gs&list=RDBddP6PYo2gs"
            )
        )
        assertTrue(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Dhoom Full Album | Audio Jukebox",
                channelTitle = "YRF Music",
                duration = "34:32",
                navUrl = "/watch?v=dhoom123456&list=RDdhoom123456"
            )
        )
        assertTrue(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "2000s Bollywood Hits Playlist",
                channelTitle = "Tips Official",
                duration = "1:20:00",
                navUrl = "/watch?v=tips1234567&list=RDtips1234567"
            )
        )
        assertTrue(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Mac Miller - Good News (Audio)",
                channelTitle = "Mac Miller",
                duration = "5:43",
                navUrl = "/watch?v=mac12345678&list=RDmac12345678",
                hasArtistBadge = true
            )
        )
    }

    @Test
    fun excludesDiyNewsVisualVideosAndShortClips() {
        assertFalse(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "DIY Paper Craft Wall Hanging",
                channelTitle = "5-Minute Crafts",
                duration = "12:15",
                navUrl = "/watch?v=diy12345678"
            )
        )
        assertFalse(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Today Breaking News Headlines",
                channelTitle = "Zee News",
                duration = "18:40",
                navUrl = "/watch?v=news1234567"
            )
        )
        assertFalse(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "3 Hour 4K Amazing Aerial Views of the Earth",
                channelTitle = "PRIMAL EARTH",
                duration = "3:03:16",
                navUrl = "/watch?v=aer12345678&list=RDaer12345678"
            )
        )
        assertFalse(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Abstract Liquid! 12 Hours 4K Satisfying Video",
                channelTitle = "Relaxation Time - 4K",
                duration = "11:44:09",
                navUrl = "/watch?v=liq12345678&list=RDliq12345678"
            )
        )
        assertFalse(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Trending Dance Clip #shorts",
                channelTitle = "Clips Hub",
                duration = "0:28",
                navUrl = "/shorts/shrt1234567"
            )
        )
        assertFalse(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Quick Track Clip",
                channelTitle = "Artist Channel",
                duration = "0:29",
                navUrl = "/watch?v=shrt9876543&list=RDshrt9876543"
            )
        )
        assertFalse(
            SpotubeRepository.isMusicYouTubeCandidate(
                title = "Mac Miller - Good News TRACK REVIEW",
                channelTitle = "fantano",
                duration = "5:57",
                navUrl = "/watch?v=rev12345678"
            )
        )
    }
}
