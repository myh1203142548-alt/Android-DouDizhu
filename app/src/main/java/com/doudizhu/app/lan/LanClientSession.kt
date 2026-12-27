package com.doudizhu.app.lan

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * TCP guest client connecting to a LAN Host server using NDJSON framing and periodic heartbeats.
 */
class LanClientSession(
    private val scope: CoroutineScope,
    private val onWelcome: (LanMessage.Welcome) -> Unit,
    private val onLobbySync: (LanLobbyState) -> Unit,
    private val onStateSync: (LanGameSnapshot) -> Unit,
    private val onError: (String) -> Unit,
    private val onDisconnected: (String) -> Unit
) {
    private val writeLock = Any()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var writer: BufferedWriter? = null

    @Volatile
    private var intentionalClose: Boolean = false

    private var readJob: Job? = null
    private var pingJob: Job? = null

    fun connect(hostIp: String, port: Int, playerName: String, playerBeans: Int) {
        disconnect(notifyServer = false)
        intentionalClose = false

        readJob = scope.launch(Dispatchers.IO) {
            var disconnectReason: String? = null
            var serverReportedError = false
            try {
                val sock = Socket()
                sock.connect(InetSocketAddress(hostIp, port), 4000)
                sock.tcpNoDelay = true
                sock.soTimeout = 15_000
                socket = sock

                val w = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
                val r = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                writer = w

                sendImmediate(w, LanMessage.Hello(playerName = playerName, beans = playerBeans))

                pingJob = scope.launch(Dispatchers.IO) {
                    while (isActive && !sock.isClosed && !intentionalClose) {
                        delay(3000L)
                        runCatching {
                            sendImmediate(w, LanMessage.Ping(System.currentTimeMillis()))
                        }
                    }
                }

                while (isActive && !sock.isClosed && !intentionalClose) {
                    val line = r.readLine() ?: break
                    val msg = LanJsonCodec.decodeMessage(line) ?: continue
                    when (msg) {
                        is LanMessage.Welcome -> onWelcome(msg)
                        is LanMessage.LobbySync -> onLobbySync(msg.lobby)
                        is LanMessage.StateSync -> onStateSync(msg.snapshot)
                        is LanMessage.ErrorMsg -> {
                            serverReportedError = true
                            disconnectReason = msg.message
                            onError(msg.message)
                            break
                        }
                        is LanMessage.RoomClosed -> {
                            disconnectReason = msg.reason
                            break
                        }
                        is LanMessage.Pong -> Unit
                        else -> Unit
                    }
                }
            } catch (_: Exception) {
                if (!intentionalClose && !serverReportedError) {
                    disconnectReason = "无法连接房主，请确认处于同一 Wi-Fi 或手机热点"
                }
            } finally {
                val notifyDisconnect = !intentionalClose
                cleanupSockets()
                if (notifyDisconnect) {
                    onDisconnected(disconnectReason ?: "与房主的连接已断开")
                }
            }
        }
    }

    fun sendBid(score: Int) {
        sendAsync(LanMessage.ActionBid(score))
    }

    fun sendDouble(multiplier: Int) {
        sendAsync(LanMessage.ActionDouble(multiplier))
    }

    fun sendPlay(cardIds: List<Int>) {
        sendAsync(LanMessage.ActionPlay(cardIds))
    }

    fun sendPass() {
        sendAsync(LanMessage.ActionPass)
    }

    fun disconnect(notifyServer: Boolean = true) {
        intentionalClose = true
        val w = writer
        if (notifyServer && w != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { sendImmediate(w, LanMessage.Leave) }
                cleanupSockets()
            }
        } else {
            cleanupSockets()
        }
        readJob?.cancel()
        readJob = null
    }

    private fun sendAsync(msg: LanMessage) {
        val w = writer ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { sendImmediate(w, msg) }
        }
    }

    private fun sendImmediate(targetWriter: BufferedWriter, msg: LanMessage) {
        val line = LanJsonCodec.encodeMessage(msg)
        synchronized(writeLock) {
            targetWriter.write(line)
            targetWriter.write("\n")
            targetWriter.flush()
        }
    }

    private fun cleanupSockets() {
        pingJob?.cancel()
        pingJob = null
        writer = null
        val s = socket
        socket = null
        runCatching { s?.close() }
    }
}
