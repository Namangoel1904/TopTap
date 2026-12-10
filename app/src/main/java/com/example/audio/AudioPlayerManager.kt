package com.example.audio

import android.media.MediaPlayer
import android.media.PlaybackParams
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

data class AudioPlaybackState(
    val filePath: String? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val error: String? = null
)

class AudioPlayerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    fun prepareIfNeeded(filePath: String, fallbackDurationMs: Long) {
        if (filePath.isBlank()) {
            release()
            return
        }
        if (_state.value.filePath == filePath && mediaPlayer != null) return

        release()
        val file = File(filePath)
        if (!file.exists()) {
            _state.value = AudioPlaybackState(
                filePath = filePath,
                durationMs = fallbackDurationMs,
                error = "Audio file not found on device."
            )
            return
        }

        runCatching {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    progressJob?.cancel()
                    _state.update {
                        it.copy(isPlaying = false, currentPositionMs = 0L)
                    }
                    runCatching { seekTo(0) }
                }
            }
            mediaPlayer = player
            _state.value = AudioPlaybackState(
                filePath = filePath,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = player.duration.toLong().coerceAtLeast(fallbackDurationMs),
                speed = 1.0f,
                error = null
            )
        }.onFailure { err ->
            _state.value = AudioPlaybackState(
                filePath = filePath,
                durationMs = fallbackDurationMs,
                error = err.localizedMessage ?: "Unable to load audio recording."
            )
        }
    }

    fun togglePlayPause(filePath: String, fallbackDurationMs: Long) {
        if (_state.value.filePath != filePath || mediaPlayer == null) {
            prepareIfNeeded(filePath, fallbackDurationMs)
        }
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            runCatching { player.pause() }
            progressJob?.cancel()
            _state.update { it.copy(isPlaying = false, currentPositionMs = player.currentPosition.toLong()) }
        } else {
            runCatching {
                applySpeed(player, _state.value.speed)
                player.start()
            }
            _state.update { it.copy(isPlaying = true) }
            startProgressTracking()
        }
    }

    fun seekTo(positionMs: Long) {
        val player = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        runCatching { player.seekTo(clamped.toInt()) }
        _state.update { it.copy(currentPositionMs = clamped) }
    }

    fun cycleSpeed() {
        val speeds = listOf(1.0f, 1.25f, 1.5f, 2.0f)
        val currentIdx = speeds.indexOf(_state.value.speed).takeIf { it >= 0 } ?: 0
        val nextSpeed = speeds[(currentIdx + 1) % speeds.size]
        _state.update { it.copy(speed = nextSpeed) }
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            applySpeed(player, nextSpeed)
        }
    }

    private fun applySpeed(player: MediaPlayer, speed: Float) {
        runCatching {
            val params = player.playbackParams ?: PlaybackParams()
            params.speed = speed
            player.playbackParams = params
        }
    }

    private fun startProgressTracking() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val player = mediaPlayer ?: break
                if (!player.isPlaying) break
                _state.update {
                    it.copy(
                        currentPositionMs = player.currentPosition.toLong(),
                        durationMs = player.duration.toLong().coerceAtLeast(it.durationMs)
                    )
                }
                delay(100L)
            }
        }
    }

    fun release() {
        progressJob?.cancel()
        progressJob = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        _state.value = AudioPlaybackState()
    }
}
