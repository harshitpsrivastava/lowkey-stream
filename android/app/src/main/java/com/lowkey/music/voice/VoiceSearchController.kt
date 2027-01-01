package com.lowkey.music.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

enum class VoiceSearchPhase {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR
}

data class VoiceSearchState(
    val phase: VoiceSearchPhase = VoiceSearchPhase.IDLE,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val errorMessage: String? = null,
    val canFallbackToSystem: Boolean = false
) {
    val isActive: Boolean
        get() = phase == VoiceSearchPhase.LISTENING || phase == VoiceSearchPhase.PROCESSING
}

/**
 * Pure, unit-testable voice search helpers kept free of Android UI dependencies.
 */
object VoiceSearchHelpers {
    private const val MIN_RMS_DB = -2f
    private const val MAX_RMS_DB = 10f
    const val STOP_PROCESSING_TIMEOUT_MS = 4_000L

    sealed class StopTimeoutAction {
        data class SubmitQuery(val query: String) : StopTimeoutAction()
        data class EmitError(val message: String, val canFallbackToSystem: Boolean) : StopTimeoutAction()
    }

    fun resolveStopTimeoutAction(
        partialTranscript: String,
        canFallbackToSystem: Boolean
    ): StopTimeoutAction {
        val cleanPartial = partialTranscript.trim()
        return if (cleanPartial.isNotBlank()) {
            StopTimeoutAction.SubmitQuery(cleanPartial)
        } else {
            StopTimeoutAction.EmitError(
                message = mapErrorMessage(SpeechRecognizer.ERROR_SPEECH_TIMEOUT),
                canFallbackToSystem = canFallbackToSystem && shouldOfferSystemFallback(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            )
        }
    }

    fun normalizeRmsLevel(rmsDb: Float): Float {
        if (!rmsDb.isFinite()) return 0f
        return ((rmsDb - MIN_RMS_DB) / (MAX_RMS_DB - MIN_RMS_DB)).coerceIn(0f, 1f)
    }

    fun extractBestTranscript(matches: List<String>?): String =
        matches?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

    fun shouldIgnoreError(errorCode: Int, userCancelled: Boolean): Boolean =
        userCancelled && (errorCode == SpeechRecognizer.ERROR_CLIENT || errorCode == SpeechRecognizer.ERROR_NO_MATCH)

    fun mapErrorMessage(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that · type or mic"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard · type or mic"
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error · type or retry"
        SpeechRecognizer.ERROR_AUDIO -> "Mic error · type or retry"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow mic or type to search"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice busy · type or retry"
        SpeechRecognizer.ERROR_CLIENT -> "Voice stopped · type or retry"
        else -> "Voice unavailable · type here"
    }

    fun shouldOfferSystemFallback(errorCode: Int): Boolean = when (errorCode) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_AUDIO,
        SpeechRecognizer.ERROR_CLIENT -> true
        else -> false
    }
}

/**
 * Encapsulates headless SpeechRecognizer lifecycle, tap debouncing, RMS metering,
 * partial transcripts, and clean teardown so Activities stay minimal and leak-free.
 */
