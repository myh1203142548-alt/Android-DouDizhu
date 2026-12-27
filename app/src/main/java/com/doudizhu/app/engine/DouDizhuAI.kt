package com.doudizhu.app.engine

import kotlin.random.Random

data class AIContext(
    val seat: Seat,
    val hand: List<Card>,
    val role: Role,
    val landlordSeat: Seat,
    val lastPlay: PlayedHand?,
    val lastPlaySeat: Seat?,
    val remainingCounts: Map<Seat, Int>,
    val playedCards: List<Card>,
    val difficulty: Difficulty
)

/**
 * Offline Dou Dizhu AI with bidding, doubling, farmer cooperation, gatekeeping,
 * bomb discipline, and card-counting endgame play on HARD difficulty.
 */
object DouDizhuAI {

    fun decideBid(
        hand: List<Card>,
        currentHighestBid: Int,
        difficulty: Difficulty,
        random: Random = Random.Default
    ): Int {
        val decomp = HandDecomposer.decompose(hand)
        val jitter = when (difficulty) {
            Difficulty.EASY -> random.nextDouble(-2.5, 2.5)
            Difficulty.NORMAL -> random.nextDouble(-0.75, 0.75)
            Difficulty.HARD -> 0.0
        }
        val score = decomp.strengthScore + jitter

        val desiredBid = when {
            score >= 12.5 -> 3
            score >= 9.0 -> 2
            score >= 5.5 -> 1
            else -> 0
        }
        return if (desiredBid > currentHighestBid) desiredBid else 0
    }

    fun decideDouble(
        hand: List<Card>,
        role: Role,
        difficulty: Difficulty,
        random: Random = Random.Default
    ): Int {
        val decomp = HandDecomposer.decompose(hand)
        val score = decomp.strengthScore + if (difficulty == Difficulty.EASY) random.nextDouble(-2.0, 2.0) else 0.0
        val thresholdSuper = if (role == Role.LANDLORD) 16.5 else 15.0
        val thresholdDouble = if (role == Role.LANDLORD) 11.5 else 10.5
        return when {
            score >= thresholdSuper -> 4
            score >= thresholdDouble -> 2
            else -> 1
        }
    }

