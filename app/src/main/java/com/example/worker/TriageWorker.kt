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

        val processor = (applicationContext as? TapLogApplication)?.container?.triageProcessor
            ?: TriageProcessor(
                context = applicationContext,
                dao = TapLogDatabase.getInstance(applicationContext).logEntryDao(),
                settingsRepository = SettingsRepository(applicationContext),
                geminiService = GeminiTriageService()
            )

        return when (val outcome = processor.processEntry(entryId)) {
            is ProcessingOutcome.Succeeded,
            is ProcessingOutcome.AlreadyRunning -> Result.success()
            is ProcessingOutcome.Retryable -> {
                if (runAttemptCount < 3) {
                    Result.retry()
                } else {
                    val dao = TapLogDatabase.getInstance(applicationContext).logEntryDao()
                    dao.getEntryById(entryId)?.let { entry ->
                        dao.update(
                            entry.copy(
                                syncStatus = SyncStatus.FAILED,
                                errorMessage = outcome.reason
                            )
                        )
                    }
                    Result.failure()
                }
            }
            is ProcessingOutcome.Failed -> Result.failure()
        }
    }

    companion object {
        const val KEY_ENTRY_ID = "entry_id"
        fun uniqueWorkName(entryId: Long): String = "taplog_triage_$entryId"
    }
}
