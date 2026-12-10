package com.example.ui.screens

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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.LogCategory
import com.example.data.local.LogEntryEntity
import com.example.ui.TapLogViewModel
import com.example.ui.components.CategoryBadge
import com.example.ui.components.TapLogFormatters
import com.example.ui.theme.CoralRecordAccent
import com.example.ui.theme.MatteCardSurface
import com.example.ui.theme.MatteCharcoal
import com.example.ui.theme.MatteDockSurface
import com.example.ui.theme.MatteElevatedSurface
import com.example.ui.theme.MatteHairline
import com.example.ui.theme.MatteHairlineStrong
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DigestScreen(
    viewModel: TapLogViewModel,
    onNavigateBack: () -> Unit,
    onEntryClick: (Long) -> Unit
) {
    val uiState by viewModel.feedUiState.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var showRawMarkdown by remember { mutableStateOf(false) }

    LaunchedEffect(snackbarMsg) {
        snackbarMsg?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val todaysEntries = uiState.todaysEntries
    val markdown = uiState.todaysDigestMarkdown
    val allActionItems = todaysEntries.flatMap { entry ->
        entry.extractedTasks.map { task -> entry.id to task }
    }
    val completedTasks = allActionItems.count { it.second.isCompleted }
    val todayLabel = remember {
        SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(Date())
    }

    Scaffold(
        containerColor = MatteCharcoal,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (todaysEntries.isNotEmpty()) {
                Surface(
                    color = MatteDockSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        HorizontalDivider(thickness = 1.dp, color = MatteHairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 640.dp)
                                .align(Alignment.CenterHorizontally)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    copyTextToClipboard(context, "TapLog Today's Digest", markdown)
                                    viewModel.showMessage("Today's Digest copied as Markdown")
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MatteHairlineStrong),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("digest_copy_markdown_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.digest_copy_all),
                                    color = TextPrimary
                                )
                            }

                            Button(
                                onClick = {
                                    sharePlainText(context, "TapLog Digest — $todayLabel", markdown)
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CoralRecordAccent,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("digest_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = stringResource(R.string.digest_share))
                            }
                        }
                    }
                }
            }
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
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("digest_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = TextPrimary
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.digest_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = todayLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }

                    // Preview / Markdown segmented toggle
                    if (todaysEntries.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MatteCardSurface,
                            border = BorderStroke(1.dp, MatteHairline)
                        ) {
                            Row(modifier = Modifier.padding(3.dp)) {
                                DigestModeTab(
                                    label = "Grouped",
                                    selected = !showRawMarkdown,
                                    onClick = { showRawMarkdown = false },
                                    modifier = Modifier.testTag("digest_tab_grouped")
                                )
                                DigestModeTab(
                                    label = "Markdown",
                                    selected = showRawMarkdown,
                                    onClick = { showRawMarkdown = true },
                                    modifier = Modifier.testTag("digest_tab_markdown")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = MatteHairline)

                if (todaysEntries.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            modifier = Modifier.size(64.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MatteCardSurface,
                            border = BorderStroke(1.dp, MatteHairline)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Summarize,
                                    contentDescription = null,
                                    tint = TextMuted,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.digest_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Metrics summary strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DigestMetricTile(
                                label = "CAPTURES",
                                value = todaysEntries.size.toString(),
                                modifier = Modifier.weight(1f)
                            )
                            DigestMetricTile(
                                label = "ACTIONS",
                                value = allActionItems.size.toString(),
                                modifier = Modifier.weight(1f)
                            )
                            DigestMetricTile(
                                label = "DONE",
                                value = "$completedTasks/${allActionItems.size}",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (showRawMarkdown) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MatteCardSurface,
                                border = BorderStroke(1.dp, MatteHairline)
                            ) {
                                Text(
                                    text = markdown,
                                    style = MonoCodeStyle,
                                    color = TextPrimary,
                                    modifier = Modifier
                                        .padding(16.dp)
                                        .testTag("digest_raw_markdown_text")
                                )
                            }
                        } else {
                            // Interactive Action Items Rollup
                            if (allActionItems.isNotEmpty()) {
                                MatteSectionCard(title = "Today's Action Items") {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        allActionItems.forEach { (parentEntryId, task) ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        viewModel.toggleTaskCompletion(parentEntryId, task.id)
                                                    },
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = task.isCompleted,
                                                    onCheckedChange = {
                                                        viewModel.toggleTaskCompletion(parentEntryId, task.id)
                                                    },
                                                    colors = CheckboxDefaults.colors(
                                                        checkedColor = CoralRecordAccent,
                                                        uncheckedColor = TextMuted,
                                                        checkmarkColor = Color.White
                                                    )
                                                )
                                                Text(
                                                    text = task.text,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (task.isCompleted) TextMuted else TextPrimary,
                                                    textDecoration = if (task.isCompleted) {
                                                        TextDecoration.LineThrough
                                                    } else {
                                                        TextDecoration.None
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Grouped sections by category
                            listOf(
                                LogCategory.TASK to "Tasks",
                                LogCategory.IDEA to "Ideas",
                                LogCategory.NOTE to "Notes",
                                LogCategory.RAW to "Unprocessed / Raw"
                            ).forEach { (cat, sectionTitle) ->
                                val group = todaysEntries.filter { it.category == cat }
                                if (group.isNotEmpty()) {
                                    DigestCategoryGroupCard(
                                        title = sectionTitle,
                                        entries = group,
                                        onEntryClick = onEntryClick
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DigestModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(
                color = if (selected) MatteElevatedSurface else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) TextPrimary else TextMuted
        )
    }
}

@Composable
private fun DigestMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MatteCardSurface,
        border = BorderStroke(1.dp, MatteHairline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun DigestCategoryGroupCard(
    title: String,
    entries: List<LogEntryEntity>,
    onEntryClick: (Long) -> Unit
) {
    MatteSectionCard(
        title = "$title (${entries.size})"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            entries.forEachIndexed { idx, entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEntryClick(entry.id) },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = TapLogFormatters.formatRelativeTime(entry.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    val body = entry.cleanSummary.ifBlank { entry.rawTranscript }
                    if (body.isNotBlank()) {
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryBadge(category = entry.category)
                        entry.tags.take(3).forEach { tag ->
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }
                }
                if (idx < entries.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = MatteHairline)
                }
            }
        }
    }
}
