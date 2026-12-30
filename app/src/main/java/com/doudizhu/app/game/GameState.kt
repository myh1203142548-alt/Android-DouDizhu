package com.doudizhu.app.game

import com.doudizhu.app.data.BackupMetadata
import com.doudizhu.app.data.BackupSnapshot
import com.doudizhu.app.data.GameSettings
import com.doudizhu.app.data.MatchRecord
import com.doudizhu.app.data.PlayerStats
import com.doudizhu.app.data.SavedMatchSnapshot
import com.doudizhu.app.engine.Card
import com.doudizhu.app.engine.Deck
import com.doudizhu.app.engine.PlayedHand
import com.doudizhu.app.engine.Rank
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.lan.LanLobbyState
import com.doudizhu.app.lan.LanRoomBeacon

enum class Screen {
    HOME,
    LAN_LOBBY,
    TABLE
}

enum class LanMode {
    NONE,
    HOST,
    CLIENT
}

data class LanUiState(
    val mode: LanMode = LanMode.NONE,
    val playerNickname: String = "玩家",
    val localIps: List<String> = emptyList(),
    val discoveredRooms: List<LanRoomBeacon> = emptyList(),
    val isScanning: Boolean = false,
    val isConnecting: Boolean = false,
    val lobby: LanLobbyState? = null,
    val assignedCanonicalSeat: Int = 0,
    val statusMessage: String? = null,
    val statusIsError: Boolean = false
)

enum class GamePhase {
    IDLE,
    BIDDING,
    DOUBLING,
    PLAYING,
    SETTLEMENT
}

enum class SavedMatchPrompt {
    NONE,
    OVERWRITE_FOR_NEW_GAME,
    DISCARD_ONLY
}

enum class EffectStyle {
    COMBO,
    BOMB,
    ROCKET,
    SPRING,
    INFO
}

data class SeatState(
    val seat: Seat,
    val name: String,
    val role: Role = Role.UNDECIDED,
    val cards: List<Card> = emptyList(),
    val cardCountOverride: Int? = null,
    val lastPlayedHand: PlayedHand? = null,
    val statusBubble: String? = null,
    val doubleMultiplier: Int = 1,
    val beans: Int = PlayerStats.DEFAULT_BEANS,
    val isAlarming: Boolean = false
) {
    val displayCardCount: Int
        get() = cardCountOverride ?: cards.size
}

data class TableEffect(
    val id: Long,
    val title: String,
    val subtitle: String? = null,
    val style: EffectStyle
)

data class SeatSettlement(
    val seat: Seat,
    val name: String,
    val role: Role,
    val doubleMultiplier: Int,
    val beanDelta: Int,
    val remainingCards: List<Card>
)

data class RoundSettlement(
    val landlordWon: Boolean,
    val humanWon: Boolean,
    val baseBid: Int,
    val baseAnte: Int,
    val bombCount: Int,
    val isSpring: Boolean,
    val isAntiSpring: Boolean,
    val commonMultiplier: Int,
    val humanBeanDelta: Int,
    val seats: List<SeatSettlement>
)

data class GameUiState(
    val screen: Screen = Screen.HOME,
    val roomTier: RoomTier = RoomTier.CLASSIC,
    val phase: GamePhase = GamePhase.IDLE,
    val seats: Map<Seat, SeatState> = defaultSeats(),
    val bottomCards: List<Card> = emptyList(),
    val bottomCardsRevealed: Boolean = false,
    val currentTurn: Seat = Seat.BOTTOM,
    val landlordSeat: Seat? = null,
    val highestBid: Int = 0,
    val highestBidder: Seat? = null,
    val bidCount: Int = 0,
    val doubledSeats: Set<Seat> = emptySet(),
    val lastTablePlay: PlayedHand? = null,
    val lastTablePlaySeat: Seat? = null,
    val selectedCardIds: Set<Int> = emptySet(),
    val selectionEvaluation: PlayedHand? = null,
    val canPlaySelected: Boolean = false,
    val canBeatTable: Boolean = true,
    val bombCount: Int = 0,
    val landlordPlayCount: Int = 0,
    val farmerPlayCount: Int = 0,
    val playedHistory: List<Card> = emptyList(),
    val cardCounterVisible: Boolean = false,
    val autoPlayEnabled: Boolean = false,
    val activeEffect: TableEffect? = null,
    val settlement: RoundSettlement? = null,
    val playerStats: PlayerStats = PlayerStats(),
    val settings: GameSettings = GameSettings(),
    val matchHistory: List<MatchRecord> = emptyList(),
    val backupMetadata: BackupMetadata = BackupMetadata(),
    val showRulesDialog: Boolean = false,
    val showStatsDialog: Boolean = false,
    val showSettingsDialog: Boolean = false,
    val showBackupDialog: Boolean = false,
    val showExitDialog: Boolean = false,
    val pendingImportSnapshot: BackupSnapshot? = null,
    val pendingImportSourceLabel: String? = null,
    val backupFeedbackMessage: String? = null,
    val backupFeedbackIsError: Boolean = false,
    val savedMatch: SavedMatchSnapshot? = null,
    val savedMatchPrompt: SavedMatchPrompt = SavedMatchPrompt.NONE,
    val lan: LanUiState = LanUiState()
) {
    val humanSeat: SeatState
        get() = seats.getValue(Seat.BOTTOM)

    val isFollowingOnHumanTurn: Boolean
        get() = phase == GamePhase.PLAYING &&
            currentTurn == Seat.BOTTOM &&
            lastTablePlay != null &&
            lastTablePlaySeat != Seat.BOTTOM

    val currentMultiplier: Int
        get() {
            val bid = highestBid.coerceAtLeast(1)
            val bombMult = 1 shl bombCount.coerceAtMost(10)
            val humanDouble = seats[Seat.BOTTOM]?.doubleMultiplier ?: 1
            return bid * bombMult * humanDouble
        }

    fun unseenRankCounts(): Map<Rank, Int> =
        GameRules.computeUnseenRankCounts(
            humanHand = humanSeat.cards,
            playedHistory = playedHistory
        )

    companion object {
        fun defaultSeats(humanBeans: Int = PlayerStats.DEFAULT_BEANS): Map<Seat, SeatState> = mapOf(
            Seat.BOTTOM to SeatState(Seat.BOTTOM, "我", beans = humanBeans),
            Seat.LEFT to SeatState(Seat.LEFT, "阿强", beans = 14_800),
            Seat.RIGHT to SeatState(Seat.RIGHT, "小美", beans = 16_200)
        )
    }
}

