package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Schedules TapLog's daily 9:00 AM pending-tasks digest using both:
 * 1. WorkManager unique OneTimeWorkRequest (survives reboots & process kills)
 * 2. Doze-aware AlarmManager.setAndAllowWhileIdle (zero special exact-alarm permission required)
 *
 * Daily calendar-day deduplication in [PendingTasksDigestNotifier] guarantees at most one
 * morning notification per day.
 */
object DailyReminderScheduler {

    const val REMINDER_HOUR = 9
    const val REMINDER_MINUTE = 0
    private const val WORK_NAME = "taplog_daily_9am_task_digest"
    private const val ALARM_REQUEST_CODE = 9001

    fun scheduleNextMorningReminder(context: Context) {
        val appContext = context.applicationContext
        val nowMillis = System.currentTimeMillis()
        val triggerAtMillis = nextTriggerTimeMillis(nowMillis)
        val delayMillis = (triggerAtMillis - nowMillis).coerceAtLeast(60_000L)

        // 1. Schedule WorkManager backup / primary worker
        val workRequest = OneTimeWorkRequestBuilder<DailyTaskReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            workRequest
        )

        // 2. Schedule Doze-friendly AlarmManager wakeup (requires no SCHEDULE_EXACT_ALARM permission)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(appContext)
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    fun triggerImmediateWorkerRun(context: Context) {
        val workRequest = OneTimeWorkRequestBuilder<DailyTaskReminderWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            workRequest
        )
    }

    fun cancelDailyReminder(context: Context) {
        val appContext = context.applicationContext
        WorkManager.getInstance(appContext).cancelUniqueWork(WORK_NAME)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            alarmManager.cancel(buildAlarmPendingIntent(appContext))
        }
    }

    fun nextTriggerTimeMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, REMINDER_HOUR)
            set(Calendar.MINUTE, REMINDER_MINUTE)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis + 30_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DailyTaskReminderReceiver::class.java).apply {
            action = DailyTaskReminderReceiver.ACTION_DAILY_REMINDER_ALARM
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
