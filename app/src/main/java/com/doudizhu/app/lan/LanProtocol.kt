package com.doudizhu.app.lan

import com.doudizhu.app.engine.HandType
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.EffectStyle
import com.doudizhu.app.game.GamePhase

object LanConstants {
    const val PROTOCOL_VERSION = 1
    const val DEFAULT_TCP_PORT = 45888
    const val DISCOVERY_UDP_PORT = 45889
    const val DISCOVERY_PROTO = "DDZ_LAN_V1"
}

/**
 * Maps between Host canonical seat indices (0 = Host, 1 = Guest1/AI, 2 = Guest2/AI,
 * counter-clockwise 0 -> 1 -> 2 -> 0) and each player's local screen perspective.
 */
object SeatMapper {
    fun canonicalToLocal(canonicalSeat: Int, localCanonicalSeat: Int): Seat {
        val diff = ((canonicalSeat - localCanonicalSeat) % 3 + 3) % 3
        return when (diff) {
            0 -> Seat.BOTTOM
            1 -> Seat.RIGHT
            else -> Seat.LEFT
        }
    }

    fun localToCanonical(localSeat: Seat, localCanonicalSeat: Int): Int {
        val offset = when (localSeat) {
            Seat.BOTTOM -> 0
            Seat.RIGHT -> 1
            Seat.LEFT -> 2
        }
        return ((localCanonicalSeat + offset) % 3 + 3) % 3
    }
}

data class LanRoomBeacon(
    val roomId: String,
    val roomName: String,
    val hostName: String,
    val hostIp: String,
    val tcpPort: Int,
    val roomTierId: String,
    val humanCount: Int,
    val maxHumans: Int = 3,
    val lastSeenMs: Long = 0L
)

data class LanLobbySeat(
    val canonicalSeat: Int,
    val name: String,
    val isHost: Boolean,
    val isHuman: Boolean,
    val connected: Boolean,
    val beans: Int
)

data class LanLobbyState(
    val roomId: String,
    val roomName: String,
    val roomTierId: String,
    val hostIp: String,
    val tcpPort: Int,
    val seats: List<LanLobbySeat>,
    val inMatch: Boolean
)

data class LanSeatSnapshot(
    val canonicalSeat: Int,
    val name: String,
    val isHuman: Boolean,
    val connected: Boolean,
    val role: Role,
    val cardCount: Int,
    val cardIds: List<Int>,
    val lastPlayedCardIds: List<Int>,
    val lastPlayedType: HandType?,
    val lastPlayedMainRank: Int?,
    val lastPlayedSeqLen: Int,
    val statusBubble: String?,
    val doubleMultiplier: Int,
    val beans: Int,
    val isAlarming: Boolean
)

data class LanSeatSettlementSnapshot(
    val canonicalSeat: Int,
    val name: String,
    val role: Role,
    val doubleMultiplier: Int,
    val beanDelta: Int,
    val remainingCardIds: List<Int>
)

data class LanSettlementSnapshot(
    val roundId: Long,
    val landlordWon: Boolean,
    val landlordCanonicalSeat: Int,
    val baseBid: Int,
    val baseAnte: Int,
    val bombCount: Int,
    val isSpring: Boolean,
    val isAntiSpring: Boolean,
    val commonMultiplier: Int,
    val seats: List<LanSeatSettlementSnapshot>
)

data class LanGameSnapshot(
    val roundId: Long,
    val seq: Long,
    val roomTierId: String,
    val phase: GamePhase,
    val seats: List<LanSeatSnapshot>,
    val bottomCardIds: List<Int>,
    val bottomCardsRevealed: Boolean,
    val currentTurnCanonical: Int,
    val landlordCanonical: Int?,
    val highestBid: Int,
    val highestBidderCanonical: Int?,
    val bidCount: Int,
    val doubledCanonicals: List<Int>,
    val lastTablePlayCardIds: List<Int>,
    val lastTablePlayType: HandType?,
    val lastTablePlayMainRank: Int?,
    val lastTablePlaySeqLen: Int,
    val lastTablePlayCanonical: Int?,
    val bombCount: Int,
    val landlordPlayCount: Int,
    val farmerPlayCount: Int,
    val playedHistoryIds: List<Int>,
    val effectId: Long,
    val effectTitle: String?,
    val effectSubtitle: String?,
    val effectStyle: EffectStyle?,
    val soundEventId: Long,
    val soundEvent: String?,
    val settlement: LanSettlementSnapshot?
)

