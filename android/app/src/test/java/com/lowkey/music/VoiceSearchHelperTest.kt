package com.lowkey.music

import android.speech.SpeechRecognizer
import com.lowkey.music.voice.VoiceSearchHelpers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSearchHelperTest {
    @Test
    fun normalizeRmsLevelClampsAndHandlesNonFiniteValues() {
        assertEquals(0f, VoiceSearchHelpers.normalizeRmsLevel(-5f), 0.001f)
        assertEquals(0f, VoiceSearchHelpers.normalizeRmsLevel(Float.NaN), 0.001f)
        assertEquals(0f, VoiceSearchHelpers.normalizeRmsLevel(Float.NEGATIVE_INFINITY), 0.001f)
        assertEquals(0.5f, VoiceSearchHelpers.normalizeRmsLevel(4f), 0.001f)
        assertEquals(1f, VoiceSearchHelpers.normalizeRmsLevel(18f), 0.001f)
    }

    @Test
    fun transcriptExtractionAndErrorMappingWorkSafely() {
        assertEquals("", VoiceSearchHelpers.extractBestTranscript(null))
        assertEquals("", VoiceSearchHelpers.extractBestTranscript(listOf("   ", "")))
        assertEquals("Kesariya", VoiceSearchHelpers.extractBestTranscript(listOf("  ", "  Kesariya  ", "Other")))

        assertTrue(VoiceSearchHelpers.shouldIgnoreError(SpeechRecognizer.ERROR_CLIENT, userCancelled = true))
        assertFalse(VoiceSearchHelpers.shouldIgnoreError(SpeechRecognizer.ERROR_CLIENT, userCancelled = false))
        assertTrue(VoiceSearchHelpers.shouldOfferSystemFallback(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertTrue(VoiceSearchHelpers.mapErrorMessage(SpeechRecognizer.ERROR_NO_MATCH).isNotBlank())
        assertTrue(VoiceSearchHelpers.mapErrorMessage(SpeechRecognizer.ERROR_NETWORK).contains("Network"))
    }

    @Test
    fun stopTimeoutActionPrefersPartialTranscriptElseSpeechTimeoutError() {
        assertEquals(4_000L, VoiceSearchHelpers.STOP_PROCESSING_TIMEOUT_MS)

        val submit = VoiceSearchHelpers.resolveStopTimeoutAction(
            partialTranscript = "  Tum Hi Ho  ",
            canFallbackToSystem = true
        )
        assertEquals(VoiceSearchHelpers.StopTimeoutAction.SubmitQuery("Tum Hi Ho"), submit)

        val timeoutError = VoiceSearchHelpers.resolveStopTimeoutAction(
            partialTranscript = "   ",
            canFallbackToSystem = true
        )
        assertEquals(
            VoiceSearchHelpers.StopTimeoutAction.EmitError(
                message = VoiceSearchHelpers.mapErrorMessage(SpeechRecognizer.ERROR_SPEECH_TIMEOUT),
                canFallbackToSystem = false
            ),
            timeoutError
        )
    }
}
