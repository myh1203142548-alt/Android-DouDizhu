package com.doudizhu.app.engine

/**
 * Generates legal beating moves for any [PlayedHand] target and smart leading hints
 * for both the human Hint button and AI search.
 */
object MoveGenerator {

    /**
     * Finds all legal moves in [hand] that beat [target], ordered from lowest-cost
     * non-bomb moves to highest, followed by bombs and rocket.
     */
    fun findBeatingMoves(hand: List<Card>, target: PlayedHand): List<PlayedHand> {
        if (hand.isEmpty() || target.type == HandType.ROCKET) return emptyList()

        val byRank = hand.sorted().groupBy { it.rank.value }
        val nonBombMoves = ArrayList<PlayedHand>()

        if (!target.type.isBombOrRocket) {
            when (target.type) {
                HandType.SINGLE -> generateSingles(byRank, target.mainRank.value, nonBombMoves)
                HandType.PAIR -> generatePairs(byRank, target.mainRank.value, nonBombMoves)
                HandType.TRIPLE -> generateTriples(byRank, target.mainRank.value, nonBombMoves)
                HandType.TRIPLE_WITH_SINGLE ->
                    generateTriplesWithSingle(hand, byRank, target.mainRank.value, nonBombMoves)
                HandType.TRIPLE_WITH_PAIR ->
                    generateTriplesWithPair(hand, byRank, target.mainRank.value, nonBombMoves)
                HandType.STRAIGHT ->
                    generateStraights(byRank, target.mainRank.value, target.sequenceLength, nonBombMoves)
                HandType.DOUBLE_STRAIGHT ->
                    generateDoubleStraights(byRank, target.mainRank.value, target.sequenceLength, nonBombMoves)
                HandType.AIRPLANE ->
                    generateAirplanes(byRank, target.mainRank.value, target.sequenceLength, nonBombMoves)
                HandType.AIRPLANE_WITH_SINGLES ->
                    generateAirplanesWithSingles(hand, byRank, target.mainRank.value, target.sequenceLength, nonBombMoves)
                HandType.AIRPLANE_WITH_PAIRS ->
                    generateAirplanesWithPairs(hand, byRank, target.mainRank.value, target.sequenceLength, nonBombMoves)
                HandType.FOUR_WITH_TWO_SINGLES ->
                    generateFourWithTwoSingles(hand, byRank, target.mainRank.value, nonBombMoves)
                HandType.FOUR_WITH_TWO_PAIRS ->
                    generateFourWithTwoPairs(hand, byRank, target.mainRank.value, nonBombMoves)
                HandType.BOMB, HandType.ROCKET -> Unit
            }
        }

        val bombMoves = ArrayList<PlayedHand>()
        val minBombRank = if (target.type == HandType.BOMB) target.mainRank.value else 0
        for (rankVal in byRank.keys.sorted()) {
            val cards = byRank[rankVal] ?: continue
            if (cards.size == 4 && rankVal > minBombRank) {
                bombMoves.add(PlayedHand(HandType.BOMB, Rank.fromValue(rankVal), cards.sorted(), 1))
            }
        }

        val black = byRank[Rank.BLACK_JOKER.value]?.firstOrNull()
        val red = byRank[Rank.RED_JOKER.value]?.firstOrNull()
        if (black != null && red != null) {
            bombMoves.add(PlayedHand(HandType.ROCKET, Rank.RED_JOKER, listOf(red, black), 1))
        }

        return (nonBombMoves + bombMoves).filter { HandEvaluator.canBeat(it, target) }
    }

