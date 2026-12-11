package com.example.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.TapLogApplication
import com.example.data.prefs.SettingsRepository

class DailyTaskReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settingsRepository = (applicationContext as? TapLogApplication)?.container?.settingsRepository
            ?: SettingsRepository(applicationContext)

        val settings = settingsRepository.getCurrentSettings()
        if (!settings.dailyReminderEnabled) {
            return Result.success()
        }

        PendingTasksDigestNotifier.showPendingTasksDigest(
            context = applicationContext,
            settingsRepository = settingsRepository,
            isManualPreview = false
        )

        // Chain tomorrow's 9:00 AM reminder reliably
        DailyReminderScheduler.scheduleNextMorningReminder(applicationContext)
        return Result.success()
    }
}
