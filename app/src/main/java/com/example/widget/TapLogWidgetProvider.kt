package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.example.R
import com.example.TapLogApplication
import com.example.service.TapLogRecordingService

class TapLogWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val app = context.applicationContext as? TapLogApplication
        val isRecording = app?.container?.audioRecorderManager?.state?.value?.isRecording == true
        val startElapsed = TapLogRecordingService.recordingStartElapsedRealtime
            .takeIf { it > 0L } ?: SystemClock.elapsedRealtime()

        for (appWidgetId in appWidgetIds) {
            val views = buildRemoteViews(
                context = context,
                isRecording = isRecording,
                recordingStartElapsedRealtime = startElapsed
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    companion object {
        private const val REQUEST_START_RECORDING = 5001
        private const val REQUEST_STOP_RECORDING = 5002

        fun updateAllWidgets(
            context: Context,
            isRecording: Boolean,
            recordingStartElapsedRealtime: Long = 0L
        ) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, TapLogWidgetProvider::class.java)
            val ids = appWidgetManager.getAppWidgetIds(componentName)
            if (ids.isEmpty()) return

            val baseTime = if (recordingStartElapsedRealtime > 0L) {
                recordingStartElapsedRealtime
            } else {
                SystemClock.elapsedRealtime()
            }

            val views = buildRemoteViews(
                context = context,
                isRecording = isRecording,
                recordingStartElapsedRealtime = baseTime
            )
            for (id in ids) {
                appWidgetManager.updateAppWidget(id, views)
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val appWidgetManager = AppWidgetManager.getInstance(context)
            if (!appWidgetManager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, TapLogWidgetProvider::class.java)
            return appWidgetManager.requestPinAppWidget(provider, null, null)
        }

        private fun buildRemoteViews(
            context: Context,
            isRecording: Boolean,
            recordingStartElapsedRealtime: Long
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_taplog_record)

            if (isRecording) {
                views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_recording)
                views.setImageViewResource(R.id.widget_action_icon, R.drawable.ic_widget_stop)
                views.setContentDescription(
                    R.id.widget_action_icon,
                    context.getString(R.string.record_stop_save_desc)
                )
                views.setViewVisibility(R.id.widget_status_label, View.GONE)
                views.setViewVisibility(R.id.widget_chronometer, View.VISIBLE)
                views.setChronometer(
                    R.id.widget_chronometer,
                    recordingStartElapsedRealtime,
                    "%s",
                    true
                )

                val stopIntent = Intent(context, TapLogRecordingService::class.java).apply {
                    action = TapLogRecordingService.ACTION_STOP_AND_SAVE
                }
                val stopPendingIntent = PendingIntent.getService(
                    context,
                    REQUEST_STOP_RECORDING,
                    stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, stopPendingIntent)
            } else {
                views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.bg_widget_idle)
                views.setImageViewResource(R.id.widget_action_icon, R.drawable.ic_widget_mic)
                views.setContentDescription(
                    R.id.widget_action_icon,
                    context.getString(R.string.record_start_desc)
                )
                views.setViewVisibility(R.id.widget_status_label, View.VISIBLE)
                views.setTextViewText(R.id.widget_status_label, "TAPLOG")
                views.setViewVisibility(R.id.widget_chronometer, View.GONE)
                views.setChronometer(
                    R.id.widget_chronometer,
                    SystemClock.elapsedRealtime(),
                    "%s",
                    false
                )

                // Direct PendingIntent.getForegroundService carries the Android 14/15/16
                // App Widget while-in-use microphone FGS exemption.
                val startIntent = Intent(context, TapLogRecordingService::class.java).apply {
                    action = TapLogRecordingService.ACTION_START_RECORDING
                }
                val startPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    PendingIntent.getForegroundService(
                        context,
                        REQUEST_START_RECORDING,
                        startIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                } else {
                    PendingIntent.getService(
                        context,
                        REQUEST_START_RECORDING,
                        startIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
                views.setOnClickPendingIntent(R.id.widget_root, startPendingIntent)
            }

            return views
        }
    }
}