sealed interface LanMessage {
    // Client -> Host
    data class Hello(
        val playerName: String,
        val beans: Int,
        val protocolVersion: Int = LanConstants.PROTOCOL_VERSION
    ) : LanMessage

    data class ActionBid(val score: Int) : LanMessage
    data class ActionDouble(val multiplier: Int) : LanMessage
    data class ActionPlay(val cardIds: List<Int>) : LanMessage
    data object ActionPass : LanMessage
    data class Ping(val ts: Long) : LanMessage
    data object Leave : LanMessage

    // Host -> Client
    data class Welcome(
        val assignedSeat: Int,
        val roomName: String,
        val roomTierId: String,
        val hostName: String
    ) : LanMessage

    data class ErrorMsg(val message: String) : LanMessage
    data class LobbySync(val lobby: LanLobbyState) : LanMessage
    data class StateSync(val snapshot: LanGameSnapshot) : LanMessage
    data class Pong(val ts: Long) : LanMessage
    data class RoomClosed(val reason: String) : LanMessage
}

/**
 * Pure Kotlin single-line NDJSON codec for LAN discovery probes, room beacons, and game messages.
 */
object LanJsonCodec {

    fun encodeDiscoverProbe(): String {
        val sb = StringBuilder(64)
        sb.append('{')
        appendStringField(sb, "proto", LanConstants.DISCOVERY_PROTO); sb.append(',')
        appendStringField(sb, "kind", "DISCOVER")
        sb.append('}')
        return sb.toString()
    }

    fun isDiscoverProbe(json: String): Boolean {
        val map = parseObjectOrNull(json) ?: return false
        return map["proto"] == LanConstants.DISCOVERY_PROTO && map["kind"] == "DISCOVER"
    }

    fun encodeBeacon(beacon: LanRoomBeacon): String {
        val sb = StringBuilder(192)
        sb.append('{')
        appendStringField(sb, "proto", LanConstants.DISCOVERY_PROTO); sb.append(',')
        appendStringField(sb, "kind", "ANNOUNCE"); sb.append(',')
        appendStringField(sb, "roomId", beacon.roomId); sb.append(',')
        appendStringField(sb, "roomName", beacon.roomName); sb.append(',')
        appendStringField(sb, "hostName", beacon.hostName); sb.append(',')
        appendStringField(sb, "hostIp", beacon.hostIp); sb.append(',')
        appendLongField(sb, "tcpPort", beacon.tcpPort.toLong()); sb.append(',')
        appendStringField(sb, "roomTierId", beacon.roomTierId); sb.append(',')
        appendLongField(sb, "humanCount", beacon.humanCount.toLong()); sb.append(',')
        appendLongField(sb, "maxHumans", beacon.maxHumans.toLong())
        sb.append('}')
        return sb.toString()
    }

    fun decodeBeacon(json: String, senderIp: String, nowMs: Long): LanRoomBeacon? {
        return runCatching {
            val map = parseObjectOrNull(json) ?: return null
            if (map["proto"] != LanConstants.DISCOVERY_PROTO) return null
            if (map["kind"] != "ANNOUNCE") return null
            val rawHostIp = (map["hostIp"] as? String)?.trim().orEmpty()
            val resolvedIp = if (rawHostIp.isNotBlank() && rawHostIp != "0.0.0.0") rawHostIp else senderIp
            LanRoomBeacon(
                roomId = requireString(map, "roomId"),
                roomName = requireString(map, "roomName"),
                hostName = requireString(map, "hostName"),
                hostIp = resolvedIp,
                tcpPort = requireInt(map, "tcpPort"),
                roomTierId = requireString(map, "roomTierId"),
                humanCount = requireInt(map, "humanCount"),
                maxHumans = optInt(map, "maxHumans") ?: 3,
                lastSeenMs = nowMs
            )
        }.getOrNull()
    }

