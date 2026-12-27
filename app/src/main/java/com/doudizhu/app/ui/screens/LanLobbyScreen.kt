package com.doudizhu.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.game.GameUiState
import com.doudizhu.app.game.LanMode
import com.doudizhu.app.lan.LanConstants
import com.doudizhu.app.lan.LanLobbySeat
import com.doudizhu.app.lan.LanLobbyState
import com.doudizhu.app.lan.LanRoomBeacon
import com.doudizhu.app.ui.theme.TableColors

@Composable
fun LanLobbyScreen(
    state: GameUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onUpdateNickname: (String) -> Unit,
    onCreateRoom: (String, RoomTier) -> Unit,
    onJoinRoom: (String, Int) -> Unit,
    onStartMatch: () -> Unit,
    onLeaveRoom: () -> Unit,
    onCopyAddress: (String) -> Unit
) {
    val lan = state.lan
    val lobby = lan.lobby
    var showRenameDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(TableColors.FeltCenter, TableColors.FeltMid, TableColors.FeltEdge)
                )
            )
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = TableColors.TextPrimary
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = null,
                        tint = TableColors.GoldLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "局域网 / 热点联机",
                        color = TableColors.GoldLight,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    val ipText = lan.localIps.firstOrNull() ?: "未检测到局域网IP"
                    Text(
                        text = "本机IP: $ipText",
                        color = Color(0xFFC8E6C9),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x441B5E20))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.clickable { showRenameDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        color = TableColors.DarkHudBg,
                        border = BorderStroke(1.dp, Color(0x55E5B94C))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "昵称: ${lan.playerNickname}",
                                color = TableColors.GoldLight,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "修改昵称",
                                tint = TableColors.TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TableColors.DarkHudBg)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新",
                            tint = TableColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Status message banner
            if (!lan.statusMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (lan.statusIsError) Color(0x55C62828) else Color(0x441B5E20))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = lan.statusMessage,
                        color = if (lan.statusIsError) Color(0xFFFFCCBC) else Color(0xFFC8E6C9),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Main content: Browser vs Waiting Room
            if (lobby == null) {
                LanBrowserContent(
                    defaultTier = state.roomTier,
                    defaultRoomName = "${lan.playerNickname}的房间",
                    discoveredRooms = lan.discoveredRooms,
                    isConnecting = lan.isConnecting,
                    onCreateRoom = onCreateRoom,
                    onJoinRoom = onJoinRoom,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LanWaitingRoomContent(
                    lobby = lobby,
                    isHost = lan.mode == LanMode.HOST,
                    onCopyAddress = onCopyAddress,
                    onStartMatch = onStartMatch,
                    onLeaveRoom = onLeaveRoom,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showRenameDialog) {
        NicknameDialog(
            initialName = lan.playerNickname,
            onSave = {
                showRenameDialog = false
                onUpdateNickname(it)
            },
            onDismiss = { showRenameDialog = false }
        )
    }
}

@Composable
private fun LanBrowserContent(
    defaultTier: RoomTier,
    defaultRoomName: String,
    discoveredRooms: List<LanRoomBeacon>,
    isConnecting: Boolean,
    onCreateRoom: (String, RoomTier) -> Unit,
    onJoinRoom: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTier by remember { mutableStateOf(defaultTier) }
    var roomName by remember(defaultRoomName) { mutableStateOf(defaultRoomName) }
    var manualIp by remember { mutableStateOf("") }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left: Host / Create room
        Surface(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(16.dp),
            color = TableColors.DarkPanelBg,
            border = BorderStroke(1.2.dp, TableColors.Gold)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "创建房间 · 当房主",
                        color = TableColors.GoldLight,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "选择场次并输入房间名，同一 Wi-Fi 或手机热点下的好友即可自动发现或输入 IP 加入。",
                        color = TableColors.TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (tier in RoomTier.entries) {
                            val selected = selectedTier == tier
                            Surface(
                                modifier = Modifier.clickable { selectedTier = tier },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) TableColors.Gold else Color(0x28FFFFFF),
                                border = BorderStroke(1.dp, if (selected) TableColors.GoldLight else Color(0x44FFFFFF))
                            ) {
                                Text(
                                    text = "${tier.title} (${tier.baseAnte})",
                                    color = if (selected) Color(0xFF1F1400) else TableColors.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it.take(16) },
                        singleLine = true,
                        label = { Text("房间名称", fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TableColors.Gold,
                            unfocusedBorderColor = Color(0x55FFFFFF),
                            focusedTextColor = TableColors.TextPrimary,
                            unfocusedTextColor = TableColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Button(
                    onClick = { onCreateRoom(roomName, selectedTier) },
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TableColors.Gold,
                        contentColor = Color(0xFF1F1400)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wifi,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("创建房间", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // Right: Discover & Manual IP Join
        Surface(
            modifier = Modifier
                .weight(1.15f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(16.dp),
            color = TableColors.DarkPanelBg,
            border = BorderStroke(1.dp, Color(0x5566BB6A))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "加入好友房间",
                        color = Color(0xFFA5D6A7),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFFA5D6A7)
                        )
                        Text(
                            text = "搜索中 (${discoveredRooms.size})",
                            color = TableColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                // Discovered rooms list
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x22000000))
                        .padding(8.dp)
                ) {
                    if (discoveredRooms.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "暂未发现局域网房间\n可让房主先创建房间，或在下方输入主机 IP 直连",
                                color = TableColors.TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 18.sp
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (room in discoveredRooms) {
                                DiscoveredRoomRow(
                                    room = room,
                                    enabled = !isConnecting,
                                    onJoin = { onJoinRoom(room.hostIp, room.tcpPort) }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color(0x22FFFFFF))

                // Manual IP direct connect bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        singleLine = true,
                        placeholder = {
                            Text("手动输入主机 IP（如 192.168.43.1）", fontSize = 11.sp, color = TableColors.TextSecondary)
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF81C784),
                            unfocusedBorderColor = Color(0x55FFFFFF),
                            focusedTextColor = TableColors.TextPrimary,
                            unfocusedTextColor = TableColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onJoinRoom(manualIp, LanConstants.DEFAULT_TCP_PORT) },
                        enabled = !isConnecting,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TableColors.EmeraldBtn,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Text(
                            if (isConnecting) "连接中" else "直连",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveredRoomRow(
    room: LanRoomBeacon,
    enabled: Boolean,
    onJoin: () -> Unit
) {
    val tier = RoomTier.fromId(room.roomTierId)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x28FFFFFF))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = room.roomName,
                    color = TableColors.GoldLight,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tier.title,
                    color = Color(0xFFC8E6C9),
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x441B5E20))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            Text(
                text = "房主: ${room.hostName} · ${room.hostIp}:${room.tcpPort} · ${room.humanCount}/${room.maxHumans}人",
                color = TableColors.TextSecondary,
                fontSize = 10.5.sp
            )
        }
        Button(
            onClick = onJoin,
            enabled = enabled && room.humanCount < room.maxHumans,
            colors = ButtonDefaults.buttonColors(
                containerColor = TableColors.Gold,
                contentColor = Color(0xFF1F1400)
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp)
        ) {
            Text("加入", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun LanWaitingRoomContent(
    lobby: LanLobbyState,
    isHost: Boolean,
    onCopyAddress: (String) -> Unit,
    onStartMatch: () -> Unit,
    onLeaveRoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = RoomTier.fromId(lobby.roomTierId)
    val humanCount = lobby.seats.count { it.isHuman && it.connected }
    val address = "${lobby.hostIp}:${lobby.tcpPort}"

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Room header & IP copy bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = TableColors.DarkPanelBg,
            border = BorderStroke(1.dp, Color(0x55E5B94C))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = lobby.roomName,
                        color = TableColors.GoldLight,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${tier.title} · 底分 ${tier.baseAnte}",
                        color = TableColors.TextPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x33FFFFFF))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                    Text(
                        text = "已加入 $humanCount/3 人",
                        color = Color(0xFFA5D6A7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "主机地址：$address",
                        color = TableColors.GoldLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = { onCopyAddress(address) },
                        border = BorderStroke(1.dp, TableColors.Gold),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = TableColors.GoldLight,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("复制地址", color = TableColors.GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 3 Seat cards
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            for (seat in lobby.seats) {
                LobbySeatCard(
                    seat = seat,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        // Footer actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = onLeaveRoom,
                border = BorderStroke(1.dp, Color(0x88FF8A65)),
                modifier = Modifier.height(40.dp)
            ) {
                Text(
                    text = if (isHost) "解散房间" else "退出房间",
                    color = TableColors.CoralWarn,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isHost) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (humanCount >= 2) {
                            if (humanCount == 2) "已满 2 人，开局后空位自动由 AI 补齐" else "3 位玩家已齐，立即开局!"
                        } else {
                            "至少 1 位好友加入即可开始（2人自动补1位AI）"
                        },
                        color = TableColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                    Button(
                        onClick = onStartMatch,
                        enabled = humanCount >= 2,
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TableColors.Gold,
                            contentColor = Color(0xFF1F1400),
                            disabledContainerColor = Color(0x44E5B94C),
                            disabledContentColor = Color(0x77FFFFFF)
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
                        modifier = Modifier.height(42.dp)
                    ) {
                        Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("开始对战", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            } else {
                Text(
                    text = "已就绪，等待房主开始对战...",
                    color = TableColors.GoldLight,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LobbySeatCard(seat: LanLobbySeat, modifier: Modifier = Modifier) {
    val seatLabel = "${seat.canonicalSeat + 1}号位"
    val badgeText = when {
        seat.isHost -> "房主"
        seat.isHuman && seat.connected -> "已加入"
        else -> "AI 补位"
    }
    val badgeColor = when {
        seat.isHost -> TableColors.Gold
        seat.isHuman && seat.connected -> Color(0xFF66BB6A)
        else -> Color(0xFF546E66)
    }
    val icon = when {
        seat.isHost -> Icons.Rounded.WorkspacePremium
        seat.isHuman && seat.connected -> Icons.Rounded.Person
        else -> Icons.Rounded.SmartToy
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (seat.isHuman && seat.connected) Color(0xD6083024) else TableColors.DarkPanelBg,
        border = BorderStroke(
            width = if (seat.isHuman && seat.connected) 1.5.dp else 1.dp,
            color = if (seat.isHost) TableColors.Gold else if (seat.isHuman) Color(0x8866BB6A) else Color(0x33FFFFFF)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = seatLabel, color = TableColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = badgeText,
                    color = if (seat.isHost || (seat.isHuman && seat.connected)) Color(0xFF0A1B15) else TableColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (seat.isHuman && seat.connected) Color(0x44E5B94C) else Color(0x28FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = badgeText,
                    tint = if (seat.isHost) TableColors.GoldLight else if (seat.isHuman) Color(0xFFC8E6C9) else TableColors.TextSecondary,
                    modifier = Modifier.size(28.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = seat.name,
                    color = TableColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${seat.beans} 豆",
                    color = TableColors.GoldLight,
                    fontSize = 11.5.sp
                )
            }
        }
    }
}

@Composable
private fun NicknameDialog(
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember(initialName) { mutableStateOf(initialName) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 320.dp, max = 420.dp),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xF507231A),
            border = BorderStroke(1.2.dp, TableColors.Gold)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "设置联机昵称",
                    color = TableColors.GoldLight,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(12) },
                    singleLine = true,
                    placeholder = { Text("最多 12 个字符", fontSize = 12.sp) },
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
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", color = TableColors.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(input) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TableColors.Gold,
                            contentColor = Color(0xFF1F1400)
                        )
                    ) {
                        Text("保存", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
