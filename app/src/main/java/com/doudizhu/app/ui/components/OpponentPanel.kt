package com.doudizhu.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Agriculture
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doudizhu.app.engine.PlayedHand
import com.doudizhu.app.engine.Role
import com.doudizhu.app.game.SeatState
import com.doudizhu.app.ui.theme.TableColors

@Composable
fun OpponentPanel(
    seatState: SeatState,
    isCurrentTurn: Boolean,
    modifier: Modifier = Modifier
) {
    val borderColor by animateColorAsState(
        targetValue = if (isCurrentTurn) TableColors.Gold else Color(0x44E5B94C),
        animationSpec = tween(220),
        label = "turnBorder"
    )

    val pulseTransition = rememberInfiniteTransition(label = "alarmPulse")
    val alarmAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(tween(450), RepeatMode.Reverse),
        label = "alarmAlpha"
    )

    Surface(
        modifier = modifier.width(114.dp),
        shape = RoundedCornerShape(12.dp),
        color = TableColors.DarkPanelBg,
        border = BorderStroke(if (isCurrentTurn) 1.8.dp else 1.dp, borderColor),
        shadowElevation = if (isCurrentTurn) 6.dp else 2.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RoleAvatar(role = seatState.role, sizeDp = 28)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = seatState.name,
                        color = TableColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${seatState.beans}",
                        color = TableColors.GoldLight,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                RoleBadge(role = seatState.role)
                if (seatState.doubleMultiplier > 1) {
                    Text(
                        text = "×${seatState.doubleMultiplier}",
                        color = Color(0xFFFFD54F),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x55E65100))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            // Card count stack
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.size(width = 22.dp, height = 28.dp)) {
                    PokerCardView(
                        card = null,
                        size = CardSize.MINI,
                        faceDown = true,
                        customWidth = 19.dp,
                        customHeight = 26.dp
                    )
                    PokerCardView(
                        card = null,
                        size = CardSize.MINI,
                        faceDown = true,
                        customWidth = 19.dp,
                        customHeight = 26.dp,
                        modifier = Modifier.offset(x = 3.dp, y = 2.dp)
                    )
                }
                Text(
                    text = "${seatState.displayCardCount}张",
                    color = if (seatState.isAlarming) TableColors.AlarmRed else TableColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = if (seatState.isAlarming) Modifier.alpha(alarmAlpha) else Modifier
                )
            }

            if (seatState.isAlarming && seatState.displayCardCount > 0) {
                Text(
                    text = if (seatState.displayCardCount == 1) "报单!" else "报双!",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .alpha(alarmAlpha)
                        .clip(RoundedCornerShape(4.dp))
                        .background(TableColors.AlarmRed)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            } else if (isCurrentTurn) {
                Text(
                    text = "思考中...",
                    color = TableColors.Gold,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Spacer(modifier = Modifier.height(1.dp))
            }
        }
    }
}

@Composable
fun RoleAvatar(role: Role, sizeDp: Int = 28) {
    val bgColor = when (role) {
        Role.LANDLORD -> TableColors.LandlordBg
        Role.FARMER -> TableColors.FarmerBg
        Role.UNDECIDED -> Color(0xFF284B40)
    }
    val borderColor = when (role) {
        Role.LANDLORD -> TableColors.LandlordBorder
        Role.FARMER -> TableColors.FarmerBorder
        Role.UNDECIDED -> Color(0x66FFFFFF)
    }
    val icon = when (role) {
        Role.LANDLORD -> Icons.Rounded.WorkspacePremium
        Role.FARMER -> Icons.Rounded.Agriculture
        Role.UNDECIDED -> Icons.Rounded.Face
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.2.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = role.label,
            tint = Color.White,
            modifier = Modifier.size((sizeDp * 0.62f).dp)
        )
    }
}

@Composable
fun RoleBadge(role: Role) {
    val bg = when (role) {
        Role.LANDLORD -> TableColors.LandlordBg
        Role.FARMER -> TableColors.FarmerBg
        Role.UNDECIDED -> Color(0xFF244339)
    }
    val fg = when (role) {
        Role.LANDLORD -> TableColors.GoldLight
        Role.FARMER -> Color(0xFFC8E6C9)
        Role.UNDECIDED -> TableColors.TextSecondary
    }
    Text(
        text = role.label,
        color = fg,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    )
}

@Composable
fun PlayedCardsZone(
    playedHand: PlayedHand?,
    statusBubble: String?,
    alignment: Alignment = Alignment.Center,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = alignment
    ) {
        when {
            playedHand != null -> {
                val cards = playedHand.cards
                val stepDp = when {
                    cards.size <= 6 -> 22.dp
                    cards.size <= 10 -> 18.dp
                    else -> 14.dp
                }
                val totalWidth = 40.dp + stepDp * (cards.size - 1).coerceAtLeast(0)
                Box(modifier = Modifier.size(width = totalWidth, height = 56.dp)) {
                    cards.forEachIndexed { idx, card ->
                        PokerCardView(
                            card = card,
                            size = CardSize.PLAYED,
                            modifier = Modifier.offset(x = stepDp * idx)
                        )
                    }
                }
            }
            statusBubble != null -> {
                val isPass = statusBubble == "不出" || statusBubble == "不叫" || statusBubble == "不加倍"
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isPass) Color(0xAA102821) else Color(0xCC9A6B0A),
                    border = BorderStroke(
                        1.dp,
                        if (isPass) Color(0x55B7CCC4) else TableColors.Gold
                    )
                ) {
                    Text(
                        text = statusBubble,
                        color = if (isPass) TableColors.TextSecondary else TableColors.GoldLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