    fun encodeMessage(msg: LanMessage): String {
        val sb = StringBuilder(256)
        sb.append('{')
        when (msg) {
            is LanMessage.Hello -> {
                appendStringField(sb, "type", "HELLO"); sb.append(',')
                appendStringField(sb, "playerName", msg.playerName); sb.append(',')
                appendLongField(sb, "beans", msg.beans.toLong()); sb.append(',')
                appendLongField(sb, "protocolVersion", msg.protocolVersion.toLong())
            }
            is LanMessage.ActionBid -> {
                appendStringField(sb, "type", "BID"); sb.append(',')
                appendLongField(sb, "score", msg.score.toLong())
            }
            is LanMessage.ActionDouble -> {
                appendStringField(sb, "type", "DOUBLE"); sb.append(',')
                appendLongField(sb, "multiplier", msg.multiplier.toLong())
            }
            is LanMessage.ActionPlay -> {
                appendStringField(sb, "type", "PLAY"); sb.append(',')
                sb.append("\"cardIds\":"); appendIntArray(sb, msg.cardIds)
            }
            LanMessage.ActionPass -> {
                appendStringField(sb, "type", "PASS")
            }
            is LanMessage.Ping -> {
                appendStringField(sb, "type", "PING"); sb.append(',')
                appendLongField(sb, "ts", msg.ts)
            }
            LanMessage.Leave -> {
                appendStringField(sb, "type", "LEAVE")
            }
            is LanMessage.Welcome -> {
                appendStringField(sb, "type", "WELCOME"); sb.append(',')
                appendLongField(sb, "assignedSeat", msg.assignedSeat.toLong()); sb.append(',')
                appendStringField(sb, "roomName", msg.roomName); sb.append(',')
                appendStringField(sb, "roomTierId", msg.roomTierId); sb.append(',')
                appendStringField(sb, "hostName", msg.hostName)
            }
            is LanMessage.ErrorMsg -> {
                appendStringField(sb, "type", "ERROR"); sb.append(',')
                appendStringField(sb, "message", msg.message)
            }
            is LanMessage.LobbySync -> {
                appendStringField(sb, "type", "LOBBY_SYNC"); sb.append(',')
                sb.append("\"lobby\":"); appendLobbyState(sb, msg.lobby)
            }
            is LanMessage.StateSync -> {
                appendStringField(sb, "type", "STATE_SYNC"); sb.append(',')
                sb.append("\"snapshot\":"); appendGameSnapshot(sb, msg.snapshot)
            }
            is LanMessage.Pong -> {
                appendStringField(sb, "type", "PONG"); sb.append(',')
                appendLongField(sb, "ts", msg.ts)
            }
            is LanMessage.RoomClosed -> {
                appendStringField(sb, "type", "ROOM_CLOSED"); sb.append(',')
                appendStringField(sb, "reason", msg.reason)
            }
        }
        sb.append('}')
        return sb.toString()
    }

