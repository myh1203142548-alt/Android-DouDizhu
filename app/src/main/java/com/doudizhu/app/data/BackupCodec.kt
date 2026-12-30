package com.doudizhu.app.data

import com.doudizhu.app.engine.HandType
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.GamePhase
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class MatchRecord(
    val id: String,
    val timestampMs: Long,
    val roomTierId: String,
    val wasLandlord: Boolean,
    val won: Boolean,
    val baseBid: Int,
    val bombCount: Int,
    val isSpring: Boolean,
    val isAntiSpring: Boolean,
    val humanDouble: Int,
    val beanDelta: Int,
    val beansAfter: Int
)

data class BackupSnapshot(
    val schemaVersion: Int = BackupCodec.CURRENT_SCHEMA_VERSION,
    val appId: String = BackupCodec.APP_ID,
    val exportedAtMs: Long,
    val stats: PlayerStats,
    val settings: GameSettings,
    val matchHistory: List<MatchRecord>,
    val savedMatch: SavedMatchSnapshot? = null
)

sealed interface BackupParseResult {
    data class Success(val snapshot: BackupSnapshot) : BackupParseResult
    data class Error(val message: String) : BackupParseResult
}

/**
 * Pure Kotlin backup codec supporting canonical JSON files and compressed DDZ1: transfer codes
 * with SHA-256 integrity checks. Avoids org.json / java.util.Base64 / java.time for full
 * Android API 24+ and JVM unit test compatibility.
 */
object BackupCodec {
    const val CURRENT_SCHEMA_VERSION = 1
    const val APP_ID = "com.doudizhu.app"
    const val FORMAT_TAG = "doudizhu_backup"
    const val TRANSFER_PREFIX = "DDZ1:"
    const val MAX_DECOMPRESSED_BYTES = 2 * 1024 * 1024
    const val MAX_HISTORY_RECORDS = 100

    private const val BASE64_URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val base64DecodeTable: IntArray = IntArray(128) { -1 }.apply {
        for (i in BASE64_URL_ALPHABET.indices) {
            this[BASE64_URL_ALPHABET[i].code] = i
        }
    }

    fun encodeMatchHistoryJson(records: List<MatchRecord>): String {
        val sb = StringBuilder()
        appendMatchHistoryArray(sb, records.take(MAX_HISTORY_RECORDS))
        return sb.toString()
    }

