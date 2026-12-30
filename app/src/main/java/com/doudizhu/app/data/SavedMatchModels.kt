package com.doudizhu.app.data

import com.doudizhu.app.engine.HandType
import com.doudizhu.app.engine.Rank
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.GamePhase

data class SavedSeatSnapshot(
    val seat: Seat,
    val name: String,
    val role: Role,
    val cardIds: List<Int>,
    val lastPlayedCardIds: List<Int> = emptyList(),
    val lastPlayedType: HandType? = null,
    val lastPlayedMainRank: Int? = null,
    val lastPlayedSeqLen: Int = 1,
    val statusBubble: String? = null,
    val doubleMultiplier: Int = 1,
    val beans: Int = PlayerStats.DEFAULT_BEANS,
    val isAlarming: Boolean = false
)

data class SavedMatchSnapshot(
    val savedAtMs: Long,
    val roomTierId: String,
    val phase: GamePhase,
    val seats: List<SavedSeatSnapshot>,
    val bottomCardIds: List<Int>,
    val bottomCardsRevealed: Boolean,
    val currentTurn: Seat,
    val landlordSeat: Seat?,
    val startingBidder: Seat,
    val redealCount: Int,
    val highestBid: Int,
    val highestBidder: Seat?,
    val bidCount: Int,
    val doubledSeats: Set<Seat>,
    val lastTablePlayCardIds: List<Int> = emptyList(),
    val lastTablePlayType: HandType? = null,
    val lastTablePlayMainRank: Int? = null,
    val lastTablePlaySeqLen: Int = 1,
    val lastTablePlaySeat: Seat? = null,
    val bombCount: Int = 0,
    val landlordPlayCount: Int = 0,
    val farmerPlayCount: Int = 0,
    val playedHistoryIds: List<Int> = emptyList(),
    val cardCounterVisible: Boolean = false
) {
    val humanSeat: SavedSeatSnapshot
        get() = seats.first { it.seat == Seat.BOTTOM }

    val leftSeat: SavedSeatSnapshot
        get() = seats.first { it.seat == Seat.LEFT }

    val rightSeat: SavedSeatSnapshot
        get() = seats.first { it.seat == Seat.RIGHT }

    val phaseLabel: String
        get() = when (phase) {
            GamePhase.BIDDING -> "叫分中"
            GamePhase.DOUBLING -> "加倍中"
            GamePhase.PLAYING -> "出牌中"
            else -> "进行中"
        }

    val currentMultiplier: Int
        get() {
            val bid = highestBid.coerceAtLeast(1)
            val bombMult = 1 shl bombCount.coerceAtMost(10)
            return bid * bombMult * humanSeat.doubleMultiplier
        }

    fun shortSummary(): String {
        val roomTitle = RoomTier.fromId(roomTierId).title
        val roleSuffix = when (humanSeat.role) {
            Role.LANDLORD -> "(地主)"
            Role.FARMER -> "(农民)"
            Role.UNDECIDED -> ""
        }
        return "$roomTitle · $phaseLabel · 我${roleSuffix}剩${humanSeat.cardIds.size}张"
    }
}

object SavedMatchValidator {
    private val VALID_CARD_RANGE = 0..53
    private val CANONICAL_SEAT_ORDER = listOf(Seat.BOTTOM, Seat.LEFT, Seat.RIGHT)

