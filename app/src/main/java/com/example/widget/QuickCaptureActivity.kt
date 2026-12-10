package com.example.widget

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.TapLogApplication
import com.example.audio.RecordingState
import com.example.service.TapLogRecordingService
import com.example.ui.components.RealtimeWaveformCanvas
import com.example.ui.components.TapLogFormatters
import com.example.ui.theme.CoralRecordAccent
import com.example.ui.theme.CoralRecordDim
import com.example.ui.theme.MatteCardSurface
import com.example.ui.theme.MatteCharcoal
import com.example.ui.theme.MatteElevatedSurface
import com.example.ui.theme.MatteHairline
import com.example.ui.theme.MatteHairlineStrong
import com.example.ui.theme.MonoTimerStyle
import com.example.ui.theme.TapLogTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Lock-screen-safe instant voice capture screen triggered by the Pixel Lock Screen
 * bottom-left Note-taking shortcut (ACTION_CREATE_NOTE) parallel to the Camera icon.
 *
 * Strictly privacy-safe: never exposes existing notes on the lock screen.
 * Immediately starts recording (1 haptic click) and stops/saves to background Gemini
 * processing (2 haptic clicks) when tapped again.
 */
class QuickCaptureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val container = (application as TapLogApplication).container
        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasMicPermission) {
            if (!container.audioRecorderManager.state.value.isRecording) {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, TapLogRecordingService::class.java).apply {
                        action = TapLogRecordingService.ACTION_START_RECORDING
                    }
                )
            }
        }

        setContent {
            TapLogTheme {
                val recordingState by container.audioRecorderManager.state.collectAsStateWithLifecycle()
                QuickCaptureLockScreenContent(
                    hasMicPermission = hasMicPermission,
                    recordingState = recordingState,
                    onStopAndSave = {
                        startService(
                            Intent(this, TapLogRecordingService::class.java).apply {
                                action = TapLogRecordingService.ACTION_STOP_AND_SAVE
                            }
                        )
                        finish()
                    },
                    onPauseResume = {
                        if (recordingState.isPaused) {
                            container.audioRecorderManager.resumeRecording()
                        } else {
                            container.audioRecorderManager.pauseRecording()
                        }
                    },
                    onCancel = {
                        startService(
                            Intent(this, TapLogRecordingService::class.java).apply {
                                action = TapLogRecordingService.ACTION_CANCEL_RECORDING
                            }
                        )
                        finish()
                    },
                    onOpenAppForPermission = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                putExtra(MainActivity.EXTRA_REQUEST_MIC_PERMISSION, true)
                            }
                        )
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun QuickCaptureLockScreenContent(
    hasMicPermission: Boolean,
    recordingState: RecordingState,
    onStopAndSave: () -> Unit,
    onPauseResume: () -> Unit,
    onCancel: () -> Unit,
    onOpenAppForPermission: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MatteCharcoal)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (!hasMicPermission) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                shape = RoundedCornerShape(18.dp),
                color = MatteCardSurface,
                border = BorderStroke(1.dp, MatteHairline)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.record_permission_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Open TapLog once to grant microphone permission, then lock screen capture will start instantly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        onClick = onOpenAppForPermission,
                        shape = RoundedCornerShape(10.dp),
                        color = CoralRecordAccent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("lockscreen_open_permission")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Open TapLog",
                                style = MaterialTheme.typography.labelLarge,
                                color = androidx.compose.ui.graphics.Color.White
                            )
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 24.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(
                                    if (recordingState.isPaused) TextMuted else CoralRecordAccent,
                                    CircleShape
                                )
                        )
                        Text(
                            text = if (recordingState.isPaused) "TAPLOG · PAUSED" else "TAPLOG · RECORDING",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (recordingState.isPaused) TextSecondary else CoralRecordAccent
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = TapLogFormatters.formatElapsedTimer(recordingState.elapsedMs),
                        style = MonoTimerStyle,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Saves locally & processes in background",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                // Live Waveform
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MatteCardSurface,
                    border = BorderStroke(1.dp, MatteHairline)
                ) {
                    RealtimeWaveformCanvas(
                        amplitudes = recordingState.amplitudes,
                        isPaused = recordingState.isPaused,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }

                // Bottom Thumb Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // Cancel
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            onClick = onCancel,
                            modifier = Modifier
                                .size(58.dp)
                                .testTag("lockscreen_cancel_button"),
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
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Cancel", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }

                    // Giant Stop & Save
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(CircleShape)
                                .background(CoralRecordDim)
                                .border(2.dp, CoralRecordAccent, CircleShape)
                                .clickable(onClick = onStopAndSave)
                                .testTag("lockscreen_stop_save_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(70.dp)
                                    .clip(CircleShape)
                                    .background(CoralRecordAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = stringResource(R.string.record_stop_save_desc),
                                    tint = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Stop & Process",
                            style = MaterialTheme.typography.labelMedium,
                            color = CoralRecordAccent
                        )
                    }

                    // Pause / Resume
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            onClick = onPauseResume,
                            modifier = Modifier
                                .size(58.dp)
                                .testTag("lockscreen_pause_resume_button"),
                            shape = CircleShape,
                            color = MatteElevatedSurface,
                            border = BorderStroke(1.dp, MatteHairlineStrong)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (recordingState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = stringResource(
                                        if (recordingState.isPaused) R.string.record_resume_desc else R.string.record_pause_desc
                                    ),
                                    tint = TextPrimary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            if (recordingState.isPaused) "Resume" else "Pause",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }
        }
    }
}
