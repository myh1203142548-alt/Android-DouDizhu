package com.doudizhu.app.engine

/**
 * Pure rule evaluator supporting all 14 Dou Dizhu hand patterns, ambiguous pattern resolution,
 * and comparison logic.
 */
object HandEvaluator {

    private val leadPriority: Map<HandType, Int> = mapOf(
        HandType.ROCKET to 14,
        HandType.BOMB to 13,
        HandType.AIRPLANE to 12,
        HandType.STRAIGHT to 11,
        HandType.DOUBLE_STRAIGHT to 10,
        HandType.AIRPLANE_WITH_PAIRS to 9,
        HandType.AIRPLANE_WITH_SINGLES to 8,
        HandType.FOUR_WITH_TWO_PAIRS to 7,
        HandType.FOUR_WITH_TWO_SINGLES to 6,
        HandType.TRIPLE_WITH_PAIR to 5,
        HandType.TRIPLE_WITH_SINGLE to 4,
        HandType.TRIPLE to 3,
        HandType.PAIR to 2,
        HandType.SINGLE to 1
    )

    /**
     * Returns every legal [PlayedHand] interpretation of [cards].
     * Handles ambiguous sets such as 333444555666 (4-airplane or 3-airplane + 3 singles)
     * or 33334444 (4+2 pairs or 2-airplane + 2 singles).
     */
    fun evaluateAll(cards: List<Card>): List<PlayedHand> {
        val n = cards.size
        if (n == 0) return emptyList()

        val sorted = cards.sorted()
        val counts = HashMap<Int, Int>(15)
        for (card in sorted) {
            counts[card.rank.value] = (counts[card.rank.value] ?: 0) + 1
        }

        val results = ArrayList<PlayedHand>(4)

        when (n) {
            1 -> {
                results.add(PlayedHand(HandType.SINGLE, sorted[0].rank, sorted, 1))
            }
            2 -> {
                if (counts.size == 1) {
                    results.add(PlayedHand(HandType.PAIR, sorted[0].rank, sorted, 1))
                } else if (counts.containsKey(Rank.BLACK_JOKER.value) &&
                    counts.containsKey(Rank.RED_JOKER.value)
                ) {
                    results.add(PlayedHand(HandType.ROCKET, Rank.RED_JOKER, sorted, 1))
                }
            }
            3 -> {
                if (counts.size == 1) {
                    results.add(PlayedHand(HandType.TRIPLE, sorted[0].rank, sorted, 1))
                }
            }
            4 -> {
                if (counts.size == 1) {
                    results.add(PlayedHand(HandType.BOMB, sorted[0].rank, sorted, 1))
                } else if (counts.size == 2) {
                    val tripleRankVal = counts.entries.firstOrNull { it.value == 3 }?.key
                    if (tripleRankVal != null) {
                        results.add(
                            PlayedHand(
                                HandType.TRIPLE_WITH_SINGLE,
                                Rank.fromValue(tripleRankVal),
                                sorted,
                                1
                            )
                        )
                    }
                }
            }
            5 -> {
                if (counts.size == 2) {
                    val tripleRankVal = counts.entries.firstOrNull { it.value == 3 }?.key
                    val pairRankVal = counts.entries.firstOrNull { it.value == 2 }?.key
                    if (tripleRankVal != null && pairRankVal != null) {
                        results.add(
                            PlayedHand(
                                HandType.TRIPLE_WITH_PAIR,
                                Rank.fromValue(tripleRankVal),
                                sorted,
                                1
                            )
                        )
                    }
                }
            }
        }

        // Straight: n >= 5, all distinct, all <= ACE, consecutive
        if (n >= 5 && counts.size == n) {
            val minRank = counts.keys.min()
            val maxRank = counts.keys.max()
            if (maxRank <= Rank.SEQUENCE_MAX && maxRank - minRank == n - 1) {
                results.add(
                    PlayedHand(HandType.STRAIGHT, Rank.fromValue(maxRank), sorted, n)
                )
            }
        }

        // Double straight: n >= 6 even, k pairs all <= ACE, consecutive
        if (n >= 6 && n % 2 == 0) {
            val k = n / 2
            if (counts.size == k && counts.values.all { it == 2 }) {
                val minRank = counts.keys.min()
                val maxRank = counts.keys.max()
                if (maxRank <= Rank.SEQUENCE_MAX && maxRank - minRank == k - 1) {
                    results.add(
                        PlayedHand(HandType.DOUBLE_STRAIGHT, Rank.fromValue(maxRank), sorted, k)
                    )
                }
            }
        }

        // Plain airplane: n >= 6 mult of 3, k triples all <= ACE, consecutive
        if (n >= 6 && n % 3 == 0) {
            val k = n / 3
            if (counts.size == k && counts.values.all { it == 3 }) {
                val minRank = counts.keys.min()
                val maxRank = counts.keys.max()
                if (maxRank <= Rank.SEQUENCE_MAX && maxRank - minRank == k - 1) {
                    results.add(
                        PlayedHand(HandType.AIRPLANE, Rank.fromValue(maxRank), sorted, k)
                    )
                }
            }
        }

        // Airplane with singles: n >= 8 mult of 4, k triples consecutive <= ACE + k arbitrary singles
        if (n >= 8 && n % 4 == 0) {
            val k = n / 4
            findConsecutiveTripleRuns(counts, k).forEach { maxRank ->
                results.add(
                    PlayedHand(
                        HandType.AIRPLANE_WITH_SINGLES,
                        Rank.fromValue(maxRank),
                        sorted,
                        k
                    )
                )
            }
        }

        // Airplane with pairs: n >= 10 mult of 5, k triples consecutive <= ACE + k pairs (remaining even counts)
        if (n >= 10 && n % 5 == 0) {
            val k = n / 5
            findConsecutiveTripleRuns(counts, k).forEach { maxRank ->
                val start = maxRank - k + 1
                var validPairs = true
                var remainingSum = 0
                for ((rankVal, cnt) in counts) {
                    val left = if (rankVal in start..maxRank) cnt - 3 else cnt
                    if (left < 0 || left % 2 != 0) {
                        validPairs = false
                        break
                    }
                    remainingSum += left
                }
                if (validPairs && remainingSum == 2 * k) {
                    results.add(
                        PlayedHand(
                            HandType.AIRPLANE_WITH_PAIRS,
                            Rank.fromValue(maxRank),
                            sorted,
                            k
                        )
                    )
                }
            }
        }

        // Four with two singles: n == 6, exists rank with count 4
        if (n == 6) {
            counts.entries
                .filter { it.value == 4 }
                .forEach { entry ->
                    results.add(
                        PlayedHand(
                            HandType.FOUR_WITH_TWO_SINGLES,
                            Rank.fromValue(entry.key),
                            sorted,
                            1
                        )
                    )
                }
        }

        // Four with two pairs: n == 8, exists rank with count 4 and all other counts even
        if (n == 8) {
            counts.entries
                .filter { it.value == 4 }
                .forEach { entry ->
                    val qRank = entry.key
                    val otherEven = counts.all { (r, c) -> r == qRank || c % 2 == 0 }
                    if (otherEven) {
                        results.add(
                            PlayedHand(
                                HandType.FOUR_WITH_TWO_PAIRS,
                                Rank.fromValue(qRank),
                                sorted,
                                1
                            )
                        )
                    }
                }
        }

        return results.distinctBy { Triple(it.type, it.mainRank, it.sequenceLength) }
    }

