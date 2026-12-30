package com.lowkey.music.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import kotlin.math.pow

enum class AudioSoundProfile(
    val id: String,
    val label: String,
    val description: String,
    /** Negative input headroom (dB) applied before EQ boosts so peaks never clip. */
    val preAmpDb: Float,
    /** 5-band gains in dB centered around [60, 230, 910, 3600, 14000] Hz. */
    val bandGainsDb: FloatArray,
    /** Conservative BassBoost strength (0..350) used only on API 24-27 fallback. */
    val legacyBassBoostStrength: Short
) {
    BALANCED(
        id = "balanced",
        label = "Balanced",
        description = "Warm low end, softened sharpness",
        preAmpDb = -2.5f,
        bandGainsDb = floatArrayOf(2.5f, 1.2f, 0.0f, -1.5f, -0.5f),
        legacyBassBoostStrength = 180
    ),
    WARM_BASS(
        id = "warm_bass",
        label = "Warm Bass",
        description = "Fuller bass with extra headroom",
        preAmpDb = -4.0f,
        bandGainsDb = floatArrayOf(4.0f, 2.0f, -0.5f, -1.5f, -1.0f),
        legacyBassBoostStrength = 300
    ),
    VOCAL_CLEAR(
        id = "vocal_clear",
        label = "Vocal Clear",
        description = "Present vocals, tamed sibilance",
        preAmpDb = -2.0f,
        bandGainsDb = floatArrayOf(0.5f, 0.5f, 1.8f, -1.0f, 0.5f),
        legacyBassBoostStrength = 80
    ),
    FLAT(
        id = "flat",
        label = "Flat",
        description = "Original unmodified audio",
        preAmpDb = 0.0f,
        bandGainsDb = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
        legacyBassBoostStrength = 0
    );

    companion object {
        val BAND_CUTOFF_HZ = floatArrayOf(120f, 460f, 1800f, 7000f, 20000f)

        fun fromId(rawId: String?): AudioSoundProfile {
            val clean = rawId?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == clean } ?: BALANCED
        }
    }
}

object LowkeyAudioEffects {
    /** -1.5 dB ceiling (~0.841) leaves peak headroom so hot masters don't clip at 100%. */
    const val ANTI_DISTORTION_CEILING = 0.841f
    const val PERCEPTUAL_EXPONENT = 1.45f

    /**
     * Maps a linear slider value [0f..1f] to a smoother perceptual gain curve with optional
     * anti-distortion peak headroom.
     */
    fun mapVolumeToGain(userVolume: Float, antiDistortion: Boolean): Float {
        val clamped = userVolume.coerceIn(0f, 1f)
        if (clamped <= 0f) return 0f
        val curved = clamped.pow(PERCEPTUAL_EXPONENT)
        val ceiling = if (antiDistortion) ANTI_DISTORTION_CEILING else 1f
        return (curved * ceiling).coerceIn(0f, 1f)
    }

    /** Net worst-case gain across any band after pre-amp headroom (used in tests/validation). */
    fun maxNetBandGainDb(profile: AudioSoundProfile): Float {
        val maxBand = profile.bandGainsDb.maxOrNull() ?: 0f
        return profile.preAmpDb + maxBand
    }
}

/**
 * Manages hardware-safe EQ, bass warmth, pre-amp headroom, and peak limiting on ExoPlayer's
 * audio session. Uses DynamicsProcessing on API 28+ and falls back to Equalizer + capped
 * BassBoost on API 24-27. Failures are caught safely so playback never breaks on devices
 * lacking effect support.
 */