    fun decodeMessage(line: String): LanMessage? {
        return runCatching {
            val map = parseObjectOrNull(line) ?: return null
            when (map["type"] as? String) {
                "HELLO" -> LanMessage.Hello(
                    playerName = requireString(map, "playerName"),
                    beans = requireInt(map, "beans"),
                    protocolVersion = optInt(map, "protocolVersion") ?: LanConstants.PROTOCOL_VERSION
                )
                "BID" -> LanMessage.ActionBid(score = requireInt(map, "score"))
                "DOUBLE" -> LanMessage.ActionDouble(multiplier = requireInt(map, "multiplier"))
                "PLAY" -> LanMessage.ActionPlay(cardIds = requireIntList(map, "cardIds"))
                "PASS" -> LanMessage.ActionPass
                "PING" -> LanMessage.Ping(ts = requireLong(map, "ts"))
                "LEAVE" -> LanMessage.Leave
                "WELCOME" -> LanMessage.Welcome(
                    assignedSeat = requireInt(map, "assignedSeat"),
                    roomName = requireString(map, "roomName"),
                    roomTierId = requireString(map, "roomTierId"),
                    hostName = requireString(map, "hostName")
                )
                "ERROR" -> LanMessage.ErrorMsg(message = requireString(map, "message"))
                "LOBBY_SYNC" -> LanMessage.LobbySync(
                    lobby = parseLobbyState(requireMap(map, "lobby"))
                )
                "STATE_SYNC" -> LanMessage.StateSync(
                    snapshot = parseGameSnapshot(requireMap(map, "snapshot"))
                )
                "PONG" -> LanMessage.Pong(ts = requireLong(map, "ts"))
                "ROOM_CLOSED" -> LanMessage.RoomClosed(reason = requireString(map, "reason"))
                else -> null
            }
        }.getOrNull()
    }

    private fun appendLobbyState(sb: StringBuilder, lobby: LanLobbyState) {
        sb.append('{')
        appendStringField(sb, "roomId", lobby.roomId); sb.append(',')
        appendStringField(sb, "roomName", lobby.roomName); sb.append(',')
        appendStringField(sb, "roomTierId", lobby.roomTierId); sb.append(',')
        appendStringField(sb, "hostIp", lobby.hostIp); sb.append(',')
        appendLongField(sb, "tcpPort", lobby.tcpPort.toLong()); sb.append(',')
        appendBooleanField(sb, "inMatch", lobby.inMatch); sb.append(',')
        sb.append("\"seats\":[")
        lobby.seats.forEachIndexed { idx, seat ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            appendLongField(sb, "canonicalSeat", seat.canonicalSeat.toLong()); sb.append(',')
            appendStringField(sb, "name", seat.name); sb.append(',')
            appendBooleanField(sb, "isHost", seat.isHost); sb.append(',')
            appendBooleanField(sb, "isHuman", seat.isHuman); sb.append(',')
            appendBooleanField(sb, "connected", seat.connected); sb.append(',')
            appendLongField(sb, "beans", seat.beans.toLong())
            sb.append('}')
        }
        sb.append("]}")
    }

    private fun parseLobbyState(map: Map<*, *>): LanLobbyState {
        val seatsList = (map["seats"] as? List<*>) ?: throw IllegalArgumentException("Missing seats")
        val seats = seatsList.map { item ->
            val s = item as? Map<*, *> ?: throw IllegalArgumentException("Invalid seat")
            LanLobbySeat(
                canonicalSeat = requireInt(s, "canonicalSeat"),
                name = requireString(s, "name"),
                isHost = requireBoolean(s, "isHost"),
                isHuman = requireBoolean(s, "isHuman"),
                connected = requireBoolean(s, "connected"),
                beans = requireInt(s, "beans")
            )
        }
        return LanLobbyState(
            roomId = requireString(map, "roomId"),
            roomName = requireString(map, "roomName"),
            roomTierId = requireString(map, "roomTierId"),
            hostIp = requireString(map, "hostIp"),
            tcpPort = requireInt(map, "tcpPort"),
            seats = seats,
            inMatch = requireBoolean(map, "inMatch")
        )
    }