class VoiceSearchController(
    private val context: Context,
    private val canFallbackToSystem: () -> Boolean,
    private val onStateChanged: (VoiceSearchState) -> Unit,
    private val onFinalQuery: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var stopTimeoutRunnable: Runnable? = null
    private var recognizer: SpeechRecognizer? = null
    private var userCancelled = false
    private var lastToggleMs = 0L
    private var latestState = VoiceSearchState()

    val currentState: VoiceSearchState
        get() = latestState

    fun isAvailable(): Boolean = runCatching {
        SpeechRecognizer.isRecognitionAvailable(context)
    }.getOrDefault(false)

    fun startListening(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToggleMs < 350L) return false
        lastToggleMs = now

        if (!isAvailable()) {
            emit(
                VoiceSearchState(
                    phase = VoiceSearchPhase.ERROR,
                    errorMessage = "Inline voice service isn't available on this device.",
                    canFallbackToSystem = canFallbackToSystem()
                )
            )
            return false
        }

        destroyRecognizer()
        userCancelled = false
        val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(context.applicationContext) }
            .getOrElse {
                emit(
                    VoiceSearchState(
                        phase = VoiceSearchPhase.ERROR,
                        errorMessage = "Could not start voice search.",
                        canFallbackToSystem = canFallbackToSystem()
                    )
                )
                return false
            }

        sr.setRecognitionListener(listener)
        recognizer = sr
        emit(
            VoiceSearchState(
                phase = VoiceSearchPhase.LISTENING,
                partialTranscript = "",
                rmsLevel = 0.08f,
                canFallbackToSystem = canFallbackToSystem()
            )
        )

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        return runCatching {
            sr.startListening(intent)
            true
        }.getOrElse {
            destroyRecognizer()
            emit(
                VoiceSearchState(
                    phase = VoiceSearchPhase.ERROR,
                    errorMessage = "Could not start microphone listening.",
                    canFallbackToSystem = canFallbackToSystem()
                )
            )
            false
        }
    }

    fun stopAndFinish() {
        val sr = recognizer ?: run {
            cancel()
            return
        }
        val partial = latestState.partialTranscript.trim()
        cancelStopTimeout()
        emit(
            latestState.copy(
                phase = VoiceSearchPhase.PROCESSING,
                rmsLevel = 0f
            )
        )
        runCatching { sr.stopListening() }.onFailure {
            if (partial.isNotBlank()) {
                destroyRecognizer()
                emit(VoiceSearchState())
                onFinalQuery(partial)
            } else {
                cancel()
            }
            return
        }
        val timeoutRunnable = Runnable {
            stopTimeoutRunnable = null
            if (userCancelled || latestState.phase != VoiceSearchPhase.PROCESSING) return@Runnable
            val fallbackPartial = latestState.partialTranscript.trim().ifBlank { partial }
            destroyRecognizer()
            when (
                val action = VoiceSearchHelpers.resolveStopTimeoutAction(
                    partialTranscript = fallbackPartial,
                    canFallbackToSystem = canFallbackToSystem()
                )
            ) {
                is VoiceSearchHelpers.StopTimeoutAction.SubmitQuery -> {
                    emit(VoiceSearchState())
                    onFinalQuery(action.query)
                }
                is VoiceSearchHelpers.StopTimeoutAction.EmitError -> {
                    emit(
                        VoiceSearchState(
                            phase = VoiceSearchPhase.ERROR,
                            partialTranscript = "",
                            rmsLevel = 0f,
                            errorMessage = action.message,
                            canFallbackToSystem = action.canFallbackToSystem
                        )
                    )
                }
            }
        }
        stopTimeoutRunnable = timeoutRunnable
        mainHandler.postDelayed(timeoutRunnable, VoiceSearchHelpers.STOP_PROCESSING_TIMEOUT_MS)
    }

    fun cancel() {
        userCancelled = true
        cancelStopTimeout()
        destroyRecognizer()
        if (latestState.phase != VoiceSearchPhase.IDLE) {
            emit(VoiceSearchState())
        }
    }

    fun dismissError() {
        if (latestState.phase == VoiceSearchPhase.ERROR) {
            emit(VoiceSearchState())
        }
    }

    fun release() {
        userCancelled = true
        cancelStopTimeout()
        destroyRecognizer()
        latestState = VoiceSearchState()
    }

    private fun cancelStopTimeout() {
        stopTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        stopTimeoutRunnable = null
    }

    private fun destroyRecognizer() {
        cancelStopTimeout()
        recognizer?.let { sr ->
            runCatching { sr.cancel() }
            runCatching { sr.destroy() }
        }
        recognizer = null
    }

    private fun emit(state: VoiceSearchState) {
        latestState = state
        onStateChanged(state)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (userCancelled) return
            emit(
                latestState.copy(
                    phase = VoiceSearchPhase.LISTENING,
                    errorMessage = null
                )
            )
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (userCancelled || latestState.phase != VoiceSearchPhase.LISTENING) return
            val normalized = VoiceSearchHelpers.normalizeRmsLevel(rmsdB)
            if (kotlin.math.abs(normalized - latestState.rmsLevel) >= 0.04f) {
                emit(latestState.copy(rmsLevel = normalized))
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            if (userCancelled) return
            emit(
                latestState.copy(
                    phase = VoiceSearchPhase.PROCESSING,
                    rmsLevel = 0f
                )
            )
        }

        override fun onError(error: Int) {
            cancelStopTimeout()
            val wasCancelled = userCancelled
            val fallbackPartial = latestState.partialTranscript.trim()
            destroyRecognizer()
            if (VoiceSearchHelpers.shouldIgnoreError(error, wasCancelled) || wasCancelled) {
                emit(VoiceSearchState())
                return
            }
            if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                fallbackPartial.isNotBlank()
            ) {
                emit(VoiceSearchState())
                onFinalQuery(fallbackPartial)
                return
            }
            emit(
                VoiceSearchState(
                    phase = VoiceSearchPhase.ERROR,
                    partialTranscript = "",
                    rmsLevel = 0f,
                    errorMessage = VoiceSearchHelpers.mapErrorMessage(error),
                    canFallbackToSystem = canFallbackToSystem() && VoiceSearchHelpers.shouldOfferSystemFallback(error)
                )
            )
        }

        override fun onResults(results: Bundle?) {
            cancelStopTimeout()
            val wasCancelled = userCancelled
            val best = VoiceSearchHelpers.extractBestTranscript(
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ).ifBlank { latestState.partialTranscript.trim() }
            destroyRecognizer()
            if (wasCancelled) {
                emit(VoiceSearchState())
                return
            }
            if (best.isNotBlank()) {
                emit(VoiceSearchState())
                onFinalQuery(best)
            } else {
                emit(
                    VoiceSearchState(
                        phase = VoiceSearchPhase.ERROR,
                        errorMessage = VoiceSearchHelpers.mapErrorMessage(SpeechRecognizer.ERROR_NO_MATCH),
                        canFallbackToSystem = false
                    )
                )
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (userCancelled) return
            val partial = VoiceSearchHelpers.extractBestTranscript(
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            )
            if (partial.isNotBlank() && partial != latestState.partialTranscript) {
                emit(
                    latestState.copy(
                        phase = VoiceSearchPhase.LISTENING,
                        partialTranscript = partial
                    )
                )
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
