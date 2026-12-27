package com.lowkey.music

import com.lowkey.music.data.SkipSegment
import com.lowkey.music.data.SponsorBlockRepository
import com.lowkey.music.model.AppTutorialCatalog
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
        assertEquals(7, steps.size)
        assertEquals(
            setOf(
                TutorialDestination.HOME,
                TutorialDestination.SEARCH,
                TutorialDestination.DISCOVER,
                TutorialDestination.LIBRARY,
                TutorialDestination.LOCAL,
                TutorialDestination.PLAYER,
                TutorialDestination.SETTINGS
            ),
            steps.map { it.destination }.toSet()
        )
        assertTrue(steps.all { it.title.isNotBlank() && it.subtitle.isNotBlank() && it.highlights.isNotEmpty() })
    }
}