    private fun appendGameSnapshot(sb: StringBuilder, snap: LanGameSnapshot) {
        sb.append('{')
        appendLongField(sb, "roundId", snap.roundId); sb.append(',')
        appendLongField(sb, "seq", snap.seq); sb.append(',')
        appendStringField(sb, "roomTierId", snap.roomTierId); sb.append(',')
        appendStringField(sb, "phase", snap.phase.name); sb.append(',')
        sb.append("\"seats\":[")
        snap.seats.forEachIndexed { idx, s ->
            if (idx > 0) sb.append(',')
            appendSeatSnapshot(sb, s)
        }
        sb.append("],")
        sb.append("\"bottomCardIds\":"); appendIntArray(sb, snap.bottomCardIds); sb.append(',')
        appendBooleanField(sb, "bottomCardsRevealed", snap.bottomCardsRevealed); sb.append(',')
        appendLongField(sb, "currentTurnCanonical", snap.currentTurnCanonical.toLong()); sb.append(',')
        appendNullableIntField(sb, "landlordCanonical", snap.landlordCanonical); sb.append(',')
        appendLongField(sb, "highestBid", snap.highestBid.toLong()); sb.append(',')
        appendNullableIntField(sb, "highestBidderCanonical", snap.highestBidderCanonical); sb.append(',')
        appendLongField(sb, "bidCount", snap.bidCount.toLong()); sb.append(',')
        sb.append("\"doubledCanonicals\":"); appendIntArray(sb, snap.doubledCanonicals); sb.append(',')
        sb.append("\"lastTablePlayCardIds\":"); appendIntArray(sb, snap.lastTablePlayCardIds); sb.append(',')
        appendNullableStringField(sb, "lastTablePlayType", snap.lastTablePlayType?.name); sb.append(',')
        appendNullableIntField(sb, "lastTablePlayMainRank", snap.lastTablePlayMainRank); sb.append(',')
        appendLongField(sb, "lastTablePlaySeqLen", snap.lastTablePlaySeqLen.toLong()); sb.append(',')
        appendNullableIntField(sb, "lastTablePlayCanonical", snap.lastTablePlayCanonical); sb.append(',')
        appendLongField(sb, "bombCount", snap.bombCount.toLong()); sb.append(',')
        appendLongField(sb, "landlordPlayCount", snap.landlordPlayCount.toLong()); sb.append(',')
        appendLongField(sb, "farmerPlayCount", snap.farmerPlayCount.toLong()); sb.append(',')
        sb.append("\"playedHistoryIds\":"); appendIntArray(sb, snap.playedHistoryIds); sb.append(',')
        appendLongField(sb, "effectId", snap.effectId); sb.append(',')
        appendNullableStringField(sb, "effectTitle", snap.effectTitle); sb.append(',')
        appendNullableStringField(sb, "effectSubtitle", snap.effectSubtitle); sb.append(',')
        appendNullableStringField(sb, "effectStyle", snap.effectStyle?.name); sb.append(',')
        appendLongField(sb, "soundEventId", snap.soundEventId); sb.append(',')
        appendNullableStringField(sb, "soundEvent", snap.soundEvent); sb.append(',')
        sb.append("\"settlement\":")
        val st = snap.settlement
        if (st == null) {
            sb.append("null")
        } else {
            appendSettlement(sb, st)
        }
        sb.append('}')
    }

