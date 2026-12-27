package com.doudizhu.app.lan

import com.doudizhu.app.engine.AIContext
import com.doudizhu.app.engine.Card
import com.doudizhu.app.engine.Deck
import com.doudizhu.app.engine.HandEvaluator
import com.doudizhu.app.engine.HandType
import com.doudizhu.app.engine.PlayedHand
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.EffectStyle
import com.doudizhu.app.game.GamePhase
import com.doudizhu.app.game.GameRules
import com.doudizhu.app.game.SeatState
import kotlin.random.Random

/**
 * Pure Kotlin authoritative match engine running on the LAN Host.
 * Canonical seats are 0 (Host), 1 (Guest 1 / AI), 2 (Guest 2 / AI) in turn order 0 -> 1 -> 2 -> 0.
 */
class LanMatchEngine {

    private data class MutableSeat(
        val canonicalSeat: Int,
        var name: String,
        var isHuman: Boolean,
        var connected: Boolean,
        var beans: Int,
        var role: Role = Role.UNDECIDED,
        var cards: List<Card> = emptyList(),
        var lastPlayedHand: PlayedHand? = null,
        var statusBubble: String? = null,
        var doubleMultiplier: Int = 1,
        var isAlarming: Boolean = false
    )

    private val deckById: Map<Int, Card> = Deck.createFullDeck().associateBy { it.id }

    private val seats = Array(3) { idx ->
        MutableSeat(
            canonicalSeat = idx,
            name = when (idx) {
                0 -> "房主"
                1 -> "阿强"
                else -> "小美"
            },
            isHuman = idx == 0,
            connected = idx == 0,
            beans = 10_000
        )
    }

    var roomTier: RoomTier = RoomTier.CLASSIC
        private set

    var phase: GamePhase = GamePhase.IDLE
        private set

    var currentTurnCanonical: Int = 0
        private set

    var landlordCanonical: Int? = null
        private set

    private var roundId: Long = 0L
    private var seq: Long = 0L
    private var redealCount: Int = 0
    private var startingBidderCanonical: Int = 0
    private var bottomCards: List<Card> = emptyList()
    private var bottomCardsRevealed: Boolean = false
    private var highestBid: Int = 0
    private var highestBidderCanonical: Int? = null
    private var bidCount: Int = 0
    private val doubledCanonicals = LinkedHashSet<Int>()
    private var lastTablePlay: PlayedHand? = null
    private var lastTablePlayCanonical: Int? = null
    private var bombCount: Int = 0
    private var landlordPlayCount: Int = 0
    private var farmerPlayCount: Int = 0
    private val playedHistory = ArrayList<Card>(54)
    private var effectId: Long = 0L
    private var effectTitle: String? = null
    private var effectSubtitle: String? = null
    private var effectStyle: EffectStyle? = null
    private var soundEventId: Long = 0L
    private var soundEvent: String? = null
    private var settlement: LanSettlementSnapshot? = null

    fun configureSeats(seatConfigs: List<LanLobbySeat>, roomTier: RoomTier) {
        this.roomTier = roomTier
        for (cfg in seatConfigs) {
            if (cfg.canonicalSeat !in 0..2) continue
            val s = seats[cfg.canonicalSeat]
            s.name = cfg.name
            s.isHuman = cfg.isHuman
            s.connected = cfg.connected
            s.beans = cfg.beans
        }
    }

    fun updateSeatConnection(
        canonicalSeat: Int,
        connected: Boolean,
        fallbackAiName: String? = null
    ) {
        if (canonicalSeat !in 0..2) return
        val s = seats[canonicalSeat]
        val wasConnected = s.connected
        s.connected = connected
        if (!connected && wasConnected && s.isHuman) {
            val droppedName = s.name
            if (!fallbackAiName.isNullOrBlank()) {
                s.name = fallbackAiName
            }
            if (phase != GamePhase.IDLE && phase != GamePhase.SETTLEMENT) {
                emitEffect("${droppedName}已掉线", "AI 已自动接管该座位", EffectStyle.INFO)
            }
        }
        seq++
    }

