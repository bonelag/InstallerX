// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 InstallerX Revived contributors
package com.rosan.installer.ui.feature.settings.apps

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ScrollbarMetrics(
    val canScroll: Boolean,
    val fraction: Float,
    val thumbSizeFraction: Float,
)

@Composable
fun AppsFastScrollbar(
    listState: LazyListState,
    itemCount: Int,
    contentPadding: PaddingValues,
    thumbColor: Color,
    activeThumbColor: Color,
    trackColor: Color,
    bubbleContainerColor: Color,
    bubbleContentColor: Color,
    indicatorTextForIndex: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    if (itemCount <= 0) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isVisible by remember { mutableStateOf(false) }
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activeScrollJob?.cancel()
            isDragging = false
        }
    }

    val metrics by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo
            val canScroll = listState.canScrollForward || listState.canScrollBackward
            if (total <= 0 || visibleItems.isEmpty() || !canScroll) {
                ScrollbarMetrics(canScroll = false, fraction = 0f, thumbSizeFraction = 1f)
            } else {
                val spacing = layoutInfo.mainAxisItemSpacing.toFloat()
                val avgItemSize = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
                val avgStep = (avgItemSize + spacing).coerceAtLeast(1f)
                val visibleViewportPx = (
                    layoutInfo.viewportEndOffset -
                        layoutInfo.viewportStartOffset -
                        layoutInfo.beforeContentPadding -
                        layoutInfo.afterContentPadding
                    ).toFloat().coerceAtLeast(avgItemSize)
                val estimatedTotalPx = (total * avgStep - spacing).coerceAtLeast(visibleViewportPx)
                val scrollablePx = (estimatedTotalPx - visibleViewportPx).coerceAtLeast(1f)
                val currentOffsetPx = (
                    listState.firstVisibleItemIndex * avgStep +
                        listState.firstVisibleItemScrollOffset
                    )
                val fraction = when {
                    !listState.canScrollBackward -> 0f
                    !listState.canScrollForward -> 1f
                    else -> (currentOffsetPx / scrollablePx).coerceIn(0f, 1f)
                }
                val thumbFraction = (visibleViewportPx / estimatedTotalPx).coerceIn(0.08f, 0.45f)
                ScrollbarMetrics(
                    canScroll = true,
                    fraction = fraction,
                    thumbSizeFraction = thumbFraction,
                )
            }
        }
    }

    if (!metrics.canScroll && !isDragging) return

    val isScrolling = listState.isScrollInProgress
    val scrollKey by remember(listState) {
        derivedStateOf {
            Pair(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset / 16)
        }
    }
    var hasScrolled by remember { mutableStateOf(false) }

    LaunchedEffect(isScrolling, isDragging, scrollKey) {
        if (isScrolling || isDragging) {
            hasScrolled = true
            isVisible = true
        } else if (hasScrolled) {
            isVisible = true
            delay(2000)
            isVisible = false
        }
    }

    val shouldShow = isScrolling || isDragging || isVisible
    val currentFraction = if (isDragging) dragFraction else metrics.fraction
    val barAlpha by animateFloatAsState(
        targetValue = if (shouldShow) 1f else 0f,
        animationSpec = tween(durationMillis = if (shouldShow) 100 else 350),
        label = "scrollbar_alpha",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 5.dp,
        animationSpec = tween(durationMillis = 120),
        label = "scrollbar_width",
    )

    val currentIndex = remember(currentFraction, itemCount) {
        (currentFraction * (itemCount - 1)).roundToInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    }

    val latestItemCount by rememberUpdatedState(itemCount)
    val latestIndicatorTextForIndex by rememberUpdatedState(indicatorTextForIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .padding(
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 4.dp,
                end = 3.dp,
            ),
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val minThumbPx = with(density) { 44.dp.toPx() }
        val thumbHeightPx = (trackHeightPx * metrics.thumbSizeFraction).coerceIn(minThumbPx, trackHeightPx * 0.55f)
        val usableRangePx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val thumbOffsetY = (usableRangePx * currentFraction)

        val latestThumbHeightPx by rememberUpdatedState(thumbHeightPx)
        val latestUsableRangePx by rememberUpdatedState(usableRangePx)

        fun scrubTo(yPx: Float) {
            val count = latestItemCount
            if (count <= 0) return
            val range = latestUsableRangePx
            val thumbH = latestThumbHeightPx
            val newFraction = ((yPx - thumbH / 2f) / range).coerceIn(0f, 1f)
            dragFraction = newFraction
            val targetIndex = (newFraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
            activeScrollJob?.cancel()
            activeScrollJob = scope.launch {
                listState.scrollToItem(targetIndex)
            }
        }

        // Draw track & thumb directly via Canvas; single stable pointerInput so drag never sticks.
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(28.dp)
                .fillMaxHeight()
                .pointerInput(listState) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        hasScrolled = true
                        isVisible = true
                        isDragging = true
                        try {
                            scrubTo(down.position.y)
                            while (true) {
                                val event = awaitPointerEvent()
                                val activeChange = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull { it.pressed }
                                if (activeChange == null || !activeChange.pressed) {
                                    break
                                }
                                activeChange.consume()
                                scrubTo(activeChange.position.y)
                            }
                        } finally {
                            isDragging = false
                        }
                    }
                },
        ) {
            if (barAlpha > 0.01f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val endInsetPx = 3.dp.toPx()
                    val widthPx = thumbWidth.toPx()
                    val leftPx = size.width - endInsetPx - widthPx
                    val corner = CornerRadius(widthPx / 2f, widthPx / 2f)

                    if (isDragging) {
                        drawRoundRect(
                            color = trackColor.copy(alpha = trackColor.alpha * barAlpha),
                            topLeft = Offset(leftPx, 0f),
                            size = Size(widthPx, size.height),
                            cornerRadius = corner,
                        )
                    }

                    val baseColor = if (isDragging) activeThumbColor else thumbColor
                    drawRoundRect(
                        color = baseColor.copy(alpha = baseColor.alpha * barAlpha),
                        topLeft = Offset(leftPx, thumbOffsetY),
                        size = Size(widthPx, thumbHeightPx),
                        cornerRadius = corner,
                    )
                }
            }
        }

        // Floating progress/index bubble shown strictly while dragging
        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn(animationSpec = tween(durationMillis = 100)),
            exit = fadeOut(animationSpec = tween(durationMillis = 150)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val bubbleHeightPx = with(density) { 36.dp.toPx() }
                    val bubbleY = (thumbOffsetY + thumbHeightPx / 2f - bubbleHeightPx / 2f)
                        .roundToInt()
                        .coerceIn(0, (trackHeightPx - bubbleHeightPx).roundToInt().coerceAtLeast(0))
                    IntOffset(-with(density) { 34.dp.roundToPx() }, bubbleY)
                },
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(bubbleContainerColor)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = latestIndicatorTextForIndex(currentIndex),
                    color = bubbleContentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}
