package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.screens.MatteSectionCard
import com.example.ui.theme.CoralRecordAccent
import com.example.ui.theme.CoralRecordBorder
import com.example.ui.theme.CoralRecordDim
import com.example.ui.theme.MatteCharcoal
import com.example.ui.theme.MatteElevatedSurface
import com.example.ui.theme.MatteHairline
import com.example.ui.theme.MatteHairlineStrong
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File

@Composable
fun VisualAttachmentsCard(
    imagePaths: List<String>,
    onAttachImageClick: () -> Unit,
    onImageClick: (String) -> Unit,
    onRemoveImage: (String) -> Unit
) {
    MatteSectionCard(
        title = stringResource(R.string.detail_attachments_title),
        trailingContent = {
            Surface(
                onClick = onAttachImageClick,
                shape = RoundedCornerShape(8.dp),
                color = CoralRecordDim,
                border = BorderStroke(1.dp, CoralRecordBorder),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("detail_attach_image_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddPhotoAlternate,
                        contentDescription = null,
                        tint = CoralRecordAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.detail_attach_image),
                        style = MaterialTheme.typography.labelMedium,
                        color = CoralRecordAccent
                    )
                }
            }
        }
    ) {
        if (imagePaths.isEmpty()) {
            Surface(
                onClick = onAttachImageClick,
                shape = RoundedCornerShape(10.dp),
                color = MatteCharcoal,
                border = BorderStroke(1.dp, MatteHairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("detail_attachments_empty")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddPhotoAlternate,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.detail_attachments_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(imagePaths, key = { _, path -> path }) { index, path ->
                    AttachmentThumbnailItem(
                        imagePath = path,
                        index = index,
                        onClick = { onImageClick(path) },
                        onRemove = { onRemoveImage(path) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachmentThumbnailItem(
    imagePath: String,
    index: Int,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(116.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MatteElevatedSurface)
            .clickable(onClick = onClick)
            .testTag("detail_attachment_thumb_$index")
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(12.dp),
            color = MatteElevatedSurface,
            border = BorderStroke(1.dp, MatteHairlineStrong)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(imagePath))
                    .crossfade(true)
                    .build(),
                contentDescription = stringResource(R.string.detail_attachment_image_desc, index + 1),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Surface(
            onClick = onRemove,
            shape = CircleShape,
            color = Color(0xCC121212),
            border = BorderStroke(1.dp, MatteHairlineStrong),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(26.dp)
                .testTag("detail_attachment_remove_$index")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.detail_remove_image_desc),
                    tint = TextPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun FullScreenImageDialog(
    imagePath: String,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF50B0B0B))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(imagePath))
                    .crossfade(true)
                    .build(),
                contentDescription = stringResource(R.string.detail_attachments_title),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 68.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.detail_attachments_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(start = 8.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("lightbox_delete_image_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.detail_remove_image_desc),
                            tint = CoralRecordAccent
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("lightbox_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close image preview",
                            tint = TextPrimary
                        )
                    }
                }
            }
        }
    }
}
