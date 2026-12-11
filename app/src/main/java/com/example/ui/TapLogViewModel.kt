package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.audio.AudioPlaybackState
import com.example.audio.AudioPlayerManager
import com.example.audio.AudioRecorderManager
import com.example.audio.HapticHelper
import com.example.audio.RecordingState
import com.example.audio.SpeechRecognizerHelper
import com.example.data.local.LogCategory
import com.example.data.local.LogEntryEntity
import com.example.data.local.SyncStatus
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SettingsRepository
import com.example.data.prefs.TranscriptionEngine
import com.example.data.remote.ModelsFetchResult
import com.example.data.repository.MarkdownExporter
import com.example.data.repository.ProcessingOutcome
import com.example.data.repository.TapLogRepository
import com.example.notifications.DailyReminderScheduler
import com.example.notifications.DigestNotificationResult
import com.example.notifications.PendingTasksDigestNotifier
import com.example.service.TapLogRecordingService
import com.example.widget.TapLogQuickTileService
import com.example.widget.TapLogWidgetProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class FeedFilter(val label: String) {
    ALL("All"),
    TASKS("Tasks"),
    IDEAS("Ideas"),
    NOTES("Notes"),
    PENDING("Pending")
}

data class ApiTestUiState(
    val isTesting: Boolean = false,
    val statusMessage: String? = null,
    val isSuccess: Boolean = false,
    val discoveredModels: List<String> = emptyList()
)

data class FeedUiState(
    val entries: List<LogEntryEntity> = emptyList(),
    val filteredEntries: List<LogEntryEntity> = emptyList(),
    val selectedFilter: FeedFilter = FeedFilter.ALL,
    val searchQuery: String = "",
    val filterCounts: Map<FeedFilter, Int> = emptyMap(),
    val pendingOrFailedCount: Int = 0,
    val pendingTasksDigestCount: Int = 0,
    val pendingTaskLogsCount: Int = 0,
    val todaysEntries: List<LogEntryEntity> = emptyList(),
    val todaysDigestMarkdown: String = "",
    val settings: AppSettings = AppSettings()
)