    /**
     * Produces ordered leading suggestions for [hand] (for Hint button & AI).
     */
    fun findLeadingHints(hand: List<Card>): List<PlayedHand> {
        if (hand.isEmpty()) return emptyList()

        // If whole hand is 1 valid play, suggest it first!
        val whole = HandEvaluator.evaluate(hand)
        val decomposed = HandDecomposer.decompose(hand).groups

        val typeOrder: (PlayedHand) -> Int = { play ->
            when {
                play.type == HandType.ROCKET -> 90
                play.type == HandType.BOMB -> 80
                play.type == HandType.AIRPLANE ||
                    play.type == HandType.AIRPLANE_WITH_SINGLES ||
                    play.type == HandType.AIRPLANE_WITH_PAIRS -> 10
                play.type == HandType.STRAIGHT -> 20
                play.type == HandType.DOUBLE_STRAIGHT -> 25
                play.type == HandType.TRIPLE_WITH_PAIR ||
                    play.type == HandType.TRIPLE_WITH_SINGLE ||
                    play.type == HandType.TRIPLE -> 30
                play.type == HandType.PAIR -> 40
                else -> 50
            }
        }

        val ordered = decomposed.sortedWith(
            compareBy<PlayedHand> { typeOrder(it) }.thenBy { it.mainRank.value }
        )

        val candidates = ArrayList<PlayedHand>(ordered.size + 4)
        if (whole != null) {
            candidates.add(whole)
        }
        for (item in ordered) {
            if (whole == null || item.cards.map { it.id }.toSet() != whole.cards.map { it.id }.toSet()) {
                candidates.add(item)
            }
        }
        // Fallback single / lowest pair if not already included
        val sortedAsc = hand.sorted().reversed()
        if (sortedAsc.isNotEmpty()) {
            val lowestSingle = PlayedHand(HandType.SINGLE, sortedAsc.first().rank, listOf(sortedAsc.first()), 1)
            if (candidates.none { it.type == HandType.SINGLE && it.mainRank == lowestSingle.mainRank }) {
                candidates.add(lowestSingle)
            }
        }
        return candidates
    }

    private fun generateSingles(
        byRank: Map<Int, List<Card>>,
        minExclusive: Int,
        out: MutableList<PlayedHand>
    ) {
        val hasRocket = byRank.containsKey(Rank.BLACK_JOKER.value) &&
            byRank.containsKey(Rank.RED_JOKER.value)

        // Prefer isolated singles -> split pairs -> split triples -> avoid splitting bombs/rocket until last
        val rankOrder = byRank.keys
            .filter { it > minExclusive }
            .sortedWith(
                compareBy<Int>(
                    { rankVal ->
                        val cnt = byRank[rankVal]?.size ?: 0
                        val isPartOfRocket = hasRocket &&
                            (rankVal == Rank.BLACK_JOKER.value || rankVal == Rank.RED_JOKER.value)
                        when {
                            isPartOfRocket -> 4
                            cnt == 4 -> 3
                            cnt == 3 -> 2
                            cnt == 2 -> 1
                            else -> 0
                        }
                    },
                    { it }
                )
            )

        for (rankVal in rankOrder) {
            val card = byRank[rankVal]?.lastOrNull() ?: continue
            out.add(PlayedHand(HandType.SINGLE, Rank.fromValue(rankVal), listOf(card), 1))
        }
    }

    private fun generatePairs(
        byRank: Map<Int, List<Card>>,
        minExclusive: Int,
        out: MutableList<PlayedHand>
    ) {
        // Prefer exact pairs before splitting triples; avoid splitting bombs
        val rankOrder = byRank.keys
            .filter { it > minExclusive && (byRank[it]?.size ?: 0) in 2..3 }
            .sortedWith(
                compareBy<Int>(
                    { if ((byRank[it]?.size ?: 0) == 2) 0 else 1 },
                    { it }
                )
            )

        for (rankVal in rankOrder) {
            val cards = byRank[rankVal]?.take(2) ?: continue
            out.add(PlayedHand(HandType.PAIR, Rank.fromValue(rankVal), cards.sorted(), 1))
        }
    }

    private fun generateTriples(
        byRank: Map<Int, List<Card>>,
        minExclusive: Int,
        out: MutableList<PlayedHand>
    ) {
        for (rankVal in byRank.keys.sorted()) {
            val cards = byRank[rankVal] ?: continue
            if (rankVal > minExclusive && cards.size == 3) {
                out.add(PlayedHand(HandType.TRIPLE, Rank.fromValue(rankVal), cards.sorted(), 1))
            }
        }
    }

    private fun generateTriplesWithSingle(
        hand: List<Card>,
        byRank: Map<Int, List<Card>>,
        minExclusive: Int,
        out: MutableList<PlayedHand>
    ) {
        for (rankVal in byRank.keys.sorted()) {
            val tripleCards = byRank[rankVal] ?: continue
            if (rankVal <= minExclusive || tripleCards.size < 3) continue
            if (tripleCards.size == 4) continue // keep bomb intact unless handled separately

            val tripleSlice = tripleCards.take(3)
            val remaining = hand.filter { it.rank.value != rankVal }
            val kickers = pickSingleKickers(remaining, 1)
            if (kickers.size == 1) {
                out.add(
                    PlayedHand(
                        HandType.TRIPLE_WITH_SINGLE,
                        Rank.fromValue(rankVal),
                        (tripleSlice + kickers).sorted(),
                        1
                    )
                )
            }
        }
    }