class LowkeyAudioEffectController {
    private var attachedSessionId: Int = 0
    private var profile: AudioSoundProfile = AudioSoundProfile.BALANCED
    private var antiDistortion: Boolean = true

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (audioSessionId == attachedSessionId) {
            applyCurrentSettings()
            return
        }
        release()
        attachedSessionId = audioSessionId
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attached = attachDynamicsProcessing(audioSessionId)
            if (!attached) {
                attachLegacyEffects(audioSessionId)
            }
        } else {
            attachLegacyEffects(audioSessionId)
        }
        applyCurrentSettings()
    }

    fun update(nextProfile: AudioSoundProfile, nextAntiDistortion: Boolean) {
        profile = nextProfile
        antiDistortion = nextAntiDistortion
        applyCurrentSettings()
    }

    private fun attachDynamicsProcessing(audioSessionId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                /* channelCount = */ 1,
                /* preEqInUse = */ true,
                /* preEqBandCount = */ AudioSoundProfile.BAND_CUTOFF_HZ.size,
                /* mbcInUse = */ false,
                /* mbcBandCount = */ 0,
                /* postEqInUse = */ false,
                /* postEqBandCount = */ 0,
                /* limiterInUse = */ true
            ).build()
            dynamicsProcessing = DynamicsProcessing(0, audioSessionId, config).apply {
                enabled = true
            }
            true
        }.getOrDefault(false)
    }

    private fun attachLegacyEffects(audioSessionId: Int) {
        runCatching {
            equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
        }
        runCatching {
            bassBoost = BassBoost(0, audioSessionId).apply { enabled = true }
        }
    }

    private fun applyCurrentSettings() {
        val activeProfile = profile
        val limiterOn = antiDistortion
        val isFlat = activeProfile == AudioSoundProfile.FLAT

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dynamicsProcessing?.let { dp ->
                runCatching {
                    val shouldEnable = !isFlat || limiterOn
                    dp.enabled = shouldEnable
                    if (!shouldEnable) return
                    dp.setInputGainAllChannelsTo(activeProfile.preAmpDb)
                    val preEq = DynamicsProcessing.Eq(true, true, AudioSoundProfile.BAND_CUTOFF_HZ.size)
                    for (i in AudioSoundProfile.BAND_CUTOFF_HZ.indices) {
                        preEq.getBand(i).apply {
                            isEnabled = true
                            cutoffFrequency = AudioSoundProfile.BAND_CUTOFF_HZ[i]
                            gain = activeProfile.bandGainsDb.getOrElse(i) { 0f }
                        }
                    }
                    dp.setPreEqAllChannelsTo(preEq)
                    val limiter = DynamicsProcessing.Limiter(
                        /* inUse = */ true,
                        /* enabled = */ limiterOn,
                        /* linkGroup = */ 0,
                        /* attackTime = */ 2f,
                        /* releaseTime = */ 60f,
                        /* ratio = */ 8f,
                        /* threshold = */ -1.5f,
                        /* postGain = */ 0f
                    )
                    dp.setLimiterAllChannelsTo(limiter)
                }
                return
            }
        }

        equalizer?.let { eq ->
            runCatching {
                eq.enabled = !isFlat
                if (!isFlat) {
                    val range = eq.bandLevelRange
                    val minMb = range[0].toInt()
                    val maxMb = range[1].toInt()
                    val bandCount = eq.numberOfBands.toInt()
                    for (b in 0 until bandCount) {
                        val centerHz = eq.getCenterFreq(b.toShort()) / 1000
                        val targetDb = when {
                            centerHz <= 120 -> activeProfile.bandGainsDb[0]
                            centerHz <= 460 -> activeProfile.bandGainsDb[1]
                            centerHz <= 1800 -> activeProfile.bandGainsDb[2]
                            centerHz <= 7000 -> activeProfile.bandGainsDb[3]
                            else -> activeProfile.bandGainsDb[4]
                        }
                        val netMb = ((targetDb + activeProfile.preAmpDb) * 100f).toInt()
                        eq.setBandLevel(b.toShort(), netMb.coerceIn(minMb, maxMb).toShort())
                    }
                }
            }
        }
        bassBoost?.let { bb ->
            runCatching {
                val strength = if (isFlat) 0.toShort() else activeProfile.legacyBassBoostStrength
                bb.enabled = strength > 0 && bb.strengthSupported
                if (bb.strengthSupported) {
                    bb.setStrength(strength.coerceIn(0, 350))
                }
            }
        }
    }

    fun release() {
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
        runCatching { equalizer?.release() }
        equalizer = null
        runCatching { bassBoost?.release() }
        bassBoost = null
        attachedSessionId = 0
    }
}
