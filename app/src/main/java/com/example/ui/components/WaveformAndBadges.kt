package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.data.local.LogCategory
import com.example.data.local.SyncStatus
import com.example.ui.theme.CategoryIdeaContainer
import com.example.ui.theme.CategoryIdeaText
import com.example.ui.theme.CategoryNoteContainer
import com.example.ui.theme.CategoryNoteText
import com.example.ui.theme.CategoryRawContainer
import com.example.ui.theme.CategoryRawText
import com.example.ui.theme.CategoryTaskContainer
import com.example.ui.theme.CategoryTaskText
import com.example.ui.theme.CoralRecordAccent
import com.example.ui.theme.MatteHairline
import com.example.ui.theme.StatusFailedContainer
import com.example.ui.theme.StatusFailedText
import com.example.ui.theme.StatusPendingContainer
import com.example.ui.theme.StatusPendingText
import com.example.ui.theme.StatusProcessedContainer
import com.example.ui.theme.StatusProcessedText
import com.example.ui.theme.TextMuted
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RealtimeWaveformCanvas(
    amplitudes: List<Float>,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val activeColor = if (isPaused) TextMuted else CoralRecordAccent
    val baselineColor = MatteHairline

    Canvas(modifier = modifier.fillMaxSize()) {
        val barCount = amplitudes.size.coerceAtLeast(1)
        val totalWidth = size.width
        val totalHeight = size.height
        val centerY = totalHeight / 2f

        // Subtle center reference hairline
        drawLine(
            color = baselineColor,
            start = Offset(0f, centerY),
            end = Offset(totalWidth, centerY),
            strokeWidth = 1.dp.toPx()
        )

        val slotWidth = totalWidth / barCount.toFloat()
        val barWidth = (slotWidth * 0.56f).coerceIn(2.dp.toPx(), 6.dp.toPx())
        val cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val minBarHeight = 4.dp.toPx()
        val maxBarHeight = (totalHeight - 8.dp.toPx()).coerceAtLeast(minBarHeight)

        amplitudes.forEachIndexed { index, rawAmp ->
            val amp = rawAmp.coerceIn(0.05f, 1f)
            val barHeight = (minBarHeight + (maxBarHeight - minBarHeight) * amp)
            val left = index * slotWidth + (slotWidth - barWidth) / 2f
            val top = centerY - barHeight / 2f

            // Subtle recency opacity ramp so newer samples on the right feel crispest
            val recencyAlpha = (0.38f + 0.62f * (index.toFloat() / (barCount - 1).coerceAtLeast(1)))
                .coerceIn(0.35f, 1f)

            drawRoundRect(
                color = activeColor.copy(alpha = if (isPaused) 0.45f else recencyAlpha),
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius
            )
        }
    }
}

data class CategoryVisualStyle(
    val containerColor: Color,
    val contentColor: Color,
    val icon: ImageVector
)

fun categoryStyle(category: LogCategory): CategoryVisualStyle = when (category) {
    LogCategory.TASK -> CategoryVisualStyle(
        containerColor = CategoryTaskContainer,
        contentColor = CategoryTaskText,
        icon = Icons.Outlined.CheckBox
    )
    LogCategory.IDEA -> CategoryVisualStyle(
        containerColor = CategoryIdeaContainer,
        contentColor = CategoryIdeaText,
        icon = Icons.Outlined.Lightbulb
    )
    LogCategory.NOTE -> CategoryVisualStyle(
        containerColor = CategoryNoteContainer,
        contentColor = CategoryNoteText,
        icon = Icons.Outlined.Description
    )
    LogCategory.RAW -> CategoryVisualStyle(
        containerColor = CategoryRawContainer,
        contentColor = CategoryRawText,
        icon = Icons.Outlined.GraphicEq
    )
}

@Composable
fun CategoryBadge(
    category: LogCategory,
    modifier: Modifier = Modifier
) {
    val style = categoryStyle(category)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = style.containerColor,
        border = BorderStroke(1.dp, style.contentColor.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = style.icon,
                contentDescription = null,
                tint = style.contentColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = category.displayLabel.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = style.contentColor
            )
        }
    }
}

@Composable
fun SyncStatusBadge(
    status: SyncStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg, label) = when (status) {
        SyncStatus.PENDING -> Triple(StatusPendingContainer, StatusPendingText, "PENDING")
        SyncStatus.PROCESSING -> Triple(Color(0xFF2B1719), CoralRecordAccent, "PROCESSING")
        SyncStatus.PROCESSED -> Triple(StatusProcessedContainer, StatusProcessedText, "TRIAGED")
        SyncStatus.FAILED -> Triple(StatusFailedContainer, StatusFailedText, "FAILED")
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (status == SyncStatus.PROCESSING) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    color = fg,
                    strokeWidth = 1.6.dp
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(fg, CircleShape)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg
            )
        }
    }
}

object TapLogFormatters {

    fun formatElapsedTimer(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val minutes = (clamped / 60_000L)
        val seconds = (clamped % 60_000L) / 1_000L
        val tenths = (clamped % 1_000L) / 100L
        return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
    }

    fun formatDurationShort(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSeconds = clamped / 1_000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    fun formatRelativeTime(epochMs: Long): String {
        val diff = System.currentTimeMillis() - epochMs
        return when {
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(epochMs))
            else -> SimpleDateFormat("MMM d · h:mm a", Locale.getDefault()).format(Date(epochMs))
        }
    }

    fun formatStorageSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }
}
