package com.doudizhu.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.clickable
import com.doudizhu.app.data.GameSettings
import com.doudizhu.app.data.MatchRecord
import com.doudizhu.app.data.PlayerStats
import com.doudizhu.app.data.SavedMatchSnapshot
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.RoundSettlement
import com.doudizhu.app.game.SavedMatchPrompt
import com.doudizhu.app.ui.theme.TableColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettlementDialog(
    settlement: RoundSettlement,
    currentBeans: Int,
    onPlayAgain: () -> Unit,
    onBackHome: () -> Unit,
    onClaimRelief: () -> Unit,
    isLanMode: Boolean = false,
    isLanHost: Boolean = true
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 10.dp)
                .widthIn(min = 440.dp, max = 600.dp)
                .heightIn(max = 360.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF507231A),
            border = BorderStroke(
                1.5.dp,
                if (settlement.humanWon) TableColors.Gold else Color(0x88B7CCC4)
            ),
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = if (settlement.humanWon) TableColors.Gold else TableColors.TextSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                        Column {
                            Text(
                                text = if (settlement.humanWon) "本局胜利!" else "本局惜败",
                                color = if (settlement.humanWon) TableColors.GoldLight else TableColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (settlement.landlordWon) "地主阵营获胜" else "农民阵营获胜",
                                color = TableColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // Factor summary chips
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FactorChip("底分 ${settlement.baseAnte}")
                        FactorChip("叫分 ×${settlement.baseBid}")
                        if (settlement.bombCount > 0) {
                            FactorChip("炸弹 ×${1 shl settlement.bombCount}", highlight = true)
                        }
                        if (settlement.isSpring) {
                            FactorChip("春天 ×2", highlight = true)
                        } else if (settlement.isAntiSpring) {
                            FactorChip("反春 ×2", highlight = true)
                        }
                    }
                }

                HorizontalDivider(color = Color(0x33E5B94C))

                // 3-seat breakdown
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (seatInfo in settlement.seats) {
                        val isHuman = seatInfo.seat == Seat.BOTTOM
                        val deltaText = if (seatInfo.beanDelta >= 0) "+${seatInfo.beanDelta}" else "${seatInfo.beanDelta}"
                        val deltaColor = if (seatInfo.beanDelta >= 0) TableColors.GoldLight else TableColors.CoralWarn
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isHuman) Color(0x33E5B94C) else Color(0x22FFFFFF))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                RoleBadge(role = seatInfo.role)
                                Text(
                                    text = if (isHuman) "${seatInfo.name} (你)" else seatInfo.name,
                                    color = TableColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (seatInfo.doubleMultiplier > 1) {
                                    Text(
                                        text = "×${seatInfo.doubleMultiplier}",
                                        color = TableColors.Gold,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Remaining cards mini fan (show up to 10 mini cards cleanly)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (seatInfo.remainingCards.isEmpty()) {
                                    Text(
                                        text = "已清空手牌",
                                        color = Color(0xFFA5D6A7),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    val shown = seatInfo.remainingCards.take(10)
                                    val step = 12.dp
                                    val fanWidth = 22.dp + step * (shown.size - 1)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(width = fanWidth, height = 28.dp)) {
                                            shown.forEachIndexed { idx, card ->
                                                PokerCardView(
                                                    card = card,
                                                    size = CardSize.MINI,
                                                    customWidth = 21.dp,
                                                    customHeight = 28.dp,
                                                    modifier = Modifier.offset(x = step * idx)
                                                )
                                            }
                                        }
                                        if (seatInfo.remainingCards.size > 10) {
                                            Text(
                                                text = " +${seatInfo.remainingCards.size - 10}",
                                                color = TableColors.TextSecondary,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = deltaText,
                                    color = deltaColor,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }

                // Footer buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "当前欢乐豆: $currentBeans",
                            color = TableColors.GoldLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (currentBeans < PlayerStats.RELIEF_THRESHOLD) {
                            OutlinedButton(
                                onClick = onClaimRelief,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                border = BorderStroke(1.dp, TableColors.Gold),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text(
                                    text = "+5000 领救济豆",
                                    color = TableColors.GoldLight,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onBackHome,
                            border = BorderStroke(1.dp, Color(0x88B7CCC4)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text(
                                if (isLanMode) "退出房间" else "返回大厅",
                                color = TableColors.TextPrimary,
                                fontSize = 13.sp
                            )
                        }
                        if (!isLanMode || isLanHost) {
                            Button(
                                onClick = onPlayAgain,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TableColors.Gold,
                                    contentColor = Color(0xFF1F1400)
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text("再来一局", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color(0x33FFFFFF))
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("等待房主开下一局...", color = TableColors.TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FactorChip(text: String, highlight: Boolean = false) {
    Text(
        text = text,
        color = if (highlight) Color(0xFF1F1400) else TableColors.TextPrimary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlight) TableColors.Gold else Color(0x33FFFFFF))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

@Composable
fun RulesDialog(onDismiss: () -> Unit) {
    BaseModalDialog(title = "斗地主规则说明", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RuleSection(
                "1. 叫分与身份",
                "三人一副54张牌，每人发17张，留3张底牌。依次叫分（1分/2分/3分或不叫），最高分者成为地主并收下3张底牌（共20张），其余两人自动组成农民同盟对抗地主。"
            )
            RuleSection(
                "2. 加倍阶段",
                "地主确定后，每位玩家可选择「不加倍」、「加倍 ×2」或「超级加倍 ×4」。地主与农民各自的加倍倍数将在结算时相乘。"
            )
            RuleSection(
                "3. 全部14种合法牌型",
                "• 单张 / 对子 / 三不带 / 三带一 / 三带二\n" +
                    "• 顺子：5张及以上连续单牌（不含2和大小王）\n" +
                    "• 连对：3对及以上连续对子（不含2）\n" +
                    "• 飞机：2组及以上连续三张（可不带、带等量单牌或带等量对子）\n" +
                    "• 四带二：四张带两张单牌，或四张带两对\n" +
                    "• 炸弹：四张相同点数，压制除王炸和更大炸弹外的所有牌型\n" +
                    "• 王炸：大王+小王，全场最大牌型"
            )
            RuleSection(
                "4. 倍数与春天计分",
                "总公共倍数 = 叫分(1~3) × 2^(炸弹/王炸数) × 春天倍数(2)。\n" +
                    "• 春天（×2）：地主胜且农民全程未出过一手牌。\n" +
                    "• 反春（×2）：农民胜且地主仅出过最初一手牌。"
            )
            RuleSection(
                "5. 手牌操作",
                "支持点击单张选牌，或按住手指在牌面上左右滑动一次批量选中/取消多张扑克牌。遇到难局可使用「提示」与「记牌器」。"
            )
        }
    }
}

@Composable
private fun RuleSection(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = heading,
            color = TableColors.GoldLight,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = body,
            color = TableColors.TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
fun StatsDialog(
    stats: PlayerStats,
    matchHistory: List<MatchRecord>,
    onClaimRelief: () -> Unit,
    onResetStats: () -> Unit,
    onOpenBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmReset by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }

    BaseModalDialog(title = "战绩统计与对战记录", onDismiss = onDismiss) {
        // Tab switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatsTabPill(
                    label = "数据总览",
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 }
                )
                StatsTabPill(
                    label = "对战记录 (${matchHistory.size})",
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 }
                )
            }
            OutlinedButton(
                onClick = onOpenBackup,
                border = BorderStroke(1.dp, TableColors.Gold),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Text(
                    text = "数据备份 / 换机迁移",
                    color = TableColors.GoldLight,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (selectedTab == 0) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile("欢乐豆", stats.beans.toString(), Modifier.weight(1f))
                    StatTile("总局数", stats.totalGames.toString(), Modifier.weight(1f))
                    StatTile("总胜率", "${stats.winRatePercent}%", Modifier.weight(1f))
                    StatTile("最高连胜", stats.bestStreak.toString(), Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val landlordRate = if (stats.landlordGames == 0) 0 else (stats.landlordWins * 100) / stats.landlordGames
                    val farmerRate = if (stats.farmerGames == 0) 0 else (stats.farmerWins * 100) / stats.farmerGames
                    StatTile("地主胜场", "${stats.landlordWins}/${stats.landlordGames} (${landlordRate}%)", Modifier.weight(1f))
                    StatTile("农民胜场", "${stats.farmerWins}/${stats.farmerGames} (${farmerRate}%)", Modifier.weight(1f))
                    StatTile("累计炸弹", stats.totalBombs.toString(), Modifier.weight(1f))
                    StatTile("春天次数", stats.totalSprings.toString(), Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (stats.beans < PlayerStats.RELIEF_THRESHOLD) {
                        Button(
                            onClick = onClaimRelief,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TableColors.Gold,
                                contentColor = Color(0xFF1F1400)
                            ),
                            modifier = Modifier.height(34.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text("领取救济豆 +5000", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text(
                            text = "当前连胜: ${stats.currentStreak} 局",
                            color = TableColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    if (!confirmReset) {
                        TextButton(onClick = { confirmReset = true }) {
                            Text("重置战绩", color = TableColors.CoralWarn, fontSize = 12.sp)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { confirmReset = false }) {
                                Text("取消", color = TableColors.TextSecondary, fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    confirmReset = false
                                    onResetStats()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = TableColors.AlarmRed),
                                modifier = Modifier.height(32.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Text("确认重置", fontSize = 12.sp, color = Color.White)
                            }
                        }
                    }
                }
            }
        } else {
            if (matchHistory.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无对战记录，完成一局后将自动保存",
                        color = TableColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    for (record in matchHistory) {
                        MatchRecordRow(record)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) TableColors.Gold else Color(0x26FFFFFF),
        border = BorderStroke(1.dp, if (selected) TableColors.GoldLight else Color(0x33FFFFFF))
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF1F1400) else TableColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun MatchRecordRow(record: MatchRecord) {
    val timeText = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(record.timestampMs))
    val roomTitle = RoomTier.fromId(record.roomTierId).title
    val deltaText = if (record.beanDelta >= 0) "+${record.beanDelta}" else "${record.beanDelta}"
    val deltaColor = if (record.beanDelta >= 0) TableColors.GoldLight else TableColors.CoralWarn
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0x1EFFFFFF))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (record.won) "胜" else "负",
                color = if (record.won) Color(0xFF0A241A) else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (record.won) Color(0xFF81C784) else TableColors.AlarmRed)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
            RoleBadge(role = if (record.wasLandlord) Role.LANDLORD else Role.FARMER)
            Text(text = roomTitle, color = TableColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Text(text = timeText, color = TableColors.TextSecondary, fontSize = 10.sp)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (record.bombCount > 0) {
                FactorChip("炸弹×${record.bombCount}")
            }
            if (record.isSpring) {
                FactorChip("春天", highlight = true)
            } else if (record.isAntiSpring) {
                FactorChip("反春", highlight = true)
            }
            if (record.humanDouble > 1) {
                FactorChip("×${record.humanDouble}")
            }
            Text(
                text = deltaText,
                color = deltaColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x24FFFFFF))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, color = TableColors.TextSecondary, fontSize = 10.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = TableColors.GoldLight,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
fun SettingsDialog(
    settings: GameSettings,
    onUpdateSettings: (GameSettings) -> Unit,
    onDismiss: () -> Unit
) {
    BaseModalDialog(title = "游戏设置", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SettingRow(
                title = "游戏音效",
                subtitle = "发牌、出牌、炸弹与胜负提示音",
                checked = settings.soundEnabled,
                onCheckedChange = { onUpdateSettings(settings.copy(soundEnabled = it)) }
            )
            SettingRow(
                title = "触感反馈",
                subtitle = "点击关键操作时的轻量震动反馈",
                checked = settings.hapticsEnabled,
                onCheckedChange = { onUpdateSettings(settings.copy(hapticsEnabled = it)) }
            )
            SettingRow(
                title = "默认开启记牌器",
                subtitle = "开局时自动展开剩余牌统计栏",
                checked = settings.showCardCounterByDefault,
                onCheckedChange = { onUpdateSettings(settings.copy(showCardCounterByDefault = it)) }
            )
            SettingRow(
                title = "AI 极速出牌",
                subtitle = "缩短电脑玩家思考停顿时间",
                checked = settings.fastAiSpeed,
                onCheckedChange = { onUpdateSettings(settings.copy(fastAiSpeed = it)) }
            )
        }
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x1EFFFFFF))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = TableColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(text = subtitle, color = TableColors.TextSecondary, fontSize = 10.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF1F1400),
                checkedTrackColor = TableColors.Gold
            )
        )
    }
}

@Composable
fun ExitConfirmDialog(
    onConfirmExit: () -> Unit,
    onSaveAndExit: () -> Unit = onConfirmExit,
    onAbandonAndExit: () -> Unit = onConfirmExit,
    onDismiss: () -> Unit,
    isLanMode: Boolean = false,
    isLanHost: Boolean = false
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 340.dp, max = 440.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xF507231A),
            border = BorderStroke(1.2.dp, TableColors.Gold)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isLanMode) "退出联机牌局?" else "离开当前牌局?",
                    color = TableColors.GoldLight,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when {
                        isLanMode && isLanHost -> "房主退出将解散当前联机房间，所有玩家将返回联机大厅。"
                        isLanMode -> "退出后您的座位将由 AI 自动接管，本局不会在您的设备结算。"
                        else -> "可将当前牌局保存为残局，下次在大厅点击「继续残局」即可接着打；也可以直接放弃本局。"
                    },
                    color = TableColors.TextSecondary,
                    fontSize = 12.5.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLanMode) {
                        TextButton(onClick = onDismiss) {
                            Text("继续游戏", color = TableColors.TextPrimary)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onConfirmExit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TableColors.Gold,
                                contentColor = Color(0xFF1F1400)
                            )
                        ) {
                            Text("确认退出", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        TextButton(onClick = onDismiss) {
                            Text("留在牌桌", color = TableColors.TextPrimary)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = onAbandonAndExit,
                            border = BorderStroke(1.dp, Color(0xAAFF8A65)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("放弃本局", color = TableColors.CoralWarn, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onSaveAndExit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TableColors.Gold,
                                contentColor = Color(0xFF1F1400)
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("保存并返回", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SavedMatchPromptDialog(
    prompt: SavedMatchPrompt,
    savedMatch: SavedMatchSnapshot,
    onResume: () -> Unit,
    onConfirmOverwrite: () -> Unit,
    onConfirmDiscard: () -> Unit,
    onDismiss: () -> Unit
) {
    val isOverwrite = prompt == SavedMatchPrompt.OVERWRITE_FOR_NEW_GAME
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 340.dp, max = 440.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xF507231A),
            border = BorderStroke(1.2.dp, TableColors.Gold)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isOverwrite) "覆盖当前残局?" else "放弃当前残局?",
                    color = TableColors.GoldLight,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isOverwrite) {
                        "检测到未完成残局（${savedMatch.shortSummary()}）。新开牌局将覆盖该残局进度，是否继续？"
                    } else {
                        "确定要放弃未完成残局（${savedMatch.shortSummary()}）吗？放弃后无法恢复，本局不结算欢乐豆。"
                    },
                    color = TableColors.TextSecondary,
                    fontSize = 12.5.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", color = TableColors.TextPrimary)
                    }
                    if (isOverwrite) {
                        Spacer(modifier = Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = onResume,
                            border = BorderStroke(1.dp, TableColors.Gold),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("继续残局", color = TableColors.GoldLight, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onConfirmOverwrite,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TableColors.Gold,
                                contentColor = Color(0xFF1F1400)
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("覆盖并新开", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onConfirmDiscard,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TableColors.AlarmRed,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("确认放弃", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BaseModalDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .widthIn(min = 420.dp, max = 580.dp)
                .heightIn(max = 350.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF507231A),
            border = BorderStroke(1.2.dp, TableColors.Gold),
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        color = TableColors.GoldLight,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = TableColors.TextSecondary
                        )
                    }
                }
                HorizontalDivider(color = Color(0x33E5B94C))
                content()
            }
        }
    }
}
