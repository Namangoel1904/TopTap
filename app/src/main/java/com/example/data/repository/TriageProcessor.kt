package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.local.LogEntryDao
import com.example.data.local.SyncStatus
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SettingsRepository
import com.example.data.prefs.TranscriptionEngine
import com.example.data.remote.GeminiTriageService
import com.example.data.remote.LocalHeuristicTriage
import com.example.data.remote.ModelsFetchResult
import com.example.data.remote.TriageResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed class ProcessingOutcome {
    data object Succeeded : ProcessingOutcome()
    data class Retryable(val reason: String) : ProcessingOutcome()
    data class Failed(val reason: String) : ProcessingOutcome()
    data class MissingApiKey(val reason: String) : ProcessingOutcome()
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

            // Case 1: No Gemini API key configured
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
                return@withContext ProcessingOutcome.MissingApiKey(msg)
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
                val msg = "Offline — saved locally. Will auto-retry once connected."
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
                            errorMessage = result.message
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

    /**
     * Automatic failover invoked after the primary model still fails across 3 auto-retries
     * (e.g. high demand / HTTP 429 or 503 on gemini-3.1-flash-lite).
     * Tries gemini-3.5-flash-lite first, followed by other available Gemini Flash models,
     * WITHOUT overwriting the user's configured default model in Settings.
     */
    suspend fun processEntryWithFallbackModels(
        entryId: Long,
        failedPrimaryModel: String
    ): ProcessingOutcome = withContext(Dispatchers.IO) {
        if (!inFlightEntryIds.add(entryId)) {
            return@withContext ProcessingOutcome.AlreadyRunning
        }

        try {
            val entry = dao.getEntryById(entryId) ?: return@withContext ProcessingOutcome.Succeeded
            val settings = settingsRepository.getCurrentSettings()
            val apiKey = settings.geminiApiKey.trim()
            if (apiKey.isBlank()) {
                return@withContext ProcessingOutcome.MissingApiKey(
                    "No Gemini API key set. Paste your key in Settings to transcribe this audio."
                )
            }
            if (!isNetworkAvailable(context)) {
                return@withContext ProcessingOutcome.Retryable("Offline — unable to reach fallback Gemini models.")
            }

            val hasAudioFile = entry.audioFilePath.isNotBlank() && File(entry.audioFilePath).exists()
            val hasTranscript = entry.rawTranscript.isNotBlank()
            val useAudio = hasAudioFile && (settings.engine == TranscriptionEngine.GEMINI_MULTIMODAL || !hasTranscript)
            if (!useAudio && !hasTranscript) {
                return@withContext ProcessingOutcome.Failed("No audio file or transcript available to process.")
            }

            val normalizedPrimary = failedPrimaryModel.trim().removePrefix("models/").lowercase()
            val discoveredModels = when (val fetched = geminiService.fetchAvailableModels(apiKey)) {
                is ModelsFetchResult.Success -> fetched.models
                is ModelsFetchResult.Error -> emptyList()
            }

            // Build ordered failover list starting with gemini-3.5-flash-lite, then other fast models
            val seen = mutableSetOf(normalizedPrimary)
            val fallbackCandidates = buildList {
                (AppSettings.FALLBACK_MODELS + discoveredModels).forEach { raw ->
                    val cleaned = raw.trim().removePrefix("models/")
                    val key = cleaned.lowercase()
                    if (cleaned.isNotBlank() && !AppSettings.isLegacyDeprecatedModel(cleaned) && seen.add(key)) {
                        add(cleaned)
                    }
                }
            }.take(4)

            if (fallbackCandidates.isEmpty()) {
                return@withContext ProcessingOutcome.Failed("No alternate Gemini fallback models available.")
            }

            var lastError = "Fallback models unavailable"
            for (candidate in fallbackCandidates) {
                dao.getEntryById(entryId)?.let { latest ->
                    dao.update(
                        latest.copy(
                            syncStatus = SyncStatus.PROCESSING,
                            errorMessage = "$failedPrimaryModel busy — switching to fallback $candidate…"
                        )
                    )
                }

                val onStatusUpdate: suspend (String) -> Unit = { stage ->
                    dao.getEntryById(entryId)?.let { latest ->
                        dao.update(
                            latest.copy(
                                syncStatus = SyncStatus.PROCESSING,
                                errorMessage = "Fallback ($candidate): $stage"
                            )
                        )
                    }
                }

                val result = if (useAudio) {
                    geminiService.triageAudioFile(
                        apiKey = apiKey,
                        model = candidate,
                        audioFilePath = entry.audioFilePath,
                        allowNotFoundFallback = false,
                        onStatusUpdate = onStatusUpdate
                    )
                } else {
                    geminiService.triageTranscript(
                        apiKey = apiKey,
                        model = candidate,
                        rawTranscript = entry.rawTranscript,
                        allowNotFoundFallback = false,
                        onStatusUpdate = onStatusUpdate
                    )
                }

                when (result) {
                    is TriageResult.Success -> {
                        val latestEntry = dao.getEntryById(entryId) ?: entry
                        // Preserve user's default model (e.g. gemini-3.1-flash-lite) during temporary failover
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
                        return@withContext ProcessingOutcome.Succeeded
                    }
                    is TriageResult.RetryableError -> {
                        lastError = "$candidate: ${result.message}"
                    }
                    is TriageResult.FatalError -> {
                        lastError = "$candidate: ${result.message}"
                        // Stop early if API key itself is invalid/unauthorized
                        if (result.message.contains("HTTP 401") || result.message.contains("HTTP 403")) {
                            return@withContext ProcessingOutcome.Failed(result.message)
                        }
                    }
                }
            }

            ProcessingOutcome.Failed(lastError)
        } catch (t: Throwable) {
            ProcessingOutcome.Failed(
                "Fallback error (${t.javaClass.simpleName}): ${t.localizedMessage ?: "Unknown failure"}"
            )
        } finally {
            inFlightEntryIds.remove(entryId)
        }
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
