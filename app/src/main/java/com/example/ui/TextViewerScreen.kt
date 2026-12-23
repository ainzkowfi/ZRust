package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberFolder
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalTopBar
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextCodeBlue
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.ZArchiverGreen

enum class TextViewerEncoding(val label: String, val charsetName: String) {
    UTF_8("UTF-8", "UTF-8"),
    LATIN_1("Latin-1", "ISO-8859-1")
}

data class TextViewerState(
    val filePath: String,
    val fileName: String,
    val lines: List<String>,
    val truncated: Boolean,
    val editable: Boolean,
    val remoteLabel: String? = null,
    val encoding: TextViewerEncoding = TextViewerEncoding.UTF_8,
    val stagedFilePath: String? = null
)

@Composable
fun TextViewerScreen(
    state: TextViewerState,
    onClose: () -> Unit,
    onSave: (String) -> Unit,
    onOpenWith: () -> Unit,
    onToggleEncoding: (TextViewerEncoding) -> Unit = {}
) {
    var wordWrap by remember { mutableStateOf(true) }
    var isEditing by remember { mutableStateOf(false) }
    var fontSizeSp by remember { mutableIntStateOf(13) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIndex by remember { mutableIntStateOf(0) }
    var editBuffer by remember(state.filePath, state.lines) {
        mutableStateOf(state.lines.joinToString("\n"))
    }

    val listState = rememberLazyListState()

    val matchingLineIndices = remember(state.lines, searchQuery) {
        if (searchQuery.isBlank()) emptyList()
        else {
            val q = searchQuery.lowercase()
            state.lines.mapIndexedNotNull { idx, line ->
                if (line.lowercase().contains(q)) idx else null
            }
        }
    }

    LaunchedEffect(matchingLineIndices) {
        activeMatchIndex = 0
    }

    LaunchedEffect(activeMatchIndex, matchingLineIndices) {
        if (matchingLineIndices.isNotEmpty() && !isEditing) {
            val safeIdx = activeMatchIndex.coerceIn(0, matchingLineIndices.lastIndex)
            listState.animateScrollToItem(matchingLineIndices[safeIdx])
        }
    }

    BackHandler {
        when {
            isEditing -> isEditing = false
            showSearchBar -> {
                showSearchBar = false
                searchQuery = ""
            }
            else -> onClose()
        }
    }

    val gutterWidth = remember(state.lines.size, fontSizeSp) {
        val digits = state.lines.size.coerceAtLeast(1).toString().length
        (digits * (fontSizeSp * 0.7f).toInt() + 18).coerceAtLeast(38).dp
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
                            append("${state.lines.size} lines • ${state.encoding.label}")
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
                    if (!isEditing) {
                        IconButton(
                            onClick = { showSearchBar = !showSearchBar },
                            modifier = Modifier.testTag("text_viewer_search_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Find in file",
                                tint = if (showSearchBar) ZArchiverGreen else TextPrimary
                            )
                        }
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

                // Compact utility strip: font size adjust + encoding toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(SurfaceElevated)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { fontSizeSp = (fontSizeSp - 1).coerceAtLeast(10) },
                            modifier = Modifier.testTag("text_viewer_font_dec")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TextDecrease,
                                contentDescription = "Decrease font size",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "${fontSizeSp}sp",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextPrimary,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        )
                        IconButton(
                            onClick = { fontSizeSp = (fontSizeSp + 1).coerceAtMost(22) },
                            modifier = Modifier.testTag("text_viewer_font_inc")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TextIncrease,
                                contentDescription = "Increase font size",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    TextButton(
                        onClick = {
                            val next = if (state.encoding == TextViewerEncoding.UTF_8) {
                                TextViewerEncoding.LATIN_1
                            } else {
                                TextViewerEncoding.UTF_8
                            }
                            onToggleEncoding(next)
                        },
                        modifier = Modifier.testTag("text_viewer_encoding_toggle")
                    ) {
                        Text(
                            text = "Encoding: ${state.encoding.label}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = TextCodeBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }

                // Optional in-file search bar
                AnimatedVisibility(visible = showSearchBar && !isEditing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CharcoalTopBar)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Find in file...", color = TextMuted) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                cursorColor = ZArchiverGreen
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("text_viewer_search_input")
                        )
                        if (searchQuery.isNotEmpty()) {
                            Text(
                                text = if (matchingLineIndices.isEmpty()) {
                                    "0/0"
                                } else {
                                    "${activeMatchIndex + 1}/${matchingLineIndices.size}"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (matchingLineIndices.isEmpty()) WarningAmber else ZArchiverGreen,
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (matchingLineIndices.isNotEmpty()) {
                                        activeMatchIndex =
                                            (activeMatchIndex - 1 + matchingLineIndices.size) % matchingLineIndices.size
                                    }
                                },
                                modifier = Modifier.testTag("text_viewer_search_prev")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Previous match",
                                    tint = TextPrimary
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (matchingLineIndices.isNotEmpty()) {
                                        activeMatchIndex = (activeMatchIndex + 1) % matchingLineIndices.size
                                    }
                                },
                                modifier = Modifier.testTag("text_viewer_search_next")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Next match",
                                    tint = TextPrimary
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                showSearchBar = false
                                searchQuery = ""
                            },
                            modifier = Modifier.testTag("text_viewer_search_close")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close find bar",
                                tint = TextSecondary
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = HairlineDivider)
            }
        }
    ) { innerPadding ->
        val lineHeightSp = (fontSizeSp + 5).sp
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
                        fontSize = fontSizeSp.sp,
                        lineHeight = lineHeightSp,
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
            val currentMatchLine = matchingLineIndices.getOrNull(activeMatchIndex)

            LazyColumn(
                state = listState,
                modifier = listModifier.testTag("text_viewer_list"),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                itemsIndexed(
                    items = state.lines,
                    key = { idx, _ -> idx }
                ) { index, line ->
                    val isCurrentMatch = currentMatchLine == index
                    val displayLine = remember(line, searchQuery, isCurrentMatch) {
                        highlightMatches(line.ifEmpty { " " }, searchQuery, isCurrentMatch)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrentMatch) ZArchiverGreen.copy(alpha = 0.12f)
                                else Color.Transparent
                            )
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
                                    fontSize = (fontSizeSp - 1).coerceAtLeast(9).sp,
                                    lineHeight = lineHeightSp,
                                    color = if (isCurrentMatch) ZArchiverGreen else TextMuted,
                                    fontWeight = if (isCurrentMatch) FontWeight.Bold else FontWeight.Normal
                                ),
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = displayLine,
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = fontSizeSp.sp,
                                lineHeight = lineHeightSp,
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

private fun highlightMatches(
    text: String,
    query: String,
    isCurrentLine: Boolean
): androidx.compose.ui.text.AnnotatedString {
    if (query.isBlank()) return buildAnnotatedString { append(text) }
    val lowerText = text.lowercase()
    val lowerQuery = query.lowercase()
    return buildAnnotatedString {
        append(text)
        var start = 0
        while (start < lowerText.length) {
            val found = lowerText.indexOf(lowerQuery, start)
            if (found < 0) break
            addStyle(
                style = SpanStyle(
                    background = if (isCurrentLine) ZArchiverGreen.copy(alpha = 0.65f) else AmberFolder.copy(alpha = 0.45f),
                    color = AmoledBlack,
                    fontWeight = FontWeight.Bold
                ),
                start = found,
                end = (found + lowerQuery.length).coerceAtMost(text.length)
            )
            start = found + lowerQuery.length.coerceAtLeast(1)
        }
    }
}