class TapLogViewModel(
    private val appContext: Context,
    private val repository: TapLogRepository,
    private val settingsRepository: SettingsRepository,
    private val audioRecorderManager: AudioRecorderManager,
    private val audioPlayerManager: AudioPlayerManager,
    private val hapticHelper: HapticHelper,
    private val speechRecognizerHelper: SpeechRecognizerHelper
) : ViewModel() {

    private val _selectedFilter = MutableStateFlow(FeedFilter.ALL)
    private val _searchQuery = MutableStateFlow("")

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _apiTestState = MutableStateFlow(ApiTestUiState())
    val apiTestState: StateFlow<ApiTestUiState> = _apiTestState.asStateFlow()

    val isOnDeviceSpeechAvailable: Boolean get() = speechRecognizerHelper.isAvailable()

    val recordingState: StateFlow<RecordingState> = audioRecorderManager.state
    val playbackState: StateFlow<AudioPlaybackState> = audioPlayerManager.state

    val feedUiState: StateFlow<FeedUiState> = combine(
        repository.allEntries,
        repository.observeTodaysEntries(),
        _selectedFilter,
        _searchQuery,
        settingsRepository.settingsFlow
    ) { all, todays, filter, query, settings ->
        val normalizedQuery = query.trim().lowercase()

        val taskEntries = all.filter { entry ->
            entry.category == LogCategory.TASK || entry.extractedTasks.any { !it.isCompleted }
        }
        val counts = mapOf(
            FeedFilter.ALL to all.size,
            FeedFilter.TASKS to taskEntries.size,
            FeedFilter.IDEAS to all.count { it.category == LogCategory.IDEA },
            FeedFilter.NOTES to all.count { it.category == LogCategory.NOTE },
            FeedFilter.PENDING to all.count { it.syncStatus != SyncStatus.PROCESSED }
        )

        val categoryFiltered = when (filter) {
            FeedFilter.ALL -> all
            FeedFilter.TASKS -> taskEntries
            FeedFilter.IDEAS -> all.filter { it.category == LogCategory.IDEA }
            FeedFilter.NOTES -> all.filter { it.category == LogCategory.NOTE }
            FeedFilter.PENDING -> all.filter { it.syncStatus != SyncStatus.PROCESSED }
        }

        val searchFiltered = if (normalizedQuery.isEmpty()) {
            categoryFiltered
        } else {
            categoryFiltered.filter { entry ->
                entry.title.lowercase().contains(normalizedQuery) ||
                    entry.rawTranscript.lowercase().contains(normalizedQuery) ||
                    entry.cleanSummary.lowercase().contains(normalizedQuery) ||
                    entry.tags.any { it.lowercase().contains(normalizedQuery) } ||
                    entry.extractedTasks.any { it.text.lowercase().contains(normalizedQuery) }
            }
        }

        val pendingDigestItems = PendingTasksDigestNotifier.collectPendingTasks(all)

        FeedUiState(
            entries = all,
            filteredEntries = searchFiltered,
            selectedFilter = filter,
            searchQuery = query,
            filterCounts = counts,
            pendingOrFailedCount = counts[FeedFilter.PENDING] ?: 0,
            pendingTasksDigestCount = pendingDigestItems.size,
            pendingTaskLogsCount = pendingDigestItems.map { it.entryId }.distinct().size,
            todaysEntries = todays,
            todaysDigestMarkdown = MarkdownExporter.compileTodaysDigest(todays),
            settings = settings
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FeedUiState()
    )

    fun observeEntry(entryId: Long): Flow<LogEntryEntity?> = repository.observeEntry(entryId)

    fun setFilter(filter: FeedFilter) {
        _selectedFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    // --- Recording Controls ---

    fun startRecording() {
        audioPlayerManager.release()
        val engine = feedUiState.value.settings.engine
        if (engine == TranscriptionEngine.ON_DEVICE_SPEECH && !isOnDeviceSpeechAvailable) {
            showMessage("On-device SpeechRecognizer unavailable here — recording .m4a audio instead")
        }
        val started = audioRecorderManager.startRecording(engine)
        if (!started) {
            val err = recordingState.value.errorMessage ?: "Unable to start recording."
            showMessage(err)
        } else {
            val startElapsed = SystemClock.elapsedRealtime()
            TapLogRecordingService.recordingStartElapsedRealtime = startElapsed
            TapLogWidgetProvider.updateAllWidgets(appContext, isRecording = true, recordingStartElapsedRealtime = startElapsed)
            TapLogQuickTileService.requestTileUpdate(appContext)
        }
    }

    fun pauseRecording() = audioRecorderManager.pauseRecording()

    fun resumeRecording() = audioRecorderManager.resumeRecording()

    fun cancelRecording() {
        audioRecorderManager.cancelRecording()
        stopBackgroundRecordingServiceAndSync()
        showMessage("Recording discarded")
    }

    fun stopAndSaveRecording() {
        val capture = audioRecorderManager.stopAndSave()
        stopBackgroundRecordingServiceAndSync()
        if (capture == null) {
            showMessage("Recording was too short or empty")
            return
        }
        if (capture.audioFilePath.isBlank() && capture.liveTranscript.isBlank()) {
            showMessage("No speech captured")
            return
        }
        viewModelScope.launch {
            repository.saveRecordedCapture(capture, fromBackground = false)
            val hasKey = feedUiState.value.settings.hasApiKey
            val msg = when {
                hasKey -> "Saved locally · Processing with Gemini…"
                capture.engineUsed == TranscriptionEngine.ON_DEVICE_SPEECH -> "Saved locally on-device"
                else -> "Saved offline · Add Gemini key in Settings to transcribe"
            }
            showMessage(msg)
        }
    }

    private fun stopBackgroundRecordingServiceAndSync() {
        TapLogRecordingService.recordingStartElapsedRealtime = 0L
        runCatching { appContext.stopService(Intent(appContext, TapLogRecordingService::class.java)) }
        TapLogWidgetProvider.updateAllWidgets(appContext, isRecording = false, recordingStartElapsedRealtime = 0L)
        TapLogQuickTileService.requestTileUpdate(appContext)
    }

    // --- Processing & Mutations ---

    fun retryProcessing(entryId: Long) {
        viewModelScope.launch {
            when (val outcome = repository.retryProcessing(entryId)) {
                is ProcessingOutcome.Succeeded -> showMessage("Triaged successfully")
                is ProcessingOutcome.AlreadyRunning -> showMessage("Already processing this capture…")
                is ProcessingOutcome.Retryable -> showMessage(outcome.reason)
                is ProcessingOutcome.Failed -> showMessage(outcome.reason)
                is ProcessingOutcome.MissingApiKey -> showMessage(outcome.reason)
            }
        }
    }

    fun retryAllPending() {
        viewModelScope.launch {
            val count = repository.retryAllPendingAndFailed()
            if (count == 0) {
                showMessage("No pending items to retry")
            } else {
                showMessage("Processing $count item${if (count == 1) "" else "s"} now…")
            }
        }
    }

    fun toggleTaskCompletion(entryId: Long, taskId: String) {
        hapticHelper.subtleTick()
        viewModelScope.launch {
            repository.toggleTaskCompletion(entryId, taskId)
        }
    }

    fun addActionItem(entryId: Long, text: String) {
        viewModelScope.launch {
            repository.addActionItem(entryId, text)
        }
    }

    fun removeActionItem(entryId: Long, taskId: String) {
        viewModelScope.launch {
            repository.removeActionItem(entryId, taskId)
        }
    }

    fun updateTitle(entryId: Long, title: String) {
        viewModelScope.launch {
            repository.updateTitle(entryId, title)
        }
    }

    fun updateTranscript(entryId: Long, transcript: String) {
        viewModelScope.launch {
            repository.updateTranscript(entryId, transcript)
            showMessage("Transcript updated")
        }
    }

    fun updateCategory(entryId: Long, category: LogCategory) {
        viewModelScope.launch {
            repository.updateCategory(entryId, category)
        }
    }

    fun addTag(entryId: Long, tag: String) {
        viewModelScope.launch {
            repository.addTag(entryId, tag)
        }
    }

    fun removeTag(entryId: Long, tag: String) {
        viewModelScope.launch {
            repository.removeTag(entryId, tag)
        }
    }

    fun attachImages(entryId: Long, uris: List<Uri>) {
        viewModelScope.launch {
            val count = repository.attachImages(entryId, uris)
            if (count > 0) {
                showMessage("Attached $count image${if (count == 1) "" else "s"}")
            } else {
                showMessage("Could not attach selected image")
            }
        }
    }

    fun removeImage(entryId: Long, imagePath: String) {
        viewModelScope.launch {
            repository.removeImage(entryId, imagePath)
            showMessage("Image removed")
        }
    }

    fun deleteEntry(entryId: Long) {
        audioPlayerManager.release()
        viewModelScope.launch {
            repository.deleteEntry(entryId)
            showMessage("Capture deleted")
        }
    }

    // --- Settings & Live Key Verification ---

    fun saveAndTestApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        settingsRepository.saveApiKey(cleaned)
        testApiKeyAndLoadModels(cleaned)
    }

    fun testApiKeyAndLoadModels(apiKey: String) {
        val cleaned = apiKey.trim()
        if (cleaned.isEmpty()) {
            _apiTestState.value = ApiTestUiState(
                isTesting = false,
                statusMessage = "Enter a Gemini API key first.",
                isSuccess = false
            )
            return
        }
        viewModelScope.launch {
            _apiTestState.value = _apiTestState.value.copy(
                isTesting = true,
                statusMessage = "Testing key & loading live Gemini models…",
                isSuccess = false
            )
            when (val result = repository.testApiKeyAndFetchModels(cleaned)) {
                is ModelsFetchResult.Success -> {
                    val models = result.models
                    val currentModel = feedUiState.value.settings.geminiModel
                    // If current selected model isn't available on this key, auto-switch to top discovered Flash model
                    if (models.isNotEmpty() && !models.contains(currentModel)) {
                        settingsRepository.setGeminiModel(models.first())
                    }
                    _apiTestState.value = ApiTestUiState(
                        isTesting = false,
                        statusMessage = "Connected · ${models.size} active Gemini models available",
                        isSuccess = true,
                        discoveredModels = models
                    )
                    showMessage("Gemini API key verified (${models.size} models)")
                }
                is ModelsFetchResult.Error -> {
                    _apiTestState.value = ApiTestUiState(
                        isTesting = false,
                        statusMessage = result.message,
                        isSuccess = false,
                        discoveredModels = emptyList()
                    )
                }
            }
        }
    }

    fun clearApiKey() {
        settingsRepository.clearApiKey()
        _apiTestState.value = ApiTestUiState()
        showMessage("Gemini API key removed")
    }

    fun setTranscriptionEngine(engine: TranscriptionEngine) {
        viewModelScope.launch {
            settingsRepository.setTranscriptionEngine(engine)
        }
    }

    fun setGeminiModel(model: String) {
        viewModelScope.launch {
            settingsRepository.setGeminiModel(model)
        }
    }

    fun setDailyReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDailyReminderEnabled(enabled)
            if (enabled) {
                DailyReminderScheduler.scheduleNextMorningReminder(appContext)
                showMessage("Daily 9:00 AM pending tasks digest enabled")
            } else {
                DailyReminderScheduler.cancelDailyReminder(appContext)
                showMessage("Daily 9:00 AM task digest paused")
            }
        }
    }

    fun sendTestDailyReminder() {
        viewModelScope.launch {
            when (
                val result = PendingTasksDigestNotifier.showPendingTasksDigest(
                    context = appContext,
                    settingsRepository = settingsRepository,
                    isManualPreview = true
                )
            ) {
                is DigestNotificationResult.Sent -> {
                    val msg = if (result.taskCount == 0) {
                        "Preview sent · No pending tasks right now"
                    } else {
                        "Digest sent · ${result.taskCount} pending task${if (result.taskCount == 1) "" else "s"}"
                    }
                    showMessage(msg)
                }
                is DigestNotificationResult.PermissionDenied -> {
                    showMessage("Allow Notifications first to receive the 9:00 AM digest")
                }
                else -> Unit
            }
        }
    }

    fun getLocalStorageStats(): Pair<Int, Long> = repository.getLocalAudioStorageStats()

    // --- Audio Playback ---

    fun prepareAudio(filePath: String, fallbackDurationMs: Long) {
        audioPlayerManager.prepareIfNeeded(filePath, fallbackDurationMs)
    }

    fun togglePlayPause(filePath: String, fallbackDurationMs: Long) {
        audioPlayerManager.togglePlayPause(filePath, fallbackDurationMs)
    }

    fun seekAudio(positionMs: Long) {
        audioPlayerManager.seekTo(positionMs)
    }

    fun cyclePlaybackSpeed() {
        audioPlayerManager.cycleSpeed()
    }

    fun releaseAudio() {
        audioPlayerManager.release()
    }

    override fun onCleared() {
        super.onCleared()
        audioPlayerManager.release()
    }

    companion object {
        fun provideFactory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return TapLogViewModel(
                        appContext = container.appContext,
                        repository = container.tapLogRepository,
                        settingsRepository = container.settingsRepository,
                        audioRecorderManager = container.audioRecorderManager,
                        audioPlayerManager = container.audioPlayerManager,
                        hapticHelper = container.hapticHelper,
                        speechRecognizerHelper = container.speechRecognizerHelper
                    ) as T
                }
            }
    }
}