    private fun generateTriplesWithPair(
        hand: List<Card>,
        byRank: Map<Int, List<Card>>,
        minExclusive: Int,
        out: MutableList<PlayedHand>
    ) {
        for (rankVal in byRank.keys.sorted()) {
            val tripleCards = byRank[rankVal] ?: continue
            if (rankVal <= minExclusive || tripleCards.size != 3) continue

            val remaining = hand.filter { it.rank.value != rankVal }
            val pairKicker = pickPairKickers(remaining, 1)
            if (pairKicker.size == 2) {
                out.add(
                    PlayedHand(
                        HandType.TRIPLE_WITH_PAIR,
                        Rank.fromValue(rankVal),
                        (tripleCards + pairKicker).sorted(),
                        1
                    )
                )
            }
        }
    }

    private fun generateStraights(
        byRank: Map<Int, List<Card>>,
        targetMainRank: Int,
        len: Int,
        out: MutableList<PlayedHand>
    ) {
        val minEnd = targetMainRank + 1
        for (end in minEnd..Rank.SEQUENCE_MAX) {
            val start = end - len + 1
            if (start < Rank.THREE.value) continue
            var ok = true
            for (r in start..end) {
                if ((byRank[r]?.size ?: 0) < 1) {
                    ok = false
                    break
                }
            }
            if (ok) {
                val cards = (start..end).map { byRank[it]!!.last() }.sorted()
                out.add(PlayedHand(HandType.STRAIGHT, Rank.fromValue(end), cards, len))
            }
        }
    }

    private fun generateDoubleStraights(
        byRank: Map<Int, List<Card>>,
        targetMainRank: Int,
        len: Int,
        out: MutableList<PlayedHand>
    ) {
        val minEnd = targetMainRank + 1
        for (end in minEnd..Rank.SEQUENCE_MAX) {
            val start = end - len + 1
            if (start < Rank.THREE.value) continue
            var ok = true
            for (r in start..end) {
                if ((byRank[r]?.size ?: 0) < 2) {
                    ok = false
                    break
                }
            }
            if (ok) {
                val cards = (start..end).flatMap { byRank[it]!!.take(2) }.sorted()
                out.add(PlayedHand(HandType.DOUBLE_STRAIGHT, Rank.fromValue(end), cards, len))
            }
        }
    }

    private fun generateAirplanes(
        byRank: Map<Int, List<Card>>,
        targetMainRank: Int,
        len: Int,
        out: MutableList<PlayedHand>
    ) {
        val minEnd = targetMainRank + 1
        for (end in minEnd..Rank.SEQUENCE_MAX) {
            val start = end - len + 1
            if (start < Rank.THREE.value) continue
            var ok = true
            for (r in start..end) {
                if ((byRank[r]?.size ?: 0) < 3) {
                    ok = false
                    break
                }
            }
            if (ok) {
                val cards = (start..end).flatMap { byRank[it]!!.take(3) }.sorted()
                out.add(PlayedHand(HandType.AIRPLANE, Rank.fromValue(end), cards, len))
            }
        }
    }

    private fun generateAirplanesWithSingles(
        hand: List<Card>,
        byRank: Map<Int, List<Card>>,
        targetMainRank: Int,
        len: Int,
        out: MutableList<PlayedHand>
    ) {
        val minEnd = targetMainRank + 1
        for (end in minEnd..Rank.SEQUENCE_MAX) {
            val start = end - len + 1
            if (start < Rank.THREE.value) continue
            var ok = true
            for (r in start..end) {
                if ((byRank[r]?.size ?: 0) < 3) {
                    ok = false
                    break
                }
            }
            if (!ok) continue
            val airplaneCards = (start..end).flatMap { byRank[it]!!.take(3) }
            val airplaneIds = airplaneCards.map { it.id }.toSet()
            val remaining = hand.filter { it.id !in airplaneIds }
            val kickers = pickSingleKickers(remaining, len)
            if (kickers.size == len) {
                out.add(
                    PlayedHand(
                        HandType.AIRPLANE_WITH_SINGLES,
                        Rank.fromValue(end),
                        (airplaneCards + kickers).sorted(),
                        len
                    )
                )
            }
        }
    }

