package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.local.LogEntryDao
import com.example.data.local.SyncStatus
import com.example.data.prefs.SettingsRepository
import com.example.data.prefs.TranscriptionEngine
import com.example.data.remote.GeminiTriageService
import com.example.data.remote.LocalHeuristicTriage
import com.example.data.remote.TriageResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed class ProcessingOutcome {
    data object Succeeded : ProcessingOutcome()
    data class Retryable(val reason: String) : ProcessingOutcome()
    data class Failed(val reason: String) : ProcessingOutcome()
    data object AlreadyRunning : ProcessingOutcome()
}

/**
 * Single authoritative triage processor shared between immediate foreground execution
 * and WorkManager background retries. Never leaves an entry stuck without a concrete status.
 */
class TriageProcessor(
    private val context: Context,
    private val dao: LogEntryDao,
    private val settingsRepository: SettingsRepository,
    private val geminiService: GeminiTriageService
) {
    private val inFlightEntryIds = ConcurrentHashMap.newKeySet<Long>()

    suspend fun processEntry(entryId: Long): ProcessingOutcome = withContext(Dispatchers.IO) {
        if (!inFlightEntryIds.add(entryId)) {
            return@withContext ProcessingOutcome.AlreadyRunning
        }

        try {
            val entry = dao.getEntryById(entryId) ?: return@withContext ProcessingOutcome.Succeeded
            val settings = settingsRepository.getCurrentSettings()
            val apiKey = settings.geminiApiKey.trim()
            val hasAudioFile = entry.audioFilePath.isNotBlank() && File(entry.audioFilePath).exists()
            val hasTranscript = entry.rawTranscript.isNotBlank()

            // Case 1: On-Device mode with a captured transcript and no API key -> clean locally right away
            if (apiKey.isBlank()) {
                if (hasTranscript) {
                    val cleaned = LocalHeuristicTriage.cleanFillerWords(entry.rawTranscript)
                    val category = LocalHeuristicTriage.inferCategory(cleaned)
                    val tasks = LocalHeuristicTriage.extractSimpleTasks(cleaned, category)
                    dao.update(
                        entry.copy(
                            title = LocalHeuristicTriage.inferTitle(cleaned),
                            cleanSummary = cleaned,
                            category = category,
                            extractedTasks = entry.extractedTasks.ifEmpty { tasks },
                            syncStatus = SyncStatus.PROCESSED,
                            errorMessage = null
                        )
                    )
                    return@withContext ProcessingOutcome.Succeeded
                }
                val msg = "No Gemini API key set. Paste your key in Settings to transcribe this audio."
                dao.update(entry.copy(syncStatus = SyncStatus.FAILED, errorMessage = msg))
                return@withContext ProcessingOutcome.Failed(msg)
            }

            // Case 2: Check connectivity before hitting Gemini
            if (!isNetworkAvailable(context)) {
                if (hasTranscript && settings.engine == TranscriptionEngine.ON_DEVICE_SPEECH) {
                    val cleaned = LocalHeuristicTriage.cleanFillerWords(entry.rawTranscript)
                    val category = LocalHeuristicTriage.inferCategory(cleaned)
                    val tasks = LocalHeuristicTriage.extractSimpleTasks(cleaned, category)
                    dao.update(
                        entry.copy(
                            title = LocalHeuristicTriage.inferTitle(cleaned),
                            cleanSummary = cleaned,
                            category = category,
                            extractedTasks = entry.extractedTasks.ifEmpty { tasks },
                            syncStatus = SyncStatus.PROCESSED,
                            errorMessage = null
                        )
                    )
                    return@withContext ProcessingOutcome.Succeeded
                }
                val msg = "Offline — saved locally. Auto-retry will run once internet reconnects."
                dao.update(entry.copy(syncStatus = SyncStatus.PENDING, errorMessage = msg))
                return@withContext ProcessingOutcome.Retryable(msg)
            }

            // Mark actively processing so UI displays a live progress indicator
            val initialStage = if (hasAudioFile && (settings.engine == TranscriptionEngine.GEMINI_MULTIMODAL || !hasTranscript)) {
                "Preparing audio for ${settings.geminiModel}…"
            } else {
                "Sending transcript to ${settings.geminiModel}…"
            }
            dao.update(entry.copy(syncStatus = SyncStatus.PROCESSING, errorMessage = initialStage))

            val onStatusUpdate: suspend (String) -> Unit = { stage ->
                dao.getEntryById(entryId)?.let { latest ->
                    dao.update(latest.copy(syncStatus = SyncStatus.PROCESSING, errorMessage = stage))
                }
            }

            val result = when {
                hasAudioFile && (settings.engine == TranscriptionEngine.GEMINI_MULTIMODAL || !hasTranscript) -> {
                    geminiService.triageAudioFile(
                        apiKey = apiKey,
                        model = settings.geminiModel,
                        audioFilePath = entry.audioFilePath,
                        onStatusUpdate = onStatusUpdate
                    )
                }
                hasTranscript -> {
                    geminiService.triageTranscript(
                        apiKey = apiKey,
                        model = settings.geminiModel,
                        rawTranscript = entry.rawTranscript,
                        onStatusUpdate = onStatusUpdate
                    )
                }
                else -> {
                    TriageResult.FatalError("No audio file or transcript available to process.")
                }
            }

            val latestEntry = dao.getEntryById(entryId) ?: entry
            when (result) {
                is TriageResult.Success -> {
                    // Auto-save working fallback model if Gemini discovered a newer supported one
                    if (result.modelUsed.isNotBlank() && result.modelUsed != settings.geminiModel) {
                        settingsRepository.setGeminiModel(result.modelUsed)
                    }
                    dao.update(
                        latestEntry.copy(
                            title = result.title,
                            category = result.category,
                            cleanSummary = result.cleanSummary,
                            rawTranscript = result.rawTranscript,
                            extractedTasks = result.extractedTasks,
                            tags = result.tags,
                            syncStatus = SyncStatus.PROCESSED,
                            errorMessage = null
                        )
                    )
                    ProcessingOutcome.Succeeded
                }
                is TriageResult.RetryableError -> {
                    dao.update(
                        latestEntry.copy(
                            syncStatus = SyncStatus.PENDING,
                            errorMessage = "${result.message} · Tap Retry or wait for auto-retry"
                        )
                    )
                    ProcessingOutcome.Retryable(result.message)
                }
                is TriageResult.FatalError -> {
                    dao.update(
                        latestEntry.copy(
                            syncStatus = SyncStatus.FAILED,
                            errorMessage = result.message
                        )
                    )
                    ProcessingOutcome.Failed(result.message)
                }
            }
        } catch (t: Throwable) {
            val errMsg = "Processing error (${t.javaClass.simpleName}): ${t.localizedMessage ?: "Unknown failure"}"
            runCatching {
                dao.getEntryById(entryId)?.let { latest ->
                    dao.update(latest.copy(syncStatus = SyncStatus.FAILED, errorMessage = errMsg))
                }
            }
            ProcessingOutcome.Failed(errMsg)
        } finally {
            inFlightEntryIds.remove(entryId)
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true // Fallback to letting OkHttp attempt the connection
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