    /**
     * Chooses a legal [PlayedHand] or null for Pass.
     * Guaranteed to return non-null whenever leading ([ctx.lastPlay] == null or [ctx.lastPlaySeat] == [ctx.seat]).
     */
    fun decidePlay(ctx: AIContext, random: Random = Random.Default): PlayedHand? {
        if (ctx.hand.isEmpty()) return null

        val isLeading = ctx.lastPlay == null || ctx.lastPlaySeat == ctx.seat
        val isFarmer = ctx.role == Role.FARMER
        val teammateSeat = if (isFarmer) {
            Seat.entries.first { it != ctx.seat && it != ctx.landlordSeat }
        } else {
            null
        }
        val opponentSeats = Seat.entries.filter {
            it != ctx.seat && it != teammateSeat
        }
        val minOpponentCards = opponentSeats.minOfOrNull { ctx.remainingCounts[it] ?: 17 } ?: 17
        val nextSeat = ctx.seat.next()
        val isNextOpponent = nextSeat != teammateSeat

        // Step 1: Immediate 1-turn win!
        if (isLeading) {
            val whole = HandEvaluator.evaluate(ctx.hand)
            if (whole != null) return whole
            return chooseLead(ctx, isFarmer, teammateSeat, nextSeat, isNextOpponent, minOpponentCards, random)
        }

        val target = ctx.lastPlay!!
        val candidates = MoveGenerator.findBeatingMoves(ctx.hand, target)
        if (candidates.isEmpty()) return null

        // Any winning move right now?
        val winningMove = candidates.firstOrNull { it.cards.size == ctx.hand.size }
        if (winningMove != null) return winningMove

        // Step 3: Farmer cooperation (NORMAL / HARD)
        if (isFarmer && ctx.lastPlaySeat == teammateSeat && ctx.difficulty != Difficulty.EASY) {
            val teammateCards = ctx.remainingCounts[teammateSeat] ?: 17
            if (teammateCards <= 4) return null
            if (target.type.isBombOrRocket ||
                target.type == HandType.STRAIGHT ||
                target.type == HandType.DOUBLE_STRAIGHT ||
                target.type == HandType.AIRPLANE ||
                target.type == HandType.AIRPLANE_WITH_SINGLES ||
                target.type == HandType.AIRPLANE_WITH_PAIRS
            ) {
                return null
            }
            if (target.type == HandType.SINGLE && target.mainRank.value >= Rank.KING.value) return null
            if (target.type == HandType.PAIR && target.mainRank.value >= Rank.QUEEN.value) return null
        }

        val currentDecomp = HandDecomposer.decompose(ctx.hand)
        val nonBombCandidates = candidates.filter { !it.type.isBombOrRocket }
        val bombCandidates = candidates.filter { it.type.isBombOrRocket }

        val allowBomb = when {
            bombCandidates.isEmpty() -> false
            isFarmer && ctx.lastPlaySeat == teammateSeat -> false
            minOpponentCards <= 5 -> true
            target.type == HandType.BOMB || target.cards.size >= 6 -> true
            ctx.difficulty == Difficulty.EASY && random.nextDouble() < 0.35 -> true
            else -> bombCandidates.any { bomb ->
                val rem = ctx.hand - bomb.cards.toSet()
                HandDecomposer.decompose(rem).turns <= 2
            }
        }

        val eligible = if (allowBomb) {
            if (nonBombCandidates.isNotEmpty() && minOpponentCards > 3) {
                // Keep bombs unless bombing wins in <=2 turns or normal candidates don't exist
                val quickWinBombs = bombCandidates.filter { bomb ->
                    val rem = ctx.hand - bomb.cards.toSet()
                    HandDecomposer.decompose(rem).turns <= 2
                }
                nonBombCandidates + quickWinBombs
            } else {
                candidates
            }
        } else {
            nonBombCandidates
        }

        if (eligible.isEmpty()) return null

        // If following teammate on NORMAL/HARD, only play non-bomb that reduces turns or wins cleanly without wasting high controls
        if (isFarmer && ctx.lastPlaySeat == teammateSeat && ctx.difficulty != Difficulty.EASY) {
            val gentle = eligible.filter { !it.type.isBombOrRocket && it.mainRank.value < Rank.TWO.value }
            val bestGentle = gentle.minByOrNull { move ->
                val rem = ctx.hand - move.cards.toSet()
                HandDecomposer.decompose(rem).turns * 100 + move.mainRank.value
            } ?: return null
            val remDecomp = HandDecomposer.decompose(ctx.hand - bestGentle.cards.toSet())
            if (remDecomp.turns <= currentDecomp.turns && remDecomp.turns <= 4) {
                return bestGentle
            }
            return null
        }

        val unseenMaxSingle = if (ctx.difficulty == Difficulty.HARD) {
            highestUnseenRank(ctx.hand, ctx.playedCards)
        } else {
            Rank.RED_JOKER.value
        }

        val scored = eligible.map { move ->
            val remaining = ctx.hand - move.cards.toSet()
            val remDecomp = HandDecomposer.decompose(remaining)
            var cost = remDecomp.turns * 10.0 +
                remDecomp.groups.count { it.type == HandType.SINGLE } * 1.4 +
                move.mainRank.value * 0.15

            if (move.type.isBombOrRocket) {
                cost += if (minOpponentCards <= 3) 4.0 else 28.0
            }

            // Breaking bomb/rocket penalty
            val brokeBomb = currentDecomp.bombCount > remDecomp.bombCount && !move.type.isBombOrRocket
            if (brokeBomb) cost += 25.0

            // Gatekeeper urgency: next opponent has 1 or 2 cards -> prefer playing high enough to block!
            if (isNextOpponent) {
                val nextCount = ctx.remainingCounts[nextSeat] ?: 17
                if (nextCount == 1 && move.type == HandType.SINGLE) {
                    cost -= move.mainRank.value * 0.8
                } else if (nextCount == 2 && move.type == HandType.PAIR) {
                    cost -= move.mainRank.value * 0.6
                }
            }

            // HARD card-counting bonus: winning control when holding only 1 remaining group + boss card
            if (ctx.difficulty == Difficulty.HARD && remDecomp.turns == 1) {
                if (move.type == HandType.SINGLE && move.mainRank.value >= unseenMaxSingle) {
                    cost -= 20.0
                } else if (move.type.isBombOrRocket) {
                    cost -= 18.0
                }
            }

            move to cost
        }.sortedBy { it.second }

        val bestMove = if (ctx.difficulty == Difficulty.EASY && scored.size > 1 && random.nextDouble() < 0.20) {
            scored[1].first
        } else {
            scored.first().first
        }

        // Smart pass check: don't shatter hand or waste 2/Joker on non-urgent turn if we can afford to wait
        val bestRemDecomp = HandDecomposer.decompose(ctx.hand - bestMove.cards.toSet())
        val urgent = minOpponentCards <= 4 || (isNextOpponent && (ctx.remainingCounts[nextSeat] ?: 17) <= 3)
        if (!urgent && ctx.difficulty != Difficulty.EASY) {
            val spendsHighControl = bestMove.mainRank.value >= Rank.TWO.value || bestMove.type.isBombOrRocket
            val wrecksStructure = bestRemDecomp.turns > currentDecomp.turns + 1
            if (spendsHighControl && wrecksStructure) {
                return null
            }
            if (bestRemDecomp.turns > currentDecomp.turns + 2) {
                return null
            }
        }

        return bestMove
    }

