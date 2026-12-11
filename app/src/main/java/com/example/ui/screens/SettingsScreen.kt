package com.example.ui.screens

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.prefs.AppSettings
import com.example.data.prefs.TranscriptionEngine
import com.example.notifications.PendingTasksDigestNotifier
import com.example.ui.TapLogViewModel
import com.example.ui.components.TapLogFormatters
import com.example.ui.theme.CoralRecordAccent
import com.example.ui.theme.CoralRecordBorder
import com.example.ui.theme.CoralRecordDim
import com.example.ui.theme.MatteCharcoal
import com.example.ui.theme.MatteElevatedSurface
import com.example.ui.theme.MatteHairline
import com.example.ui.theme.MatteHairlineStrong
import com.example.ui.theme.StatusFailedContainer
import com.example.ui.theme.StatusFailedText
import com.example.ui.theme.StatusProcessedContainer
import com.example.ui.theme.StatusProcessedText
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    viewModel: TapLogViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.feedUiState.collectAsStateWithLifecycle()
    val apiTestState by viewModel.apiTestState.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val settings = uiState.settings
    var apiKeyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var showKeyPlain by remember { mutableStateOf(false) }

    val speechAvailable = remember { viewModel.isOnDeviceSpeechAvailable }
    var notificationsGranted by remember {
        mutableStateOf(PendingTasksDigestNotifier.hasNotificationPermission(context))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted || PendingTasksDigestNotifier.hasNotificationPermission(context)
        if (notificationsGranted) {
            viewModel.setDailyReminderEnabled(true)
        } else {
            viewModel.showMessage("Notification permission denied. Enable in Android Settings to get 9:00 AM digests.")
        }
    }
    val (audioFileCount, audioBytes) = remember(uiState.entries.size) {
        viewModel.getLocalStorageStats()
    }

    // Show live discovered models first if fetched, otherwise fall back to curated presets
    val displayedModels = remember(apiTestState.discoveredModels, settings.geminiModel) {
        val base = if (apiTestState.discoveredModels.isNotEmpty()) {
            apiTestState.discoveredModels.take(8)
        } else {
            AppSettings.SUPPORTED_MODELS
        }
        if (base.contains(settings.geminiModel)) base else listOf(settings.geminiModel) + base
    }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    Scaffold(
        containerColor = MatteCharcoal,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = TextPrimary
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = MatteHairline)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. Gemini API Key Section
                    MatteSectionCard(
                        title = stringResource(R.string.settings_api_key_section),
                        trailingContent = {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (settings.hasApiKey) StatusProcessedContainer else MatteElevatedSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = if (settings.hasApiKey) StatusProcessedText else TextMuted,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = if (settings.hasApiKey) "CONFIGURED" else "NOT SET",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (settings.hasApiKey) StatusProcessedText else TextMuted
                                    )
                                }
                            }
                        }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = apiKeyInput,
                                onValueChange = { apiKeyInput = it },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.settings_api_key_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMuted
                                    )
                                },
                                visualTransformation = if (showKeyPlain) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                val clipText = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                                if (clipText.isNotBlank()) {
                                                    apiKeyInput = clipText.trim()
                                                }
                                            },
                                            modifier = Modifier.testTag("settings_paste_key_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentPaste,
                                                contentDescription = "Paste API key",
                                                tint = TextSecondary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { showKeyPlain = !showKeyPlain },
                                            modifier = Modifier.testTag("settings_toggle_key_visibility")
                                        ) {
                                            Icon(
                                                imageVector = if (showKeyPlain) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = if (showKeyPlain) "Hide API key" else "Show API key",
                                                tint = TextSecondary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                },
                                colors = matteTextFieldColors(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_api_key_input")
                            )

                            Text(
                                text = stringResource(R.string.settings_api_key_helper),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )

                            // Live API Connection Test Status Banner
                            if (apiTestState.isTesting || apiTestState.statusMessage != null) {
                                val bg = when {
                                    apiTestState.isTesting -> MatteElevatedSurface
                                    apiTestState.isSuccess -> StatusProcessedContainer
                                    else -> StatusFailedContainer
                                }
                                val fg = when {
                                    apiTestState.isTesting -> TextPrimary
                                    apiTestState.isSuccess -> StatusProcessedText
                                    else -> StatusFailedText
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(bg, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    when {
                                        apiTestState.isTesting -> {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                color = CoralRecordAccent,
                                                strokeWidth = 2.dp
                                            )
                                        }
                                        apiTestState.isSuccess -> {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = fg,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = Icons.Filled.ErrorOutline,
                                                contentDescription = null,
                                                tint = fg,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = apiTestState.statusMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = fg
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.saveAndTestApiKey(apiKeyInput) },
                                    enabled = apiKeyInput.isNotBlank() && !apiTestState.isTesting,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CoralRecordAccent,
                                        contentColor = Color.White,
                                        disabledContainerColor = MatteElevatedSurface,
                                        disabledContentColor = TextMuted
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("settings_save_key_button")
                                ) {
                                    Text(if (apiTestState.isTesting) "Testing…" else "Save & Test Key")
                                }

                                if (settings.hasApiKey) {
                                    OutlinedButton(
                                        onClick = {
                                            apiKeyInput = ""
                                            viewModel.clearApiKey()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, MatteHairlineStrong),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("settings_clear_key_button")
                                    ) {
                                        Text("Clear", color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }

                    // 2. Transcription & Triage Engine Selector
                    MatteSectionCard(title = stringResource(R.string.settings_engine_section)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            EngineOptionCard(
                                title = stringResource(R.string.settings_engine_gemini_title),
                                description = stringResource(R.string.settings_engine_gemini_desc),
                                selected = settings.engine == TranscriptionEngine.GEMINI_MULTIMODAL,
                                onClick = {
                                    viewModel.setTranscriptionEngine(TranscriptionEngine.GEMINI_MULTIMODAL)
                                },
                                modifier = Modifier.testTag("settings_engine_gemini")
                            )

                            EngineOptionCard(
                                title = stringResource(R.string.settings_engine_speech_title),
                                description = if (speechAvailable) {
                                    stringResource(R.string.settings_engine_speech_desc)
                                } else {
                                    "On-device Android SpeechRecognizer service is not installed on this device/emulator. Selecting this will still record .m4a audio locally."
                                },
                                selected = settings.engine == TranscriptionEngine.ON_DEVICE_SPEECH,
                                onClick = {
                                    viewModel.setTranscriptionEngine(TranscriptionEngine.ON_DEVICE_SPEECH)
                                },
                                modifier = Modifier.testTag("settings_engine_speech")
                            )
                        }
                    }

                    // 3. Gemini Model Selector (Live discovered + Presets)
                    MatteSectionCard(
                        title = stringResource(R.string.settings_model_section),
                        trailingContent = {
                            if (settings.hasApiKey) {
                                Text(
                                    text = if (apiTestState.discoveredModels.isNotEmpty()) "LIVE LIST" else "AUTO-FALLBACK ON",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (apiTestState.discoveredModels.isNotEmpty()) StatusProcessedText else TextMuted
                                )
                            }
                        }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            displayedModels.forEach { model ->
                                val selected = settings.geminiModel == model
                                Surface(
                                    onClick = { viewModel.setGeminiModel(model) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) CoralRecordDim else MatteCharcoal,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) CoralRecordBorder else MatteHairline
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("settings_model_$model")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = model,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) TextPrimary else TextSecondary
                                        )
                                        RadioButton(
                                            selected = selected,
                                            onClick = { viewModel.setGeminiModel(model) },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = CoralRecordAccent,
                                                unselectedColor = TextMuted
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. Daily 9:00 AM Pending Tasks Digest Notification
                    MatteSectionCard(title = stringResource(R.string.settings_reminder_section)) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_reminder_toggle_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_reminder_toggle_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Switch(
                                    checked = settings.dailyReminderEnabled,
                                    onCheckedChange = { enabled ->
                                        if (enabled && !notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            viewModel.setDailyReminderEnabled(enabled)
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = CoralRecordAccent,
                                        uncheckedThumbColor = TextMuted,
                                        uncheckedTrackColor = MatteCharcoal,
                                        uncheckedBorderColor = MatteHairlineStrong
                                    ),
                                    modifier = Modifier.testTag("settings_daily_reminder_switch")
                                )
                            }

                            HorizontalDivider(thickness = 1.dp, color = MatteHairline)

                            val summaryStatus = if (uiState.pendingTasksDigestCount == 0) {
                                "0 pending tasks right now · Next check at 9:00 AM"
                            } else {
                                "${uiState.pendingTasksDigestCount} pending task${if (uiState.pendingTasksDigestCount == 1) "" else "s"} across ${uiState.pendingTaskLogsCount} log${if (uiState.pendingTaskLogsCount == 1) "" else "s"} · Scheduled daily at 9:00 AM"
                            }
                            Text(
                                text = summaryStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.pendingTasksDigestCount > 0) TextPrimary else TextMuted
                            )

                            if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                Button(
                                    onClick = {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CoralRecordAccent,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("settings_allow_notifications_button")
                                ) {
                                    Text(stringResource(R.string.settings_reminder_allow_notifications))
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { viewModel.sendTestDailyReminder() },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MatteHairlineStrong),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("settings_test_reminder_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.NotificationsActive,
                                        contentDescription = null,
                                        tint = CoralRecordAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.settings_reminder_test),
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    }

                    // 5. Home & Lock Screen Widget / Shortcut Setup
                    MatteSectionCard(title = stringResource(R.string.settings_shortcuts_section)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val pinned = com.example.widget.TapLogWidgetProvider.requestPinWidget(context)
                                    viewModel.showMessage(
                                        if (pinned) "Widget pin prompt opened"
                                        else "Long-press your Home Screen → Widgets → TapLog Quick Record"
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CoralRecordDim,
                                    contentColor = CoralRecordAccent
                                ),
                                border = BorderStroke(1.dp, CoralRecordBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_pin_widget_button")
                            ) {
                                Text(stringResource(R.string.settings_pin_widget))
                            }

                            Text(
                                text = "1-tap starts recording (1 haptic click) and tapping again stops & processes in the background (2 haptic clicks).",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )

                            HorizontalDivider(thickness = 1.dp, color = MatteHairline)

                            Text(
                                text = "Pixel Lock Screen (Bottom-Left Shortcut):",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = "1. Settings → Apps → Default apps → Notes app → TapLog\n2. Settings → Display → Lock screen → Shortcuts → Left shortcut → Note-taking\nOr add the TapLog 1×1 widget directly to Lock Screen widgets / Quick Settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }

                    // 5. Offline Sync Queue & Local Storage Info
                    MatteSectionCard(title = stringResource(R.string.settings_queue_section)) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Pending / Failed Items",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Retries 3× with interval, then switches to fallback model (e.g. gemini-3.5-flash-lite)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted
                                    )
                                }
                                Text(
                                    text = uiState.pendingOrFailedCount.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (uiState.pendingOrFailedCount > 0) CoralRecordAccent else TextSecondary
                                )
                            }

                            HorizontalDivider(thickness = 1.dp, color = MatteHairline)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Local Audio Archive",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = "$audioFileCount files · ${TapLogFormatters.formatStorageSize(audioBytes)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary
                                )
                            }

                            OutlinedButton(
                                onClick = { viewModel.retryAllPending() },
                                enabled = uiState.pendingOrFailedCount > 0,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MatteHairlineStrong),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_retry_all_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    tint = if (uiState.pendingOrFailedCount > 0) CoralRecordAccent else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.settings_retry_all),
                                    color = if (uiState.pendingOrFailedCount > 0) TextPrimary else TextMuted
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun EngineOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) CoralRecordDim else MatteCharcoal,
        border = BorderStroke(1.dp, if (selected) CoralRecordBorder else MatteHairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(
                    selectedColor = CoralRecordAccent,
                    unselectedColor = TextMuted
                )
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}
