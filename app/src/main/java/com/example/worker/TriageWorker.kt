package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.TapLogApplication
import com.example.data.local.SyncStatus
import com.example.data.local.TapLogDatabase
import com.example.data.prefs.SettingsRepository
import com.example.data.remote.GeminiTriageService
import com.example.data.repository.ProcessingOutcome
import com.example.data.repository.TriageProcessor

class TriageWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entryId = inputData.getLong(KEY_ENTRY_ID, -1L)
        if (entryId <= 0L) return Result.failure()

        val startedFromForeground = inputData.getBoolean(KEY_STARTED_FROM_FOREGROUND, false)
        val appContainer = (applicationContext as? TapLogApplication)?.container
        val dao = TapLogDatabase.getInstance(applicationContext).logEntryDao()
        val settingsRepository = appContainer?.settingsRepository ?: SettingsRepository(applicationContext)
        val processor = appContainer?.triageProcessor
            ?: TriageProcessor(
                context = applicationContext,
                dao = dao,
                settingsRepository = settingsRepository,
                geminiService = GeminiTriageService()
            )

        val outcome = processor.processEntry(entryId)
        return when (outcome) {
            is ProcessingOutcome.Succeeded,
            is ProcessingOutcome.AlreadyRunning -> Result.success()

            is ProcessingOutcome.MissingApiKey -> Result.failure()

            is ProcessingOutcome.Retryable,
            is ProcessingOutcome.Failed -> {
                val reason = when (outcome) {
                    is ProcessingOutcome.Retryable -> outcome.reason
                    is ProcessingOutcome.Failed -> outcome.reason
                    else -> "Processing failed"
                }

                // Exact retry count on the primary model:
                // - Background worker starts at initial attempt (runAttemptCount = 0) -> retries 1, 2, 3.
                // - Foreground capture already ran initial attempt -> worker runAttemptCount 0, 1, 2 are retries 1, 2, 3.
                val completedRetries = if (startedFromForeground) runAttemptCount + 1 else runAttemptCount

                if (completedRetries < MAX_AUTO_RETRIES) {
                    val nextRetry = completedRetries + 1
                    dao.getEntryById(entryId)?.let { entry ->
                        dao.update(
                            entry.copy(
                                syncStatus = SyncStatus.PENDING,
                                errorMessage = "Auto-retry $nextRetry/$MAX_AUTO_RETRIES scheduled · $reason"
                            )
                        )
                    }
                    Result.retry()
                } else {
                    // All 3 retries on the primary model failed — automatically fail over to fallback models
                    // (e.g. gemini-3.5-flash-lite, gemini-3.8-flash, etc.)
                    val primaryModel = settingsRepository.getCurrentSettings().geminiModel
                    val fallbackOutcome = processor.processEntryWithFallbackModels(
                        entryId = entryId,
                        failedPrimaryModel = primaryModel
                    )
                    when (fallbackOutcome) {
                        is ProcessingOutcome.Succeeded,
                        is ProcessingOutcome.AlreadyRunning -> Result.success()

                        is ProcessingOutcome.MissingApiKey -> Result.failure()

                        is ProcessingOutcome.Retryable,
                        is ProcessingOutcome.Failed -> {
                            val fallbackReason = when (fallbackOutcome) {
                                is ProcessingOutcome.Retryable -> fallbackOutcome.reason
                                is ProcessingOutcome.Failed -> fallbackOutcome.reason
                                else -> reason
                            }
                            dao.getEntryById(entryId)?.let { entry ->
                                dao.update(
                                    entry.copy(
                                        syncStatus = SyncStatus.FAILED,
                                        errorMessage = "Failed after $MAX_AUTO_RETRIES retries on $primaryModel & fallback models: $fallbackReason"
                                    )
                                )
                            }
                            Result.failure()
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val KEY_ENTRY_ID = "entry_id"
        const val KEY_STARTED_FROM_FOREGROUND = "started_from_foreground"
        const val MAX_AUTO_RETRIES = 3
        fun uniqueWorkName(entryId: Long): String = "taplog_triage_$entryId"
    }
}