    fun sanitize(snapshot: SavedMatchSnapshot): SavedMatchSnapshot? {
        if (snapshot.phase != GamePhase.BIDDING &&
            snapshot.phase != GamePhase.DOUBLING &&
            snapshot.phase != GamePhase.PLAYING
        ) {
            return null
        }

        if (snapshot.seats.size != 3) return null
        val seatsById = snapshot.seats.associateBy { it.seat }
        if (seatsById.size != 3 || !seatsById.keys.containsAll(CANONICAL_SEAT_ORDER)) {
            return null
        }

        val orderedSeats = CANONICAL_SEAT_ORDER.map { seat ->
            val raw = seatsById.getValue(seat)
            if (!isValidCardList(raw.cardIds) || raw.cardIds.size != raw.cardIds.toSet().size) {
                return null
            }
            if (!isValidPlayTuple(
                    raw.lastPlayedCardIds,
                    raw.lastPlayedType,
                    raw.lastPlayedMainRank,
                    raw.lastPlayedSeqLen
                )
            ) {
                return null
            }
            val cleanDouble = if (raw.doubleMultiplier in listOf(1, 2, 4)) raw.doubleMultiplier else 1
            raw.copy(
                doubleMultiplier = cleanDouble,
                beans = raw.beans.coerceAtLeast(0),
                lastPlayedSeqLen = if (raw.lastPlayedCardIds.isEmpty()) 1 else raw.lastPlayedSeqLen
            )
        }

        if (snapshot.bottomCardIds.size != 3 ||
            !isValidCardList(snapshot.bottomCardIds) ||
            snapshot.bottomCardIds.toSet().size != 3
        ) {
            return null
        }

        if (!isValidCardList(snapshot.playedHistoryIds) ||
            snapshot.playedHistoryIds.size != snapshot.playedHistoryIds.toSet().size
        ) {
            return null
        }

        if (!isValidPlayTuple(
                snapshot.lastTablePlayCardIds,
                snapshot.lastTablePlayType,
                snapshot.lastTablePlayMainRank,
                snapshot.lastTablePlaySeqLen
            )
        ) {
            return null
        }

        val playedSet = snapshot.playedHistoryIds.toSet()
        if (snapshot.lastTablePlayCardIds.isNotEmpty()) {
            if (snapshot.lastTablePlaySeat == null) return null
            if (!playedSet.containsAll(snapshot.lastTablePlayCardIds)) return null
        }

        val handIds = orderedSeats.flatMap { it.cardIds }
        when (snapshot.phase) {
            GamePhase.BIDDING -> {
                if (snapshot.bidCount !in 0..2) return null
                if (snapshot.highestBid !in 0..2) return null
                if (snapshot.landlordSeat != null) return null
                if (snapshot.playedHistoryIds.isNotEmpty()) return null
                if (orderedSeats.any { it.cardIds.size != 17 }) return null
                val allIds = handIds + snapshot.bottomCardIds
                if (allIds.size != 54 || allIds.toSet().size != 54) return null
            }
            GamePhase.DOUBLING -> {
                if (snapshot.landlordSeat == null) return null
                if (!snapshot.bottomCardsRevealed) return null
                if (snapshot.highestBid !in 1..3) return null
                if (snapshot.playedHistoryIds.isNotEmpty()) return null
                if (snapshot.doubledSeats.size !in 0..2) return null
                if (orderedSeats.any { it.cardIds.isEmpty() }) return null
                if (handIds.size != 54 || handIds.toSet().size != 54) return null
            }
            GamePhase.PLAYING -> {
                if (snapshot.landlordSeat == null) return null
                if (!snapshot.bottomCardsRevealed) return null
                if (snapshot.highestBid !in 1..3) return null
                if (orderedSeats.any { it.cardIds.isEmpty() }) return null
                val allIds = handIds + snapshot.playedHistoryIds
                if (allIds.size != 54 || allIds.toSet().size != 54) return null
            }
            else -> return null
        }

        val canonicalDoubled = LinkedHashSet<Seat>()
        for (seat in CANONICAL_SEAT_ORDER) {
            if (seat in snapshot.doubledSeats) canonicalDoubled.add(seat)
        }

        return snapshot.copy(
            savedAtMs = snapshot.savedAtMs.coerceAtLeast(0L),
            roomTierId = RoomTier.fromId(snapshot.roomTierId).id,
            seats = orderedSeats,
            redealCount = snapshot.redealCount.coerceIn(0, 2),
            doubledSeats = canonicalDoubled,
            lastTablePlaySeqLen = if (snapshot.lastTablePlayCardIds.isEmpty()) 1 else snapshot.lastTablePlaySeqLen,
            bombCount = snapshot.bombCount.coerceAtLeast(0),
            landlordPlayCount = snapshot.landlordPlayCount.coerceAtLeast(0),
            farmerPlayCount = snapshot.farmerPlayCount.coerceAtLeast(0)
        )
    }

    private fun isValidCardList(ids: List<Int>): Boolean =
        ids.all { it in VALID_CARD_RANGE }

    private fun isValidPlayTuple(
        cardIds: List<Int>,
        type: HandType?,
        mainRank: Int?,
        seqLen: Int
    ): Boolean {
        if (cardIds.isEmpty()) {
            return type == null && mainRank == null
        }
        if (!isValidCardList(cardIds) || cardIds.size != cardIds.toSet().size) {
            return false
        }
        if (type == null || mainRank == null || seqLen < 1) {
            return false
        }
        return runCatching { Rank.fromValue(mainRank) }.isSuccess
    }
}
