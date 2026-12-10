package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.TapLogApplication
import com.example.data.prefs.TranscriptionEngine
import com.example.widget.TapLogQuickTileService
import com.example.widget.TapLogWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground microphone service enabling 1-tap voice capture directly from the
 * Home Screen widget, Lock Screen widget, Lock Screen shortcut, or Quick Settings tile
 * without needing to open TapLog.
 */
class TapLogRecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_TOGGLE_RECORDING
        val container = (application as TapLogApplication).container
        val recorder = container.audioRecorderManager

        // Always promote to foreground immediately when started via startForegroundService
        // so Android 14/15/16 never throws ForegroundServiceDidNotStartInTimeException.
        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        when (action) {
            ACTION_TOGGLE_RECORDING -> {
                if (recorder.state.value.isRecording) {
                    stopAndSaveFromService()
                } else {
                    startRecordingFromService(hasMicPerm)
                }
            }
            ACTION_START_RECORDING -> {
                if (!recorder.state.value.isRecording) {
                    startRecordingFromService(hasMicPerm)
                } else {
                    updateForegroundNotification()
                }
            }
            ACTION_STOP_AND_SAVE -> {
                stopAndSaveFromService()
            }
            ACTION_CANCEL_RECORDING -> {
                cancelRecordingFromService()
            }
            else -> {
                if (!recorder.state.value.isRecording) {
                    stopSelfSafely()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun startRecordingFromService(hasMicPermission: Boolean) {
        if (!hasMicPermission) {
            // Cannot hold microphone FGS without RECORD_AUDIO — open app to grant permission
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_REQUEST_MIC_PERMISSION, true)
            }
            runCatching { startActivity(launchIntent) }
            stopSelfSafely()
            return
        }

        val startedForeground = runCatching {
            val notification = buildRecordingNotification()
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            true
        }.getOrDefault(false)

        if (!startedForeground) {
            stopSelfSafely()
            return
        }

        val container = (application as TapLogApplication).container
        // Background/lockscreen capture always records crisp .m4a via MediaRecorder
        // so it works reliably even when the screen is locked and no Activity is visible.
        val started = container.audioRecorderManager.startRecording(TranscriptionEngine.GEMINI_MULTIMODAL)
        if (!started) {
            stopSelfSafely()
            return
        }

        recordingStartElapsedRealtime = SystemClock.elapsedRealtime()
        syncExternalSurfaces(isRecording = true, startElapsedRealtime = recordingStartElapsedRealtime)
    }

    private fun stopAndSaveFromService() {
        val container = (application as TapLogApplication).container
        val capture = container.audioRecorderManager.stopAndSave()
        recordingStartElapsedRealtime = 0L
        syncExternalSurfaces(isRecording = false, startElapsedRealtime = 0L)

        if (capture != null && (capture.audioFilePath.isNotBlank() || capture.liveTranscript.isNotBlank())) {
            serviceScope.launch {
                try {
                    container.tapLogRepository.saveRecordedCapture(
                        capture = capture,
                        fromBackground = true
                    )
                } finally {
                    stopSelfSafely()
                }
            }
        } else {
            stopSelfSafely()
        }
    }

    private fun cancelRecordingFromService() {
        val container = (application as TapLogApplication).container
        container.audioRecorderManager.cancelRecording()
        recordingStartElapsedRealtime = 0L
        syncExternalSurfaces(isRecording = false, startElapsedRealtime = 0L)
        stopSelfSafely()
    }

    private fun updateForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(NOTIFICATION_ID, buildRecordingNotification())
    }

    private fun stopSelfSafely() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun syncExternalSurfaces(isRecording: Boolean, startElapsedRealtime: Long) {
        TapLogWidgetProvider.updateAllWidgets(
            context = applicationContext,
            isRecording = isRecording,
            recordingStartElapsedRealtime = startElapsedRealtime
        )
        TapLogQuickTileService.requestTileUpdate(applicationContext)
    }

    private fun buildRecordingNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openAppPending = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, TapLogRecordingService::class.java).apply {
            action = ACTION_STOP_AND_SAVE
        }
        val stopPending = PendingIntent.getService(
            this,
            101,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, TapLogRecordingService::class.java).apply {
            action = ACTION_CANCEL_RECORDING
        }
        val cancelPending = PendingIntent.getService(
            this,
            102,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_mic)
            .setContentTitle("TapLog · Recording")
            .setContentText("Tap Stop & Save or tap the widget again to finish")
            .setOngoing(true)
            .setSilent(true)
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis())
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppPending)
            .addAction(R.drawable.ic_widget_stop, "Stop & Save", stopPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPending)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Voice Recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active voice capture indicator for TapLog widget and lock screen shortcuts"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_TOGGLE_RECORDING = "com.example.action.TOGGLE_RECORDING"
        const val ACTION_START_RECORDING = "com.example.action.START_RECORDING"
        const val ACTION_STOP_AND_SAVE = "com.example.action.STOP_AND_SAVE"
        const val ACTION_CANCEL_RECORDING = "com.example.action.CANCEL_RECORDING"

        private const val CHANNEL_ID = "taplog_recording_channel"
        private const val NOTIFICATION_ID = 4041

        @Volatile
        var recordingStartElapsedRealtime: Long = 0L

        fun toggleIntent(context: Context): Intent =
            Intent(context, TapLogRecordingService::class.java).apply {
                action = ACTION_TOGGLE_RECORDING
            }

        fun startToggle(context: Context) {
            val intent = toggleIntent(context)
            val app = context.applicationContext as? TapLogApplication
            val isAlreadyRecording = app?.container?.audioRecorderManager?.state?.value?.isRecording == true
            if (isAlreadyRecording) {
                context.startService(intent)
            } else {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