    fun decodeMatchHistoryJson(json: String): List<MatchRecord> {
        return runCatching {
            val parsed = JsonParser(json).parse()
            val arr = parsed as? List<*> ?: return emptyList()
            arr.take(MAX_HISTORY_RECORDS).mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                runCatching { parseMatchRecord(map) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun encodeSavedMatchJson(savedMatch: SavedMatchSnapshot): String {
        val clean = SavedMatchValidator.sanitize(savedMatch)
            ?: throw IllegalArgumentException("Invalid saved match state")
        val sb = StringBuilder(512)
        appendSavedMatchObject(sb, clean)
        return sb.toString()
    }

    fun decodeSavedMatchJson(rawJson: String): SavedMatchSnapshot? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_DECOMPRESSED_BYTES) return null
        return runCatching {
            val map = JsonParser(trimmed).parse() as? Map<*, *> ?: return null
            val parsed = parseSavedMatchObject(map)
            SavedMatchValidator.sanitize(parsed)
        }.getOrNull()
    }

    fun encodeToJson(snapshot: BackupSnapshot): String {
        val sanitized = sanitizeSnapshot(snapshot)
        val dataJson = buildPayloadJson(sanitized)
        val checksum = sha256Hex(dataJson.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(dataJson.length + 140)
        sb.append('{')
        appendStringField(sb, "format", FORMAT_TAG); sb.append(',')
        appendLongField(sb, "schemaVersion", sanitized.schemaVersion.toLong()); sb.append(',')
        appendStringField(sb, "checksum", checksum); sb.append(',')
        sb.append("\"data\":").append(dataJson)
        sb.append('}')
        return sb.toString()
    }

    fun decodeFromJson(rawJson: String): BackupParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return BackupParseResult.Error("存档内容为空")
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_DECOMPRESSED_BYTES) {
            return BackupParseResult.Error("存档文件过大，已拒绝加载")
        }

        val root = try {
            JsonParser(trimmed).parse() as? Map<*, *>
                ?: return BackupParseResult.Error("存档格式无效，顶层必须是 JSON 对象")
        } catch (_: IllegalArgumentException) {
            return BackupParseResult.Error("存档 JSON 解析失败，文件可能已损坏")
        }

        val format = root["format"] as? String
        if (format != FORMAT_TAG) {
            return BackupParseResult.Error("不是有效的单机斗地主存档文件")
        }

        val schemaVersionLong = (root["schemaVersion"] as? Long)
            ?: return BackupParseResult.Error("缺少存档版本号")
        if (schemaVersionLong > CURRENT_SCHEMA_VERSION) {
            return BackupParseResult.Error("存档版本过高，请升级游戏后再导入")
        }
        if (schemaVersionLong < 1) {
            return BackupParseResult.Error("不支持的存档版本")
        }

        val checksum = (root["checksum"] as? String)?.lowercase()
        if (checksum.isNullOrBlank()) {
            return BackupParseResult.Error("存档缺少校验码")
        }

        val dataMap = root["data"] as? Map<*, *>
            ?: return BackupParseResult.Error("存档缺少数据体")

        val rawSnapshot = try {
            parsePayloadSnapshot(dataMap)
        } catch (_: IllegalArgumentException) {
            return BackupParseResult.Error("存档字段格式错误，文件可能已损坏")
        }

        val canonicalData = buildPayloadJson(rawSnapshot)
        val computedChecksum = sha256Hex(canonicalData.toByteArray(Charsets.UTF_8))
        if (computedChecksum != checksum) {
            return BackupParseResult.Error("存档校验失败，文件可能已损坏或被篡改")
        }

        if (rawSnapshot.schemaVersion > CURRENT_SCHEMA_VERSION) {
            return BackupParseResult.Error("存档版本过高，请升级游戏后再导入")
        }
        if (rawSnapshot.schemaVersion < 1) {
            return BackupParseResult.Error("不支持的存档版本")
        }

        return BackupParseResult.Success(sanitizeSnapshot(rawSnapshot))
    }

    fun encodeToTransferCode(snapshot: BackupSnapshot): String {
        val json = encodeToJson(snapshot)
        val compressed = gzipCompress(json.toByteArray(Charsets.UTF_8))
        return TRANSFER_PREFIX + base64UrlEncode(compressed)
    }

    fun decodeFromTransferCode(rawCode: String): BackupParseResult {
        val compact = rawCode.filterNot { it.isWhitespace() }
        if (compact.isEmpty()) {
            return BackupParseResult.Error("存档码为空")
        }
        if (!compact.startsWith(TRANSFER_PREFIX, ignoreCase = true)) {
            return BackupParseResult.Error("存档码必须以 $TRANSFER_PREFIX 开头")
        }
        val payload = compact.substring(TRANSFER_PREFIX.length)
        if (payload.isEmpty()) {
            return BackupParseResult.Error("存档码内容不完整")
        }

        val compressedBytes = base64UrlDecode(payload)
            ?: return BackupParseResult.Error("存档码包含非法字符，请重新完整复制")

        val jsonBytes = try {
            gzipDecompress(compressedBytes, MAX_DECOMPRESSED_BYTES)
        } catch (_: IllegalArgumentException) {
            return BackupParseResult.Error("存档码解压失败或超出大小限制，可能已损坏")
        } catch (_: Exception) {
            return BackupParseResult.Error("存档码已损坏或被截断，请重新完整复制")
        }

        val jsonText = jsonBytes.toString(Charsets.UTF_8)
        return decodeFromJson(jsonText)
    }

