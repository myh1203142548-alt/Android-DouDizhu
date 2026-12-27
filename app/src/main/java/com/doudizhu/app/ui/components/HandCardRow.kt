package com.doudizhu.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.doudizhu.app.engine.Card
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Displays the human player's hand in an overlapping fan with responsive spacing
 * and unified tap + horizontal slide-across multi-card selection.
 */
@Composable
fun HandCardRow(
    cards: List<Card>,
    selectedIds: Set<Int>,
    isLandlord: Boolean,
    onToggleRange: (List<Int>) -> Unit,
    modifier: Modifier = Modifier
) {
    if (cards.isEmpty()) {
        Box(modifier = modifier)
        return
    }

    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val availableWidthPx = with(density) { maxWidth.toPx() }
        val availableHeightPx = with(density) { maxHeight.toPx() }
        val liftDp = 14.dp
        val cardHeightDp = (maxHeight - liftDp - 4.dp).coerceIn(68.dp, 88.dp)
        val cardWidthDp = cardHeightDp * 0.71f

        val cardWidthPx = with(density) { cardWidthDp.toPx() }
        val cardHeightPx = with(density) { cardHeightDp.toPx() }
        val liftPx = with(density) { liftDp.toPx() }

        val n = cards.size
        val stepPx = if (n <= 1) {
            0f
        } else {
            min(cardWidthPx * 0.58f, ((availableWidthPx - cardWidthPx) / (n - 1)).coerceAtLeast(14f))
        }
        val totalFanWidthPx = cardWidthPx + (n - 1) * stepPx
        val startXPx = ((availableWidthPx - totalFanWidthPx) / 2f).coerceAtLeast(0f)

        var dragAnchor by remember(n) { mutableIntStateOf(-1) }
        var dragCurrent by remember(n) { mutableIntStateOf(-1) }

        val highlightedRange: IntRange = if (dragAnchor >= 0 && dragCurrent >= 0) {
            minOf(dragAnchor, dragCurrent)..maxOf(dragAnchor, dragCurrent)
        } else {
            IntRange.EMPTY
        }

        fun hitTestIndex(x: Float): Int {
            if (x < startXPx || x > startXPx + totalFanWidthPx) return -1
            if (n == 1) return 0
            val relX = x - startXPx
            val idx = (relX / stepPx).toInt().coerceIn(0, n - 1)
            return idx
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(cards) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startIdx = hitTestIndex(down.position.x)
                        if (startIdx >= 0) {
                            dragAnchor = startIdx
                            dragCurrent = startIdx
                            down.consume()

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) {
                                    val low = minOf(dragAnchor, dragCurrent).coerceIn(0, n - 1)
                                    val high = maxOf(dragAnchor, dragCurrent).coerceIn(0, n - 1)
                                    val toggledIds = cards.subList(low, high + 1).map { it.id }
                                    dragAnchor = -1
                                    dragCurrent = -1
                                    onToggleRange(toggledIds)
                                    change.consume()
                                    break
                                } else {
                                    val cur = hitTestIndex(change.position.x)
                                    if (cur >= 0) {
                                        dragCurrent = cur
                                    }
                                    change.consume()
                                }
                            }
                        }
                    }
                }
        ) {
            val baseTopPx = (availableHeightPx - cardHeightPx).coerceAtLeast(liftPx)
            for (index in cards.indices) {
                val card = cards[index]
                val isSelected = card.id in selectedIds
                val isDragged = index in highlightedRange
                val animatedOffsetY by animateDpAsState(
                    targetValue = if (isSelected) 0.dp else liftDp,
                    animationSpec = tween(durationMillis = 120),
                    label = "cardLift"
                )
                val xPx = (startXPx + index * stepPx).roundToInt()
                val yOffsetBase = (baseTopPx - liftPx).roundToInt()

                PokerCardView(
                    card = card,
                    size = CardSize.HAND,
                    isSelected = isSelected,
                    isDragHighlighted = isDragged,
                    showLandlordMark = isLandlord && index == cards.lastIndex,
                    customWidth = cardWidthDp,
                    customHeight = cardHeightDp,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = xPx,
                                y = yOffsetBase + animatedOffsetY.roundToPx()
                            )
                        }
                )
            }
        }
    }
}
