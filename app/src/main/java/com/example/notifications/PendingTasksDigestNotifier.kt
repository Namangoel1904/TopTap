package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.LogCategory
import com.example.data.local.LogEntryEntity
import com.example.data.local.TapLogDatabase
import com.example.data.prefs.SettingsRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PendingTaskDigestItem(
    val text: String,
    val sourceLogTitle: String,
    val entryId: Long
)

sealed class DigestNotificationResult {
    data class Sent(val taskCount: Int, val logCount: Int) : DigestNotificationResult()
    data object NoPendingTasks : DigestNotificationResult()
    data object AlreadySentToday : DigestNotificationResult()
    data object PermissionDenied : DigestNotificationResult()
}

object PendingTasksDigestNotifier {

    const val CHANNEL_ID = "taplog_daily_task_digest"
    const val NOTIFICATION_ID = 4109

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily 9:00 AM Task Digest",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Morning reminder summarizing all pending tasks across your TapLog voice recordings."
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun collectPendingTasks(entries: List<LogEntryEntity>): List<PendingTaskDigestItem> {
        val result = mutableListOf<PendingTaskDigestItem>()
        for (entry in entries) {
            val unchecked = entry.extractedTasks.filter { !it.isCompleted }
            if (unchecked.isNotEmpty()) {
                unchecked.forEach { task ->
                    result.add(
                        PendingTaskDigestItem(
                            text = task.text.trim(),
                            sourceLogTitle = entry.title.trim(),
                            entryId = entry.id
                        )
                    )
                }
            } else if (entry.category == LogCategory.TASK && entry.extractedTasks.isEmpty()) {
                val label = entry.title.trim().ifBlank { entry.cleanSummary.trim() }
                if (label.isNotBlank()) {
                    result.add(
                        PendingTaskDigestItem(
                            text = label,
                            sourceLogTitle = "Task Log",
                            entryId = entry.id
                        )
                    )
                }
            }
        }
        return result
    }

    suspend fun showPendingTasksDigest(
        context: Context,
        settingsRepository: SettingsRepository,
        isManualPreview: Boolean = false
    ): DigestNotificationResult {
        if (!hasNotificationPermission(context)) {
            return DigestNotificationResult.PermissionDenied
        }

        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (!isManualPreview) {
            val lastDay = settingsRepository.getLastDigestNotifiedDay()
            if (lastDay == todayKey) {
                return DigestNotificationResult.AlreadySentToday
            }
        }

        val dao = TapLogDatabase.getInstance(context).logEntryDao()
        val entries = dao.getAllEntriesOnce()
        val pendingTasks = collectPendingTasks(entries)

        if (pendingTasks.isEmpty() && !isManualPreview) {
            return DigestNotificationResult.NoPendingTasks
        }

        ensureChannel(context)

        val openTasksIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TASKS_FILTER, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openTasksIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val uniqueLogCount = pendingTasks.map { it.entryId }.distinct().size
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_mic)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        if (pendingTasks.isEmpty()) {
            builder
                .setContentTitle("Morning Tasks Digest · All caught up")
                .setContentText("No pending tasks across your TapLog recordings.")
        } else {
            val count = pendingTasks.size
            val title = "Morning Tasks Digest · $count pending"
            val firstTask = pendingTasks.first().text
            val collapsedText = if (count == 1) {
                firstTask
            } else {
                "$firstTask (+${count - 1} more)"
            }

            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle(title)

            val maxLines = 6
            pendingTasks.take(maxLines).forEach { item ->
                val line = if (item.sourceLogTitle.isNotBlank() &&
                    item.sourceLogTitle != "Task Log" &&
                    !item.text.equals(item.sourceLogTitle, ignoreCase = true)
                ) {
                    "• ${item.text}  (${item.sourceLogTitle})"
                } else {
                    "• ${item.text}"
                }
                inboxStyle.addLine(line)
            }

            val summaryLine = if (count > maxLines) {
                "+${count - maxLines} more pending across $uniqueLogCount logs · Tap to review"
            } else {
                "$count pending task${if (count == 1) "" else "s"} across $uniqueLogCount log${if (uniqueLogCount == 1) "" else "s"}"
            }
            inboxStyle.setSummaryText(summaryLine)

            builder
                .setContentTitle(title)
                .setContentText(collapsedText)
                .setStyle(inboxStyle)
                .setNumber(count)
        }

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
            if (!isManualPreview) {
                settingsRepository.setLastDigestNotifiedDay(todayKey)
            }
            DigestNotificationResult.Sent(pendingTasks.size, uniqueLogCount)
        } catch (_: SecurityException) {
            DigestNotificationResult.PermissionDenied
        }
    }
}