    private fun parseGameSnapshot(map: Map<*, *>): LanGameSnapshot {
        val seatsRaw = map["seats"] as? List<*> ?: throw IllegalArgumentException("Missing seats")
        val seats = seatsRaw.map { parseSeatSnapshot(it as? Map<*, *> ?: error("Invalid seat")) }
        val settlementRaw = map["settlement"]
        val settlement = if (settlementRaw is Map<*, *>) parseSettlement(settlementRaw) else null

        return LanGameSnapshot(
            roundId = requireLong(map, "roundId"),
            seq = requireLong(map, "seq"),
            roomTierId = requireString(map, "roomTierId"),
            phase = GamePhase.valueOf(requireString(map, "phase")),
            seats = seats,
            bottomCardIds = requireIntList(map, "bottomCardIds"),
            bottomCardsRevealed = requireBoolean(map, "bottomCardsRevealed"),
            currentTurnCanonical = requireInt(map, "currentTurnCanonical"),
            landlordCanonical = optInt(map, "landlordCanonical"),
            highestBid = requireInt(map, "highestBid"),
            highestBidderCanonical = optInt(map, "highestBidderCanonical"),
            bidCount = requireInt(map, "bidCount"),
            doubledCanonicals = requireIntList(map, "doubledCanonicals"),
            lastTablePlayCardIds = requireIntList(map, "lastTablePlayCardIds"),
            lastTablePlayType = optString(map, "lastTablePlayType")?.let { HandType.valueOf(it) },
            lastTablePlayMainRank = optInt(map, "lastTablePlayMainRank"),
            lastTablePlaySeqLen = requireInt(map, "lastTablePlaySeqLen"),
            lastTablePlayCanonical = optInt(map, "lastTablePlayCanonical"),
            bombCount = requireInt(map, "bombCount"),
            landlordPlayCount = requireInt(map, "landlordPlayCount"),
            farmerPlayCount = requireInt(map, "farmerPlayCount"),
            playedHistoryIds = requireIntList(map, "playedHistoryIds"),
            effectId = requireLong(map, "effectId"),
            effectTitle = optString(map, "effectTitle"),
            effectSubtitle = optString(map, "effectSubtitle"),
            effectStyle = optString(map, "effectStyle")?.let { EffectStyle.valueOf(it) },
            soundEventId = requireLong(map, "soundEventId"),
            soundEvent = optString(map, "soundEvent"),
            settlement = settlement
        )
    }

    private fun appendSeatSnapshot(sb: StringBuilder, s: LanSeatSnapshot) {
        sb.append('{')
        appendLongField(sb, "canonicalSeat", s.canonicalSeat.toLong()); sb.append(',')
        appendStringField(sb, "name", s.name); sb.append(',')
        appendBooleanField(sb, "isHuman", s.isHuman); sb.append(',')
        appendBooleanField(sb, "connected", s.connected); sb.append(',')
        appendStringField(sb, "role", s.role.name); sb.append(',')
        appendLongField(sb, "cardCount", s.cardCount.toLong()); sb.append(',')
        sb.append("\"cardIds\":"); appendIntArray(sb, s.cardIds); sb.append(',')
        sb.append("\"lastPlayedCardIds\":"); appendIntArray(sb, s.lastPlayedCardIds); sb.append(',')
        appendNullableStringField(sb, "lastPlayedType", s.lastPlayedType?.name); sb.append(',')
        appendNullableIntField(sb, "lastPlayedMainRank", s.lastPlayedMainRank); sb.append(',')
        appendLongField(sb, "lastPlayedSeqLen", s.lastPlayedSeqLen.toLong()); sb.append(',')
        appendNullableStringField(sb, "statusBubble", s.statusBubble); sb.append(',')
        appendLongField(sb, "doubleMultiplier", s.doubleMultiplier.toLong()); sb.append(',')
        appendLongField(sb, "beans", s.beans.toLong()); sb.append(',')
        appendBooleanField(sb, "isAlarming", s.isAlarming)
        sb.append('}')
    }

    private fun parseSeatSnapshot(map: Map<*, *>): LanSeatSnapshot = LanSeatSnapshot(
        canonicalSeat = requireInt(map, "canonicalSeat"),
        name = requireString(map, "name"),
        isHuman = requireBoolean(map, "isHuman"),
        connected = requireBoolean(map, "connected"),
        role = Role.valueOf(requireString(map, "role")),
        cardCount = requireInt(map, "cardCount"),
        cardIds = requireIntList(map, "cardIds"),
        lastPlayedCardIds = requireIntList(map, "lastPlayedCardIds"),
        lastPlayedType = optString(map, "lastPlayedType")?.let { HandType.valueOf(it) },
        lastPlayedMainRank = optInt(map, "lastPlayedMainRank"),
        lastPlayedSeqLen = requireInt(map, "lastPlayedSeqLen"),
        statusBubble = optString(map, "statusBubble"),
        doubleMultiplier = requireInt(map, "doubleMultiplier"),
        beans = requireInt(map, "beans"),
        isAlarming = requireBoolean(map, "isAlarming")
    )

