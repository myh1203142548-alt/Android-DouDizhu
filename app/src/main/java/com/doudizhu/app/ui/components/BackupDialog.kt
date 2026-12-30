package com.doudizhu.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.doudizhu.app.data.BackupMetadata
import com.doudizhu.app.data.BackupSnapshot
import com.doudizhu.app.data.PlayerStats
import com.doudizhu.app.data.SavedMatchSnapshot
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.ui.theme.TableColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupDialog(
    stats: PlayerStats,
    matchHistoryCount: Int,
    metadata: BackupMetadata,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onExportFile: () -> Unit,
    onImportFile: () -> Unit,
    onCopyTransferCode: () -> Unit,
    onReadClipboardText: () -> String?,
    onParseTransferCode: (String) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onUnlinkAutoBackup: () -> Unit,
    onReportFeedback: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var showCodeInput by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .widthIn(min = 480.dp, max = 660.dp)
                .heightIn(max = 382.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF507231A),
            border = BorderStroke(1.2.dp, TableColors.Gold),
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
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
                        Text(
                            text = "对战数据备份与换机恢复",
                            color = TableColors.GoldLight,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "系统自动备份已启用",
                            color = Color(0xFFA5D6A7),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0x441B5E20))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = TableColors.TextSecondary
                        )
                    }
                }

                HorizontalDivider(color = Color(0x33E5B94C))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Inline feedback banner pinned at top of body so it's always visible
                    if (!feedbackMessage.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (feedbackIsError) Color(0x44C62828) else Color(0x441B5E20)
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (feedbackIsError) {
                                    Icons.Rounded.WarningAmber
                                } else {
                                    Icons.Rounded.CheckCircle
                                },
                                contentDescription = null,
                                tint = if (feedbackIsError) TableColors.CoralWarn else Color(0xFFA5D6A7),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = feedbackMessage,
                                color = if (feedbackIsError) Color(0xFFFFCCBC) else Color(0xFFC8E6C9),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Status summary strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x22FFFFFF))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "当前数据：${stats.beans} 豆 · ${stats.totalGames} 局战绩 · $matchHistoryCount 条记录",
                            color = TableColors.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        val backupTimeLabel = if (metadata.lastBackupAtMs > 0L) {
                            "上次备份: ${formatBackupTime(metadata.lastBackupAtMs)}"
                        } else {
                            "尚未手动备份"
                        }
                        Text(
                            text = backupTimeLabel,
                            color = TableColors.TextSecondary,
                            fontSize = 10.5.sp
                        )
                    }

                    // Linked SAF auto-sync strip (when granted)
                    if (!metadata.autoBackupUri.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x331B5E20))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "自动同步文件：${metadata.autoBackupFileName ?: "doudizhu_backup.json"}",
                                color = Color(0xFFC8E6C9),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TextButton(
                                    onClick = onUnlinkAutoBackup,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(26.dp)
                                ) {
                                    Text("解绑", color = TableColors.CoralWarn, fontSize = 10.5.sp)
                                }
                                Switch(
                                    checked = metadata.autoBackupEnabled,
                                    onCheckedChange = onToggleAutoBackup,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color(0xFF1F1400),
                                        checkedTrackColor = TableColors.Gold
                                    )
                                )
                            }
                        }
                    }

                    // Two-column backup options
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Left: File backup (.json)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x20FFFFFF),
                            border = BorderStroke(1.dp, Color(0x33E5B94C))
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "存档文件备份",
                                    color = TableColors.GoldLight,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "导出 .json 至手机存储或网盘，卸载重装、换手机均可导入完整恢复。",
                                    color = TableColors.TextSecondary,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Button(
                                        onClick = onExportFile,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = TableColors.Gold,
                                            contentColor = Color(0xFF1F1400)
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(33.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FileUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("导出存档", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                    OutlinedButton(
                                        onClick = onImportFile,
                                        border = BorderStroke(1.dp, TableColors.Gold),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(33.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FileDownload,
                                            contentDescription = null,
                                            tint = TableColors.GoldLight,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("导入恢复", color = TableColors.GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // Right: Transfer code (DDZ1:)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0x20FFFFFF),
                            border = BorderStroke(1.dp, Color(0x4466BB6A))
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "存档码快传",
                                    color = Color(0xFFA5D6A7),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "压缩校验并生成 DDZ1: 存档码，发微信或存备忘录，3 秒完成换机迁移。",
                                    color = TableColors.TextSecondary,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Button(
                                        onClick = onCopyTransferCode,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = TableColors.EmeraldBtn,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(33.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("复制存档码", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { showCodeInput = !showCodeInput },
                                        border = BorderStroke(1.dp, Color(0xFF81C784)),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(33.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = null,
                                            tint = Color(0xFFC8E6C9),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            if (showCodeInput) "收起" else "粘贴恢复",
                                            color = Color(0xFFC8E6C9),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Expandable transfer code input area
                    if (showCodeInput) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x28000000))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            OutlinedTextField(
                                value = codeInput,
                                onValueChange = { codeInput = it },
                                placeholder = {
                                    Text(
                                        "在此粘贴 DDZ1:... 存档码或 JSON 内容",
                                        fontSize = 11.sp,
                                        color = TableColors.TextSecondary
                                    )
                                },
                                maxLines = 1,
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = TableColors.Gold,
                                    unfocusedBorderColor = Color(0x55FFFFFF),
                                    focusedTextColor = TableColors.TextPrimary,
                                    unfocusedTextColor = TableColors.TextPrimary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val clip = onReadClipboardText()
                                        if (clip.isNullOrBlank()) {
                                            onReportFeedback("剪贴板为空，请先复制存档码", true)
                                        } else {
                                            codeInput = clip
                                        }
                                    },
                                    border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("从剪贴板粘贴", color = TableColors.TextPrimary, fontSize = 11.sp)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { onParseTransferCode(codeInput) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TableColors.Gold,
                                        contentColor = Color(0xFF1F1400)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("解析并预览", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImportPreviewDialog(
    currentStats: PlayerStats,
    currentHistoryCount: Int,
    currentSavedMatch: SavedMatchSnapshot? = null,
    snapshot: BackupSnapshot,
    sourceLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .widthIn(min = 420.dp, max = 560.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF807231A),
            border = BorderStroke(1.5.dp, TableColors.Gold),
            shadowElevation = 18.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "确认恢复${sourceLabel}?",
                    color = TableColors.GoldLight,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "备份时间：${formatBackupTime(snapshot.exportedAtMs)} · 校验已通过",
                    color = Color(0xFFA5D6A7),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SnapshotSummaryCard(
                        title = "当前本机数据",
                        stats = currentStats,
                        historyCount = currentHistoryCount,
                        savedMatch = currentSavedMatch,
                        highlight = false,
                        modifier = Modifier.weight(1f)
                    )
                    SnapshotSummaryCard(
                        title = "待恢复存档",
                        stats = snapshot.stats,
                        historyCount = snapshot.matchHistory.size,
                        savedMatch = snapshot.savedMatch,
                        highlight = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "注意：确认恢复将覆盖本机当前的欢乐豆、战绩统计、设置项及对战记录。",
                    color = TableColors.CoralWarn,
                    fontSize = 11.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        border = BorderStroke(1.dp, Color(0x88B7CCC4)),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("取消", color = TableColors.TextPrimary, fontSize = 12.5.sp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = onConfirm,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TableColors.Gold,
                            contentColor = Color(0xFF1F1400)
                        ),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("确认恢复数据", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SnapshotSummaryCard(
    title: String,
    stats: PlayerStats,
    historyCount: Int,
    savedMatch: SavedMatchSnapshot?,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlight) Color(0x33E5B94C) else Color(0x1FFFFFFF))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = title,
            color = if (highlight) TableColors.GoldLight else TableColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "欢乐豆：${stats.beans}",
            color = TableColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "战绩：${stats.totalGames} 局（胜率 ${stats.winRatePercent}%）",
            color = TableColors.TextPrimary,
            fontSize = 11.5.sp
        )
        Text(
            text = "对战记录：$historyCount 条",
            color = TableColors.TextSecondary,
            fontSize = 11.sp
        )
        Text(
            text = "未完成残局：${if (savedMatch != null) "有（${RoomTier.fromId(savedMatch.roomTierId).title} · ${savedMatch.phaseLabel}）" else "无"}",
            color = if (savedMatch != null) TableColors.GoldLight else TableColors.TextSecondary,
            fontSize = 11.sp
        )
    }
}

fun formatBackupTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "未知"
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
}
