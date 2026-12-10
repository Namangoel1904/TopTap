package com.example.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import com.example.data.prefs.TranscriptionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.ln
import kotlin.math.max

data class RecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val amplitudes: List<Float> = List(WAVEFORM_BAR_COUNT) { 0.06f },
    val liveTranscript: String = "",
    val activeEngine: TranscriptionEngine = TranscriptionEngine.GEMINI_MULTIMODAL,
    val errorMessage: String? = null
) {
    companion object {
        const val WAVEFORM_BAR_COUNT = 44
    }
}

data class RecordedCapture(
    val audioFilePath: String,
    val durationMs: Long,
    val liveTranscript: String,
    val engineUsed: TranscriptionEngine
)

class AudioRecorderManager(
    private val context: Context,
    private val hapticHelper: HapticHelper,
    private val speechRecognizerHelper: SpeechRecognizerHelper
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var mediaRecorder: MediaRecorder? = null
    private var currentOutputFile: File? = null
    private var activeEngine: TranscriptionEngine = TranscriptionEngine.GEMINI_MULTIMODAL
    private var usingSpeechFallback = false

    private var timerJob: Job? = null
    private var segmentStartMillis: Long = 0L
    private var accumulatedElapsedMs: Long = 0L

    @Volatile
    private var latestSpeechAmplitude: Float = 0.06f

    fun startRecording(engine: TranscriptionEngine): Boolean {
        if (_state.value.isRecording) return false

        activeEngine = engine
        accumulatedElapsedMs = 0L
        latestSpeechAmplitude = 0.06f
        usingSpeechFallback = engine == TranscriptionEngine.ON_DEVICE_SPEECH && speechRecognizerHelper.isAvailable()

        val startedOk = if (usingSpeechFallback) {
            startSpeechMode()
        } else {
            startMediaRecorderMode()
        }

        if (!startedOk) {
            return false
        }

        hapticHelper.clickStart()
        segmentStartMillis = System.currentTimeMillis()
        _state.value = RecordingState(
            isRecording = true,
            isPaused = false,
            elapsedMs = 0L,
            amplitudes = List(RecordingState.WAVEFORM_BAR_COUNT) { 0.06f },
            liveTranscript = "",
            activeEngine = if (usingSpeechFallback) TranscriptionEngine.ON_DEVICE_SPEECH else TranscriptionEngine.GEMINI_MULTIMODAL,
            errorMessage = null
        )
        startPollingLoop()
        return true
    }

    private fun startMediaRecorderMode(): Boolean {
        return try {
            val recordingsDir = File(context.filesDir, "recordings").apply {
                if (!exists()) mkdirs()
            }
            val outputFile = File(recordingsDir, "taplog_${System.currentTimeMillis()}.m4a")
            currentOutputFile = outputFile

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(96000)
                setAudioChannels(1)
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            true
        } catch (e: Exception) {
            releaseRecorderSafely()
            currentOutputFile?.delete()
            currentOutputFile = null
            _state.update {
                it.copy(
                    isRecording = false,
                    errorMessage = "Could not start microphone: ${e.localizedMessage ?: "Hardware busy"}"
                )
            }
            false
        }
    }

    private fun startSpeechMode(): Boolean {
        currentOutputFile = null
        speechRecognizerHelper.start(
            onTranscript = { text ->
                _state.update { it.copy(liveTranscript = text) }
            },
            onAmplitude = { amp ->
                latestSpeechAmplitude = amp
            },
            onError = { err ->
                _state.update { it.copy(errorMessage = err) }
            }
        )
        return true
    }

    fun pauseRecording() {
        val current = _state.value
        if (!current.isRecording || current.isPaused) return

        accumulatedElapsedMs += (System.currentTimeMillis() - segmentStartMillis).coerceAtLeast(0L)
        if (usingSpeechFallback) {
            speechRecognizerHelper.pause()
        } else {
            runCatching { mediaRecorder?.pause() }
        }
        hapticHelper.subtleTick()
        _state.update { it.copy(isPaused = true, elapsedMs = accumulatedElapsedMs) }
    }

    fun resumeRecording() {
        val current = _state.value
        if (!current.isRecording || !current.isPaused) return

        segmentStartMillis = System.currentTimeMillis()
        if (usingSpeechFallback) {
            speechRecognizerHelper.resume()
        } else {
            runCatching { mediaRecorder?.resume() }
        }
        hapticHelper.subtleTick()
        _state.update { it.copy(isPaused = false) }
    }

    fun stopAndSave(): RecordedCapture? {
        val current = _state.value
        if (!current.isRecording) return null

        stopPollingLoop()
        val totalDuration = if (current.isPaused) {
            accumulatedElapsedMs
        } else {
            accumulatedElapsedMs + (System.currentTimeMillis() - segmentStartMillis).coerceAtLeast(0L)
        }

        val capture = if (usingSpeechFallback) {
            val transcript = speechRecognizerHelper.stopAndGetTranscript()
            RecordedCapture(
                audioFilePath = "",
                durationMs = totalDuration,
                liveTranscript = transcript,
                engineUsed = TranscriptionEngine.ON_DEVICE_SPEECH
            )
        } else {
            val file = currentOutputFile
            runCatching { mediaRecorder?.stop() }
            releaseRecorderSafely()
            currentOutputFile = null
            if (file != null && file.exists() && file.length() > 0L) {
                RecordedCapture(
                    audioFilePath = file.absolutePath,
                    durationMs = max(totalDuration, 300L),
                    liveTranscript = "",
                    engineUsed = TranscriptionEngine.GEMINI_MULTIMODAL
                )
            } else {
                file?.delete()
                null
            }
        }

        hapticHelper.doubleClickStop()
        _state.value = RecordingState(activeEngine = activeEngine)
        return capture
    }

    fun cancelRecording() {
        if (!_state.value.isRecording) return
        stopPollingLoop()
        if (usingSpeechFallback) {
            speechRecognizerHelper.cancel()
        } else {
            runCatching { mediaRecorder?.stop() }
            releaseRecorderSafely()
            currentOutputFile?.delete()
            currentOutputFile = null
        }
        hapticHelper.subtleTick()
        _state.value = RecordingState(activeEngine = activeEngine)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun startPollingLoop() {
        stopPollingLoop()
        timerJob = scope.launch {
            while (isActive) {
                delay(65L)
                val current = _state.value
                if (!current.isRecording) break
                if (current.isPaused) continue

                val elapsed = accumulatedElapsedMs + (System.currentTimeMillis() - segmentStartMillis).coerceAtLeast(0L)
                val nextAmp = if (usingSpeechFallback) {
                    latestSpeechAmplitude
                } else {
                    val rawAmp = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    normalizeAmplitude(rawAmp)
                }

                _state.update { state ->
                    val updatedBars = state.amplitudes.drop(1) + nextAmp
                    state.copy(
                        elapsedMs = elapsed,
                        amplitudes = updatedBars
                    )
                }
            }
        }
    }

    private fun stopPollingLoop() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun normalizeAmplitude(rawAmplitude: Int): Float {
        if (rawAmplitude <= 120) return 0.07f
        // Logarithmic curve gives natural voice responsiveness across soft and loud speech
        val db = ln(rawAmplitude.toDouble() / 120.0) / ln(32767.0 / 120.0)
        return db.toFloat().coerceIn(0.08f, 1.0f)
    }

    private fun releaseRecorderSafely() {
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
    }
}