    private fun appendSettlement(sb: StringBuilder, st: LanSettlementSnapshot) {
        sb.append('{')
        appendLongField(sb, "roundId", st.roundId); sb.append(',')
        appendBooleanField(sb, "landlordWon", st.landlordWon); sb.append(',')
        appendLongField(sb, "landlordCanonicalSeat", st.landlordCanonicalSeat.toLong()); sb.append(',')
        appendLongField(sb, "baseBid", st.baseBid.toLong()); sb.append(',')
        appendLongField(sb, "baseAnte", st.baseAnte.toLong()); sb.append(',')
        appendLongField(sb, "bombCount", st.bombCount.toLong()); sb.append(',')
        appendBooleanField(sb, "isSpring", st.isSpring); sb.append(',')
        appendBooleanField(sb, "isAntiSpring", st.isAntiSpring); sb.append(',')
        appendLongField(sb, "commonMultiplier", st.commonMultiplier.toLong()); sb.append(',')
        sb.append("\"seats\":[")
        st.seats.forEachIndexed { idx, seat ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            appendLongField(sb, "canonicalSeat", seat.canonicalSeat.toLong()); sb.append(',')
            appendStringField(sb, "name", seat.name); sb.append(',')
            appendStringField(sb, "role", seat.role.name); sb.append(',')
            appendLongField(sb, "doubleMultiplier", seat.doubleMultiplier.toLong()); sb.append(',')
            appendLongField(sb, "beanDelta", seat.beanDelta.toLong()); sb.append(',')
            sb.append("\"remainingCardIds\":"); appendIntArray(sb, seat.remainingCardIds)
            sb.append('}')
        }
        sb.append("]}")
    }

    private fun parseSettlement(map: Map<*, *>): LanSettlementSnapshot {
        val seatsRaw = map["seats"] as? List<*> ?: throw IllegalArgumentException("Missing settlement seats")
        val seats = seatsRaw.map { item ->
            val s = item as? Map<*, *> ?: throw IllegalArgumentException("Invalid settlement seat")
            LanSeatSettlementSnapshot(
                canonicalSeat = requireInt(s, "canonicalSeat"),
                name = requireString(s, "name"),
                role = Role.valueOf(requireString(s, "role")),
                doubleMultiplier = requireInt(s, "doubleMultiplier"),
                beanDelta = requireInt(s, "beanDelta"),
                remainingCardIds = requireIntList(s, "remainingCardIds")
            )
        }
        return LanSettlementSnapshot(
            roundId = requireLong(map, "roundId"),
            landlordWon = requireBoolean(map, "landlordWon"),
            landlordCanonicalSeat = requireInt(map, "landlordCanonicalSeat"),
            baseBid = requireInt(map, "baseBid"),
            baseAnte = requireInt(map, "baseAnte"),
            bombCount = requireInt(map, "bombCount"),
            isSpring = requireBoolean(map, "isSpring"),
            isAntiSpring = requireBoolean(map, "isAntiSpring"),
            commonMultiplier = requireInt(map, "commonMultiplier"),
            seats = seats
        )
    }

    private fun appendIntArray(sb: StringBuilder, values: List<Int>) {
        sb.append('[')
        values.forEachIndexed { idx, v ->
            if (idx > 0) sb.append(',')
            sb.append(v)
        }
        sb.append(']')
    }

    private fun appendStringField(sb: StringBuilder, key: String, value: String) {
        appendJsonString(sb, key); sb.append(':'); appendJsonString(sb, value)
    }

