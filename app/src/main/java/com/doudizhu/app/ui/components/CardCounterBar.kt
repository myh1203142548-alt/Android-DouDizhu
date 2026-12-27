package com.doudizhu.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doudizhu.app.engine.Rank
import com.doudizhu.app.ui.theme.TableColors

private val counterDisplayRanks = listOf(
    Rank.RED_JOKER,
    Rank.BLACK_JOKER,
    Rank.TWO,
    Rank.ACE,
    Rank.KING,
    Rank.QUEEN,
    Rank.JACK,
    Rank.TEN,
    Rank.NINE,
    Rank.EIGHT,
    Rank.SEVEN,
    Rank.SIX,
    Rank.FIVE,
    Rank.FOUR,
    Rank.THREE
)

/**
 * Floating card counter (记牌器) showing exact counts of unseen cards remaining in opponents' hands.
 */
@Composable
fun CardCounterBar(
    unseenCounts: Map<Rank, Int>,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xD9031510),
        border = BorderStroke(1.dp, Color(0x66E5B94C)),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (rank in counterDisplayRanks) {
                val count = unseenCounts[rank] ?: 0
                val countColor = when {
                    count == 0 -> Color(0xFF546E66)
                    count == 4 -> Color(0xFFFF8A65)
                    else -> TableColors.GoldLight
                }
                Column(
                    modifier = Modifier
                        .widthIn(min = 20.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (count == 4) Color(0x33FF5722) else Color(0x22FFFFFF))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = rank.shortLabel,
                        color = if (rank == Rank.RED_JOKER) Color(0xFFFF8A80) else TableColors.TextSecondary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 10.sp
                    )
                    Text(
                        text = count.toString(),
                        color = countColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 12.sp
                    )
                }
            }
        }
    }
}