    private fun findConsecutiveTripleRuns(counts: Map<Int, Int>, k: Int): List<Int> {
        if (k < 2) return emptyList()
        val runs = ArrayList<Int>()
        val maxStart = Rank.SEQUENCE_MAX - k + 1
        for (start in Rank.THREE.value..maxStart) {
            var ok = true
            for (r in start until start + k) {
                if ((counts[r] ?: 0) < 3) {
                    ok = false
                    break
                }
            }
            if (ok) {
                runs.add(start + k - 1)
            }
        }
        return runs
    }

    /**
     * Returns true if [candidate] legally beats [target].
     */
    fun canBeat(candidate: PlayedHand, target: PlayedHand): Boolean {
        if (candidate.type == HandType.ROCKET) return true
        if (target.type == HandType.ROCKET) return false
        if (candidate.type == HandType.BOMB) {
            return target.type != HandType.BOMB ||
                candidate.mainRank.value > target.mainRank.value
        }
        if (target.type == HandType.BOMB) return false

        return candidate.type == target.type &&
            candidate.sequenceLength == target.sequenceLength &&
            candidate.cards.size == target.cards.size &&
            candidate.mainRank.value > target.mainRank.value
    }

    /**
     * Evaluates [cards] into the best matching [PlayedHand], optionally constrained to beat [targetToBeat].
     * Returns null if [cards] do not form a valid pattern (or cannot beat [targetToBeat]).
     */
    fun evaluate(cards: List<Card>, targetToBeat: PlayedHand? = null): PlayedHand? {
        val all = evaluateAll(cards)
        if (all.isEmpty()) return null

        if (targetToBeat != null) {
            val beating = all.filter { canBeat(it, targetToBeat) }
            if (beating.isEmpty()) return null
            return beating.maxWithOrNull(
                compareBy<PlayedHand> { if (it.type.isBombOrRocket) 0 else 1 }
                    .thenBy { leadPriority[it.type] ?: 0 }
                    .thenBy { it.mainRank.value }
            )
        }

        return all.maxWithOrNull(
            compareBy<PlayedHand> { leadPriority[it.type] ?: 0 }
                .thenBy { it.mainRank.value }
        )
    }
}