    private fun appendNullableStringField(sb: StringBuilder, key: String, value: String?) {
        appendJsonString(sb, key); sb.append(':')
        if (value == null) sb.append("null") else appendJsonString(sb, value)
    }

    private fun appendLongField(sb: StringBuilder, key: String, value: Long) {
        appendJsonString(sb, key); sb.append(':'); sb.append(value)
    }

    private fun appendNullableIntField(sb: StringBuilder, key: String, value: Int?) {
        appendJsonString(sb, key); sb.append(':')
        if (value == null) sb.append("null") else sb.append(value)
    }

    private fun appendBooleanField(sb: StringBuilder, key: String, value: Boolean) {
        appendJsonString(sb, key); sb.append(':'); sb.append(if (value) "true" else "false")
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private fun parseObjectOrNull(src: String): Map<*, *>? {
        val trimmed = src.trim()
        if (trimmed.isEmpty() || trimmed.length > 512_000) return null
        return runCatching {
            JsonParser(trimmed).parse() as? Map<*, *>
        }.getOrNull()
    }

    private fun requireMap(map: Map<*, *>, key: String): Map<*, *> =
        map[key] as? Map<*, *> ?: throw IllegalArgumentException("Expected object for $key")

    private fun requireString(map: Map<*, *>, key: String): String =
        map[key] as? String ?: throw IllegalArgumentException("Expected string for $key")

    private fun optString(map: Map<*, *>, key: String): String? =
        map[key] as? String

    private fun requireBoolean(map: Map<*, *>, key: String): Boolean =
        map[key] as? Boolean ?: throw IllegalArgumentException("Expected boolean for $key")

    private fun requireLong(map: Map<*, *>, key: String): Long =
        map[key] as? Long ?: throw IllegalArgumentException("Expected long for $key")

    private fun requireInt(map: Map<*, *>, key: String): Int {
        val value = requireLong(map, key)
        if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) {
            throw IllegalArgumentException("Int overflow for $key")
        }
        return value.toInt()
    }

    private fun optInt(map: Map<*, *>, key: String): Int? {
        val raw = map[key] ?: return null
        val value = raw as? Long ?: throw IllegalArgumentException("Expected int or null for $key")
        return value.toInt()
    }

    private fun requireIntList(map: Map<*, *>, key: String): List<Int> {
        val raw = map[key] as? List<*> ?: throw IllegalArgumentException("Expected array for $key")
        return raw.map { item ->
            (item as? Long)?.toInt() ?: throw IllegalArgumentException("Expected int element in $key")
        }
    }

    private class JsonParser(private val src: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (pos != src.length) throw IllegalArgumentException("Trailing chars at $pos")
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected EOF")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseLong()
                else -> throw IllegalArgumentException("Unexpected char '${src[pos]}' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) throw IllegalArgumentException("Short unicode escape")
                            val code = src.substring(pos, pos + 4).toIntOrNull(16)
                                ?: throw IllegalArgumentException("Invalid unicode escape")
                            pos += 4
                            sb.append(code.toChar())
                        }
                        else -> throw IllegalArgumentException("Invalid escape \\$esc")
                    }
                } else if (ch.code < 0x20) {
                    throw IllegalArgumentException("Unescaped control char")
                } else {
                    sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLong(): Long {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length || !src[pos].isDigit()) throw IllegalArgumentException("Invalid number")
            if (src[pos] == '0') {
                pos++
            } else {
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E')) {
                throw IllegalArgumentException("Non-integer number")
            }
            return src.substring(start, pos).toLongOrNull()
                ?: throw IllegalArgumentException("Long overflow")
        }

        private fun <T> parseLiteral(literal: String, value: T): T {
            if (!src.startsWith(literal, startIndex = pos)) {
                throw IllegalArgumentException("Expected $literal at $pos")
            }
            pos += literal.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun expect(ch: Char) {
            if (pos >= src.length || src[pos] != ch) {
                throw IllegalArgumentException("Expected '$ch' at $pos")
            }
            pos++
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'
    }
}
