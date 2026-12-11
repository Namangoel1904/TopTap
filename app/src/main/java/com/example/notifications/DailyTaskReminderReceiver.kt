package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.TapLogApplication
import com.example.data.prefs.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives the daily 9:00 AM alarm as well as reboot/update/timezone broadcasts
 * to ensure TapLog's morning pending-tasks digest stays scheduled automatically.
 */
class DailyTaskReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            ACTION_DAILY_REMINDER_ALARM -> {
                DailyReminderScheduler.triggerImmediateWorkerRun(context)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val settingsRepo = (context.applicationContext as? TapLogApplication)
                            ?.container?.settingsRepository
                            ?: SettingsRepository(context.applicationContext)
                        if (settingsRepo.getCurrentSettings().dailyReminderEnabled) {
                            DailyReminderScheduler.scheduleNextMorningReminder(context.applicationContext)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_DAILY_REMINDER_ALARM = "com.example.action.DAILY_TASK_REMINDER_ALARM"
    }
}
