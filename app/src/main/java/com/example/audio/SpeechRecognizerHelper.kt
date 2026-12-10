package com.example.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

class SpeechRecognizerHelper(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isActive = false
    private var isPaused = false

    private val confirmedSegments = StringBuilder()
    private var currentPartial = ""

    private var onTranscriptUpdate: ((String) -> Unit)? = null
    private var onAmplitudeUpdate: ((Float) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(
        onTranscript: (String) -> Unit,
        onAmplitude: (Float) -> Unit,
        onError: (String) -> Unit
    ) {
        onTranscriptUpdate = onTranscript
        onAmplitudeUpdate = onAmplitude
        onErrorCallback = onError
        confirmedSegments.clear()
        currentPartial = ""
        isActive = true
        isPaused = false

        mainHandler.post {
            createAndListen()
        }
    }

    fun pause() {
        isPaused = true
        mainHandler.post {
            if (currentPartial.isNotBlank()) {
                appendSegment(currentPartial)
                currentPartial = ""
            }
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.cancel() }
        }
    }

    fun resume() {
        if (!isActive) return
        isPaused = false
        mainHandler.post {
            startListeningIntent()
        }
    }

    fun stopAndGetTranscript(): String {
        isActive = false
        isPaused = false
        if (currentPartial.isNotBlank()) {
            appendSegment(currentPartial)
            currentPartial = ""
        }
        val finalText = confirmedSegments.toString().trim()
        mainHandler.post {
            destroyInternal()
        }
        return finalText
    }

    fun cancel() {
        isActive = false
        isPaused = false
        confirmedSegments.clear()
        currentPartial = ""
        mainHandler.post {
            destroyInternal()
        }
    }

    private fun createAndListen() {
        destroyInternal()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorCallback?.invoke("On-device SpeechRecognizer is unavailable on this device.")
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    if (!isActive || isPaused) return
                    // Typical RMS range is roughly -2 dB to 10 dB
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.06f, 1f)
                    onAmplitudeUpdate?.invoke(normalized)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (!isActive || isPaused) return
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            scheduleRestart(180L)
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            scheduleRestart(350L)
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            onErrorCallback?.invoke("Microphone permission is required for speech recognition.")
                            isActive = false
                        }
                        else -> {
                            scheduleRestart(400L)
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull().orEmpty().trim()
                    if (best.isNotBlank()) {
                        appendSegment(best)
                    }
                    currentPartial = ""
                    emitCombinedTranscript()
                    if (isActive && !isPaused) {
                        scheduleRestart(120L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    currentPartial = matches?.firstOrNull().orEmpty().trim()
                    emitCombinedTranscript()
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        startListeningIntent()
    }

    private fun startListeningIntent() {
        val recognizer = speechRecognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        }
        runCatching { recognizer.startListening(intent) }
            .onFailure {
                onErrorCallback?.invoke(it.localizedMessage ?: "Failed to start SpeechRecognizer.")
            }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.postDelayed({
            if (isActive && !isPaused) {
                startListeningIntent()
            }
        }, delayMs)
    }

    private fun appendSegment(text: String) {
        if (confirmedSegments.isNotEmpty()) {
            confirmedSegments.append(' ')
        }
        confirmedSegments.append(text.trim())
    }

    private fun emitCombinedTranscript() {
        val combined = buildString {
            append(confirmedSegments.toString().trim())
            if (currentPartial.isNotBlank()) {
                if (isNotEmpty()) append(' ')
                append(currentPartial)
            }
        }
        onTranscriptUpdate?.invoke(combined)
    }

    private fun destroyInternal() {
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }
}
