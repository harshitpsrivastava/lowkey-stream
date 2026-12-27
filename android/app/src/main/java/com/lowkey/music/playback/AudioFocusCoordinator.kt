package com.lowkey.music.playback

import android.content.Context
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

enum class FocusOwner {
    NONE,
    EXOPLAYER,
    YOUTUBE
}

/**
 * Single-authority AudioFocus coordinator across both ExoPlayer (Open Audio / Local) and the
 * embedded YouTube WebView engine so they never compete with AudioManager during transitions.
 */
class AudioFocusCoordinator(
    context: Context,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onDuckChanged(owner: FocusOwner, duckFactor: Float)
        fun onFocusLost(owner: FocusOwner, transientLoss: Boolean)
        fun onFocusRegained(owner: FocusOwner)
    }

    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile
    var activeOwner: FocusOwner = FocusOwner.NONE
        private set

    @Volatile
    var hasFocus: Boolean = false
        private set

    @Volatile
    var duckFactor: Float = 1.0f
        private set

    @Volatile
    private var pausedForTransientLoss: Boolean = false

    private var focusRequest: AudioFocusRequest? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val owner = activeOwner
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                if (duckFactor < 0.99f) {
                    duckFactor = 1.0f
                    if (owner != FocusOwner.NONE) {
                        callbacks.onDuckChanged(owner, 1.0f)
                    }
                }
                if (pausedForTransientLoss) {
                    pausedForTransientLoss = false
                    if (owner != FocusOwner.NONE) {
                        callbacks.onFocusRegained(owner)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (duckFactor > 0.3f) {
                    duckFactor = 0.25f
                    if (owner != FocusOwner.NONE) {
                        callbacks.onDuckChanged(owner, 0.25f)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasFocus = false
                pausedForTransientLoss = true
                if (owner != FocusOwner.NONE) {
                    callbacks.onFocusLost(owner, transientLoss = true)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                pausedForTransientLoss = false
                duckFactor = 1.0f
                if (owner != FocusOwner.NONE) {
                    callbacks.onFocusLost(owner, transientLoss = false)
                }
                activeOwner = FocusOwner.NONE
                abandonInternal()
            }
        }
    }

    fun requestFocusFor(owner: FocusOwner): Boolean {
        if (owner == FocusOwner.NONE) return false
        if (owner == FocusOwner.YOUTUBE) {
            // Chromium's internal AudioFocusDelegate requests OS focus for WebView audio;
            // releasing our native listener avoids self-inflicted AUDIOFOCUS_LOSS inside the same UID.
            if (hasFocus) {
                hasFocus = false
                abandonInternal()
            }
            activeOwner = FocusOwner.YOUTUBE
            pausedForTransientLoss = false
            duckFactor = 1.0f
            return true
        }
        activeOwner = owner
        pausedForTransientLoss = false
        if (hasFocus) {
            if (duckFactor < 0.99f) {
                duckFactor = 1.0f
                callbacks.onDuckChanged(owner, 1.0f)
            }
            return true
        }
        val granted = requestInternal()
        hasFocus = granted
        if (granted) {
            duckFactor = 1.0f
        }
        return granted
    }

    fun abandonIfOwner(owner: FocusOwner) {
        if (activeOwner != owner) return
        activeOwner = FocusOwner.NONE
        pausedForTransientLoss = false
        duckFactor = 1.0f
        hasFocus = false
        abandonInternal()
    }

    fun release() {
        activeOwner = FocusOwner.NONE
        pausedForTransientLoss = false
        duckFactor = 1.0f
        hasFocus = false
        abandonInternal()
    }

    @Suppress("DEPRECATION")
    private fun requestInternal(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    PlatformAudioAttributes.Builder()
                        .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                        .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { focusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            audioManager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    @Suppress("DEPRECATION")
    private fun abandonInternal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            audioManager.abandonAudioFocus(focusListener)
        }
    }

    companion object {
        fun interpolateRampSteps(startVolume: Float, targetVolume: Float, steps: Int = 6): List<Float> {
            val count = steps.coerceIn(1, 20)
            val from = startVolume.coerceIn(0f, 1f)
            val to = targetVolume.coerceIn(0f, 1f)
            return List(count) { i ->
                val frac = (i + 1).toFloat() / count.toFloat()
                (from + (to - from) * frac).coerceIn(0f, 1f)
            }
        }
    }
}