    private fun generateAirplanesWithPairs(
        hand: List<Card>,
        byRank: Map<Int, List<Card>>,
        targetMainRank: Int,
        len: Int,
        out: MutableList<PlayedHand>
    ) {
        val minEnd = targetMainRank + 1
        for (end in minEnd..Rank.SEQUENCE_MAX) {
            val start = end - len + 1
            if (start < Rank.THREE.value) continue
            var ok = true
            for (r in start..end) {
                if ((byRank[r]?.size ?: 0) < 3) {
                    ok = false
                    break
                }
            }
            if (!ok) continue
            val airplaneCards = (start..end).flatMap { byRank[it]!!.take(3) }
            val remaining = hand.filter { it.rank.value !in start..end }
            val kickers = pickPairKickers(remaining, len)
            if (kickers.size == 2 * len) {
                out.add(
                    PlayedHand(
                        HandType.AIRPLANE_WITH_PAIRS,
                        Rank.fromValue(end),
                        (airplaneCards + kickers).sorted(),
                        len
                    )
                )
            }
        }
    }

    private fun generateFourWithTwoSingles(
        hand: List<Card>,
        byRank: Map<Int, List<Card>>,
        minExclusive: Int,
        out: MutableList<PlayedHand>
    ) {
        for (rankVal in byRank.keys.sorted()) {
            val quad = byRank[rankVal] ?: continue
            if (rankVal <= minExclusive || quad.size != 4) continue
            val remaining = hand.filter { it.rank.value != rankVal }
            val kickers = pickSingleKickers(remaining, 2)
            if (kickers.size == 2) {
                out.add(
                    PlayedHand(
                        HandType.FOUR_WITH_TWO_SINGLES,
                        Rank.fromValue(rankVal),
                        (quad + kickers).sorted(),
                        1
                    )
                )
            }
        }
    }

    private fun generateFourWithTwoPairs(
        hand: List<Card>,
        byRank: Map<Int, List<Card>>,
        minExclusive: Int,
        out: MutableList<PlayedHand>
    ) {
        for (rankVal in byRank.keys.sorted()) {
            val quad = byRank[rankVal] ?: continue
            if (rankVal <= minExclusive || quad.size != 4) continue
            val remaining = hand.filter { it.rank.value != rankVal }
            val kickers = pickPairKickers(remaining, 2)
            if (kickers.size == 4) {
                out.add(
                    PlayedHand(
                        HandType.FOUR_WITH_TWO_PAIRS,
                        Rank.fromValue(rankVal),
                        (quad + kickers).sorted(),
                        1
                    )
                )
            }
        }
    }

    /**
     * Picks [count] cheapest single kicker cards, preferring isolated low cards over breaking
     * pairs/triples/bombs/rocket.
     */
    private fun pickSingleKickers(remaining: List<Card>, count: Int): List<Card> {
        if (remaining.size < count) return emptyList()
        val byRank = remaining.groupBy { it.rank.value }
        val hasRocket = byRank.containsKey(Rank.BLACK_JOKER.value) &&
            byRank.containsKey(Rank.RED_JOKER.value)

        val prioritized = remaining.sortedWith(
            compareBy<Card>(
                { card ->
                    val cnt = byRank[card.rank.value]?.size ?: 1
                    val isPartOfRocket = hasRocket && card.isJoker
                    when {
                        isPartOfRocket -> 4
                        cnt == 4 -> 3
                        cnt == 3 -> 2
                        cnt == 2 -> 1
                        else -> 0
                    }
                },
                { it.rank.value },
                { it.suit.sortOrder }
            )
        )
        return prioritized.take(count)
    }

    /**
     * Picks [pairCount] cheapest pairs, preferring exact pairs over splitting triples,
     * and avoiding bombs unless no other pair exists.
     */
    private fun pickPairKickers(remaining: List<Card>, pairCount: Int): List<Card> {
        val byRank = remaining.groupBy { it.rank.value }
        val rankOrder = byRank.keys
            .filter { (byRank[it]?.size ?: 0) >= 2 }
            .sortedWith(
                compareBy<Int>(
                    { rankVal ->
                        when (byRank[rankVal]?.size ?: 0) {
                            2 -> 0
                            3 -> 1
                            else -> 2
                        }
                    },
                    { it }
                )
            )
        if (rankOrder.size < pairCount) return emptyList()
        return rankOrder.take(pairCount).flatMap { byRank[it]!!.take(2) }
    }
}
