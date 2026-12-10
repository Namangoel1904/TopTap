package com.example.data.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.audio.RecordedCapture
import com.example.data.local.ExtractedTask
import com.example.data.local.LogCategory
import com.example.data.local.LogEntryDao
import com.example.data.local.LogEntryEntity
import com.example.data.local.SyncStatus
import com.example.data.prefs.SettingsRepository
import com.example.data.prefs.TranscriptionEngine
import com.example.data.remote.GeminiTriageService
import com.example.data.remote.LocalHeuristicTriage
import com.example.data.remote.ModelsFetchResult
import com.example.worker.TriageWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class TapLogRepository(
    private val context: Context,
    private val dao: LogEntryDao,
    private val settingsRepository: SettingsRepository,
    private val geminiService: GeminiTriageService,
    private val triageProcessor: TriageProcessor
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val allEntries: Flow<List<LogEntryEntity>> = dao.observeAllEntries()

    fun observeEntry(id: Long): Flow<LogEntryEntity?> = dao.observeEntryById(id)

    fun observeTodaysEntries(): Flow<List<LogEntryEntity>> =
        dao.observeEntriesSince(startOfTodayMillis())

    suspend fun getTodaysEntries(): List<LogEntryEntity> =
        dao.getEntriesSince(startOfTodayMillis())

    /**
     * Resets any stale PROCESSING entries left over if the app process was killed mid-request.
     */
    fun recoverStaleProcessingEntries() {
        backgroundScope.launch {
            val stale = dao.getEntriesByStatuses(listOf(SyncStatus.PROCESSING))
            stale.forEach { entry ->
                dao.update(
                    entry.copy(
                        syncStatus = SyncStatus.PENDING,
                        errorMessage = "Interrupted before completion · Tap Retry Processing"
                    )
                )
            }
        }
    }

    /**
     * Offline-first guarantee: always writes the Room database row immediately
     * pointing to the saved audio file before attempting any network/AI work.
     */
    suspend fun saveRecordedCapture(capture: RecordedCapture): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val settings = settingsRepository.getCurrentSettings()
        val timeStampLabel = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(now))

        val initialTranscript = capture.liveTranscript.trim()
        val cleanedLocal = if (initialTranscript.isNotBlank()) {
            LocalHeuristicTriage.cleanFillerWords(initialTranscript)
        } else ""

        val initialTitle = if (cleanedLocal.isNotBlank()) {
            LocalHeuristicTriage.inferTitle(cleanedLocal)
        } else {
            "Voice Note · $timeStampLabel"
        }

        val initialCategory = if (cleanedLocal.isNotBlank()) {
            LocalHeuristicTriage.inferCategory(cleanedLocal)
        } else {
            LogCategory.RAW
        }

        val initialTasks = if (cleanedLocal.isNotBlank()) {
            LocalHeuristicTriage.extractSimpleTasks(cleanedLocal, initialCategory)
        } else {
            emptyList()
        }

        val shouldRunGemini = settings.hasApiKey
        val isLocalOnlyComplete = !shouldRunGemini &&
            capture.engineUsed == TranscriptionEngine.ON_DEVICE_SPEECH &&
            cleanedLocal.isNotBlank()

        val initialStatus = when {
            isLocalOnlyComplete -> SyncStatus.PROCESSED
            shouldRunGemini -> SyncStatus.PROCESSING
            else -> SyncStatus.PENDING
        }

        val initialError = when {
            isLocalOnlyComplete -> null
            shouldRunGemini -> "Starting Gemini triage…"
            else -> "Saved offline. Add a Gemini API key in Settings to transcribe."
        }

        val entity = LogEntryEntity(
            title = initialTitle,
            rawTranscript = initialTranscript,
            cleanSummary = cleanedLocal,
            category = initialCategory,
            extractedTasks = initialTasks,
            tags = emptyList(),
            audioFilePath = capture.audioFilePath,
            durationMs = capture.durationMs,
            createdAt = now,
            syncStatus = initialStatus,
            errorMessage = initialError
        )

        val insertedId = dao.insert(entity)

        if (shouldRunGemini) {
            triggerImmediateWithWorkFallback(insertedId)
        }

        insertedId
    }

    /**
     * Runs triage immediately in-process so the user gets instant progress & concrete
     * error feedback without waiting on WorkManager constraints; falls back to WorkManager
     * automatically if the failure is retryable (offline / timeout / 5xx).
     */
    fun triggerImmediateWithWorkFallback(entryId: Long) {
        backgroundScope.launch {
            val outcome = triageProcessor.processEntry(entryId)
            if (outcome is ProcessingOutcome.Retryable) {
                enqueueBackgroundRetryWorker(entryId)
            }
        }
    }

    suspend fun retryProcessing(entryId: Long): ProcessingOutcome = withContext(Dispatchers.IO) {
        val outcome = triageProcessor.processEntry(entryId)
        if (outcome is ProcessingOutcome.Retryable) {
            enqueueBackgroundRetryWorker(entryId)
        }
        outcome
    }

    suspend fun retryAllPendingAndFailed(): Int = withContext(Dispatchers.IO) {
        val candidates = dao.getEntriesByStatuses(
            listOf(SyncStatus.PENDING, SyncStatus.FAILED, SyncStatus.PROCESSING)
        )
        candidates.forEach { entry ->
            triggerImmediateWithWorkFallback(entry.id)
        }
        candidates.size
    }

    suspend fun testApiKeyAndFetchModels(apiKey: String): ModelsFetchResult =
        geminiService.fetchAvailableModels(apiKey)

    suspend fun toggleTaskCompletion(entryId: Long, taskId: String) = withContext(Dispatchers.IO) {
        val entry = dao.getEntryById(entryId) ?: return@withContext
        val updated = entry.extractedTasks.map { task ->
            if (task.id == taskId) task.copy(isCompleted = !task.isCompleted) else task
        }
        dao.update(entry.copy(extractedTasks = updated))
    }

    suspend fun addActionItem(entryId: Long, text: String) = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext
        val entry = dao.getEntryById(entryId) ?: return@withContext
        val updated = entry.extractedTasks + ExtractedTask(text = trimmed, isCompleted = false)
        dao.update(entry.copy(extractedTasks = updated))
    }

    suspend fun removeActionItem(entryId: Long, taskId: String) = withContext(Dispatchers.IO) {
        val entry = dao.getEntryById(entryId) ?: return@withContext
        val updated = entry.extractedTasks.filterNot { it.id == taskId }
        dao.update(entry.copy(extractedTasks = updated))
    }

    suspend fun updateTitle(entryId: Long, newTitle: String) = withContext(Dispatchers.IO) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return@withContext
        val entry = dao.getEntryById(entryId) ?: return@withContext
        dao.update(entry.copy(title = trimmed))
    }

    suspend fun updateTranscript(entryId: Long, newTranscript: String) = withContext(Dispatchers.IO) {
        val entry = dao.getEntryById(entryId) ?: return@withContext
        val cleaned = newTranscript.trim()
        dao.update(
            entry.copy(
                rawTranscript = cleaned,
                cleanSummary = entry.cleanSummary.ifBlank { LocalHeuristicTriage.cleanFillerWords(cleaned) }
            )
        )
    }

    suspend fun updateCategory(entryId: Long, category: LogCategory) = withContext(Dispatchers.IO) {
        val entry = dao.getEntryById(entryId) ?: return@withContext
        dao.update(entry.copy(category = category))
    }

    suspend fun addTag(entryId: Long, rawTag: String) = withContext(Dispatchers.IO) {
        val cleaned = rawTag.trim().lowercase().removePrefix("#").replace(" ", "-")
        if (cleaned.isEmpty()) return@withContext
        val entry = dao.getEntryById(entryId) ?: return@withContext
        if (entry.tags.contains(cleaned)) return@withContext
        dao.update(entry.copy(tags = entry.tags + cleaned))
    }

    suspend fun removeTag(entryId: Long, tag: String) = withContext(Dispatchers.IO) {
        val entry = dao.getEntryById(entryId) ?: return@withContext
        dao.update(entry.copy(tags = entry.tags.filterNot { it == tag }))
    }

    suspend fun deleteEntry(entryId: Long) = withContext(Dispatchers.IO) {
        val entry = dao.getEntryById(entryId)
        if (entry != null && entry.audioFilePath.isNotBlank()) {
            runCatching { File(entry.audioFilePath).delete() }
        }
        workManager.cancelUniqueWork(TriageWorker.uniqueWorkName(entryId))
        dao.deleteById(entryId)
    }

    fun getLocalAudioStorageStats(): Pair<Int, Long> {
        val dir = File(context.filesDir, "recordings")
        if (!dir.exists()) return 0 to 0L
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        return files.size to files.sumOf { it.length() }
    }

    private fun enqueueBackgroundRetryWorker(entryId: Long) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<TriageWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(TriageWorker.KEY_ENTRY_ID to entryId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(
            TriageWorker.uniqueWorkName(entryId),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    companion object {
        fun startOfTodayMillis(): Long {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
    }
}