    fun isSeatControlledByAi(canonicalSeat: Int): Boolean {
        if (canonicalSeat !in 0..2) return true
        val s = seats[canonicalSeat]
        return !s.isHuman || !s.connected
    }

    fun undecidedDoubleSeats(): List<Int> =
        if (phase != GamePhase.DOUBLING) emptyList()
        else (0..2).filter { it !in doubledCanonicals }

    fun getSeatHandIds(canonicalSeat: Int): List<Int> =
        if (canonicalSeat in 0..2) seats[canonicalSeat].cards.map { it.id } else emptyList()

    fun getSeatHand(canonicalSeat: Int): List<Card> =
        if (canonicalSeat in 0..2) seats[canonicalSeat].cards else emptyList()

    fun getSeatRole(canonicalSeat: Int): Role =
        if (canonicalSeat in 0..2) seats[canonicalSeat].role else Role.UNDECIDED

    fun getHighestBid(): Int = highestBid

    fun getLastTablePlay(): PlayedHand? = lastTablePlay

    fun getLastTablePlayCanonical(): Int? = lastTablePlayCanonical

    fun startNewRound(
        random: Random = Random.Default,
        forcedStartingBidder: Int? = null,
        isRedeal: Boolean = false
    ): LanGameSnapshot {
        if (!isRedeal) {
            roundId++
            redealCount = 0
            startingBidderCanonical = forcedStartingBidder?.let { ((it % 3) + 3) % 3 } ?: random.nextInt(3)
        } else {
            startingBidderCanonical = (startingBidderCanonical + 1) % 3
        }

        val deal = Deck.deal(random)
        val dealtHands = listOf(deal.bottom, deal.right, deal.left)
        for (i in 0..2) {
            val s = seats[i]
            s.role = Role.UNDECIDED
            s.cards = dealtHands[i]
            s.lastPlayedHand = null
            s.statusBubble = null
            s.doubleMultiplier = 1
            s.isAlarming = false
        }

        bottomCards = deal.bottomCards
        bottomCardsRevealed = false
        phase = GamePhase.BIDDING
        currentTurnCanonical = startingBidderCanonical
        landlordCanonical = null
        highestBid = 0
        highestBidderCanonical = null
        bidCount = 0
        doubledCanonicals.clear()
        lastTablePlay = null
        lastTablePlayCanonical = null
        bombCount = 0
        landlordPlayCount = 0
        farmerPlayCount = 0
        playedHistory.clear()
        settlement = null

        if (isRedeal) {
            emitEffect("无人叫分", "已自动重新发牌", EffectStyle.INFO)
        } else {
            clearEffect()
        }
        seq++
        return projectForSeat(0)
    }

    fun applyBid(
        canonicalSeat: Int,
        score: Int,
        random: Random = Random.Default
    ): Boolean {
        if (phase != GamePhase.BIDDING || currentTurnCanonical != canonicalSeat) return false
        if (score != 0 && (score !in 1..3 || score <= highestBid)) return false

        val seat = seats[canonicalSeat]
        seat.statusBubble = if (score == 0) "不叫" else "叫${score}分"
        emitSound(if (score == 0) "PASS" else "BID_$score")

        if (score > highestBid) {
            highestBid = score
            highestBidderCanonical = canonicalSeat
        }
        bidCount++

        if (score == 3) {
            finalizeLandlord(canonicalSeat, 3)
            return true
        }

        if (bidCount >= 3) {
            val winner = highestBidderCanonical
            if (winner != null) {
                finalizeLandlord(winner, highestBid)
            } else {
                if (redealCount < 2) {
                    redealCount++
                    startNewRound(random = random, isRedeal = true)
                } else {
                    emitEffect("连续流局", "先手自动成为1分地主", EffectStyle.INFO)
                    finalizeLandlord(startingBidderCanonical, 1)
                }
            }
            return true
        }

        currentTurnCanonical = (canonicalSeat + 1) % 3
        seq++
        return true
    }

