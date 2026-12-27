package com.doudizhu.app.lan

import com.doudizhu.app.engine.DouDizhuAI
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.game.GamePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

/**
 * Authoritative TCP server for LAN / Hotspot multiplayer matches.
 * Serializes all game state mutations via [mutex] and pushes per-viewer filtered snapshots.
 */
class LanHostServer(
    private val scope: CoroutineScope,
    private val onLobbyChanged: (LanLobbyState) -> Unit,
    private val onHostSnapshot: (LanGameSnapshot) -> Unit,
    private val onStatusMessage: (String, Boolean) -> Unit,
    private val aiDelayMsProvider: () -> Long = { 650L },
    private val bindPort: Int = LanConstants.DEFAULT_TCP_PORT,
    private val enableDiscovery: Boolean = true
) {

    private class ClientConnection(
        val canonicalSeat: Int,
        val socket: Socket,
        val writer: BufferedWriter,
        @Volatile var active: Boolean = true
    )

    private val mutex = Mutex()
    private val engine = LanMatchEngine()
    private val advertiser = LanRoomAdvertiser(scope)

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var aiJob: Job? = null

    private var roomId: String = ""
    private var roomName: String = ""
    private var hostIp: String = "0.0.0.0"
    private var roomTier: RoomTier = RoomTier.CLASSIC
    private var inMatch: Boolean = false

    private val lobbySeats = Array(3) { idx ->
        LanLobbySeat(
            canonicalSeat = idx,
            name = defaultAiName(idx),
            isHost = idx == 0,
            isHuman = idx == 0,
            connected = idx == 0,
            beans = 10_000
        )
    }
    private val clients = LinkedHashMap<Int, ClientConnection>()

    @Volatile
    var actualPort: Int = bindPort
        private set

    fun startHost(
        roomName: String,
        hostName: String,
        hostBeans: Int,
        roomTier: RoomTier
    ): LanLobbyState {
        stopHostInternal(sendClosed = false, reason = "")

        val ss = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(bindPort))
            }
        }.getOrElse {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(0))
            }
        }
        serverSocket = ss
        actualPort = ss.localPort

        this.roomId = UUID.randomUUID().toString()
        this.roomName = roomName.trim().ifBlank { "${hostName}的房间" }.take(16)
        this.roomTier = roomTier
        this.hostIp = LanNetworkUtils.getLocalIpv4Addresses().firstOrNull() ?: "127.0.0.1"
        this.inMatch = false

        lobbySeats[0] = LanLobbySeat(0, hostName, isHost = true, isHuman = true, connected = true, beans = hostBeans)
        lobbySeats[1] = LanLobbySeat(1, defaultAiName(1), isHost = false, isHuman = false, connected = false, beans = 14_800)
        lobbySeats[2] = LanLobbySeat(2, defaultAiName(2), isHost = false, isHuman = false, connected = false, beans = 16_200)

        val initialLobby = currentLobbySnapshot()
        onLobbyChanged(initialLobby)

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !ss.isClosed) {
                val socket = try {
                    ss.accept()
                } catch (_: Exception) {
                    if (ss.isClosed) break
                    continue
                }
                launch(Dispatchers.IO) {
                    handleIncomingClient(socket)
                }
            }
        }

        if (enableDiscovery) {
            advertiser.start {
                LanRoomBeacon(
                    roomId = this.roomId,
                    roomName = this.roomName,
                    hostName = lobbySeats[0].name,
                    hostIp = this.hostIp,
                    tcpPort = actualPort,
                    roomTierId = this.roomTier.id,
                    humanCount = lobbySeats.count { it.isHuman && it.connected },
                    maxHumans = 3
                )
            }
        }

        return initialLobby
    }

    fun startMatch(): Boolean {
        scope.launch(Dispatchers.IO) {
            var started = false
            val outbound = ArrayList<Pair<ClientConnection, String>>()
            var hostSnap: LanGameSnapshot? = null
            var lobbySnap: LanLobbyState? = null

            mutex.withLock {
                val humanCount = lobbySeats.count { it.isHuman && it.connected }
                if (humanCount < 2) {
                    onStatusMessage("至少需要 1 位好友加入后才能开始对战", true)
                    return@withLock
                }
                inMatch = true
                advertiser.stop()
                engine.configureSeats(lobbySeats.toList(), roomTier)
                hostSnap = engine.startNewRound()
                lobbySnap = currentLobbySnapshot()
                prepareStateBroadcastLocked(outbound)
                scheduleAiStepLocked()
                started = true
            }

            if (started) {
                lobbySnap?.let { onLobbyChanged(it) }
                dispatchOutbound(outbound)
                hostSnap?.let { onHostSnapshot(it) }
            }
        }
        return true
    }

    fun startRematch() {
        scope.launch(Dispatchers.IO) {
            val outbound = ArrayList<Pair<ClientConnection, String>>()
            var hostSnap: LanGameSnapshot? = null

            mutex.withLock {
                if (!inMatch) return@withLock
                hostSnap = engine.startNewRound()
                prepareStateBroadcastLocked(outbound)
                scheduleAiStepLocked()
            }

            dispatchOutbound(outbound)
            hostSnap?.let { onHostSnapshot(it) }
        }
    }

    fun submitHostBid(score: Int) {
        scope.launch(Dispatchers.IO) {
            applyBidAndBroadcast(0, score)
        }
    }

    fun submitHostDouble(multiplier: Int) {
        scope.launch(Dispatchers.IO) {
            applyDoubleAndBroadcast(0, multiplier)
        }
    }

    fun submitHostPlay(cardIds: List<Int>) {
        scope.launch(Dispatchers.IO) {
            applyPlayAndBroadcast(0, cardIds)
        }
    }

    fun submitHostPass() {
        scope.launch(Dispatchers.IO) {
            applyPassAndBroadcast(0)
        }
    }

    fun stopHost(reason: String = "房主已解散房间") {
        stopHostInternal(sendClosed = true, reason = reason)
    }

    private fun stopHostInternal(sendClosed: Boolean, reason: String) {
        advertiser.stop()
        aiJob?.cancel()
        aiJob = null
        acceptJob?.cancel()
        acceptJob = null

        val conns = synchronized(clients) {
            val copy = clients.values.toList()
            clients.clear()
            copy
        }
        if (sendClosed) {
            val closedLine = LanJsonCodec.encodeMessage(LanMessage.RoomClosed(reason))
            for (c in conns) {
                runCatching { writeLine(c, closedLine) }
            }
        }
        for (c in conns) {
            c.active = false
            runCatching { c.socket.close() }
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        inMatch = false
    }

    private suspend fun handleIncomingClient(socket: Socket) {
        runCatching {
            socket.tcpNoDelay = true
            socket.soTimeout = 5000
        }
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))

        val firstLine = try {
            reader.readLine()
        } catch (_: Exception) {
            null
        }
        val hello = firstLine?.let { LanJsonCodec.decodeMessage(it) as? LanMessage.Hello }
        if (hello == null) {
            sendImmediateErrorAndClose(socket, writer, "无效的连接握手消息")
            return
        }
        if (hello.protocolVersion != LanConstants.PROTOCOL_VERSION) {
            sendImmediateErrorAndClose(socket, writer, "联机协议版本不兼容，请升级到相同版本")
            return
        }

        var assignedConn: ClientConnection? = null
        var rejectMsg: String? = null
        var welcomeLine: String? = null
        var lobbyOutbound: List<Pair<ClientConnection, String>> = emptyList()
        var lobbySnap: LanLobbyState? = null

        mutex.withLock {
            if (inMatch) {
                rejectMsg = "房间已开始对战，请等待下一局"
                return@withLock
            }
            val freeSeat = (1..2).firstOrNull { !lobbySeats[it].isHuman || !lobbySeats[it].connected }
            if (freeSeat == null) {
                rejectMsg = "房间人数已满"
                return@withLock
            }
            val safeName = hello.playerName.trim().ifBlank { "好友$freeSeat" }.take(12)
            lobbySeats[freeSeat] = LanLobbySeat(
                canonicalSeat = freeSeat,
                name = safeName,
                isHost = false,
                isHuman = true,
                connected = true,
                beans = hello.beans.coerceAtLeast(0)
            )
            val conn = ClientConnection(freeSeat, socket, writer)
            synchronized(clients) {
                clients[freeSeat] = conn
            }
            assignedConn = conn
            welcomeLine = LanJsonCodec.encodeMessage(
                LanMessage.Welcome(
                    assignedSeat = freeSeat,
                    roomName = roomName,
                    roomTierId = roomTier.id,
                    hostName = lobbySeats[0].name
                )
            )
            lobbySnap = currentLobbySnapshot()
            val encodedLobby = LanJsonCodec.encodeMessage(LanMessage.LobbySync(lobbySnap!!))
            lobbyOutbound = snapshotClientsLocked().map { it to encodedLobby }
        }

        if (rejectMsg != null) {
            sendImmediateErrorAndClose(socket, writer, rejectMsg!!)
            return
        }

        val conn = assignedConn ?: return
        runCatching { socket.soTimeout = 15_000 }
        try {
            welcomeLine?.let { writeLine(conn, it) }
            lobbySnap?.let { onLobbyChanged(it) }
            dispatchOutbound(lobbyOutbound)

            while (conn.active && !socket.isClosed) {
                val line = reader.readLine() ?: break
                val msg = LanJsonCodec.decodeMessage(line) ?: continue
                when (msg) {
                    is LanMessage.ActionBid -> applyBidAndBroadcast(conn.canonicalSeat, msg.score)
                    is LanMessage.ActionDouble -> applyDoubleAndBroadcast(conn.canonicalSeat, msg.multiplier)
                    is LanMessage.ActionPlay -> applyPlayAndBroadcast(conn.canonicalSeat, msg.cardIds)
                    LanMessage.ActionPass -> applyPassAndBroadcast(conn.canonicalSeat)
                    is LanMessage.Ping -> {
                        val pong = LanJsonCodec.encodeMessage(LanMessage.Pong(msg.ts))
                        runCatching { writeLine(conn, pong) }
                    }
                    LanMessage.Leave -> break
                    else -> Unit
                }
            }
        } catch (_: Exception) {
            // Connection dropped
        } finally {
            handleClientDisconnected(conn)
        }
    }

    private suspend fun handleClientDisconnected(conn: ClientConnection) {
        conn.active = false
        runCatching { conn.socket.close() }

        var lobbySnap: LanLobbyState? = null
        var hostSnap: LanGameSnapshot? = null
        val outbound = ArrayList<Pair<ClientConnection, String>>()

        mutex.withLock {
            val current = synchronized(clients) { clients[conn.canonicalSeat] }
            if (current === conn) {
                synchronized(clients) { clients.remove(conn.canonicalSeat) }
            } else {
                return@withLock
            }

            if (!inMatch) {
                val seat = conn.canonicalSeat
                lobbySeats[seat] = LanLobbySeat(
                    canonicalSeat = seat,
                    name = defaultAiName(seat),
                    isHost = false,
                    isHuman = false,
                    connected = false,
                    beans = if (seat == 1) 14_800 else 16_200
                )
                lobbySnap = currentLobbySnapshot()
                val line = LanJsonCodec.encodeMessage(LanMessage.LobbySync(lobbySnap!!))
                for (c in snapshotClientsLocked()) outbound.add(c to line)
            } else {
                val seat = conn.canonicalSeat
                val old = lobbySeats[seat]
                lobbySeats[seat] = old.copy(connected = false)
                engine.updateSeatConnection(seat, connected = false)
                hostSnap = engine.projectForSeat(0)
                prepareStateBroadcastLocked(outbound)
                scheduleAiStepLocked()
            }
        }

        lobbySnap?.let { onLobbyChanged(it) }
        dispatchOutbound(outbound)
        hostSnap?.let { onHostSnapshot(it) }
    }

    private suspend fun applyBidAndBroadcast(canonicalSeat: Int, score: Int) {
        val outbound = ArrayList<Pair<ClientConnection, String>>()
        var hostSnap: LanGameSnapshot? = null
        mutex.withLock {
            if (!engine.applyBid(canonicalSeat, score)) return@withLock
            hostSnap = engine.projectForSeat(0)
            prepareStateBroadcastLocked(outbound)
            scheduleAiStepLocked()
        }
        dispatchOutbound(outbound)
        hostSnap?.let { onHostSnapshot(it) }
    }

    private suspend fun applyDoubleAndBroadcast(canonicalSeat: Int, multiplier: Int) {
        val outbound = ArrayList<Pair<ClientConnection, String>>()
        var hostSnap: LanGameSnapshot? = null
        mutex.withLock {
            if (!engine.applyDouble(canonicalSeat, multiplier)) return@withLock
            hostSnap = engine.projectForSeat(0)
            prepareStateBroadcastLocked(outbound)
            scheduleAiStepLocked()
        }
        dispatchOutbound(outbound)
        hostSnap?.let { onHostSnapshot(it) }
    }

    private suspend fun applyPlayAndBroadcast(canonicalSeat: Int, cardIds: List<Int>) {
        val outbound = ArrayList<Pair<ClientConnection, String>>()
        var hostSnap: LanGameSnapshot? = null
        mutex.withLock {
            if (!engine.applyPlay(canonicalSeat, cardIds)) return@withLock
            hostSnap = engine.projectForSeat(0)
            prepareStateBroadcastLocked(outbound)
            scheduleAiStepLocked()
        }
        dispatchOutbound(outbound)
        hostSnap?.let { onHostSnapshot(it) }
    }

    private suspend fun applyPassAndBroadcast(canonicalSeat: Int) {
        val outbound = ArrayList<Pair<ClientConnection, String>>()
        var hostSnap: LanGameSnapshot? = null
        mutex.withLock {
            if (!engine.applyPass(canonicalSeat)) return@withLock
            hostSnap = engine.projectForSeat(0)
            prepareStateBroadcastLocked(outbound)
            scheduleAiStepLocked()
        }
        dispatchOutbound(outbound)
        hostSnap?.let { onHostSnapshot(it) }
    }

    private fun scheduleAiStepLocked() {
        aiJob?.cancel()
        if (!inMatch) return

        val phase = engine.phase
        val needsAi = when (phase) {
            GamePhase.BIDDING -> engine.isSeatControlledByAi(engine.currentTurnCanonical)
            GamePhase.DOUBLING -> engine.undecidedDoubleSeats().any { engine.isSeatControlledByAi(it) }
            GamePhase.PLAYING -> engine.isSeatControlledByAi(engine.currentTurnCanonical)
            else -> false
        }
        if (!needsAi) return

        val delayMs = aiDelayMsProvider().coerceAtLeast(10L)
        aiJob = scope.launch(Dispatchers.IO) {
            delay(delayMs)
            val outbound = ArrayList<Pair<ClientConnection, String>>()
            var hostSnap: LanGameSnapshot? = null
            mutex.withLock {
                if (!inMatch) return@withLock
                when (engine.phase) {
                    GamePhase.BIDDING -> {
                        val seat = engine.currentTurnCanonical
                        if (!engine.isSeatControlledByAi(seat)) return@withLock
                        val bid = DouDizhuAI.decideBid(
                            hand = engine.getSeatHand(seat),
                            currentHighestBid = engine.getHighestBid(),
                            difficulty = roomTier.difficulty
                        )
                        if (!engine.applyBid(seat, bid)) return@withLock
                    }
                    GamePhase.DOUBLING -> {
                        val aiSeat = engine.undecidedDoubleSeats().firstOrNull { engine.isSeatControlledByAi(it) }
                            ?: return@withLock
                        val mult = DouDizhuAI.decideDouble(
                            hand = engine.getSeatHand(aiSeat),
                            role = engine.getSeatRole(aiSeat),
                            difficulty = roomTier.difficulty
                        )
                        if (!engine.applyDouble(aiSeat, mult)) return@withLock
                    }
                    GamePhase.PLAYING -> {
                        val seat = engine.currentTurnCanonical
                        if (!engine.isSeatControlledByAi(seat)) return@withLock
                        val ctx = engine.computeAiContext(seat)
                        val move = DouDizhuAI.decidePlay(ctx)
                        val ok = if (move == null) {
                            engine.applyPass(seat)
                        } else {
                            engine.applyPlay(seat, move.cards.map { it.id })
                        }
                        if (!ok) return@withLock
                    }
                    else -> return@withLock
                }
                hostSnap = engine.projectForSeat(0)
                prepareStateBroadcastLocked(outbound)
                scheduleAiStepLocked()
            }
            dispatchOutbound(outbound)
            hostSnap?.let { onHostSnapshot(it) }
        }
    }

    private fun prepareStateBroadcastLocked(out: MutableList<Pair<ClientConnection, String>>) {
        for (conn in snapshotClientsLocked()) {
            val projected = engine.projectForSeat(conn.canonicalSeat)
            val encoded = LanJsonCodec.encodeMessage(LanMessage.StateSync(projected))
            out.add(conn to encoded)
        }
    }

    private fun snapshotClientsLocked(): List<ClientConnection> =
        synchronized(clients) { clients.values.filter { it.active } }

    private fun dispatchOutbound(outbound: List<Pair<ClientConnection, String>>) {
        for ((conn, line) in outbound) {
            runCatching { writeLine(conn, line) }
        }
    }

    private fun writeLine(conn: ClientConnection, line: String) {
        synchronized(conn.writer) {
            conn.writer.write(line)
            conn.writer.write("\n")
            conn.writer.flush()
        }
    }

    private fun sendImmediateErrorAndClose(socket: Socket, writer: BufferedWriter, msg: String) {
        runCatching {
            val line = LanJsonCodec.encodeMessage(LanMessage.ErrorMsg(msg))
            writer.write(line)
            writer.write("\n")
            writer.flush()
        }
        runCatching { socket.close() }
    }

    private fun currentLobbySnapshot(): LanLobbyState = LanLobbyState(
        roomId = roomId,
        roomName = roomName,
        roomTierId = roomTier.id,
        hostIp = hostIp,
        tcpPort = actualPort,
        seats = lobbySeats.toList(),
        inMatch = inMatch
    )

    companion object {
        private fun defaultAiName(seat: Int): String = when (seat) {
            1 -> "阿强"
            2 -> "小美"
            else -> "房主"
        }
    }
}
