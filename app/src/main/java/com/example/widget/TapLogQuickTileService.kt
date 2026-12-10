package com.example.widget

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.R
import com.example.TapLogApplication
import com.example.service.TapLogRecordingService

/**
 * Quick Settings tile usable directly from the lock screen or notification shade
 * to start/stop TapLog voice capture with haptic feedback.
 */
class TapLogQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        TapLogRecordingService.startToggle(applicationContext)
        // Optimistically update tile state; service will also broadcast exact state
        refreshTileState(toggled = true)
    }

    private fun refreshTileState(toggled: Boolean = false) {
        val tile = qsTile ?: return
        val app = applicationContext as? TapLogApplication
        val currentlyRecording = app?.container?.audioRecorderManager?.state?.value?.isRecording == true
        val showRecording = if (toggled) !currentlyRecording else currentlyRecording

        tile.state = if (showRecording) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (showRecording) "Stop TapLog" else "TapLog"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (showRecording) "Recording…" else "Tap to record"
        }
        tile.icon = Icon.createWithResource(
            this,
            if (showRecording) R.drawable.ic_widget_stop else R.drawable.ic_widget_mic
        )
        tile.updateTile()
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, TapLogQuickTileService::class.java)
                )
            }
        }
    }
}