    private fun finalizeLandlord(landlordSeat: Int, bid: Int) {
        landlordCanonical = landlordSeat
        highestBid = bid.coerceAtLeast(1)
        highestBidderCanonical = landlordSeat
        bottomCardsRevealed = true
        doubledCanonicals.clear()
        phase = GamePhase.DOUBLING
        currentTurnCanonical = landlordSeat

        for (i in 0..2) {
            val s = seats[i]
            s.role = if (i == landlordSeat) Role.LANDLORD else Role.FARMER
            if (i == landlordSeat) {
                s.cards = (s.cards + bottomCards).sorted()
            }
            s.statusBubble = null
            s.doubleMultiplier = 1
            s.isAlarming = false
        }
        seq++
    }

    fun applyDouble(canonicalSeat: Int, multiplier: Int): Boolean {
        if (phase != GamePhase.DOUBLING) return false
        if (canonicalSeat !in 0..2 || canonicalSeat in doubledCanonicals) return false
        if (multiplier !in listOf(1, 2, 4)) return false

        val seat = seats[canonicalSeat]
        seat.doubleMultiplier = multiplier
        seat.statusBubble = when (multiplier) {
            4 -> "超级加倍 ×4"
            2 -> "加倍 ×2"
            else -> "不加倍"
        }
        doubledCanonicals.add(canonicalSeat)
        emitSound("SELECT")

        if (doubledCanonicals.size == 3) {
            for (i in 0..2) {
                seats[i].statusBubble = null
                seats[i].lastPlayedHand = null
            }
            phase = GamePhase.PLAYING
            currentTurnCanonical = landlordCanonical ?: 0
            lastTablePlay = null
            lastTablePlayCanonical = null
        }
        seq++
        return true
    }

    fun applyPlay(canonicalSeat: Int, cardIds: List<Int>): Boolean {
        if (phase != GamePhase.PLAYING || currentTurnCanonical != canonicalSeat) return false
        if (cardIds.isEmpty()) return false
        val uniqueIds = cardIds.toSet()
        if (uniqueIds.size != cardIds.size) return false

        val seat = seats[canonicalSeat]
        val handById = seat.cards.associateBy { it.id }
        val selectedCards = ArrayList<Card>(cardIds.size)
        for (id in cardIds) {
            val card = handById[id] ?: return false
            selectedCards.add(card)
        }

        val activeTarget = if (lastTablePlayCanonical == canonicalSeat) null else lastTablePlay
        val evaluated = HandEvaluator.evaluate(selectedCards, activeTarget) ?: return false

        val remaining = seat.cards.filter { it.id !in uniqueIds }
        seat.cards = remaining
        seat.lastPlayedHand = evaluated
        seat.statusBubble = null
        seat.isAlarming = remaining.size in 1..2

        lastTablePlay = evaluated
        lastTablePlayCanonical = canonicalSeat
        playedHistory.addAll(evaluated.cards)

        val landlordSeat = landlordCanonical ?: 0
        if (evaluated.type.isBombOrRocket) bombCount++
        if (canonicalSeat == landlordSeat) landlordPlayCount++ else farmerPlayCount++

        when (evaluated.type) {
            HandType.ROCKET -> {
                emitSound("ROCKET")
                emitEffect("王炸!", "倍数 ×2", EffectStyle.ROCKET)
            }
            HandType.BOMB -> {
                emitSound("BOMB")
                emitEffect("炸弹!", "倍数 ×2", EffectStyle.BOMB)
            }
            HandType.AIRPLANE,
            HandType.AIRPLANE_WITH_SINGLES,
            HandType.AIRPLANE_WITH_PAIRS -> {
                emitSound("PLAY")
                emitEffect("飞机!", evaluated.type.displayName, EffectStyle.COMBO)
            }
            HandType.STRAIGHT,
            HandType.DOUBLE_STRAIGHT -> {
                emitSound("PLAY")
                emitEffect(evaluated.type.displayName, null, EffectStyle.COMBO)
            }
            else -> {
                if (seat.isAlarming && remaining.isNotEmpty()) {
                    emitSound("WARN")
                } else {
                    emitSound("PLAY")
                }
            }
        }

        if (remaining.isEmpty()) {
            finishRound(winnerCanonical = canonicalSeat)
            return true
        }

        advanceTurnTo((canonicalSeat + 1) % 3)
        seq++
        return true
    }

