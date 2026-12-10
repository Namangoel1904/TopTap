package com.example.data.repository

import com.example.data.local.LogCategory
import com.example.data.local.LogEntryEntity
import com.example.data.local.SyncStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MarkdownExporter {

    private val dateTimeFormat = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
    private val dateHeaderFormat = SimpleDateFormat("EEEE, MMM d, yyyy", Locale.getDefault())
    private val timeOnlyFormat = SimpleDateFormat("h:mm a", Locale.getDefault())

    fun entryToMarkdown(entry: LogEntryEntity): String = buildString {
        appendLine("# ${entry.title}")
        appendLine()
        val tagsText = if (entry.tags.isNotEmpty()) {
            " · " + entry.tags.joinToString(" ") { "#$it" }
        } else ""
        appendLine("_${entry.category.displayLabel} · ${dateTimeFormat.format(Date(entry.createdAt))}${tagsText}_")
        appendLine()

        if (entry.cleanSummary.isNotBlank()) {
            appendLine("## Summary")
            appendLine(entry.cleanSummary)
            appendLine()
        }

        if (entry.extractedTasks.isNotEmpty()) {
            appendLine("## Action Items")
            entry.extractedTasks.forEach { task ->
                val mark = if (task.isCompleted) "x" else " "
                appendLine("- [$mark] ${task.text}")
            }
            appendLine()
        }

        if (entry.rawTranscript.isNotBlank()) {
            appendLine("## Transcript")
            appendLine("> ${entry.rawTranscript.replace("\n", "\n> ")}")
        }
    }.trim()

    fun compileTodaysDigest(entries: List<LogEntryEntity>, nowMillis: Long = System.currentTimeMillis()): String {
        val dateLabel = dateHeaderFormat.format(Date(nowMillis))
        if (entries.isEmpty()) {
            return "# TapLog Digest — $dateLabel\n\n_No voice captures logged today._"
        }

        val tasksEntries = entries.filter { it.category == LogCategory.TASK }
        val ideasEntries = entries.filter { it.category == LogCategory.IDEA }
        val notesEntries = entries.filter { it.category == LogCategory.NOTE }
        val rawOrPending = entries.filter { it.category == LogCategory.RAW }

        val allActionItems = entries.flatMap { entry ->
            entry.extractedTasks.map { task -> entry.title to task }
        }

        return buildString {
            appendLine("# TapLog Digest — $dateLabel")
            appendLine("_${entries.size} captures · ${allActionItems.size} action items_")
            appendLine()

            if (allActionItems.isNotEmpty()) {
                appendLine("## Action Items")
                allActionItems.forEach { (_, task) ->
                    val mark = if (task.isCompleted) "x" else " "
                    appendLine("- [$mark] ${task.text}")
                }
                appendLine()
            }

            if (tasksEntries.isNotEmpty()) {
                appendLine("## Tasks")
                tasksEntries.forEach { entry ->
                    appendEntryBullet(entry)
                }
                appendLine()
            }

            if (ideasEntries.isNotEmpty()) {
                appendLine("## Ideas")
                ideasEntries.forEach { entry ->
                    appendEntryBullet(entry)
                }
                appendLine()
            }

            if (notesEntries.isNotEmpty()) {
                appendLine("## Notes")
                notesEntries.forEach { entry ->
                    appendEntryBullet(entry)
                }
                appendLine()
            }

            if (rawOrPending.isNotEmpty()) {
                appendLine("## Unprocessed / Raw")
                rawOrPending.forEach { entry ->
                    val statusTag = if (entry.syncStatus != SyncStatus.PROCESSED) " [${entry.syncStatus.displayLabel}]" else ""
                    appendLine("- **${entry.title}**$statusTag (${timeOnlyFormat.format(Date(entry.createdAt))})")
                    val preview = entry.cleanSummary.ifBlank { entry.rawTranscript }
                    if (preview.isNotBlank()) {
                        appendLine("  $preview")
                    }
                }
                appendLine()
            }
        }.trim()
    }

    private fun StringBuilder.appendEntryBullet(entry: LogEntryEntity) {
        val time = timeOnlyFormat.format(Date(entry.createdAt))
        val tags = if (entry.tags.isNotEmpty()) " " + entry.tags.joinToString(" ") { "`#$it`" } else ""
        appendLine("- **${entry.title}** ($time)$tags")
        val body = entry.cleanSummary.ifBlank { entry.rawTranscript }
        if (body.isNotBlank()) {
            appendLine("  $body")
        }
    }
}