    fun decodeAny(rawInput: String): BackupParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return BackupParseResult.Error("存档内容为空")
        }
        return when {
            trimmed.startsWith(TRANSFER_PREFIX, ignoreCase = true) -> decodeFromTransferCode(trimmed)
            trimmed.startsWith("{") -> decodeFromJson(trimmed)
            else -> BackupParseResult.Error(
                "无法识别的存档格式，请确认是本游戏的 .json 存档文件或 $TRANSFER_PREFIX 存档码"
            )
        }
    }

    private fun sanitizeSnapshot(snapshot: BackupSnapshot): BackupSnapshot {
        val s = snapshot.stats
        val cleanStats = PlayerStats(
            beans = s.beans.coerceAtLeast(0),
            totalGames = s.totalGames.coerceAtLeast(0),
            totalWins = s.totalWins.coerceAtLeast(0).coerceAtMost(s.totalGames.coerceAtLeast(0)),
            landlordGames = s.landlordGames.coerceAtLeast(0),
            landlordWins = s.landlordWins.coerceAtLeast(0).coerceAtMost(s.landlordGames.coerceAtLeast(0)),
            farmerGames = s.farmerGames.coerceAtLeast(0),
            farmerWins = s.farmerWins.coerceAtLeast(0).coerceAtMost(s.farmerGames.coerceAtLeast(0)),
            currentStreak = s.currentStreak.coerceAtLeast(0),
            bestStreak = maxOf(s.bestStreak.coerceAtLeast(0), s.currentStreak.coerceAtLeast(0)),
            totalBombs = s.totalBombs.coerceAtLeast(0),
            totalSprings = s.totalSprings.coerceAtLeast(0)
        )
        val cleanSettings = snapshot.settings.copy(
            selectedRoomId = RoomTier.fromId(snapshot.settings.selectedRoomId).id
        )
        val cleanHistory = snapshot.matchHistory
            .take(MAX_HISTORY_RECORDS)
            .map { rec ->
                rec.copy(
                    roomTierId = RoomTier.fromId(rec.roomTierId).id,
                    baseBid = rec.baseBid.coerceIn(1, 3),
                    bombCount = rec.bombCount.coerceAtLeast(0),
                    humanDouble = if (rec.humanDouble in listOf(1, 2, 4)) rec.humanDouble else 1,
                    beansAfter = rec.beansAfter.coerceAtLeast(0)
                )
            }
        return BackupSnapshot(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            appId = APP_ID,
            exportedAtMs = snapshot.exportedAtMs.coerceAtLeast(0L),
            stats = cleanStats,
            settings = cleanSettings,
            matchHistory = cleanHistory,
            savedMatch = snapshot.savedMatch?.let { SavedMatchValidator.sanitize(it) }
        )
    }

    private fun buildPayloadJson(snapshot: BackupSnapshot): String {
        val sb = StringBuilder(256 + snapshot.matchHistory.size * 140)
        sb.append('{')
        appendLongField(sb, "schemaVersion", snapshot.schemaVersion.toLong()); sb.append(',')
        appendStringField(sb, "appId", snapshot.appId); sb.append(',')
        appendLongField(sb, "exportedAtMs", snapshot.exportedAtMs); sb.append(',')

        sb.append("\"stats\":{")
        val st = snapshot.stats
        appendLongField(sb, "beans", st.beans.toLong()); sb.append(',')
        appendLongField(sb, "totalGames", st.totalGames.toLong()); sb.append(',')
        appendLongField(sb, "totalWins", st.totalWins.toLong()); sb.append(',')
        appendLongField(sb, "landlordGames", st.landlordGames.toLong()); sb.append(',')
        appendLongField(sb, "landlordWins", st.landlordWins.toLong()); sb.append(',')
        appendLongField(sb, "farmerGames", st.farmerGames.toLong()); sb.append(',')
        appendLongField(sb, "farmerWins", st.farmerWins.toLong()); sb.append(',')
        appendLongField(sb, "currentStreak", st.currentStreak.toLong()); sb.append(',')
        appendLongField(sb, "bestStreak", st.bestStreak.toLong()); sb.append(',')
        appendLongField(sb, "totalBombs", st.totalBombs.toLong()); sb.append(',')
        appendLongField(sb, "totalSprings", st.totalSprings.toLong())
        sb.append("},")

        sb.append("\"settings\":{")
        val se = snapshot.settings
        appendBooleanField(sb, "soundEnabled", se.soundEnabled); sb.append(',')
        appendBooleanField(sb, "hapticsEnabled", se.hapticsEnabled); sb.append(',')
        appendBooleanField(sb, "showCardCounterByDefault", se.showCardCounterByDefault); sb.append(',')
        appendBooleanField(sb, "fastAiSpeed", se.fastAiSpeed); sb.append(',')
        appendStringField(sb, "selectedRoomId", se.selectedRoomId)
        sb.append("},")

        sb.append("\"matchHistory\":")
        appendMatchHistoryArray(sb, snapshot.matchHistory)
        val savedMatch = snapshot.savedMatch
        if (savedMatch != null) {
            sb.append(",\"savedMatch\":")
            appendSavedMatchObject(sb, savedMatch)
        }
        sb.append('}')
        return sb.toString()
    }

    private fun appendMatchHistoryArray(sb: StringBuilder, records: List<MatchRecord>) {
        sb.append('[')
        records.forEachIndexed { idx, rec ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            appendStringField(sb, "id", rec.id); sb.append(',')
            appendLongField(sb, "timestampMs", rec.timestampMs); sb.append(',')
            appendStringField(sb, "roomTierId", rec.roomTierId); sb.append(',')
            appendBooleanField(sb, "wasLandlord", rec.wasLandlord); sb.append(',')
            appendBooleanField(sb, "won", rec.won); sb.append(',')
            appendLongField(sb, "baseBid", rec.baseBid.toLong()); sb.append(',')
            appendLongField(sb, "bombCount", rec.bombCount.toLong()); sb.append(',')
            appendBooleanField(sb, "isSpring", rec.isSpring); sb.append(',')
            appendBooleanField(sb, "isAntiSpring", rec.isAntiSpring); sb.append(',')
            appendLongField(sb, "humanDouble", rec.humanDouble.toLong()); sb.append(',')
            appendLongField(sb, "beanDelta", rec.beanDelta.toLong()); sb.append(',')
            appendLongField(sb, "beansAfter", rec.beansAfter.toLong())
            sb.append('}')
        }
        sb.append(']')
    }

    private fun parsePayloadSnapshot(data: Map<*, *>): BackupSnapshot {
        val schemaVersion = requireInt(data, "schemaVersion")
        val appId = requireString(data, "appId")
        val exportedAtMs = requireLong(data, "exportedAtMs")
        val statsMap = data["stats"] as? Map<*, *>
            ?: throw IllegalArgumentException("Missing stats")
        val settingsMap = data["settings"] as? Map<*, *>
            ?: throw IllegalArgumentException("Missing settings")
        val historyList = data["matchHistory"] as? List<*>
            ?: throw IllegalArgumentException("Missing matchHistory")

        val stats = PlayerStats(
            beans = requireInt(statsMap, "beans"),
            totalGames = requireInt(statsMap, "totalGames"),
            totalWins = requireInt(statsMap, "totalWins"),
            landlordGames = requireInt(statsMap, "landlordGames"),
            landlordWins = requireInt(statsMap, "landlordWins"),
            farmerGames = requireInt(statsMap, "farmerGames"),
            farmerWins = requireInt(statsMap, "farmerWins"),
            currentStreak = requireInt(statsMap, "currentStreak"),
            bestStreak = requireInt(statsMap, "bestStreak"),
            totalBombs = requireInt(statsMap, "totalBombs"),
            totalSprings = requireInt(statsMap, "totalSprings")
        )

        val settings = GameSettings(
            soundEnabled = requireBoolean(settingsMap, "soundEnabled"),
            hapticsEnabled = requireBoolean(settingsMap, "hapticsEnabled"),
            showCardCounterByDefault = requireBoolean(settingsMap, "showCardCounterByDefault"),
            fastAiSpeed = requireBoolean(settingsMap, "fastAiSpeed"),
            selectedRoomId = requireString(settingsMap, "selectedRoomId")
        )

        val history = historyList.map { item ->
            val recMap = item as? Map<*, *> ?: throw IllegalArgumentException("Invalid match record")
            parseMatchRecord(recMap)
        }

        val savedMatchObj = data["savedMatch"]
        val savedMatch = if (savedMatchObj != null) {
            val savedMap = savedMatchObj as? Map<*, *>
                ?: throw IllegalArgumentException("Invalid savedMatch object")
            val parsed = parseSavedMatchObject(savedMap)
            if (SavedMatchValidator.sanitize(parsed) == null) {
                throw IllegalArgumentException("Invalid savedMatch invariants")
            }
            parsed
        } else {
            null
        }

        return BackupSnapshot(
            schemaVersion = schemaVersion,
            appId = appId,
            exportedAtMs = exportedAtMs,
            stats = stats,
            settings = settings,
            matchHistory = history,
            savedMatch = savedMatch
        )
    }

    private fun parseMatchRecord(map: Map<*, *>): MatchRecord = MatchRecord(
        id = requireString(map, "id"),
        timestampMs = requireLong(map, "timestampMs"),
        roomTierId = requireString(map, "roomTierId"),
        wasLandlord = requireBoolean(map, "wasLandlord"),
        won = requireBoolean(map, "won"),
        baseBid = requireInt(map, "baseBid"),
        bombCount = requireInt(map, "bombCount"),
        isSpring = requireBoolean(map, "isSpring"),
        isAntiSpring = requireBoolean(map, "isAntiSpring"),
        humanDouble = requireInt(map, "humanDouble"),
        beanDelta = requireInt(map, "beanDelta"),
        beansAfter = requireInt(map, "beansAfter")
    )

    private fun appendSavedMatchObject(sb: StringBuilder, sm: SavedMatchSnapshot) {
        sb.append('{')
        appendLongField(sb, "savedAtMs", sm.savedAtMs); sb.append(',')
        appendStringField(sb, "roomTierId", sm.roomTierId); sb.append(',')
        appendStringField(sb, "phase", sm.phase.name); sb.append(',')

        sb.append("\"seats\":[")
        sm.seats.forEachIndexed { idx, seat ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            appendStringField(sb, "seat", seat.seat.name); sb.append(',')
            appendStringField(sb, "name", seat.name); sb.append(',')
            appendStringField(sb, "role", seat.role.name); sb.append(',')
            sb.append("\"cardIds\":"); appendIntList(sb, seat.cardIds); sb.append(',')
            sb.append("\"lastPlayedCardIds\":"); appendIntList(sb, seat.lastPlayedCardIds); sb.append(',')
            appendNullableStringField(sb, "lastPlayedType", seat.lastPlayedType?.name); sb.append(',')
            appendNullableLongField(sb, "lastPlayedMainRank", seat.lastPlayedMainRank?.toLong()); sb.append(',')
            appendLongField(sb, "lastPlayedSeqLen", seat.lastPlayedSeqLen.toLong()); sb.append(',')
            appendNullableStringField(sb, "statusBubble", seat.statusBubble); sb.append(',')
            appendLongField(sb, "doubleMultiplier", seat.doubleMultiplier.toLong()); sb.append(',')
            appendLongField(sb, "beans", seat.beans.toLong()); sb.append(',')
            appendBooleanField(sb, "isAlarming", seat.isAlarming)
            sb.append('}')
        }
        sb.append("],")

        sb.append("\"bottomCardIds\":"); appendIntList(sb, sm.bottomCardIds); sb.append(',')
        appendBooleanField(sb, "bottomCardsRevealed", sm.bottomCardsRevealed); sb.append(',')
        appendStringField(sb, "currentTurn", sm.currentTurn.name); sb.append(',')
        appendNullableStringField(sb, "landlordSeat", sm.landlordSeat?.name); sb.append(',')
        appendStringField(sb, "startingBidder", sm.startingBidder.name); sb.append(',')
        appendLongField(sb, "redealCount", sm.redealCount.toLong()); sb.append(',')
        appendLongField(sb, "highestBid", sm.highestBid.toLong()); sb.append(',')
        appendNullableStringField(sb, "highestBidder", sm.highestBidder?.name); sb.append(',')
        appendLongField(sb, "bidCount", sm.bidCount.toLong()); sb.append(',')

        sb.append("\"doubledSeats\":[")
        val orderedDoubled = listOf(Seat.BOTTOM, Seat.LEFT, Seat.RIGHT).filter { it in sm.doubledSeats }
        orderedDoubled.forEachIndexed { idx, seat ->
            if (idx > 0) sb.append(',')
            appendJsonString(sb, seat.name)
        }
        sb.append("],")

        sb.append("\"lastTablePlayCardIds\":"); appendIntList(sb, sm.lastTablePlayCardIds); sb.append(',')
        appendNullableStringField(sb, "lastTablePlayType", sm.lastTablePlayType?.name); sb.append(',')
        appendNullableLongField(sb, "lastTablePlayMainRank", sm.lastTablePlayMainRank?.toLong()); sb.append(',')
        appendLongField(sb, "lastTablePlaySeqLen", sm.lastTablePlaySeqLen.toLong()); sb.append(',')
        appendNullableStringField(sb, "lastTablePlaySeat", sm.lastTablePlaySeat?.name); sb.append(',')
        appendLongField(sb, "bombCount", sm.bombCount.toLong()); sb.append(',')
        appendLongField(sb, "landlordPlayCount", sm.landlordPlayCount.toLong()); sb.append(',')
        appendLongField(sb, "farmerPlayCount", sm.farmerPlayCount.toLong()); sb.append(',')
        sb.append("\"playedHistoryIds\":"); appendIntList(sb, sm.playedHistoryIds); sb.append(',')
        appendBooleanField(sb, "cardCounterVisible", sm.cardCounterVisible)
        sb.append('}')
    }

    private fun parseSavedMatchObject(map: Map<*, *>): SavedMatchSnapshot {
        val seatsRaw = map["seats"] as? List<*>
            ?: throw IllegalArgumentException("Expected list for seats")
        val seats = seatsRaw.map { item ->
            val sm = item as? Map<*, *> ?: throw IllegalArgumentException("Invalid seat object")
            val lastPlayedTypeName = optionalString(sm, "lastPlayedType")
            SavedSeatSnapshot(
                seat = parseEnumSafe<Seat>(requireString(sm, "seat")),
                name = requireString(sm, "name"),
                role = parseEnumSafe<Role>(requireString(sm, "role")),
                cardIds = parseIntList(sm, "cardIds"),
                lastPlayedCardIds = parseIntList(sm, "lastPlayedCardIds"),
                lastPlayedType = lastPlayedTypeName?.let { parseEnumSafe<HandType>(it) },
                lastPlayedMainRank = optionalInt(sm, "lastPlayedMainRank"),
                lastPlayedSeqLen = requireInt(sm, "lastPlayedSeqLen"),
                statusBubble = optionalString(sm, "statusBubble"),
                doubleMultiplier = requireInt(sm, "doubleMultiplier"),
                beans = requireInt(sm, "beans"),
                isAlarming = requireBoolean(sm, "isAlarming")
            )
        }

        val doubledRaw = map["doubledSeats"] as? List<*>
            ?: throw IllegalArgumentException("Expected list for doubledSeats")
        val doubledSeats = LinkedHashSet<Seat>()
        for (item in doubledRaw) {
            val name = item as? String ?: throw IllegalArgumentException("Invalid doubled seat")
            doubledSeats.add(parseEnumSafe<Seat>(name))
        }

        val lastTableTypeName = optionalString(map, "lastTablePlayType")
        val landlordSeatName = optionalString(map, "landlordSeat")
        val highestBidderName = optionalString(map, "highestBidder")
        val lastTableSeatName = optionalString(map, "lastTablePlaySeat")

        return SavedMatchSnapshot(
            savedAtMs = requireLong(map, "savedAtMs"),
            roomTierId = requireString(map, "roomTierId"),
            phase = parseEnumSafe<GamePhase>(requireString(map, "phase")),
            seats = seats,
            bottomCardIds = parseIntList(map, "bottomCardIds"),
            bottomCardsRevealed = requireBoolean(map, "bottomCardsRevealed"),
            currentTurn = parseEnumSafe<Seat>(requireString(map, "currentTurn")),
            landlordSeat = landlordSeatName?.let { parseEnumSafe<Seat>(it) },
            startingBidder = parseEnumSafe<Seat>(requireString(map, "startingBidder")),
            redealCount = requireInt(map, "redealCount"),
            highestBid = requireInt(map, "highestBid"),
            highestBidder = highestBidderName?.let { parseEnumSafe<Seat>(it) },
            bidCount = requireInt(map, "bidCount"),
            doubledSeats = doubledSeats,
            lastTablePlayCardIds = parseIntList(map, "lastTablePlayCardIds"),
            lastTablePlayType = lastTableTypeName?.let { parseEnumSafe<HandType>(it) },
            lastTablePlayMainRank = optionalInt(map, "lastTablePlayMainRank"),
            lastTablePlaySeqLen = requireInt(map, "lastTablePlaySeqLen"),
            lastTablePlaySeat = lastTableSeatName?.let { parseEnumSafe<Seat>(it) },
            bombCount = requireInt(map, "bombCount"),
            landlordPlayCount = requireInt(map, "landlordPlayCount"),
            farmerPlayCount = requireInt(map, "farmerPlayCount"),
            playedHistoryIds = parseIntList(map, "playedHistoryIds"),
            cardCounterVisible = requireBoolean(map, "cardCounterVisible")
        )
    }

    private fun appendIntList(sb: StringBuilder, list: List<Int>) {
        sb.append('[')
        list.forEachIndexed { idx, value ->
            if (idx > 0) sb.append(',')
            sb.append(value)
        }
        sb.append(']')
    }

    private fun parseIntList(map: Map<*, *>, key: String): List<Int> {
        val raw = map[key] as? List<*> ?: throw IllegalArgumentException("Expected list for $key")
        return raw.map { item ->
            val value = item as? Long ?: throw IllegalArgumentException("Expected int in $key")
            if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) {
                throw IllegalArgumentException("Int overflow in $key")
            }
            value.toInt()
        }
    }

    private fun optionalString(map: Map<*, *>, key: String): String? {
        val value = map[key] ?: return null
        return value as? String ?: throw IllegalArgumentException("Expected string or null for $key")
    }

    private fun optionalInt(map: Map<*, *>, key: String): Int? {
        val value = map[key] ?: return null
        val longVal = value as? Long ?: throw IllegalArgumentException("Expected int or null for $key")
        if (longVal < Int.MIN_VALUE || longVal > Int.MAX_VALUE) {
            throw IllegalArgumentException("Int overflow for $key")
        }
        return longVal.toInt()
    }

    private inline fun <reified T : Enum<T>> parseEnumSafe(name: String): T =
        try {
            enumValueOf<T>(name)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid enum value '$name' for ${T::class.simpleName}")
        }

    private fun appendNullableStringField(sb: StringBuilder, key: String, value: String?) {
        appendJsonString(sb, key)
        sb.append(':')
        if (value == null) sb.append("null") else appendJsonString(sb, value)
    }

    private fun appendNullableLongField(sb: StringBuilder, key: String, value: Long?) {
        appendJsonString(sb, key)
        sb.append(':')
        if (value == null) sb.append("null") else sb.append(value)
    }

    private fun requireString(map: Map<*, *>, key: String): String =
        map[key] as? String ?: throw IllegalArgumentException("Expected string for $key")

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

    private fun appendStringField(sb: StringBuilder, key: String, value: String) {
        appendJsonString(sb, key)
        sb.append(':')
        appendJsonString(sb, value)
    }

    private fun appendLongField(sb: StringBuilder, key: String, value: Long) {
        appendJsonString(sb, key)
        sb.append(':')
        sb.append(value)
    }

    private fun appendBooleanField(sb: StringBuilder, key: String, value: Boolean) {
        appendJsonString(sb, key)
        sb.append(':')
        sb.append(if (value) "true" else "false")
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
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hexChars = "0123456789abcdef"
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    private fun gzipCompress(data: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz ->
            gz.write(data)
        }
        return baos.toByteArray()
    }

    private fun gzipDecompress(data: ByteArray, maxBytes: Int): ByteArray {
        ByteArrayInputStream(data).use { bais ->
            GZIPInputStream(bais).use { gz ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = gz.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) {
                        throw IllegalArgumentException("Decompressed backup exceeds max allowed size")
                    }
                    out.write(buf, 0, read)
                }
                return out.toByteArray()
            }
        }
    }

    internal fun base64UrlEncode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder((input.size * 4 + 2) / 3)
        var i = 0
        while (i < input.size) {
            val b0 = input[i++].toInt() and 0xFF
            val hasB1 = i < input.size
            val b1 = if (hasB1) input[i++].toInt() and 0xFF else 0
            val hasB2 = i < input.size
            val b2 = if (hasB2) input[i++].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64_URL_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64_URL_ALPHABET[(triple ushr 12) and 0x3F])
            if (hasB1) out.append(BASE64_URL_ALPHABET[(triple ushr 6) and 0x3F])
            if (hasB2) out.append(BASE64_URL_ALPHABET[triple and 0x3F])
        }
        return out.toString()
    }

    internal fun base64UrlDecode(input: String): ByteArray? {
        val trimmed = input.trimEnd('=')
        if (trimmed.isEmpty()) return ByteArray(0)
        if (trimmed.length % 4 == 1) return null

        val outLen = (trimmed.length * 3) / 4
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        while (i < trimmed.length) {
            val c0 = decodeChar(trimmed[i++]) ?: return null
            val c1 = decodeChar(trimmed[i++]) ?: return null
            val hasC2 = i < trimmed.length
            val c2 = if (hasC2) decodeChar(trimmed[i++]) ?: return null else 0
            val hasC3 = i < trimmed.length
            val c3 = if (hasC3) decodeChar(trimmed[i++]) ?: return null else 0

            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (hasC2 && outIdx < outLen) {
                out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            }
            if (hasC3 && outIdx < outLen) {
                out[outIdx++] = (triple and 0xFF).toByte()
            }
        }
        return out
    }

    private fun decodeChar(ch: Char): Int? {
        val code = ch.code
        if (code >= base64DecodeTable.size) return null
        val value = base64DecodeTable[code]
        return if (value >= 0) value else null
    }

    /**
     * Strict recursive-descent JSON parser returning Map<String, Any?>, List<Any?>,
     * String, Long, Boolean, or null. Rejects trailing tokens and non-integer numbers.
     */
    private class JsonParser(private val src: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (pos != src.length) {
                throw IllegalArgumentException("Trailing characters at position $pos")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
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
                if (peek() != '"') throw IllegalArgumentException("Expected string key at $pos")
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
                            val hex = src.substring(pos, pos + 4)
                            pos += 4
                            val code = hex.toIntOrNull(16)
                                ?: throw IllegalArgumentException("Invalid unicode escape")
                            sb.append(code.toChar())
                        }
                        else -> throw IllegalArgumentException("Invalid escape \\$esc")
                    }
                } else if (ch.code < 0x20) {
                    throw IllegalArgumentException("Unescaped control char in string")
                } else {
                    sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLong(): Long {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length || !src[pos].isDigit()) {
                throw IllegalArgumentException("Invalid number at $start")
            }
            if (src[pos] == '0') {
                pos++
            } else {
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            // Disallow fractional or exponent tokens for strict integer parsing
            if (pos < src.length && (src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E')) {
                throw IllegalArgumentException("Non-integer number at $start")
            }
            return src.substring(start, pos).toLongOrNull()
                ?: throw IllegalArgumentException("Number out of Long range at $start")
        }

        private fun <T> parseLiteral(literal: String, result: T): T {
            if (!src.startsWith(literal, startIndex = pos)) {
                throw IllegalArgumentException("Expected '$literal' at $pos")
            }
            pos += literal.length
            return result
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