    fun applyPass(canonicalSeat: Int): Boolean {
        if (phase != GamePhase.PLAYING || currentTurnCanonical != canonicalSeat) return false
        if (lastTablePlay == null || lastTablePlayCanonical == canonicalSeat) return false

        val seat = seats[canonicalSeat]
        seat.lastPlayedHand = null
        seat.statusBubble = "不出"
        emitSound("PASS")

        advanceTurnTo((canonicalSeat + 1) % 3)
        seq++
        return true
    }

    private fun advanceTurnTo(nextSeat: Int) {
        currentTurnCanonical = nextSeat
        if (lastTablePlayCanonical == nextSeat) {
            lastTablePlay = null
            lastTablePlayCanonical = null
            for (i in 0..2) {
                seats[i].lastPlayedHand = null
                seats[i].statusBubble = null
            }
        } else {
            seats[nextSeat].lastPlayedHand = null
            seats[nextSeat].statusBubble = null
        }
    }

    private fun finishRound(winnerCanonical: Int) {
        val landlordSeat = landlordCanonical ?: 0
        val mappedSeats = (0..2).associate { c ->
            val localSeat = SeatMapper.canonicalToLocal(c, 0)
            val s = seats[c]
            localSeat to SeatState(
                seat = localSeat,
                name = s.name,
                role = s.role,
                cards = s.cards,
                doubleMultiplier = s.doubleMultiplier,
                beans = s.beans
            )
        }
        val roundSettlement = GameRules.computeSettlement(
            winner = SeatMapper.canonicalToLocal(winnerCanonical, 0),
            landlordSeat = SeatMapper.canonicalToLocal(landlordSeat, 0),
            seats = mappedSeats,
            baseBid = highestBid,
            baseAnte = roomTier.baseAnte,
            bombCount = bombCount,
            landlordPlayCount = landlordPlayCount,
            farmerPlayCount = farmerPlayCount
        )

        val seatSnapshots = (0..2).map { c ->
            val localSeat = SeatMapper.canonicalToLocal(c, 0)
            val info = roundSettlement.seats.first { it.seat == localSeat }
            val s = seats[c]
            s.beans = (s.beans + info.beanDelta).coerceAtLeast(0)
            LanSeatSettlementSnapshot(
                canonicalSeat = c,
                name = s.name,
                role = s.role,
                doubleMultiplier = s.doubleMultiplier,
                beanDelta = info.beanDelta,
                remainingCardIds = s.cards.map { it.id }
            )
        }

        if (roundSettlement.isSpring) {
            emitEffect("春天!", "地主大获全胜 · 倍数 ×2", EffectStyle.SPRING)
        } else if (roundSettlement.isAntiSpring) {
            emitEffect("反春!", "农民逆袭翻倍 · 倍数 ×2", EffectStyle.SPRING)
        }

        settlement = LanSettlementSnapshot(
            roundId = roundId,
            landlordWon = roundSettlement.landlordWon,
            landlordCanonicalSeat = landlordSeat,
            baseBid = roundSettlement.baseBid,
            baseAnte = roundSettlement.baseAnte,
            bombCount = roundSettlement.bombCount,
            isSpring = roundSettlement.isSpring,
            isAntiSpring = roundSettlement.isAntiSpring,
            commonMultiplier = roundSettlement.commonMultiplier,
            seats = seatSnapshots
        )
        phase = GamePhase.SETTLEMENT
        emitSound("SETTLEMENT")
        seq++
    }

