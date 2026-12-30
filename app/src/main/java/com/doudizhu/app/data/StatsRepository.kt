package com.doudizhu.app.data

import android.app.backup.BackupManager
import android.content.Context
import com.doudizhu.app.engine.RoomTier
import java.io.File
import java.util.UUID
import kotlin.random.Random

data class PlayerStats(
    val beans: Int = DEFAULT_BEANS,
    val totalGames: Int = 0,
    val totalWins: Int = 0,
    val landlordGames: Int = 0,
    val landlordWins: Int = 0,
    val farmerGames: Int = 0,
    val farmerWins: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalBombs: Int = 0,
    val totalSprings: Int = 0
) {
    val winRatePercent: Int
        get() = if (totalGames == 0) 0 else (totalWins * 100) / totalGames

    companion object {
        const val DEFAULT_BEANS = 10_000
        const val RELIEF_THRESHOLD = 1_000
        const val RELIEF_GRANT = 5_000
    }
}

data class GameSettings(
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val showCardCounterByDefault: Boolean = false,
    val fastAiSpeed: Boolean = false,
    val selectedRoomId: String = RoomTier.CLASSIC.id
)

data class BackupMetadata(
    val lastBackupAtMs: Long = 0L,
    val autoBackupUri: String? = null,
    val autoBackupFileName: String? = null,
    val autoBackupEnabled: Boolean = false
)

data class RecordedResult(
    val stats: PlayerStats,
    val history: List<MatchRecord>
)

data class RestoredData(
    val stats: PlayerStats,
    val settings: GameSettings,
    val history: List<MatchRecord>,
    val savedMatch: SavedMatchSnapshot? = null
)

/**
 * Fully offline persistence for player beans, statistics, settings, match history,
 * and backup/restore snapshots with Android BackupManager notifications.
 */
class StatsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val historyFile = File(appContext.filesDir, MATCH_HISTORY_FILE)
    private val savedMatchFile = File(appContext.filesDir, SAVED_MATCH_FILE)

    fun loadStats(): PlayerStats = PlayerStats(
        beans = prefs.getInt(KEY_BEANS, PlayerStats.DEFAULT_BEANS),
        totalGames = prefs.getInt(KEY_TOTAL_GAMES, 0),
        totalWins = prefs.getInt(KEY_TOTAL_WINS, 0),
        landlordGames = prefs.getInt(KEY_LANDLORD_GAMES, 0),
        landlordWins = prefs.getInt(KEY_LANDLORD_WINS, 0),
        farmerGames = prefs.getInt(KEY_FARMER_GAMES, 0),
        farmerWins = prefs.getInt(KEY_FARMER_WINS, 0),
        currentStreak = prefs.getInt(KEY_CURRENT_STREAK, 0),
        bestStreak = prefs.getInt(KEY_BEST_STREAK, 0),
        totalBombs = prefs.getInt(KEY_TOTAL_BOMBS, 0),
        totalSprings = prefs.getInt(KEY_TOTAL_SPRINGS, 0)
    )

    fun loadMatchHistory(): List<MatchRecord> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            BackupCodec.decodeMatchHistoryJson(historyFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    private fun saveMatchHistory(records: List<MatchRecord>) {
        runCatching {
            val capped = records.take(BackupCodec.MAX_HISTORY_RECORDS)
            val tmp = File(appContext.filesDir, "$MATCH_HISTORY_FILE.tmp")
            tmp.writeText(BackupCodec.encodeMatchHistoryJson(capped), Charsets.UTF_8)
            if (!tmp.renameTo(historyFile)) {
                historyFile.writeText(BackupCodec.encodeMatchHistoryJson(capped), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun recordMatchResult(
        won: Boolean,
        wasLandlord: Boolean,
        beanDelta: Int,
        bombsPlayed: Int,
        wasSpring: Boolean,
        roomTierId: String = RoomTier.CLASSIC.id,
        baseBid: Int = 1,
        isSpring: Boolean = false,
        isAntiSpring: Boolean = false,
        humanDouble: Int = 1,
        timestampMs: Long = System.currentTimeMillis()
    ): RecordedResult {
        val current = loadStats()
        val newStreak = if (won) current.currentStreak + 1 else 0
        val newBeans = (current.beans + beanDelta).coerceAtLeast(0)
        val updated = PlayerStats(
            beans = newBeans,
            totalGames = current.totalGames + 1,
            totalWins = current.totalWins + if (won) 1 else 0,
            landlordGames = current.landlordGames + if (wasLandlord) 1 else 0,
            landlordWins = current.landlordWins + if (wasLandlord && won) 1 else 0,
            farmerGames = current.farmerGames + if (!wasLandlord) 1 else 0,
            farmerWins = current.farmerWins + if (!wasLandlord && won) 1 else 0,
            currentStreak = newStreak,
            bestStreak = maxOf(current.bestStreak, newStreak),
            totalBombs = current.totalBombs + bombsPlayed,
            totalSprings = current.totalSprings + if (wasSpring || isSpring || isAntiSpring) 1 else 0
        )
        saveStats(updated)

        val record = MatchRecord(
            id = UUID.randomUUID().toString(),
            timestampMs = timestampMs,
            roomTierId = roomTierId,
            wasLandlord = wasLandlord,
            won = won,
            baseBid = baseBid.coerceIn(1, 3),
            bombCount = bombsPlayed.coerceAtLeast(0),
            isSpring = isSpring,
            isAntiSpring = isAntiSpring,
            humanDouble = if (humanDouble in listOf(1, 2, 4)) humanDouble else 1,
            beanDelta = beanDelta,
            beansAfter = newBeans
        )
        val newHistory = (listOf(record) + loadMatchHistory()).take(BackupCodec.MAX_HISTORY_RECORDS)
        saveMatchHistory(newHistory)
        notifySystemBackupChanged()
        return RecordedResult(stats = updated, history = newHistory)
    }

    fun claimReliefBeans(): PlayerStats {
        val current = loadStats()
        if (current.beans >= PlayerStats.RELIEF_THRESHOLD) return current
        val updated = current.copy(beans = current.beans + PlayerStats.RELIEF_GRANT)
        saveStats(updated)
        notifySystemBackupChanged()
        return updated
    }

    fun loadSavedMatch(): SavedMatchSnapshot? {
        if (!savedMatchFile.exists()) return null
        return runCatching {
            BackupCodec.decodeSavedMatchJson(savedMatchFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun saveSavedMatch(snapshot: SavedMatchSnapshot) {
        runCatching {
            val json = BackupCodec.encodeSavedMatchJson(snapshot)
            val tmp = File(appContext.filesDir, "$SAVED_MATCH_FILE.tmp")
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(savedMatchFile)) {
                savedMatchFile.writeText(json, Charsets.UTF_8)
                tmp.delete()
            }
            notifySystemBackupChanged()
        }
    }

    fun clearSavedMatch() {
        runCatching {
            val tmp = File(appContext.filesDir, "$SAVED_MATCH_FILE.tmp")
            if (tmp.exists()) tmp.delete()
            val existed = savedMatchFile.exists()
            if (existed) savedMatchFile.delete()
            if (existed) notifySystemBackupChanged()
        }
    }

    fun resetStats(): PlayerStats {
        val fresh = PlayerStats()
        saveStats(fresh)
        saveMatchHistory(emptyList())
        clearSavedMatch()
        notifySystemBackupChanged()
        return fresh
    }

    fun createBackupSnapshot(nowMs: Long = System.currentTimeMillis()): BackupSnapshot =
        BackupSnapshot(
            schemaVersion = BackupCodec.CURRENT_SCHEMA_VERSION,
            appId = BackupCodec.APP_ID,
            exportedAtMs = nowMs,
            stats = loadStats(),
            settings = loadSettings(),
            matchHistory = loadMatchHistory(),
            savedMatch = loadSavedMatch()
        )

    fun restoreFromSnapshot(snapshot: BackupSnapshot): RestoredData {
        saveStats(snapshot.stats)
        saveSettings(snapshot.settings)
        val cappedHistory = snapshot.matchHistory.take(BackupCodec.MAX_HISTORY_RECORDS)
        saveMatchHistory(cappedHistory)
        val cleanSaved = snapshot.savedMatch?.let { SavedMatchValidator.sanitize(it) }
        if (cleanSaved != null) {
            saveSavedMatch(cleanSaved)
        } else {
            clearSavedMatch()
        }
        notifySystemBackupChanged()
        return RestoredData(
            stats = snapshot.stats,
            settings = snapshot.settings,
            history = cappedHistory,
            savedMatch = cleanSaved
        )
    }

    fun loadBackupMetadata(): BackupMetadata = BackupMetadata(
        lastBackupAtMs = prefs.getLong(KEY_LAST_BACKUP_AT, 0L),
        autoBackupUri = prefs.getString(KEY_AUTO_BACKUP_URI, null),
        autoBackupFileName = prefs.getString(KEY_AUTO_BACKUP_FILE_NAME, null),
        autoBackupEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false)
    )

    fun markBackupExported(timestampMs: Long = System.currentTimeMillis()): BackupMetadata {
        prefs.edit()
            .putLong(KEY_LAST_BACKUP_AT, timestampMs)
            .apply()
        return loadBackupMetadata()
    }

    fun setAutoBackupTarget(uri: String?, fileName: String?, enabled: Boolean): BackupMetadata {
        prefs.edit()
            .putString(KEY_AUTO_BACKUP_URI, uri)
            .putString(KEY_AUTO_BACKUP_FILE_NAME, fileName)
            .putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled && !uri.isNullOrBlank())
            .apply()
        return loadBackupMetadata()
    }

    fun setAutoBackupEnabled(enabled: Boolean): BackupMetadata {
        val hasUri = !prefs.getString(KEY_AUTO_BACKUP_URI, null).isNullOrBlank()
        prefs.edit()
            .putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled && hasUri)
            .apply()
        return loadBackupMetadata()
    }

    private fun saveStats(stats: PlayerStats) {
        prefs.edit()
            .putInt(KEY_BEANS, stats.beans)
            .putInt(KEY_TOTAL_GAMES, stats.totalGames)
            .putInt(KEY_TOTAL_WINS, stats.totalWins)
            .putInt(KEY_LANDLORD_GAMES, stats.landlordGames)
            .putInt(KEY_LANDLORD_WINS, stats.landlordWins)
            .putInt(KEY_FARMER_GAMES, stats.farmerGames)
            .putInt(KEY_FARMER_WINS, stats.farmerWins)
            .putInt(KEY_CURRENT_STREAK, stats.currentStreak)
            .putInt(KEY_BEST_STREAK, stats.bestStreak)
            .putInt(KEY_TOTAL_BOMBS, stats.totalBombs)
            .putInt(KEY_TOTAL_SPRINGS, stats.totalSprings)
            .apply()
    }

    fun loadSettings(): GameSettings = GameSettings(
        soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true),
        hapticsEnabled = prefs.getBoolean(KEY_HAPTICS_ENABLED, true),
        showCardCounterByDefault = prefs.getBoolean(KEY_SHOW_COUNTER, false),
        fastAiSpeed = prefs.getBoolean(KEY_FAST_AI, false),
        selectedRoomId = prefs.getString(KEY_ROOM_ID, RoomTier.CLASSIC.id) ?: RoomTier.CLASSIC.id
    )

    fun saveSettings(settings: GameSettings) {
        prefs.edit()
            .putBoolean(KEY_SOUND_ENABLED, settings.soundEnabled)
            .putBoolean(KEY_HAPTICS_ENABLED, settings.hapticsEnabled)
            .putBoolean(KEY_SHOW_COUNTER, settings.showCardCounterByDefault)
            .putBoolean(KEY_FAST_AI, settings.fastAiSpeed)
            .putString(KEY_ROOM_ID, settings.selectedRoomId)
            .apply()
        notifySystemBackupChanged()
    }

    fun loadPlayerNickname(): String {
        val existing = prefs.getString(KEY_PLAYER_NICKNAME, null)?.trim()
        if (!existing.isNullOrBlank()) return existing
        val generated = "玩家${Random.nextInt(1000, 10000)}"
        prefs.edit().putString(KEY_PLAYER_NICKNAME, generated).apply()
        return generated
    }

    fun savePlayerNickname(nickname: String): String {
        val cleaned = nickname.trim().replace("\n", " ").replace("\r", " ").take(12)
        val finalName = if (cleaned.isBlank()) loadPlayerNickname() else cleaned
        prefs.edit().putString(KEY_PLAYER_NICKNAME, finalName).apply()
        return finalName
    }

    private fun notifySystemBackupChanged() {
        runCatching { BackupManager.dataChanged(appContext.packageName) }
    }

    companion object {
        const val MATCH_HISTORY_FILE = "match_history.json"
        const val SAVED_MATCH_FILE = "saved_match.json"
        private const val PREFS_NAME = "doudizhu_offline_prefs"
        private const val KEY_BEANS = "beans"
        private const val KEY_TOTAL_GAMES = "total_games"
        private const val KEY_TOTAL_WINS = "total_wins"
        private const val KEY_LANDLORD_GAMES = "landlord_games"
        private const val KEY_LANDLORD_WINS = "landlord_wins"
        private const val KEY_FARMER_GAMES = "farmer_games"
        private const val KEY_FARMER_WINS = "farmer_wins"
        private const val KEY_CURRENT_STREAK = "current_streak"
        private const val KEY_BEST_STREAK = "best_streak"
        private const val KEY_TOTAL_BOMBS = "total_bombs"
        private const val KEY_TOTAL_SPRINGS = "total_springs"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
        private const val KEY_SHOW_COUNTER = "show_counter_default"
        private const val KEY_FAST_AI = "fast_ai_speed"
        private const val KEY_ROOM_ID = "selected_room_id"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at_ms"
        private const val KEY_AUTO_BACKUP_URI = "auto_backup_uri"
        private const val KEY_AUTO_BACKUP_FILE_NAME = "auto_backup_file_name"
        private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        private const val KEY_PLAYER_NICKNAME = "player_nickname"
    }
}