    private fun chooseLead(
        ctx: AIContext,
        isFarmer: Boolean,
        teammateSeat: Seat?,
        nextSeat: Seat,
        isNextOpponent: Boolean,
        minOpponentCards: Int,
        random: Random
    ): PlayedHand {
        val hints = MoveGenerator.findLeadingHints(ctx.hand)
        val decomp = HandDecomposer.decompose(ctx.hand)
        val nonBombs = hints.filter { !it.type.isBombOrRocket }

        // Win-in-2: if 2 groups left and one is Bomb/Rocket or guaranteed boss single, lead the boss first!
        if (decomp.turns == 2 && ctx.difficulty != Difficulty.EASY) {
            val bombOrRocket = decomp.groups.firstOrNull { it.type.isBombOrRocket }
            if (bombOrRocket != null) return bombOrRocket

            val unseenMax = highestUnseenRank(ctx.hand, ctx.playedCards)
            val bossSingle = decomp.groups.firstOrNull {
                it.type == HandType.SINGLE && it.mainRank.value >= unseenMax
            }
            if (bossSingle != null) return bossSingle
        }

        // Farmer teammate feed on NORMAL/HARD
        if (isFarmer && teammateSeat != null && ctx.difficulty != Difficulty.EASY) {
            val mateCards = ctx.remainingCounts[teammateSeat] ?: 17
            if (mateCards == 1) {
                val lowestCard = ctx.hand.sorted().last()
                return PlayedHand(HandType.SINGLE, lowestCard.rank, listOf(lowestCard), 1)
            }
            if (mateCards == 2) {
                val lowPair = nonBombs.firstOrNull { it.type == HandType.PAIR }
                if (lowPair != null) return lowPair
            }
        }

        // Gatekeeper blocking: next opponent has 1 card left
        val nextCount = ctx.remainingCounts[nextSeat] ?: 17
        if (isNextOpponent && nextCount == 1 && ctx.difficulty != Difficulty.EASY) {
            val multiCardLead = nonBombs.firstOrNull { it.cards.size >= 2 }
            if (multiCardLead != null) return multiCardLead
            // Forced to lead a single -> lead the highest single!
            val highestCard = ctx.hand.sorted().first()
            return PlayedHand(HandType.SINGLE, highestCard.rank, listOf(highestCard), 1)
        }
        if (isNextOpponent && nextCount == 2 && ctx.difficulty != Difficulty.EASY) {
            val nonPairLead = nonBombs.firstOrNull { it.type != HandType.PAIR }
            if (nonPairLead != null) return nonPairLead
        }

        // Avoid leading 2 or Jokers early when other non-bomb leads exist
        val normalNonHighLeads = nonBombs.filter {
            it.mainRank.value < Rank.TWO.value || it.cards.size >= 3
        }
        val pool = when {
            normalNonHighLeads.isNotEmpty() -> normalNonHighLeads
            nonBombs.isNotEmpty() -> nonBombs
            else -> hints
        }

        if (ctx.difficulty == Difficulty.EASY && pool.size > 1 && random.nextDouble() < 0.25) {
            return pool[random.nextInt(minOf(pool.size, 3))]
        }

        // Prefer multi-card combos first (straights, airplanes, double-straights, triples) over low singles
        return pool.firstOrNull() ?: PlayedHand(
            HandType.SINGLE,
            ctx.hand.sorted().last().rank,
            listOf(ctx.hand.sorted().last()),
            1
        )
    }

    private fun highestUnseenRank(hand: List<Card>, playedCards: List<Card>): Int {
        val seenIds = HashSet<Int>(hand.size + playedCards.size)
        for (c in hand) seenIds.add(c.id)
        for (c in playedCards) seenIds.add(c.id)
        val fullDeck = Deck.createFullDeck()
        return fullDeck
            .filter { it.id !in seenIds }
            .maxOfOrNull { it.rank.value } ?: 0
    }
}
