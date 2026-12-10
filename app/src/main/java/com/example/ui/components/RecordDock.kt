package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.RecordingState
import com.example.data.prefs.TranscriptionEngine
import com.example.ui.theme.CoralRecordAccent
import com.example.ui.theme.CoralRecordBorder
import com.example.ui.theme.CoralRecordDim
import com.example.ui.theme.MatteCharcoal
import com.example.ui.theme.MatteDockSurface
import com.example.ui.theme.MatteElevatedSurface
import com.example.ui.theme.MatteHairline
import com.example.ui.theme.MatteHairlineStrong
import com.example.ui.theme.MonoTimerStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun RecordDock(
    recordingState: RecordingState,
    configuredEngine: TranscriptionEngine,
    hasApiKey: Boolean,
    onStartRecord: () -> Unit,
    onStopAndSave: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MatteDockSurface,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalDivider(thickness = 1.dp, color = MatteHairline)

            AnimatedContent(
                targetState = recordingState.isRecording,
                transitionSpec = {
                    fadeIn(spring(stiffness = Spring.StiffnessMedium)) togetherWith
                        fadeOut(spring(stiffness = Spring.StiffnessMedium))
                },
                label = "record_dock_transition",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
            ) { isRecording ->
                if (isRecording) {
                    ActiveRecordingConsole(
                        state = recordingState,
                        onStopAndSave = onStopAndSave,
                        onPause = onPause,
                        onResume = onResume,
                        onCancel = onCancel
                    )
                } else {
                    IdleRecordBar(
                        configuredEngine = configuredEngine,
                        hasApiKey = hasApiKey,
                        onStartRecord = onStartRecord
                    )
                }
            }
        }
    }
}

@Composable
private fun IdleRecordBar(
    configuredEngine: TranscriptionEngine,
    hasApiKey: Boolean,
    onStartRecord: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Engine indicator
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (configuredEngine == TranscriptionEngine.GEMINI_MULTIMODAL) {
                        "GEMINI AUDIO"
                    } else {
                        "ON-DEVICE"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (hasApiKey) "Auto-triage ready" else "Offline local save",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Center: Giant thumb-friendly matte coral-red Record button
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(CoralRecordDim)
                    .border(2.dp, CoralRecordBorder, CircleShape)
                    .clickable(onClick = onStartRecord)
                    .testTag("record_start_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(CoralRecordAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = stringResource(R.string.record_start_desc),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            // Right: Balanced tactile hint
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = "AAC .M4A",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Tap to log",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ActiveRecordingConsole(
    state: RecordingState,
    onStopAndSave: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "rec_dot_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_dot_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Status & Monospace Elapsed Timer Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .alpha(if (state.isPaused) 1f else pulseAlpha)
                        .background(
                            color = if (state.isPaused) TextMuted else CoralRecordAccent,
                            shape = CircleShape
                        )
                )
                Text(
                    text = if (state.isPaused) {
                        stringResource(R.string.record_state_paused)
                    } else {
                        stringResource(R.string.record_state_live)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (state.isPaused) TextSecondary else CoralRecordAccent
                )
            }

            Text(
                text = TapLogFormatters.formatElapsedTimer(state.elapsedMs),
                style = MonoTimerStyle,
                color = TextPrimary,
                modifier = Modifier.testTag("recording_elapsed_timer")
            )

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MatteElevatedSurface,
                border = BorderStroke(1.dp, MatteHairline)
            ) {
                Text(
                    text = if (state.activeEngine == TranscriptionEngine.ON_DEVICE_SPEECH) "SPEECH" else "M4A",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Real-time amplitude bar waveform bay
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(12.dp),
            color = MatteCharcoal,
            border = BorderStroke(1.dp, MatteHairline)
        ) {
            RealtimeWaveformCanvas(
                amplitudes = state.amplitudes,
                isPaused = state.isPaused,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        // Live dictation preview when SpeechRecognizer mode is active
        if (state.activeEngine == TranscriptionEngine.ON_DEVICE_SPEECH) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = state.liveTranscript.ifBlank { "Listening on-device…" },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.liveTranscript.isBlank()) TextMuted else TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Thumb-friendly Cancel / Stop & Save / Pause-Resume controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            // Cancel button
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    onClick = onCancel,
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("record_cancel_button"),
                    shape = CircleShape,
                    color = MatteElevatedSurface,
                    border = BorderStroke(1.dp, MatteHairlineStrong)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.record_cancel_desc),
                            tint = TextSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Cancel",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            // Giant Stop & Save button
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(CoralRecordDim)
                        .border(2.dp, CoralRecordAccent, CircleShape)
                        .clickable(onClick = onStopAndSave)
                        .testTag("record_stop_save_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(CoralRecordAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = stringResource(R.string.record_stop_save_desc),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Save",
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralRecordAccent
                )
            }

            // Pause / Resume button
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    onClick = if (state.isPaused) onResume else onPause,
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("record_pause_resume_button"),
                    shape = CircleShape,
                    color = MatteElevatedSurface,
                    border = BorderStroke(
                        1.dp,
                        if (state.isPaused) CoralRecordAccent else MatteHairlineStrong
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = stringResource(
                                if (state.isPaused) R.string.record_resume_desc else R.string.record_pause_desc
                            ),
                            tint = if (state.isPaused) CoralRecordAccent else TextPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (state.isPaused) "Resume" else "Pause",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }
    }
}
