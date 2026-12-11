package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.AudioPlaybackState
import com.example.data.local.ExtractedTask
import com.example.data.local.LogCategory
import com.example.data.local.LogEntryEntity
import com.example.data.local.SyncStatus
import com.example.data.repository.MarkdownExporter
import com.example.ui.TapLogViewModel
import com.example.ui.components.CategoryBadge
import com.example.ui.components.FullScreenImageDialog
import com.example.ui.components.SyncStatusBadge
import com.example.ui.components.TapLogFormatters
import com.example.ui.components.VisualAttachmentsCard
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    entryId: Long,
    viewModel: TapLogViewModel,
    onNavigateBack: () -> Unit
) {
    val entryFlow = remember(entryId) { viewModel.observeEntry(entryId) }
    val entry by entryFlow.collectAsStateWithLifecycle(initialValue = null)
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var isEditingTitle by remember { mutableStateOf(false) }
    var draftTitle by remember { mutableStateOf("") }
    var isEditingTranscript by remember { mutableStateOf(false) }
    var draftTranscript by remember { mutableStateOf("") }
    var newTaskText by remember { mutableStateOf("") }
    var newTagText by remember { mutableStateOf("") }
    var previewedImagePath by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.attachImages(entryId, uris)
        }
    }

    LaunchedEffect(entry?.audioFilePath) {
        val current = entry
        if (current != null && current.audioFilePath.isNotBlank()) {
            viewModel.prepareAudio(current.audioFilePath, current.durationMs)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.releaseAudio()
        }
    }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    if (showDeleteConfirm && entry != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MatteCardSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(stringResource(R.string.detail_delete_confirm_title)) },
            text = { Text(stringResource(R.string.detail_delete_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteEntry(entryId)
                        onNavigateBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRecordAccent)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    previewedImagePath?.let { path ->
        FullScreenImageDialog(
            imagePath = path,
            onDismiss = { previewedImagePath = null },
            onDelete = {
                previewedImagePath = null
                viewModel.removeImage(entryId, path)
            }
        )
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
            val currentEntry = entry
            if (currentEntry == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Loading capture…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    // Top Action Bar
                    DetailTopBar(
                        entry = currentEntry,
                        showCategoryMenu = showCategoryMenu,
                        onToggleCategoryMenu = { showCategoryMenu = it },
                        onSelectCategory = { cat ->
                            showCategoryMenu = false
                            viewModel.updateCategory(currentEntry.id, cat)
                        },
                        onBack = onNavigateBack,
                        onCopyMarkdown = {
                            val md = MarkdownExporter.entryToMarkdown(currentEntry)
                            copyTextToClipboard(context, "TapLog Entry", md)
                            viewModel.showMessage(context.getString(R.string.detail_copied_toast))
                        },
                        onShare = {
                            val md = MarkdownExporter.entryToMarkdown(currentEntry)
                            sharePlainText(context, currentEntry.title, md)
                        },
                        onDelete = { showDeleteConfirm = true }
                    )

                    HorizontalDivider(thickness = 1.dp, color = MatteHairline)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Pending / Failed Status Banner with Retry
                        if (currentEntry.syncStatus != SyncStatus.PROCESSED) {
                            StatusRetryBanner(
                                entry = currentEntry,
                                onRetry = { viewModel.retryProcessing(currentEntry.id) }
                            )
                        }

                        // Editable Title & Timestamp Header
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (isEditingTitle) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = draftTitle,
                                        onValueChange = { draftTitle = it },
                                        singleLine = true,
                                        colors = matteTextFieldColors(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("detail_title_input")
                                    )
                                    IconButton(
                                        onClick = {
                                            viewModel.updateTitle(currentEntry.id, draftTitle)
                                            isEditingTitle = false
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("detail_title_save")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Save title",
                                            tint = CoralRecordAccent
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = currentEntry.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            draftTitle = currentEntry.title
                                            isEditingTitle = true
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("detail_title_edit")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Edit title",
                                            tint = TextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = TapLogFormatters.formatRelativeTime(currentEntry.createdAt),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted
                            )
                        }

                        // Inline Audio Player Card (Seekable)
                        if (currentEntry.audioFilePath.isNotBlank()) {
                            InlineAudioPlayerCard(
                                audioFilePath = currentEntry.audioFilePath,
                                fallbackDurationMs = currentEntry.durationMs,
                                playbackState = playbackState,
                                onTogglePlay = {
                                    viewModel.togglePlayPause(
                                        currentEntry.audioFilePath,
                                        currentEntry.durationMs
                                    )
                                },
                                onSeek = viewModel::seekAudio,
                                onCycleSpeed = viewModel::cyclePlaybackSpeed
                            )
                        }

                        // Clean Summary Card
                        if (currentEntry.cleanSummary.isNotBlank()) {
                            MatteSectionCard(title = stringResource(R.string.detail_summary_title)) {
                                Text(
                                    text = currentEntry.cleanSummary,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = TextPrimary
                                )
                            }
                        }

                        // Visual Attachments Card (attach photos/diagrams to this summary)
                        VisualAttachmentsCard(
                            imagePaths = currentEntry.imagePaths,
                            onAttachImageClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onImageClick = { path -> previewedImagePath = path },
                            onRemoveImage = { path -> viewModel.removeImage(currentEntry.id, path) }
                        )

                        // Interactive Action Items Card
                        MatteSectionCard(
                            title = stringResource(R.string.detail_tasks_title),
                            trailingContent = {
                                if (currentEntry.extractedTasks.isNotEmpty()) {
                                    val done = currentEntry.extractedTasks.count { it.isCompleted }
                                    Text(
                                        text = "$done/${currentEntry.extractedTasks.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                currentEntry.extractedTasks.forEach { task ->
                                    ActionItemRow(
                                        task = task,
                                        onToggle = { viewModel.toggleTaskCompletion(currentEntry.id, task.id) },
                                        onRemove = { viewModel.removeActionItem(currentEntry.id, task.id) }
                                    )
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newTaskText,
                                        onValueChange = { newTaskText = it },
                                        placeholder = {
                                            Text(
                                                text = stringResource(R.string.detail_add_task_hint),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextMuted
                                            )
                                        },
                                        singleLine = true,
                                        colors = matteTextFieldColors(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("detail_add_task_input")
                                    )
                                    Surface(
                                        onClick = {
                                            if (newTaskText.isNotBlank()) {
                                                viewModel.addActionItem(currentEntry.id, newTaskText)
                                                newTaskText = ""
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MatteElevatedSurface,
                                        border = BorderStroke(1.dp, MatteHairlineStrong),
                                        modifier = Modifier
                                            .size(52.dp)
                                            .testTag("detail_add_task_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = "Add action item",
                                                tint = TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Editable Transcript Card
                        MatteSectionCard(
                            title = stringResource(R.string.detail_transcript_title),
                            trailingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(
                                        onClick = {
                                            if (isEditingTranscript) {
                                                viewModel.updateTranscript(currentEntry.id, draftTranscript)
                                                isEditingTranscript = false
                                            } else {
                                                draftTranscript = currentEntry.rawTranscript
                                                isEditingTranscript = true
                                            }
                                        },
                                        modifier = Modifier.testTag("detail_edit_transcript_button")
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (isEditingTranscript) R.string.detail_save_transcript else R.string.detail_edit_transcript
                                            ),
                                            color = CoralRecordAccent
                                        )
                                    }
                                }
                            }
                        ) {
                            if (isEditingTranscript) {
                                OutlinedTextField(
                                    value = draftTranscript,
                                    onValueChange = { draftTranscript = it },
                                    minLines = 4,
                                    colors = matteTextFieldColors(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("detail_transcript_input")
                                )
                            } else {
                                Text(
                                    text = currentEntry.rawTranscript.ifBlank {
                                        "No transcript yet. Tap Retry Processing above or tap Edit to type notes manually."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (currentEntry.rawTranscript.isBlank()) TextMuted else TextSecondary
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Surface(
                                onClick = { viewModel.retryProcessing(currentEntry.id) },
                                shape = RoundedCornerShape(8.dp),
                                color = MatteElevatedSurface,
                                border = BorderStroke(1.dp, MatteHairlineStrong),
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("detail_retriage_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = CoralRecordAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Re-triage with Gemini",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }

                        // Tags Card
                        MatteSectionCard(title = stringResource(R.string.detail_tags_title)) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (currentEntry.tags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        currentEntry.tags.forEach { tag ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MatteElevatedSurface,
                                                border = BorderStroke(1.dp, MatteHairlineStrong)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(
                                                        start = 10.dp,
                                                        end = 6.dp,
                                                        top = 6.dp,
                                                        bottom = 6.dp
                                                    ),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "#$tag",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = TextPrimary
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Filled.Close,
                                                        contentDescription = "Remove tag $tag",
                                                        tint = TextMuted,
                                                        modifier = Modifier
                                                            .size(16.dp)
                                                            .clickable {
                                                                viewModel.removeTag(currentEntry.id, tag)
                                                            }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newTagText,
                                        onValueChange = { newTagText = it },
                                        placeholder = {
                                            Text(
                                                text = stringResource(R.string.detail_add_tag_hint),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextMuted
                                            )
                                        },
                                        singleLine = true,
                                        colors = matteTextFieldColors(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("detail_add_tag_input")
                                    )
                                    Surface(
                                        onClick = {
                                            if (newTagText.isNotBlank()) {
                                                viewModel.addTag(currentEntry.id, newTagText)
                                                newTagText = ""
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MatteElevatedSurface,
                                        border = BorderStroke(1.dp, MatteHairlineStrong),
                                        modifier = Modifier
                                            .size(52.dp)
                                            .testTag("detail_add_tag_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Add,
                                                contentDescription = "Add tag",
                                                tint = TextPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailTopBar(
    entry: LogEntryEntity,
    showCategoryMenu: Boolean,
    onToggleCategoryMenu: (Boolean) -> Unit,
    onSelectCategory: (LogCategory) -> Unit,
    onBack: () -> Unit,
    onCopyMarkdown: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("detail_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = TextPrimary
                )
            }

            Box {
                CategoryBadge(
                    category = entry.category,
                    modifier = Modifier
                        .clickable { onToggleCategoryMenu(true) }
                        .testTag("detail_category_selector")
                )
                DropdownMenu(
                    expanded = showCategoryMenu,
                    onDismissRequest = { onToggleCategoryMenu(false) },
                    containerColor = MatteElevatedSurface
                ) {
                    LogCategory.entries.forEach { cat ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = cat.displayLabel,
                                    color = if (cat == entry.category) CoralRecordAccent else TextPrimary
                                )
                            },
                            onClick = { onSelectCategory(cat) }
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onCopyMarkdown,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("detail_copy_markdown_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy_markdown),
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onShare,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("detail_share_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(R.string.action_share),
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("detail_delete_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = TextMuted,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusRetryBanner(
    entry: LogEntryEntity,
    onRetry: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MatteCardSurface,
        border = BorderStroke(
            1.dp,
            if (entry.syncStatus == SyncStatus.FAILED) CoralRecordBorder else MatteHairlineStrong
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SyncStatusBadge(status = entry.syncStatus)
                Text(
                    text = entry.errorMessage ?: when (entry.syncStatus) {
                        SyncStatus.PROCESSING -> "Processing with Gemini…"
                        SyncStatus.FAILED -> "Processing failed."
                        else -> "Waiting for Gemini processing…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when (entry.syncStatus) {
                        SyncStatus.FAILED -> StatusFailedText
                        SyncStatus.PROCESSING -> TextPrimary
                        else -> TextSecondary
                    }
                )
            }

            if (entry.syncStatus != SyncStatus.PROCESSING) {
                Surface(
                    onClick = onRetry,
                    shape = RoundedCornerShape(8.dp),
                    color = CoralRecordDim,
                    border = BorderStroke(1.dp, CoralRecordBorder),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("detail_retry_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = CoralRecordAccent,
                            modifier = Modifier.size(16.dp)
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

@Composable
private fun InlineAudioPlayerCard(
    audioFilePath: String,
    fallbackDurationMs: Long,
    playbackState: AudioPlaybackState,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleSpeed: () -> Unit
) {
    val isCurrentFile = playbackState.filePath == audioFilePath
    val durationMs = if (isCurrentFile && playbackState.durationMs > 0L) {
        playbackState.durationMs
    } else {
        fallbackDurationMs.coerceAtLeast(1L)
    }
    val positionMs = if (isCurrentFile) playbackState.currentPositionMs else 0L
    val isPlaying = isCurrentFile && playbackState.isPlaying

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MatteCardSurface,
        border = BorderStroke(1.dp, MatteHairline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("audio_play_pause_button"),
                    shape = CircleShape,
                    color = CoralRecordAccent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause playback" else "Play recording",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Slider(
                        value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                        onValueChange = { onSeek(it.toLong()) },
                        valueRange = 0f..durationMs.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = CoralRecordAccent,
                            activeTrackColor = CoralRecordAccent,
                            inactiveTrackColor = MatteHairlineStrong
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audio_seek_slider")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = TapLogFormatters.formatDurationShort(positionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Text(
                            text = TapLogFormatters.formatDurationShort(durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted
                        )
                    }
                }

                Surface(
                    onClick = onCycleSpeed,
                    shape = RoundedCornerShape(8.dp),
                    color = MatteElevatedSurface,
                    border = BorderStroke(1.dp, MatteHairlineStrong),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("audio_speed_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val speedLabel = if (playbackState.speed % 1f == 0f) {
                            "${playbackState.speed.toInt()}x"
                        } else {
                            "${playbackState.speed}x"
                        }
                        Text(
                            text = speedLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                }
            }

            if (isCurrentFile && playbackState.error != null) {
                Text(
                    text = playbackState.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusFailedText
                )
            }
        }
    }
}

@Composable
private fun ActionItemRow(
    task: ExtractedTask,
    onToggle: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = task.isCompleted,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = CoralRecordAccent,
                uncheckedColor = TextMuted,
                checkmarkColor = Color.White
            ),
            modifier = Modifier.testTag("action_item_checkbox_${task.id}")
        )
        Text(
            text = task.text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (task.isCompleted) TextMuted else TextPrimary,
            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        )
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Remove action item",
                tint = TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun MatteSectionCard(
    title: String,
    trailingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MatteCardSurface,
        border = BorderStroke(1.dp, MatteHairline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                trailingContent?.invoke()
            }
            content()
        }
    }
}

@Composable
fun matteTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = CoralRecordAccent,
    focusedBorderColor = CoralRecordAccent,
    unfocusedBorderColor = MatteHairlineStrong,
    focusedContainerColor = MatteCharcoal,
    unfocusedContainerColor = MatteCharcoal
)

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun sharePlainText(context: Context, subject: String, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, "Share via")
    context.startActivity(chooser)
}
