package com.doudizhu.app.lan

import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * Broadcasts LAN room announcements over UDP and responds unicast to DISCOVER probes.
 */
class LanRoomAdvertiser(private val scope: CoroutineScope) {

    private var socket: DatagramSocket? = null
    private var broadcastJob: Job? = null
    private var listenJob: Job? = null

    fun start(beaconProvider: () -> LanRoomBeacon) {
        stop()
        val udp = createReusableUdpSocket(LanConstants.DISCOVERY_UDP_PORT)
            ?: createUnboundBroadcastSocket()
            ?: return
        socket = udp

        broadcastJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching {
                    val bytes = LanJsonCodec.encodeBeacon(beaconProvider()).toByteArray(Charsets.UTF_8)
                    for (addr in LanNetworkUtils.getBroadcastAddresses()) {
                        runCatching {
                            val packet = DatagramPacket(bytes, bytes.size, addr, LanConstants.DISCOVERY_UDP_PORT)
                            udp.send(packet)
                        }
                    }
                }
                delay(1200L)
            }
        }

        listenJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(2048)
            while (isActive && !udp.isClosed) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    udp.receive(packet)
                    val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    if (LanJsonCodec.isDiscoverProbe(text)) {
                        val replyBytes = LanJsonCodec.encodeBeacon(beaconProvider()).toByteArray(Charsets.UTF_8)
                        val reply = DatagramPacket(replyBytes, replyBytes.size, packet.address, packet.port)
                        runCatching { udp.send(reply) }
                    }
                } catch (_: SocketTimeoutException) {
                    // Normal periodic wake-up
                } catch (_: Exception) {
                    if (udp.isClosed) break
                }
            }
        }
    }

    fun stop() {
        broadcastJob?.cancel()
        listenJob?.cancel()
        broadcastJob = null
        listenJob = null
        runCatching { socket?.close() }
        socket = null
    }
}

/**
 * Listens for LAN room beacons over UDP and periodically broadcasts DISCOVER probes.
 */
class LanRoomScanner(private val scope: CoroutineScope) {

    private val _discoveredRooms = MutableStateFlow<List<LanRoomBeacon>>(emptyList())
    val discoveredRooms: StateFlow<List<LanRoomBeacon>> = _discoveredRooms.asStateFlow()

    private val roomsById = ConcurrentHashMap<String, LanRoomBeacon>()
    private var socket: DatagramSocket? = null
    private var probeJob: Job? = null
    private var listenJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start(lock: WifiManager.MulticastLock?) {
        stop()
        multicastLock = lock
        val udp = createReusableUdpSocket(LanConstants.DISCOVERY_UDP_PORT)
            ?: createUnboundBroadcastSocket()
            ?: return
        socket = udp

        listenJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(2048)
            while (isActive && !udp.isClosed) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    udp.receive(packet)
                    val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    val senderIp = packet.address?.hostAddress.orEmpty()
                    val beacon = LanJsonCodec.decodeBeacon(text, senderIp, System.currentTimeMillis())
                    if (beacon != null) {
                        roomsById[beacon.roomId] = beacon
                        emitFreshRooms()
                    }
                } catch (_: SocketTimeoutException) {
                    emitFreshRooms()
                } catch (_: Exception) {
                    if (udp.isClosed) break
                }
            }
        }

        probeJob = scope.launch(Dispatchers.IO) {
            while (isActive && !udp.isClosed) {
                sendProbe(udp)
                emitFreshRooms()
                delay(1500L)
            }
        }
    }

    fun triggerProbe() {
        val udp = socket ?: return
        scope.launch(Dispatchers.IO) {
            sendProbe(udp)
            emitFreshRooms()
        }
    }

    fun stop() {
        probeJob?.cancel()
        listenJob?.cancel()
        probeJob = null
        listenJob = null
        runCatching { socket?.close() }
        socket = null
        runCatching { multicastLock?.release() }
        multicastLock = null
        roomsById.clear()
        _discoveredRooms.value = emptyList()
    }

    private fun sendProbe(udp: DatagramSocket) {
        val bytes = LanJsonCodec.encodeDiscoverProbe().toByteArray(Charsets.UTF_8)
        for (addr in LanNetworkUtils.getBroadcastAddresses()) {
            runCatching {
                udp.send(DatagramPacket(bytes, bytes.size, addr, LanConstants.DISCOVERY_UDP_PORT))
            }
        }
    }

    private fun emitFreshRooms() {
        val now = System.currentTimeMillis()
        roomsById.entries.removeIf { now - it.value.lastSeenMs > STALE_TIMEOUT_MS }
        _discoveredRooms.value = roomsById.values.sortedByDescending { it.lastSeenMs }
    }

    companion object {
        private const val STALE_TIMEOUT_MS = 4500L
    }
}

private fun createReusableUdpSocket(port: Int): DatagramSocket? = runCatching {
    DatagramSocket(null).apply {
        reuseAddress = true
        broadcast = true
        soTimeout = 1000
        bind(InetSocketAddress(port))
    }
}.getOrNull()

private fun createUnboundBroadcastSocket(): DatagramSocket? = runCatching {
    DatagramSocket().apply {
        broadcast = true
        soTimeout = 1000
    }
}.getOrNull()
