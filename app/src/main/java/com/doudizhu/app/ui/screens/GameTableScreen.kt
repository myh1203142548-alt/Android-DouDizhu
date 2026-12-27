package com.doudizhu.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.GamePhase
import com.doudizhu.app.game.GameUiState
import com.doudizhu.app.game.LanMode
import com.doudizhu.app.ui.components.CardCounterBar
import com.doudizhu.app.ui.components.CardSize
import com.doudizhu.app.ui.components.HandCardRow
import com.doudizhu.app.ui.components.OpponentPanel
import com.doudizhu.app.ui.components.PlayedCardsZone
import com.doudizhu.app.ui.components.PokerCardView
import com.doudizhu.app.ui.components.RoleAvatar
import com.doudizhu.app.ui.components.RoleBadge
import com.doudizhu.app.ui.components.TableEffectsOverlay
import com.doudizhu.app.ui.theme.TableColors

@Composable
fun GameTableScreen(
    state: GameUiState,
    onBackClick: () -> Unit,
    onToggleCounter: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenRules: () -> Unit,
    onBid: (Int) -> Unit,
    onDouble: (Int) -> Unit,
    onToggleCardRange: (List<Int>) -> Unit,
    onClearSelection: () -> Unit,
    onHintClick: () -> Unit,
    onPlayClick: () -> Unit,
    onPassClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    fun triggerHaptic() {
        if (state.settings.hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val leftSeat = state.seats.getValue(Seat.LEFT)
    val rightSeat = state.seats.getValue(Seat.RIGHT)
    val humanSeat = state.seats.getValue(Seat.BOTTOM)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(TableColors.FeltCenter, TableColors.FeltMid, TableColors.FeltEdge)
                )
            )
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Top HUD Bar (42dp)
            TopHudBar(
                state = state,
                onBackClick = onBackClick,
                onToggleCounter = onToggleCounter,
                onToggleAutoPlay = onToggleAutoPlay,
                onToggleSound = onToggleSound,
                onOpenRules = onOpenRules
            )

            // 2. Middle Poker Table Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
            ) {
                // Left AI + its played cards
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OpponentPanel(
                        seatState = leftSeat,
                        isCurrentTurn = state.phase != GamePhase.SETTLEMENT && state.currentTurn == Seat.LEFT
                    )
                    PlayedCardsZone(
                        playedHand = leftSeat.lastPlayedHand,
                        statusBubble = leftSeat.statusBubble,
                        alignment = Alignment.CenterStart
                    )
                }

                // Right AI + its played cards
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlayedCardsZone(
                        playedHand = rightSeat.lastPlayedHand,
                        statusBubble = rightSeat.statusBubble,
                        alignment = Alignment.CenterEnd
                    )
                    OpponentPanel(
                        seatState = rightSeat,
                        isCurrentTurn = state.phase != GamePhase.SETTLEMENT && state.currentTurn == Seat.RIGHT
                    )
                }

                // Human played cards / status bubble in lower center
                PlayedCardsZone(
                    playedHand = humanSeat.lastPlayedHand,
                    statusBubble = humanSeat.statusBubble,
                    alignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                )

                // Floating Card Counter Bar (overlay at top center so layout never jumps)
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.cardCounterVisible,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.dp)
                ) {
                    CardCounterBar(unseenCounts = state.unseenRankCounts())
                }

                // Center Effects Toast
                TableEffectsOverlay(
                    effect = state.activeEffect,
                    modifier = Modifier.align(Alignment.Center)
                )

                // Auto-play pill indicator
                if (state.autoPlayEnabled) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(top = if (state.activeEffect != null) 64.dp else 0.dp)
                            .clickable { onToggleAutoPlay() },
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xD908291F),
                        border = BorderStroke(1.dp, TableColors.Gold)
                    ) {
                        Text(
                            text = "托管中 · 点击取消",
                            color = TableColors.GoldLight,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 3. Action Bar (44dp)
            ActionBar(
                state = state,
                onBid = {
                    triggerHaptic()
                    onBid(it)
                },
                onDouble = {
                    triggerHaptic()
                    onDouble(it)
                },
                onHintClick = {
                    triggerHaptic()
                    onHintClick()
                },
                onClearSelection = onClearSelection,
                onPlayClick = {
                    triggerHaptic()
                    onPlayClick()
                },
                onPassClick = {
                    triggerHaptic()
                    onPassClick()
                }
            )

            // 4. Bottom Hand Card Row (102dp)
            HandCardRow(
                cards = humanSeat.cards,
                selectedIds = state.selectedCardIds,
                isLandlord = humanSeat.role == Role.LANDLORD,
                onToggleRange = { ids ->
                    triggerHaptic()
                    onToggleCardRange(ids)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(102.dp)
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun TopHudBar(
    state: GameUiState,
    onBackClick: () -> Unit,
    onToggleCounter: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenRules: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp),
        color = TableColors.DarkHudBg
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Back + Room + Bottom Cards + Multiplier
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回大厅",
                        tint = TableColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = if (state.lan.mode != LanMode.NONE) "联机 · ${state.roomTier.title}" else state.roomTier.title,
                    color = TableColors.GoldLight,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (state.lan.mode != LanMode.NONE) Color(0x551B5E20) else Color(0x33E5B94C))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
                if (state.lan.mode != LanMode.NONE) {
                    Text(
                        text = if (state.lan.mode == LanMode.HOST) "房主" else "已联机",
                        color = Color(0xFF0A241A),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF81C784))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                // 3 Bottom Cards
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "底牌",
                        color = TableColors.TextSecondary,
                        fontSize = 10.sp
                    )
                    for (i in 0 until 3) {
                        val card = state.bottomCards.getOrNull(i)
                        PokerCardView(
                            card = if (state.bottomCardsRevealed) card else null,
                            size = CardSize.MINI,
                            faceDown = !state.bottomCardsRevealed,
                            customWidth = 22.dp,
                            customHeight = 30.dp
                        )
                    }
                }

                Text(
                    text = "底分 ${state.roomTier.baseAnte} · ${state.currentMultiplier}倍",
                    color = TableColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x26FFFFFF))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // Right: Tools
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HudTogglePill(
                    icon = Icons.AutoMirrored.Rounded.ViewList,
                    label = "记牌器",
                    active = state.cardCounterVisible,
                    onClick = onToggleCounter
                )
                HudTogglePill(
                    icon = Icons.Rounded.SmartToy,
                    label = "托管",
                    active = state.autoPlayEnabled,
                    onClick = onToggleAutoPlay
                )
                IconButton(onClick = onToggleSound, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = if (state.settings.soundEnabled) {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        },
                        contentDescription = "音效开关",
                        tint = if (state.settings.soundEnabled) TableColors.GoldLight else TableColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onOpenRules, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = "规则",
                        tint = TableColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HudTogglePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (active) TableColors.Gold else Color(0x28FFFFFF),
        border = BorderStroke(1.dp, if (active) TableColors.GoldLight else Color(0x33FFFFFF))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color(0xFF1F1400) else TableColors.TextPrimary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                color = if (active) Color(0xFF1F1400) else TableColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ActionBar(
    state: GameUiState,
    onBid: (Int) -> Unit,
    onDouble: (Int) -> Unit,
    onHintClick: () -> Unit,
    onClearSelection: () -> Unit,
    onPlayClick: () -> Unit,
    onPassClick: () -> Unit
) {
    val humanSeat = state.humanSeat
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Compact Human identity pill
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = TableColors.DarkHudBg,
            border = BorderStroke(
                1.dp,
                if (state.currentTurn == Seat.BOTTOM && state.phase != GamePhase.SETTLEMENT) {
                    TableColors.Gold
                } else {
                    Color(0x44FFFFFF)
                }
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                RoleAvatar(role = humanSeat.role, sizeDp = 22)
                Text(
                    text = "我",
                    color = TableColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                RoleBadge(role = humanSeat.role)
                if (humanSeat.doubleMultiplier > 1) {
                    Text(
                        text = "×${humanSeat.doubleMultiplier}",
                        color = TableColors.GoldLight,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    text = "${humanSeat.beans}豆 · ${humanSeat.cards.size}张",
                    color = TableColors.GoldLight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Center: Context-sensitive action buttons
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (state.phase) {
                GamePhase.BIDDING -> {
                    if (state.currentTurn == Seat.BOTTOM && !state.autoPlayEnabled) {
                        ActionSecondaryButton("不叫", onClick = { onBid(0) })
                        ActionGoldButton("1分", enabled = state.highestBid < 1, onClick = { onBid(1) })
                        ActionGoldButton("2分", enabled = state.highestBid < 2, onClick = { onBid(2) })
                        ActionGoldButton("3分", enabled = state.highestBid < 3, onClick = { onBid(3) })
                    } else {
                        WaitingPill("等待 ${state.seats.getValue(state.currentTurn).name} 叫分...")
                    }
                }
                GamePhase.DOUBLING -> {
                    if (Seat.BOTTOM !in state.doubledSeats && !state.autoPlayEnabled) {
                        ActionSecondaryButton("不加倍", onClick = { onDouble(1) })
                        ActionGoldButton("加倍 ×2", enabled = true, onClick = { onDouble(2) })
                        ActionEmeraldButton("超级加倍 ×4", enabled = true, onClick = { onDouble(4) })
                    } else {
                        WaitingPill("正在确认加倍...")
                    }
                }
                GamePhase.PLAYING -> {
                    if (state.currentTurn == Seat.BOTTOM && !state.autoPlayEnabled) {
                        if (state.isFollowingOnHumanTurn) {
                            ActionSecondaryButton(
                                text = if (state.canBeatTable) "不出" else "要不起",
                                onClick = onPassClick
                            )
                        }
                        ActionEmeraldButton(
                            text = "提示",
                            enabled = true,
                            onClick = onHintClick
                        )
                        ActionSecondaryButton(
                            text = "重选",
                            enabled = state.selectedCardIds.isNotEmpty(),
                            onClick = onClearSelection
                        )
                        ActionGoldButton(
                            text = "出牌",
                            enabled = state.canPlaySelected,
                            onClick = onPlayClick
                        )
                    } else {
                        val actor = state.seats.getValue(state.currentTurn).name
                        WaitingPill(if (state.autoPlayEnabled) "托管出牌中..." else "等待 $actor 出牌...")
                    }
                }
                else -> Unit
            }
        }

        // Right: Live selection / pattern feedback badge
        Box(
            modifier = Modifier.width(120.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            val feedbackText: String?
            val feedbackColor: Color
            when {
                state.phase == GamePhase.PLAYING && state.selectedCardIds.isNotEmpty() -> {
                    val eval = state.selectionEvaluation
                    when {
                        eval == null -> {
                            feedbackText = "牌型不合法"
                            feedbackColor = TableColors.CoralWarn
                        }
                        state.currentTurn == Seat.BOTTOM && !state.canPlaySelected -> {
                            feedbackText = "${eval.type.displayName} (不够大)"
                            feedbackColor = TableColors.CoralWarn
                        }
                        else -> {
                            feedbackText = eval.type.displayName
                            feedbackColor = TableColors.GoldLight
                        }
                    }
                }
                state.phase == GamePhase.PLAYING && state.currentTurn == Seat.BOTTOM -> {
                    feedbackText = if (state.isFollowingOnHumanTurn && !state.canBeatTable) {
                        "无牌大过上家"
                    } else if (state.isFollowingOnHumanTurn) {
                        "轮到你跟牌"
                    } else {
                        "请自由出牌"
                    }
                    feedbackColor = if (!state.canBeatTable) TableColors.CoralWarn else TableColors.TextSecondary
                }
                else -> {
                    feedbackText = null
                    feedbackColor = TableColors.TextSecondary
                }
            }

            if (feedbackText != null) {
                Text(
                    text = feedbackText,
                    color = feedbackColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(TableColors.DarkHudBg)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ActionGoldButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TableColors.Gold,
            contentColor = Color(0xFF1F1400),
            disabledContainerColor = Color(0x44E5B94C),
            disabledContentColor = Color(0x77FFFFFF)
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun ActionEmeraldButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TableColors.EmeraldBtn,
            contentColor = Color.White
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ActionSecondaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (enabled) Color(0xAAFFFFFF) else Color(0x33FFFFFF)
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color(0x66041913),
            contentColor = TableColors.TextPrimary,
            disabledContentColor = Color(0x55FFFFFF)
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WaitingPill(text: String) {
    Text(
        text = text,
        color = TableColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(TableColors.DarkHudBg)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}