    fun computeAiContext(canonicalSeat: Int): AIContext {
        val landlordSeat = landlordCanonical ?: 0
        val relativeSeat = Seat.BOTTOM
        val relativeLandlord = SeatMapper.canonicalToLocal(landlordSeat, canonicalSeat)
        val relativeLastPlaySeat = lastTablePlayCanonical?.let {
            SeatMapper.canonicalToLocal(it, canonicalSeat)
        }
        val remainingMap = (0..2).associate { c ->
            SeatMapper.canonicalToLocal(c, canonicalSeat) to seats[c].cards.size
        }
        return AIContext(
            seat = relativeSeat,
            hand = seats[canonicalSeat].cards,
            role = seats[canonicalSeat].role,
            landlordSeat = relativeLandlord,
            lastPlay = if (lastTablePlayCanonical == canonicalSeat) null else lastTablePlay,
            lastPlaySeat = if (lastTablePlayCanonical == canonicalSeat) null else relativeLastPlaySeat,
            remainingCounts = remainingMap,
            playedCards = playedHistory.toList(),
            difficulty = roomTier.difficulty
        )
    }

    /**
     * Projects the authoritative game state for [viewerSeat].
     * Strictly hides opponents' hand cards until SETTLEMENT and hides bottom cards until revealed.
     */
    fun projectForSeat(viewerSeat: Int): LanGameSnapshot {
        val revealAllHands = phase == GamePhase.SETTLEMENT
        val seatSnaps = (0..2).map { c ->
            val s = seats[c]
            val visibleIds = if (revealAllHands || c == viewerSeat) {
                s.cards.map { it.id }
            } else {
                emptyList()
            }
            val played = s.lastPlayedHand
            LanSeatSnapshot(
                canonicalSeat = c,
                name = s.name,
                isHuman = s.isHuman,
                connected = s.connected,
                role = s.role,
                cardCount = s.cards.size,
                cardIds = visibleIds,
                lastPlayedCardIds = played?.cards?.map { it.id }.orEmpty(),
                lastPlayedType = played?.type,
                lastPlayedMainRank = played?.mainRank?.value,
                lastPlayedSeqLen = played?.sequenceLength ?: 1,
                statusBubble = s.statusBubble,
                doubleMultiplier = s.doubleMultiplier,
                beans = s.beans,
                isAlarming = s.isAlarming
            )
        }

        val last = lastTablePlay
        return LanGameSnapshot(
            roundId = roundId,
            seq = seq,
            roomTierId = roomTier.id,
            phase = phase,
            seats = seatSnaps,
            bottomCardIds = if (bottomCardsRevealed) bottomCards.map { it.id } else emptyList(),
            bottomCardsRevealed = bottomCardsRevealed,
            currentTurnCanonical = currentTurnCanonical,
            landlordCanonical = landlordCanonical,
            highestBid = highestBid,
            highestBidderCanonical = highestBidderCanonical,
            bidCount = bidCount,
            doubledCanonicals = doubledCanonicals.toList(),
            lastTablePlayCardIds = last?.cards?.map { it.id }.orEmpty(),
            lastTablePlayType = last?.type,
            lastTablePlayMainRank = last?.mainRank?.value,
            lastTablePlaySeqLen = last?.sequenceLength ?: 1,
            lastTablePlayCanonical = lastTablePlayCanonical,
            bombCount = bombCount,
            landlordPlayCount = landlordPlayCount,
            farmerPlayCount = farmerPlayCount,
            playedHistoryIds = playedHistory.map { it.id },
            effectId = effectId,
            effectTitle = effectTitle,
            effectSubtitle = effectSubtitle,
            effectStyle = effectStyle,
            soundEventId = soundEventId,
            soundEvent = soundEvent,
            settlement = settlement
        )
    }

    fun cardsFromIds(ids: List<Int>): List<Card> =
        ids.mapNotNull { deckById[it] }.sorted()

    private fun emitEffect(title: String, subtitle: String?, style: EffectStyle) {
        effectId++
        effectTitle = title
        effectSubtitle = subtitle
        effectStyle = style
    }

    private fun clearEffect() {
        effectTitle = null
        effectSubtitle = null
        effectStyle = null
    }

    private fun emitSound(event: String) {
        soundEventId++
        soundEvent = event
    }
}
