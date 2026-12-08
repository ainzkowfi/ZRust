package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.TextMuted
import com.example.ui.theme.ZArchiverGreen
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Draggable right-side fast-scroll thumb synced to LazyListState.
 */
@Composable
fun FastScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    var trackHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val scrollInfo by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val visible = layoutInfo.visibleItemsInfo.size
            if (total <= 0 || visible <= 0 || total <= visible) {
                Triple(0f, 0f, false)
            } else {
                val maxFirst = (total - visible).coerceAtLeast(1)
                val frac = (listState.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
                val thumbFrac = (visible.toFloat() / total.toFloat()).coerceIn(0.08f, 0.45f)
                Triple(frac, thumbFrac, true)
            }
        }
    }

    val (_, thumbRatio, showThumb) = scrollInfo
    if (!showThumb) return

    val minThumbPx = with(density) { 40.dp.toPx() }
    val thumbHeightPx = (trackHeightPx * thumbRatio).coerceAtLeast(minThumbPx)
    val maxOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
    val activeFraction = if (isDragging) dragFraction else scrollInfo.first
    val thumbOffsetPx = (activeFraction * maxOffsetPx).roundToInt()

    fun scrollToY(yPx: Float) {
        val total = listState.layoutInfo.totalItemsCount
        val visible = listState.layoutInfo.visibleItemsInfo.size
        if (total <= visible || trackHeightPx <= 0) return
        val frac = (yPx / maxOffsetPx).coerceIn(0f, 1f)
        dragFraction = frac
        val targetIndex = (frac * (total - visible)).roundToInt().coerceIn(0, (total - 1).coerceAtLeast(0))
        coroutineScope.launch {
            listState.scrollToItem(targetIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(24.dp)
            .onSizeChanged { trackHeightPx = it.height }
            .pointerInput(listState) {
                detectTapGestures { offset ->
                    scrollToY(offset.y - thumbHeightPx / 2f)
                }
            }
            .pointerInput(listState) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        scrollToY(offset.y - thumbHeightPx / 2f)
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        scrollToY(change.position.y - thumbHeightPx / 2f)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
            .testTag("fast_scrollbar"),
        contentAlignment = Alignment.TopEnd
    ) {
        val thumbHeightDp = with(density) { thumbHeightPx.toDp() }
        val thumbColor = if (isDragging || listState.isScrollInProgress) ZArchiverGreen else TextMuted.copy(alpha = 0.55f)
        Box(
            modifier = Modifier
                .padding(end = 3.dp)
                .offset { IntOffset(0, thumbOffsetPx) }
                .width(if (isDragging) 6.dp else 4.dp)
                .height(thumbHeightDp)
                .clip(RoundedCornerShape(3.dp))
                .background(thumbColor)
        )
    }
}
