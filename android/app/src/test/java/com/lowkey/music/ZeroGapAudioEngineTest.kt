package com.lowkey.music

import com.lowkey.music.adblock.LowkeyShieldEngine
import com.lowkey.music.data.SkipSegment
import com.lowkey.music.data.SponsorBlockRepository
import com.lowkey.music.data.SpotubeRepository
import com.lowkey.music.model.AppTutorialCatalog
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.TutorialDestination
import com.lowkey.music.playback.AudioFocusCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeroGapAudioEngineTest {

    @Test
    fun sponsorBlockHashPrefixAndMergingWorkCorrectly() {
        val prefix = SponsorBlockRepository.hashPrefix4("dQw4w9WgXcQ")
        assertEquals(4, prefix.length)
        assertTrue(prefix.all { it in '0'..'9' || it in 'a'..'f' })

        val sampleJson = """
            [
              {
                "videoID": "otherVideo11",
                "segments": [
                  { "category": "sponsor", "segment": [0.0, 20.0] }
                ]
              },
              {
                "videoID": "dQw4w9WgXcQ",
                "segments": [
                  { "category": "intro", "segment": [0.0, 12.2] },
                  { "category": "music_offtopic", "segment": [12.3, 18.5] },
                  { "category": "sponsor", "segment": [45.0, 45.2] },
                  { "category": "outro", "segment": [190.0, 212.0] }
                ]
              }
            ]
        """.trimIndent()

        val parsed = SponsorBlockRepository.parseHashPrefixResponse("dQw4w9WgXcQ", sampleJson)
        assertEquals(2, parsed.size)
        assertEquals(0.0, parsed[0].startSec, 0.001)
        assertEquals(18.5, parsed[0].endSec, 0.001)
        assertEquals(190.0, parsed[1].startSec, 0.001)
        assertEquals(212.0, parsed[1].endSec, 0.001)

        val jsArray = SponsorBlockRepository.toJsArrayString(parsed)
        assertEquals("[[0,18.5],[190,212]]", jsArray)
    }

    @Test
    fun mergeSegmentsPreservesDisjointAndMergesAdjacent() {
        val merged = SponsorBlockRepository.mergeSegments(
            listOf(
                SkipSegment(30.0, 40.0, "sponsor"),
                SkipSegment(5.0, 15.0, "intro"),
                SkipSegment(15.2, 20.0, "music_offtopic")
            )
        )
        assertEquals(2, merged.size)
        assertEquals(5.0, merged[0].startSec, 0.001)
        assertEquals(20.0, merged[0].endSec, 0.001)
        assertEquals(30.0, merged[1].startSec, 0.001)
        assertEquals(40.0, merged[1].endSec, 0.001)
    }

    @Test
    fun rampStepsInterpolateSmoothlyAndClampBounds() {
        val rampUp = AudioFocusCoordinator.interpolateRampSteps(0f, 0.9f, steps = 5)
        assertEquals(5, rampUp.size)
        assertEquals(0.18f, rampUp.first(), 0.001f)
        assertEquals(0.90f, rampUp.last(), 0.001f)

        val duckDown = AudioFocusCoordinator.interpolateRampSteps(1.4f, 0.25f, steps = 4)
        assertEquals(4, duckDown.size)
        assertTrue(duckDown.first() > duckDown.last())
        assertEquals(0.25f, duckDown.last(), 0.001f)
    }

    @Test
    fun appTutorialCoversAllWholeAppDestinations() {
        val steps = AppTutorialCatalog.steps
        assertEquals(6, steps.size)
        assertEquals(
            setOf(
                TutorialDestination.HOME,
                TutorialDestination.SEARCH,
                TutorialDestination.LIBRARY,
                TutorialDestination.LOCAL,
                TutorialDestination.PLAYER,
                TutorialDestination.SETTINGS
            ),
            steps.map { it.destination }.toSet()
        )
        assertTrue(steps.all { it.title.isNotBlank() && it.subtitle.isNotBlank() && it.highlights.isNotEmpty() })
        assertTrue("catalog" !in com.lowkey.music.model.SearchPlatformId.defaultIds)
        assertTrue("podcasts" !in com.lowkey.music.model.SearchPlatformId.defaultIds)
        assertTrue(com.lowkey.music.model.SearchFilterCatalog.options.none { it.id == "catalog" || it.id == "podcasts" || it.id == "local" })
        assertEquals(
            listOf("all", "youtube", "spotube"),
            com.lowkey.music.model.SearchFilterCatalog.options.take(3).map { it.id }
        )
        assertEquals(
            listOf("youtube", "spotube"),
            com.lowkey.music.model.SearchPlatformId.entries.take(2).map { it.id }
        )

        val ytmJson = org.json.JSONObject(
            """
            {
              "contents": [{
                "musicResponsiveListItemRenderer": {
                  "playlistItemData": { "videoId": "BddP6PYo2gs" },
                  "flexColumns": [
                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Kesariya" }] } } },
                    { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Pritam • Brahmastra • 4:28" }] } } }
                  ]
                }
              }]
            }
            """.trimIndent()
        )
        val parsedYtm = SpotubeRepository.parseYouTubeMusicItems(ytmJson, limit = 5)
        assertEquals(1, parsedYtm.size)
        assertEquals("BddP6PYo2gs", parsedYtm.first().videoId)
        assertEquals("Kesariya", parsedYtm.first().title)
        assertEquals("Pritam", parsedYtm.first().channelTitle)
        assertEquals("4:28", parsedYtm.first().duration)

        val cust = com.lowkey.music.model.PlaylistCustomization(
            playlistKey = "mix-1",
            customName = "My Late Night Mix",
            customMood = "Lo-Fi",
            sourceMode = com.lowkey.music.model.PlaylistSourceMode.YOUTUBE_MUSIC,
            customTracks = listOf(com.lowkey.music.model.UnifiedSearchEntry.Video(parsedYtm.first())),
            hasCustomTrackList = true
        )
        val roundTripped = com.lowkey.music.model.PlaylistCustomization.fromJson(cust.toJson())
        assertEquals("My Late Night Mix", roundTripped?.customName)
        assertEquals(com.lowkey.music.model.PlaylistSourceMode.YOUTUBE_MUSIC, roundTripped?.sourceMode)
        assertEquals(1, roundTripped?.customTracks?.size)
        assertTrue(roundTripped?.hasCustomTrackList == true)
    }

    @Test
    fun hybridOpenAudioCrossMatcherScoresFullLengthMatchesAndRejectsPreviews() {
        val audiusMatch = TrackItem(
            id = "aud-1",
            title = "Show Me How",
            artist = "Men I Trust",
            streamUrl = "https://discoveryprovider.audius.co/v1/tracks/1/stream",
            provider = "Audius",
            providerId = "audius"
        )
        val previewRejected = TrackItem(
            id = "cat-1",
            title = "Show Me How",
            artist = "Men I Trust",
            streamUrl = "https://audio-ssl.itunes.apple.com/preview.m4a",
            provider = "Catalog / 30-second preview",
            providerId = "catalog",
            isPreviewOnly = true
        )
        val podcastRejected = TrackItem(
            id = "pod-1",
            title = "Show Me How",
            artist = "Podcast Host",
            streamUrl = "https://example.com/ep.mp3",
            provider = "Podcast",
            providerId = "podcasts"
        )
        val wrongTrack = TrackItem(
            id = "aud-2",
            title = "Completely Different Song",
            artist = "Someone Else",
            streamUrl = "https://discoveryprovider.audius.co/v1/tracks/2/stream",
            provider = "Audius",
            providerId = "audius"
        )

        val matchScore = SpotubeRepository.scoreOpenAudioCandidate(
            queryTitle = "Men I Trust - Show Me How (Official Video)",
            queryArtist = "Men I Trust",
            candidate = audiusMatch
        )
        assertTrue("Expected strong match score >= 0.72, got $matchScore", matchScore >= SpotubeRepository.MIN_HYBRID_MATCH_SCORE)
        assertEquals(
            0.0,
            SpotubeRepository.scoreOpenAudioCandidate("Show Me How", "Men I Trust", previewRejected),
            0.001
        )
        assertEquals(
            0.0,
            SpotubeRepository.scoreOpenAudioCandidate("Show Me How", "Men I Trust", podcastRejected),
            0.001
        )
        assertEquals(
            0.0,
            SpotubeRepository.scoreOpenAudioCandidate("Show Me How", "Men I Trust", wrongTrack),
            0.001
        )
    }

    @Test
    fun localMusicFolderRoundTripsAndAudioDocumentFilterWorks() {
        val folder = com.lowkey.music.model.LocalMusicFolder(
            treeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FMusic",
            displayName = "Download/Music",
            trackCount = 14
        )
        val restored = com.lowkey.music.model.LocalMusicFolder.fromJson(folder.toJson())
        assertEquals(folder, restored)
        assertEquals(
            null,
            com.lowkey.music.model.LocalMusicFolder.fromJson(org.json.JSONObject().put("treeUri", "   "))
        )
        assertEquals(
            "Music folder",
            com.lowkey.music.model.LocalMusicFolder.fromJson(
                org.json.JSONObject()
                    .put("treeUri", "content://example/tree/primary%3A")
                    .put("trackCount", -3)
            )?.let {
                assertEquals(0, it.trackCount)
                it.displayName
            }
        )

        assertTrue(SpotubeRepository.isAudioDocument("song.mp3", null))
        assertTrue(SpotubeRepository.isAudioDocument("track.FLAC", "application/octet-stream"))
        assertTrue(SpotubeRepository.isAudioDocument("voice.m4a", "audio/mp4"))
        assertTrue(SpotubeRepository.isAudioDocument("noext", "audio/mpeg"))
        assertTrue(!SpotubeRepository.isAudioDocument("cover.jpg", "image/jpeg"))
        assertTrue(!SpotubeRepository.isAudioDocument("notes.pdf", "application/pdf"))
        assertTrue(!SpotubeRepository.isAudioDocument("readme.txt", "text/plain"))

        assertEquals(
            "Download/Music",
            SpotubeRepository.formatFolderDisplayName(
                "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FMusic"
            )
        )
        assertEquals(
            "Music folder",
            SpotubeRepository.formatFolderDisplayName(
                "content://com.android.externalstorage.documents/tree/primary%3A"
            )
        )
    }

    @Test
    fun playerBridgeIncludesReliableEndDetectionAndSmoothCrossfadeHelpers() {
        val js = LowkeyShieldEngine.buildChromeFreePlayerBridgeScript(
            initialVolume = 0.8f,
            startPaused = false,
            audioOnlyMode = true
        )
        assertTrue(js.contains("ytPlayerState === 0"))
        assertTrue(js.contains("cur >= dur - 0.65"))
        assertTrue(js.contains("window.__lowkeyFadeOutAndPause"))
        assertTrue(js.contains("window.__lowkeyResetEnded"))
        assertTrue(js.contains("window.__lowkeyRestartGraceUntil"))
        assertTrue(js.contains("window.__lowkeyGetTargetVolume"))
        assertTrue(js.contains("if (!window.__lowkeyPrewarming)"))
        assertTrue(js.contains("play_smooth"))
        assertTrue(js.contains("setInterval(report, 220)"))
    }
}
