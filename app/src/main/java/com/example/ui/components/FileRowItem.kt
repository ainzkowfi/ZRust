package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FileCategory
import com.example.model.FileNode
import com.example.ui.theme.AmberFolder
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AndroidInstallerGreen
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.MediaPurple
import com.example.ui.theme.TextCodeBlue
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UnknownGrey
import com.example.ui.theme.ZArchiverGreen
import com.example.ui.theme.ZArchiverGreenTint

@Composable
fun ParentDirectoryRow(
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(AmoledBlack)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp)
                .testTag("parent_directory_row"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                    contentDescription = "Parent directory",
                    tint = AmberFolder,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = "..",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    ),
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRowItem(
    node: FileNode,
    isSelected: Boolean,
    isHighlighted: Boolean = false,
    inArchiveView: Boolean,
    onIconToggleSelect: () -> Unit,
    onRowClick: () -> Unit,
    onRowLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val targetBg = when {
        isSelected -> ZArchiverGreenTint
        isHighlighted -> ZArchiverGreen.copy(alpha = 0.24f)
        else -> AmoledBlack
    }
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(durationMillis = 180),
        label = "row_bg_highlight"
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .combinedClickable(
                    onClick = onRowClick,
                    onLongClick = onRowLongClick
                )
                .padding(end = 14.dp)
                .testTag("file_row_${node.name}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tap left 48.dp icon area to toggle multi-select without opening
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(48.dp)
                    .clickable(onClick = onIconToggleSelect)
                    .testTag("file_icon_${node.name}"),
                contentAlignment = Alignment.Center
            ) {
                FileCategoryIcon(node = node)
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(ZArchiverGreen)
                            .border(1.5.dp, AmoledBlack, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = AmoledBlack,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (node.isDirectory) FontWeight.Medium else FontWeight.Normal,
                        color = TextPrimary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val leftMeta = if (node.isDirectory) {
                        if (inArchiveView) "Folder" else "${node.childCount} items"
                    } else {
                        Formatters.formatBytes(node.sizeBytes)
                    }
                    Text(
                        text = leftMeta,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                        maxLines = 1
                    )
                    Text(
                        text = Formatters.formatTimestamp(node.lastModifiedMs),
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                        maxLines = 1
                    )
                }
            }

            if (!node.isDirectory) {
                Spacer(modifier = Modifier.width(8.dp))
                ExtensionBadge(
                    badge = node.extensionBadge,
                    tint = categoryColor(node.fileCategory)
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
    }
}

@Composable
private fun FileCategoryIcon(node: FileNode) {
    val ext = node.name.substringAfterLast('.', "").lowercase()
    val tint = categoryColor(node.fileCategory)
    val icon = when (node.fileCategory) {
        FileCategory.FOLDER -> Icons.Filled.Folder
        FileCategory.INSTALLER -> Icons.Filled.Android
        FileCategory.ARCHIVE -> Icons.Filled.FolderZip
        FileCategory.TEXT_CODE -> when (ext) {
            "rs", "kt", "kts", "java", "c", "cpp", "h", "hpp", "py", "js", "ts", "sh", "json", "xml", "html", "css", "sql" ->
                Icons.Filled.Code
            else -> Icons.Filled.Description
        }
        FileCategory.MEDIA -> when (ext) {
            "mp4", "mkv", "avi", "mov", "webm", "3gp" -> Icons.Filled.VideoFile
            "mp3", "flac", "wav", "ogg", "m4a", "aac", "opus" -> Icons.Filled.AudioFile
            else -> Icons.Filled.Image
        }
        FileCategory.UNKNOWN -> Icons.AutoMirrored.Filled.HelpOutline
    }

    Icon(
        imageVector = icon,
        contentDescription = node.fileCategory.name,
        tint = tint,
        modifier = Modifier.size(if (node.isDirectory) 30.dp else 26.dp)
    )
}

@Composable
private fun ExtensionBadge(badge: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(0.6.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 1.5.dp)
    ) {
        Text(
            text = badge,
            style = MaterialTheme.typography.labelSmall.copy(
                color = tint,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

private fun categoryColor(category: FileCategory): Color = when (category) {
    FileCategory.FOLDER -> AmberFolder
    FileCategory.INSTALLER -> AndroidInstallerGreen
    FileCategory.ARCHIVE -> ZArchiverGreen
    FileCategory.TEXT_CODE -> TextCodeBlue
    FileCategory.MEDIA -> MediaPurple
    FileCategory.UNKNOWN -> UnknownGrey
}
