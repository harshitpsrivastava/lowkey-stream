package com.lowkey.music

import com.lowkey.music.playback.AudioSoundProfile
import com.lowkey.music.playback.LowkeyAudioEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LowkeyAudioEffectsTest {
    @Test
    fun perceptualVolumeCurveIsMonotonicAndRespectsHeadroomCeiling() {
        assertEquals(0f, LowkeyAudioEffects.mapVolumeToGain(0f, antiDistortion = true), 0.0001f)
        assertEquals(0f, LowkeyAudioEffects.mapVolumeToGain(-0.5f, antiDistortion = true), 0.0001f)

        val midLimited = LowkeyAudioEffects.mapVolumeToGain(0.5f, antiDistortion = true)
        val highLimited = LowkeyAudioEffects.mapVolumeToGain(0.85f, antiDistortion = true)
        val maxLimited = LowkeyAudioEffects.mapVolumeToGain(1.0f, antiDistortion = true)
        assertTrue(midLimited < highLimited)
        assertTrue(highLimited < maxLimited)
        assertEquals(LowkeyAudioEffects.ANTI_DISTORTION_CEILING, maxLimited, 0.001f)

        val maxRaw = LowkeyAudioEffects.mapVolumeToGain(1.0f, antiDistortion = false)
        assertEquals(1.0f, maxRaw, 0.001f)
        assertTrue("Perceptual curve should stay gentler than raw linear at 50%", LowkeyAudioEffects.mapVolumeToGain(0.5f, false) < 0.5f)
    }

    @Test
    fun everySoundProfileMaintainsZeroOrNegativeNetPeakGain() {
        AudioSoundProfile.entries.forEach { profile ->
            val maxNetDb = LowkeyAudioEffects.maxNetBandGainDb(profile)
            assertTrue(
                "Profile ${profile.id} exceeded 0 dB net gain ($maxNetDb dB) and could clip",
                maxNetDb <= 0.01f
            )
            assertEquals(5, profile.bandGainsDb.size)
            assertTrue(profile.legacyBassBoostStrength in 0..350)
        }
        assertEquals(AudioSoundProfile.BALANCED, AudioSoundProfile.fromId("unknown-profile"))
        assertEquals(AudioSoundProfile.WARM_BASS, AudioSoundProfile.fromId("warm_bass"))
    }
}
