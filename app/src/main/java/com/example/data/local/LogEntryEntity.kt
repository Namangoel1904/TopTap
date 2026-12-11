package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass
import java.util.UUID

enum class LogCategory(val displayLabel: String) {
    TASK("Task"),
    IDEA("Idea"),
    NOTE("Note"),
    RAW("Raw")
}

enum class SyncStatus(val displayLabel: String) {
    PENDING("Pending"),
    PROCESSING("Processing"),
    PROCESSED("Processed"),
    FAILED("Failed")
}

@JsonClass(generateAdapter = true)
data class ExtractedTask(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isCompleted: Boolean = false
)

@Entity(tableName = "log_entries")
data class LogEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val rawTranscript: String,
    val cleanSummary: String,
    val category: LogCategory,
    val extractedTasks: List<ExtractedTask>,
    val tags: List<String>,
    val audioFilePath: String,
    val durationMs: Long,
    val createdAt: Long,
    val syncStatus: SyncStatus,
    val errorMessage: String? = null,
    val imagePaths: List<String> = emptyList()
)
