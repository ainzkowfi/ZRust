package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalTopBar
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.ZArchiverGreen

data class TextViewerState(
    val filePath: String,
    val fileName: String,
    val lines: List<String>,
    val truncated: Boolean,
    val editable: Boolean,
    val remoteLabel: String? = null
)

@Composable
fun TextViewerScreen(
    state: TextViewerState,
    onClose: () -> Unit,
    onSave: (String) -> Unit,
    onOpenWith: () -> Unit
) {
    var wordWrap by remember { mutableStateOf(true) }
    var isEditing by remember { mutableStateOf(false) }
    var editBuffer by remember(state.filePath, state.lines) {
        mutableStateOf(state.lines.joinToString("\n"))
    }

    BackHandler {
        if (isEditing) {
            isEditing = false
        } else {
            onClose()
        }
    }

    val gutterWidth = remember(state.lines.size) {
        val digits = state.lines.size.coerceAtLeast(1).toString().length
        (digits * 9 + 18).coerceAtLeast(38).dp
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack),
        containerColor = AmoledBlack,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CharcoalTopBar)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (isEditing) isEditing = false else onClose()
                        },
                        modifier = Modifier.testTag("text_viewer_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.fileName,
                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildString {
                            if (state.remoteLabel != null) {
                                append(state.remoteLabel)
                                append(" • ")
                            }
                            append("${state.lines.size} lines")
                            if (state.truncated) append(" (preview capped at 2 MB)")
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = when {
                                    state.truncated -> WarningAmber
                                    state.remoteLabel != null -> ZArchiverGreen
                                    else -> TextSecondary
                                }
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { wordWrap = !wordWrap },
                        modifier = Modifier.testTag("text_viewer_wrap")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.WrapText,
                            contentDescription = "Toggle word wrap",
                            tint = if (wordWrap) ZArchiverGreen else TextSecondary
                        )
                    }
                    if (state.editable) {
                        if (isEditing) {
                            IconButton(
                                onClick = {
                                    onSave(editBuffer)
                                    isEditing = false
                                },
                                modifier = Modifier.testTag("text_viewer_save")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Save,
                                    contentDescription = "Save file",
                                    tint = ZArchiverGreen
                                )
                            }
                        } else {
                            IconButton(
                                onClick = { isEditing = true },
                                modifier = Modifier.testTag("text_viewer_edit")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Edit text",
                                    tint = TextPrimary
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onOpenWith,
                        modifier = Modifier.testTag("text_viewer_open_with")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open with",
                            tint = TextPrimary
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
            }
        }
    ) { innerPadding ->
        if (isEditing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .imePadding()
                    .background(AmoledBlack)
                    .padding(12.dp)
            ) {
                BasicTextField(
                    value = editBuffer,
                    onValueChange = { editBuffer = it },
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = TextPrimary
                    ),
                    cursorBrush = SolidColor(ZArchiverGreen),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .testTag("text_editor_field")
                )
            }
        } else {
            val horizScroll = rememberScrollState()
            val listModifier = if (wordWrap) {
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .horizontalScroll(horizScroll)
            }

            LazyColumn(
                modifier = listModifier.testTag("text_viewer_list"),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                itemsIndexed(
                    items = state.lines,
                    key = { idx, _ -> idx }
                ) { index, line ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .width(gutterWidth)
                                .background(SurfaceElevated)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = (index + 1).toString(),
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = TextMuted,
                                    fontWeight = FontWeight.Normal
                                ),
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = line.ifEmpty { " " },
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = TextPrimary
                            ),
                            softWrap = wordWrap,
                            modifier = if (wordWrap) Modifier.weight(1f) else Modifier
                        )
                    }
                }
            }
        }
    }
}
