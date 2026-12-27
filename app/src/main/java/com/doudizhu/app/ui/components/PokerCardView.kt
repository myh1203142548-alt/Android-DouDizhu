package com.doudizhu.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doudizhu.app.engine.Card
import com.doudizhu.app.engine.Rank
import com.doudizhu.app.ui.theme.TableColors

enum class CardSize {
    HAND,
    PLAYED,
    MINI
}

@Composable
fun PokerCardView(
    card: Card?,
    size: CardSize = CardSize.HAND,
    modifier: Modifier = Modifier,
    faceDown: Boolean = false,
    isSelected: Boolean = false,
    isDragHighlighted: Boolean = false,
    showLandlordMark: Boolean = false,
    customWidth: Dp? = null,
    customHeight: Dp? = null
) {
    val defaultWidth = when (size) {
        CardSize.HAND -> 58.dp
        CardSize.PLAYED -> 40.dp
        CardSize.MINI -> 24.dp
    }
    val defaultHeight = when (size) {
        CardSize.HAND -> 82.dp
        CardSize.PLAYED -> 56.dp
        CardSize.MINI -> 33.dp
    }
    val cardWidth = customWidth ?: defaultWidth
    val cardHeight = customHeight ?: defaultHeight
    val cornerRadius = when (size) {
        CardSize.HAND -> 7.dp
        CardSize.PLAYED -> 5.dp
        CardSize.MINI -> 4.dp
    }
    val shape = RoundedCornerShape(cornerRadius)

    val borderColor = when {
        isSelected -> TableColors.Gold
        isDragHighlighted -> TableColors.GoldLight
        faceDown || card == null -> Color(0x88FFD54F)
        else -> TableColors.CardBorder
    }
    val borderWidth = if (isSelected || isDragHighlighted) 2.dp else 1.dp
    val shadowElevation = when {
        isSelected -> 8.dp
        size == CardSize.HAND -> 4.dp
        size == CardSize.PLAYED -> 3.dp
        else -> 1.dp
    }

    Surface(
        modifier = modifier.size(width = cardWidth, height = cardHeight),
        shape = shape,
        color = if (faceDown || card == null) Color(0xFF8B1A1A) else TableColors.CardFace,
        shadowElevation = shadowElevation,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        if (faceDown || card == null) {
            CardBackPattern(cornerRadius = cornerRadius)
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                CardFaceContent(card = card, size = size)
                if (isDragHighlighted && !isSelected) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(TableColors.Gold.copy(alpha = 0.16f))
                    )
                }
                if (showLandlordMark && size == CardSize.HAND) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(TableColors.LandlordBg)
                            .padding(horizontal = 3.dp, vertical = 0.5.dp)
                    ) {
                        Text(
                            text = "主",
                            color = TableColors.GoldLight,
                            fontSize = 7.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 8.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardFaceContent(card: Card, size: CardSize) {
    val inkColor = if (card.isRed) TableColors.CardRed else TableColors.CardBlack
    val rankFontSize: TextUnit = when (size) {
        CardSize.HAND -> if (card.rank == Rank.TEN) 14.sp else 15.sp
        CardSize.PLAYED -> if (card.rank == Rank.TEN) 11.sp else 12.sp
        CardSize.MINI -> 9.sp
    }
    val suitFontSize: TextUnit = when (size) {
        CardSize.HAND -> 13.sp
        CardSize.PLAYED -> 10.sp
        CardSize.MINI -> 8.sp
    }

    if (card.isJoker) {
        val isBig = card.rank == Rank.RED_JOKER
        val jokerBg = if (isBig) Color(0xFFFFF4EE) else Color(0xFFF3F6F9)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(jokerBg)
                .padding(horizontal = if (size == CardSize.MINI) 2.dp else 4.dp, vertical = 3.dp)
        ) {
            // Top-left vertical JOKER label stays readable when cards overlap
            Column(
                modifier = Modifier.align(Alignment.TopStart),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val charSize = when (size) {
                    CardSize.HAND -> 11.sp
                    CardSize.PLAYED -> 9.sp
                    CardSize.MINI -> 7.sp
                }
                Text(
                    text = if (isBig) "大" else "小",
                    color = inkColor,
                    fontSize = charSize,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = charSize
                )
                Text(
                    text = "王",
                    color = inkColor,
                    fontSize = charSize,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = charSize
                )
            }
            if (size != CardSize.MINI) {
                Text(
                    text = if (isBig) "★" else "☆",
                    color = if (isBig) Color(0xFFD32F2F) else Color(0xFF37474F),
                    fontSize = if (size == CardSize.HAND) 24.sp else 16.sp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(start = 6.dp, top = 8.dp)
                )
            }
        }
        return
    }

    val paddingH = when (size) {
        CardSize.HAND -> 4.dp
        CardSize.PLAYED -> 3.dp
        CardSize.MINI -> 2.dp
    }
    val paddingV = when (size) {
        CardSize.HAND -> 3.dp
        CardSize.PLAYED -> 2.dp
        CardSize.MINI -> 1.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = paddingH, vertical = paddingV)
    ) {
        // Top-left corner index: visible inside exposed overlap strip
        Column(
            modifier = Modifier.align(Alignment.TopStart),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy((-2).dp)
        ) {
            Text(
                text = card.rank.shortLabel,
                color = inkColor,
                fontSize = rankFontSize,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = rankFontSize,
                textAlign = TextAlign.Center
            )
            Text(
                text = card.suit.symbol,
                color = inkColor,
                fontSize = suitFontSize,
                lineHeight = suitFontSize,
                textAlign = TextAlign.Center
            )
        }

        // Center / lower-right suit pip for clean, consistent rendering across all Android fonts
        if (size == CardSize.HAND) {
            Text(
                text = card.suit.symbol,
                color = inkColor.copy(alpha = 0.84f),
                fontSize = 25.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 3.dp, bottom = 2.dp)
            )
        } else if (size == CardSize.PLAYED) {
            Text(
                text = card.suit.symbol,
                color = inkColor.copy(alpha = 0.82f),
                fontSize = 17.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 2.dp, bottom = 1.dp)
            )
        }
    }
}

@Composable
private fun CardBackPattern(cornerRadius: Dp) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF9B1C1C), Color(0xFF5D0E0E))
                )
            )
            .padding(2.dp)
            .clip(RoundedCornerShape((cornerRadius - 1.dp).coerceAtLeast(2.dp)))
            .border(
                width = 1.dp,
                color = Color(0x99FFD54F),
                shape = RoundedCornerShape((cornerRadius - 1.dp).coerceAtLeast(2.dp))
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = size.minDimension / 4f
            if (step > 1f) {
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = Color(0x33FFD54F),
                        start = Offset(x, 0f),
                        end = Offset(x + size.height, size.height),
                        strokeWidth = 1f
                    )
                    drawLine(
                        color = Color(0x22FFD54F),
                        start = Offset(x + size.height, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1f
                    )
                    x += step
                }
            }
        }
    }
}
