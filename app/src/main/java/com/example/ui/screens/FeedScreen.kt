package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.LogEntryEntity
import com.example.data.local.SyncStatus
import com.example.ui.FeedFilter
import com.example.ui.TapLogViewModel
import com.example.ui.components.CategoryBadge
import com.example.ui.components.RecordDock
import com.example.ui.components.SyncStatusBadge
import com.example.ui.components.TapLogFormatters
import com.example.ui.theme.CoralRecordAccent
import com.example.ui.theme.CoralRecordBorder
import com.example.ui.theme.CoralRecordDim
import com.example.ui.theme.MatteCardSurface
import com.example.ui.theme.MatteCharcoal
import com.example.ui.theme.MatteElevatedSurface
import com.example.ui.theme.MatteHairline
import com.example.ui.theme.MatteHairlineStrong
import com.example.ui.theme.StatusFailedText
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun FeedScreen(
    viewModel: TapLogViewModel,
    onEntryClick: (Long) -> Unit,
    onOpenDigest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val uiState by viewModel.feedUiState.collectAsStateWithLifecycle()
    val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var showPermissionDialog by remember { mutableStateOf(false) }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startRecording()
        } else {
            showPermissionDialog = true
        }
    }

    fun requestOrStartRecording() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            viewModel.startRecording()
        } else {
            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            containerColor = MatteCardSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(stringResource(R.string.record_permission_title)) },
            text = { Text(stringResource(R.string.record_permission_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionDialog = false
                        recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRecordAccent)
                ) {
                    Text(stringResource(R.string.record_permission_grant))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) {
                    Text("Not now", color = TextSecondary)
                }
            }
        )
    }

    Scaffold(
        containerColor = MatteCharcoal,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            RecordDock(
                recordingState = recordingState,
                configuredEngine = uiState.settings.engine,
                hasApiKey = uiState.settings.hasApiKey,
                onStartRecord = { requestOrStartRecording() },
                onStopAndSave = { viewModel.stopAndSaveRecording() },
                onPause = { viewModel.pauseRecording() },
                onResume = { viewModel.resumeRecording() },
                onCancel = { viewModel.cancelRecording() }
            )
        }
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
            ) {
                // Header Bar
                FeedTopHeader(
                    todaysCount = uiState.todaysEntries.size,
                    onOpenDigest = onOpenDigest,
                    onOpenSettings = onOpenSettings
                )

                // Search Bar
                MatteSearchBar(
                    query = uiState.searchQuery,
                    onQueryChange = viewModel::setSearchQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Filter Chips Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FeedFilter.entries.forEach { filter ->
                        val selected = uiState.selectedFilter == filter
                        val count = uiState.filterCounts[filter] ?: 0
                        FilterChipPill(
                            label = filter.label,
                            count = count,
                            selected = selected,
                            highlightAccent = filter == FeedFilter.PENDING && count > 0,
                            onClick = { viewModel.setFilter(filter) },
                            modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Feed List or Empty State
                if (uiState.filteredEntries.isEmpty()) {
                    EmptyFeedState(
                        hasAnyEntries = uiState.entries.isNotEmpty(),
                        hasApiKey = uiState.settings.hasApiKey,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 20.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            items = uiState.filteredEntries,
                            key = { it.id }
                        ) { entry ->
                            LogEntryCard(
                                entry = entry,
                                onClick = { onEntryClick(entry.id) },
                                onRetryClick = { viewModel.retryProcessing(entry.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedTopHeader(
    todaysCount: Int,
    onOpenDigest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(CoralRecordAccent, CircleShape)
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Today's Digest Pill Button (min 48.dp touch target height via Surface + padding)
            Surface(
                onClick = onOpenDigest,
                shape = RoundedCornerShape(10.dp),
                color = MatteCardSurface,
                border = BorderStroke(1.dp, MatteHairlineStrong),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("todays_digest_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Summarize,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.action_todays_digest),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                    if (todaysCount > 0) {
                        Box(
                            modifier = Modifier
                                .background(MatteElevatedSurface, RoundedCornerShape(5.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = todaysCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralRecordAccent
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.action_settings),
                    tint = TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun MatteSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = MatteCardSurface,
        border = BorderStroke(1.dp, MatteHairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                    cursorBrush = SolidColor(CoralRecordAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feed_search_input")
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("feed_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    count: Int,
    selected: Boolean,
    highlightAccent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        selected -> TextPrimary
        else -> MatteCardSurface
    }
    val fg = when {
        selected -> MatteCharcoal
        else -> TextSecondary
    }
    val borderColor = when {
        selected -> TextPrimary
        highlightAccent -> CoralRecordBorder
        else -> MatteHairline
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.height(38.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fg
            )
            if (count > 0) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        selected -> MatteCharcoal.copy(alpha = 0.7f)
                        highlightAccent -> CoralRecordAccent
                        else -> TextMuted
                    }
                )
            }
        }
    }
}

@Composable
private fun LogEntryCard(
    entry: LogEntryEntity,
    onClick: () -> Unit,
    onRetryClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("log_entry_card_${entry.id}"),
        shape = RoundedCornerShape(14.dp),
        color = MatteCardSurface,
        border = BorderStroke(
            1.dp,
            if (entry.syncStatus == SyncStatus.FAILED) CoralRecordBorder else MatteHairline
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Top metadata row: Category + Status + Duration/Time
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CategoryBadge(category = entry.category)
                    if (entry.syncStatus != SyncStatus.PROCESSED) {
                        SyncStatusBadge(status = entry.syncStatus)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (entry.durationMs > 0L) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = TapLogFormatters.formatDurationShort(entry.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted
                            )
                        }
                    }
                    Text(
                        text = TapLogFormatters.formatRelativeTime(entry.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // High-contrast Title
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Clean summary or raw transcript preview
            val previewText = entry.cleanSummary.ifBlank { entry.rawTranscript }
            if (previewText.isNotBlank()) {
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Action items count + Image attachments count + Tags row
            if (entry.extractedTasks.isNotEmpty() || entry.imagePaths.isNotEmpty() || entry.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (entry.extractedTasks.isNotEmpty()) {
                        val doneCount = entry.extractedTasks.count { it.isCompleted }
                        val total = entry.extractedTasks.size
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MatteElevatedSurface
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = if (doneCount == total) Color(0xFF58B88C) else TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "$doneCount/$total",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    if (entry.imagePaths.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MatteElevatedSurface
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Image,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = entry.imagePaths.size.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        entry.tags.take(3).forEach { tag ->
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Processing / Retry section for PENDING, PROCESSING, or FAILED entries
            if (entry.syncStatus != SyncStatus.PROCESSED) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MatteElevatedSurface, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (entry.syncStatus == SyncStatus.PROCESSING) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = CoralRecordAccent,
                                strokeWidth = 2.dp
                            )
                        }
                        Text(
                            text = entry.errorMessage ?: when (entry.syncStatus) {
                                SyncStatus.PROCESSING -> "Processing with Gemini…"
                                SyncStatus.PENDING -> "Waiting for retry…"
                                SyncStatus.FAILED -> "Processing failed"
                                SyncStatus.PROCESSED -> ""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when (entry.syncStatus) {
                                SyncStatus.FAILED -> StatusFailedText
                                SyncStatus.PROCESSING -> TextPrimary
                                else -> TextSecondary
                            },
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (entry.syncStatus != SyncStatus.PROCESSING) {
                        Surface(
                            onClick = onRetryClick,
                            shape = RoundedCornerShape(8.dp),
                            color = CoralRecordDim,
                            border = BorderStroke(1.dp, CoralRecordBorder),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("retry_processing_button_${entry.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    tint = CoralRecordAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.action_retry_processing),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CoralRecordAccent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFeedState(
    hasAnyEntries: Boolean,
    hasApiKey: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(68.dp),
            shape = RoundedCornerShape(18.dp),
            color = MatteCardSurface,
            border = BorderStroke(1.dp, MatteHairline)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (hasAnyEntries) Icons.Filled.Search else Icons.Filled.Mic,
                    contentDescription = null,
                    tint = if (hasAnyEntries) TextMuted else CoralRecordAccent,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(
                if (hasAnyEntries) R.string.empty_filter_title else R.string.empty_feed_title
            ),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(
                if (hasAnyEntries) R.string.empty_filter_subtitle else R.string.empty_feed_subtitle
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        if (!hasAnyEntries && !hasApiKey) {
            Spacer(modifier = Modifier.height(20.dp))
            Surface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(10.dp),
                color = MatteCardSurface,
                border = BorderStroke(1.dp, MatteHairlineStrong),
                modifier = Modifier
                    .height(44.dp)
                    .testTag("empty_configure_gemini_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = CoralRecordAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Configure Gemini API Key",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}