/**
 * Pure game calculation helpers (card counter math & zero-sum settlement math).
 */
object GameRules {

    private val deckRankCounts: Map<Rank, Int> = Deck.createFullDeck()
        .groupingBy { it.rank }
        .eachCount()

    fun computeUnseenRankCounts(
        humanHand: List<Card>,
        playedHistory: List<Card>
    ): Map<Rank, Int> {
        val seenByRank = HashMap<Rank, Int>(16)
        for (card in humanHand) {
            seenByRank[card.rank] = (seenByRank[card.rank] ?: 0) + 1
        }
        for (card in playedHistory) {
            seenByRank[card.rank] = (seenByRank[card.rank] ?: 0) + 1
        }
        return Rank.entries.associateWith { rank ->
            val total = deckRankCounts[rank] ?: 0
            (total - (seenByRank[rank] ?: 0)).coerceAtLeast(0)
        }
    }

    fun computeSettlement(
        winner: Seat,
        landlordSeat: Seat,
        seats: Map<Seat, SeatState>,
        baseBid: Int,
        baseAnte: Int,
        bombCount: Int,
        landlordPlayCount: Int,
        farmerPlayCount: Int
    ): RoundSettlement {
        val landlordWon = winner == landlordSeat
        val isSpring = landlordWon && farmerPlayCount == 0
        val isAntiSpring = !landlordWon && landlordPlayCount <= 1
        val springMult = if (isSpring || isAntiSpring) 2 else 1
        val effectiveBid = baseBid.coerceAtLeast(1)
        val bombMult = 1 shl bombCount.coerceAtMost(10)
        val commonMultiplier = effectiveBid * bombMult * springMult

        val landlordDouble = seats[landlordSeat]?.doubleMultiplier ?: 1
        val farmers = Seat.entries.filter { it != landlordSeat }

        val farmerDeltas = HashMap<Seat, Int>(2)
        var landlordDelta = 0
        for (farmerSeat in farmers) {
            val farmerDouble = seats[farmerSeat]?.doubleMultiplier ?: 1
            val stake = baseAnte * commonMultiplier * landlordDouble * farmerDouble
            val delta = if (landlordWon) -stake else stake
            farmerDeltas[farmerSeat] = delta
            landlordDelta -= delta
        }

        val seatSettlements = listOf(Seat.BOTTOM, Seat.LEFT, Seat.RIGHT).map { seat ->
            val state = seats.getValue(seat)
            val delta = if (seat == landlordSeat) landlordDelta else farmerDeltas.getValue(seat)
            SeatSettlement(
                seat = seat,
                name = state.name,
                role = state.role,
                doubleMultiplier = state.doubleMultiplier,
                beanDelta = delta,
                remainingCards = state.cards
            )
        }

        val humanDelta = seatSettlements.first { it.seat == Seat.BOTTOM }.beanDelta
        val humanWon = if (landlordSeat == Seat.BOTTOM) landlordWon else !landlordWon

        return RoundSettlement(
            landlordWon = landlordWon,
            humanWon = humanWon,
            baseBid = effectiveBid,
            baseAnte = baseAnte,
            bombCount = bombCount,
            isSpring = isSpring,
            isAntiSpring = isAntiSpring,
            commonMultiplier = commonMultiplier,
            humanBeanDelta = humanDelta,
            seats = seatSettlements
        )
    }
}
