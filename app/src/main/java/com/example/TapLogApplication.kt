package com.example

import android.app.Application
import com.example.audio.AudioPlayerManager
import com.example.audio.AudioRecorderManager
import com.example.audio.HapticHelper
import com.example.audio.SpeechRecognizerHelper
import com.example.data.local.TapLogDatabase
import com.example.data.prefs.SettingsRepository
import com.example.data.remote.GeminiTriageService
import com.example.data.repository.TapLogRepository
import com.example.data.repository.TriageProcessor

import com.example.notifications.DailyReminderScheduler
import com.example.notifications.PendingTasksDigestNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val appContext: android.content.Context = application.applicationContext
    private val database: TapLogDatabase = TapLogDatabase.getInstance(application)
    val settingsRepository: SettingsRepository = SettingsRepository(application)
    val geminiTriageService: GeminiTriageService = GeminiTriageService()
    val triageProcessor: TriageProcessor = TriageProcessor(
        context = application,
        dao = database.logEntryDao(),
        settingsRepository = settingsRepository,
        geminiService = geminiTriageService
    )
    val tapLogRepository: TapLogRepository = TapLogRepository(
        context = application,
        dao = database.logEntryDao(),
        settingsRepository = settingsRepository,
        geminiService = geminiTriageService,
        triageProcessor = triageProcessor
    )
    val hapticHelper: HapticHelper = HapticHelper(application)
    val speechRecognizerHelper: SpeechRecognizerHelper = SpeechRecognizerHelper(application)
    val audioRecorderManager: AudioRecorderManager = AudioRecorderManager(
        context = application,
        hapticHelper = hapticHelper,
        speechRecognizerHelper = speechRecognizerHelper
    )
    val audioPlayerManager: AudioPlayerManager = AudioPlayerManager()
}

class TapLogApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.tapLogRepository.recoverStaleProcessingEntries()
        PendingTasksDigestNotifier.ensureChannel(this)
        appScope.launch {
            if (container.settingsRepository.getCurrentSettings().dailyReminderEnabled) {
                DailyReminderScheduler.scheduleNextMorningReminder(this@TapLogApplication)
            }
        }
    }
}
