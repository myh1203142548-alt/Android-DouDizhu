package com.doudizhu.app.engine

/**
 * Structured breakdown of a player's hand into non-overlapping groups for AI evaluation
 * and smart lead suggestions.
 */
data class HandDecomposition(
    val groups: List<PlayedHand>,
    val turns: Int,
    val bombCount: Int,
    val hasRocket: Boolean,
    val controlCount: Int,
    val strengthScore: Double
)

object HandDecomposer {

    fun decompose(hand: List<Card>): HandDecomposition {
        if (hand.isEmpty()) {
            return HandDecomposition(
                groups = emptyList(),
                turns = 0,
                bombCount = 0,
                hasRocket = false,
                controlCount = 0,
                strengthScore = 0.0
            )
        }

        // If the entire hand is already a single valid play, return it immediately!
        val wholePlay = HandEvaluator.evaluate(hand)
        if (wholePlay != null) {
            val hasRocket = wholePlay.type == HandType.ROCKET
            val bombCount = if (wholePlay.type == HandType.BOMB) 1 else 0
            val controlCount = countControls(hand)
            return HandDecomposition(
                groups = listOf(wholePlay),
                turns = 1,
                bombCount = bombCount,
                hasRocket = hasRocket,
                controlCount = controlCount,
                strengthScore = computeStrengthScore(hand, turns = 1, bombCount = bombCount, hasRocket = hasRocket)
            )
        }

        // Compare two extraction strategies and keep the one with fewer total turns:
        // Strategy A: Rockets/Bombs -> Airplanes -> Straights -> DoubleStraights -> Triples/Pairs/Singles
        // Strategy B: Rockets/Bombs -> Airplanes -> DoubleStraights -> Straights -> Triples/Pairs/Singles
        val decA = decomposeWithStrategy(hand, straightsBeforeDoubleStraights = true)
        val decB = decomposeWithStrategy(hand, straightsBeforeDoubleStraights = false)

        return if (decB.turns < decA.turns ||
            (decB.turns == decA.turns && decB.strengthScore > decA.strengthScore)
        ) {
            decB
        } else {
            decA
        }
    }

    private fun decomposeWithStrategy(
        hand: List<Card>,
        straightsBeforeDoubleStraights: Boolean
    ): HandDecomposition {
        val pool = hand.sorted().toMutableList()
        val groups = ArrayList<PlayedHand>()
        var hasRocket = false
        var bombCount = 0

        // 1. Extract Rocket
        val blackJoker = pool.firstOrNull { it.rank == Rank.BLACK_JOKER }
        val redJoker = pool.firstOrNull { it.rank == Rank.RED_JOKER }
        if (blackJoker != null && redJoker != null) {
            pool.remove(blackJoker)
            pool.remove(redJoker)
            groups.add(PlayedHand(HandType.ROCKET, Rank.RED_JOKER, listOf(redJoker, blackJoker), 1))
            hasRocket = true
        }

        // 2. Extract Bombs
        val rankBuckets = pool.groupBy { it.rank.value }
        for ((rankVal, cardsOfRank) in rankBuckets.entries.sortedBy { it.key }) {
            if (cardsOfRank.size == 4) {
                pool.removeAll(cardsOfRank.toSet())
                groups.add(PlayedHand(HandType.BOMB, Rank.fromValue(rankVal), cardsOfRank.sorted(), 1))
                bombCount++
            }
        }

        // 3. Extract Airplanes (consecutive triples <= ACE)
        extractAirplanes(pool, groups)

        // 4. Extract Straights & Double Straights in strategy order
        if (straightsBeforeDoubleStraights) {
            extractStraights(pool, groups)
            extractDoubleStraights(pool, groups)
        } else {
            extractDoubleStraights(pool, groups)
            extractStraights(pool, groups)
        }

        // 5. Remaining triples, pairs, singles
        val remainingByRank = pool.groupBy { it.rank.value }.toSortedMap()
        val triples = ArrayList<PlayedHand>()
        val pairs = ArrayList<PlayedHand>()
        val singles = ArrayList<PlayedHand>()

        for ((rankVal, cardsOfRank) in remainingByRank) {
            val rank = Rank.fromValue(rankVal)
            when (cardsOfRank.size) {
                3 -> triples.add(PlayedHand(HandType.TRIPLE, rank, cardsOfRank.sorted(), 1))
                2 -> pairs.add(PlayedHand(HandType.PAIR, rank, cardsOfRank.sorted(), 1))
                1 -> singles.add(PlayedHand(HandType.SINGLE, rank, cardsOfRank.sorted(), 1))
                else -> {
                    // Shouldn't happen after bomb extraction, but handle safely
                    singles.add(PlayedHand(HandType.SINGLE, rank, listOf(cardsOfRank.first()), 1))
                }
            }
        }

        // Pair triples & airplanes with smallest available singles or pairs when building playable groups
        val unusedSingles = singles.toMutableList()
        val unusedPairs = pairs.toMutableList()

        val combinedGroups = ArrayList<PlayedHand>()
        // Keep bombs, rockets, straights, double straights
        val existingAirplanes = groups.filter { it.type == HandType.AIRPLANE }
        val nonAirplanes = groups.filter { it.type != HandType.AIRPLANE }
        combinedGroups.addAll(nonAirplanes)

        for (airplane in existingAirplanes) {
            val k = airplane.sequenceLength
            val nonHighSingles = unusedSingles.filter { it.mainRank.value < Rank.TWO.value }
            val nonHighPairs = unusedPairs.filter { it.mainRank.value < Rank.ACE.value }
            if (nonHighSingles.size >= k) {
                val kickers = nonHighSingles.take(k)
                unusedSingles.removeAll(kickers.toSet())
                val merged = (airplane.cards + kickers.flatMap { it.cards }).sorted()
                combinedGroups.add(
                    PlayedHand(HandType.AIRPLANE_WITH_SINGLES, airplane.mainRank, merged, k)
                )
            } else if (nonHighPairs.size >= k) {
                val kickers = nonHighPairs.take(k)
                unusedPairs.removeAll(kickers.toSet())
                val merged = (airplane.cards + kickers.flatMap { it.cards }).sorted()
                combinedGroups.add(
                    PlayedHand(HandType.AIRPLANE_WITH_PAIRS, airplane.mainRank, merged, k)
                )
            } else {
                combinedGroups.add(airplane)
            }
        }

        for (triple in triples) {
            val lowSingle = unusedSingles.firstOrNull { it.mainRank.value < Rank.TWO.value }
            val lowPair = unusedPairs.firstOrNull { it.mainRank.value < Rank.ACE.value }
            if (lowSingle != null && (lowPair == null || unusedSingles.size >= unusedPairs.size)) {
                unusedSingles.remove(lowSingle)
                combinedGroups.add(
                    PlayedHand(
                        HandType.TRIPLE_WITH_SINGLE,
                        triple.mainRank,
                        (triple.cards + lowSingle.cards).sorted(),
                        1
                    )
                )
            } else if (lowPair != null) {
                unusedPairs.remove(lowPair)
                combinedGroups.add(
                    PlayedHand(
                        HandType.TRIPLE_WITH_PAIR,
                        triple.mainRank,
                        (triple.cards + lowPair.cards).sorted(),
                        1
                    )
                )
            } else {
                combinedGroups.add(triple)
            }
        }

        combinedGroups.addAll(unusedPairs)
        combinedGroups.addAll(unusedSingles)

        val turns = combinedGroups.size
        val controlCount = countControls(hand)
        val strength = computeStrengthScore(
            hand = hand,
            turns = turns,
            bombCount = bombCount,
            hasRocket = hasRocket
        )

        return HandDecomposition(
            groups = combinedGroups,
            turns = turns,
            bombCount = bombCount,
            hasRocket = hasRocket,
            controlCount = controlCount,
            strengthScore = strength
        )
    }

    private fun extractAirplanes(pool: MutableList<Card>, out: MutableList<PlayedHand>) {
        while (true) {
            val byRank = pool.groupBy { it.rank.value }
            var bestStart = -1
            var bestLen = 0
            var r = Rank.THREE.value
            while (r <= Rank.SEQUENCE_MAX) {
                if ((byRank[r]?.size ?: 0) >= 3) {
                    var end = r
                    while (end <= Rank.SEQUENCE_MAX && (byRank[end]?.size ?: 0) >= 3) {
                        end++
                    }
                    val len = end - r
                    if (len >= 2 && len > bestLen) {
                        bestStart = r
                        bestLen = len
                    }
                    r = end
                } else {
                    r++
                }
            }
            if (bestStart == -1) break
            val picked = ArrayList<Card>(bestLen * 3)
            for (rankVal in bestStart until bestStart + bestLen) {
                val three = pool.filter { it.rank.value == rankVal }.take(3)
                picked.addAll(three)
                pool.removeAll(three.toSet())
            }
            out.add(
                PlayedHand(
                    HandType.AIRPLANE,
                    Rank.fromValue(bestStart + bestLen - 1),
                    picked.sorted(),
                    bestLen
                )
            )
        }
    }

    private fun extractStraights(pool: MutableList<Card>, out: MutableList<PlayedHand>) {
        while (true) {
            val byRank = pool.groupBy { it.rank.value }
            var foundStart = -1
            var foundLen = 0

            // Find candidate run of ranks <= ACE
            var r = Rank.THREE.value
            while (r <= Rank.SEQUENCE_MAX) {
                if ((byRank[r]?.size ?: 0) >= 1) {
                    var end = r
                    while (end <= Rank.SEQUENCE_MAX && (byRank[end]?.size ?: 0) >= 1) {
                        end++
                    }
                    val len = end - r
                    if (len >= 5) {
                        // Trim ends that are triples if the remaining sub-run is still >= 5
                        var s = r
                        var e = end - 1
                        while (e - s + 1 > 5 && (byRank[s]?.size ?: 0) == 3) s++
                        while (e - s + 1 > 5 && (byRank[e]?.size ?: 0) == 3) e--
                        val trimmedLen = e - s + 1
                        val triplesBroken = (s..e).count { (byRank[it]?.size ?: 0) == 3 }
                        // Only extract straight if it doesn't needlessly break multiple triples
                        if (trimmedLen >= 5 && triplesBroken <= trimmedLen / 3) {
                            foundStart = s
                            foundLen = trimmedLen
                            break
                        }
                    }
                    r = end
                } else {
                    r++
                }
            }

            if (foundStart == -1) break
            val picked = ArrayList<Card>(foundLen)
            for (rankVal in foundStart until foundStart + foundLen) {
                // Take the last card (lowest suit sortOrder, doesn't matter for rule)
                val card = pool.first { it.rank.value == rankVal }
                picked.add(card)
                pool.remove(card)
            }
            out.add(
                PlayedHand(
                    HandType.STRAIGHT,
                    Rank.fromValue(foundStart + foundLen - 1),
                    picked.sorted(),
                    foundLen
                )
            )
        }
    }

    private fun extractDoubleStraights(pool: MutableList<Card>, out: MutableList<PlayedHand>) {
        while (true) {
            val byRank = pool.groupBy { it.rank.value }
            var foundStart = -1
            var foundLen = 0
            var r = Rank.THREE.value
            while (r <= Rank.SEQUENCE_MAX) {
                if ((byRank[r]?.size ?: 0) >= 2) {
                    var end = r
                    while (end <= Rank.SEQUENCE_MAX && (byRank[end]?.size ?: 0) >= 2) {
                        end++
                    }
                    val len = end - r
                    if (len >= 3) {
                        foundStart = r
                        foundLen = len
                        break
                    }
                    r = end
                } else {
                    r++
                }
            }
            if (foundStart == -1) break
            val picked = ArrayList<Card>(foundLen * 2)
            for (rankVal in foundStart until foundStart + foundLen) {
                val two = pool.filter { it.rank.value == rankVal }.take(2)
                picked.addAll(two)
                pool.removeAll(two.toSet())
            }
            out.add(
                PlayedHand(
                    HandType.DOUBLE_STRAIGHT,
                    Rank.fromValue(foundStart + foundLen - 1),
                    picked.sorted(),
                    foundLen
                )
            )
        }
    }

    private fun countControls(hand: List<Card>): Int =
        hand.count { it.rank.value >= Rank.TWO.value }

    private fun computeStrengthScore(
        hand: List<Card>,
        turns: Int,
        bombCount: Int,
        hasRocket: Boolean
    ): Double {
        var score = 0.0
        for (card in hand) {
            when (card.rank) {
                Rank.RED_JOKER -> score += 4.0
                Rank.BLACK_JOKER -> score += 3.0
                Rank.TWO -> score += 2.0
                Rank.ACE -> score += 1.0
                Rank.KING -> score += 0.4
                else -> Unit
            }
        }
        if (hasRocket) score += 2.0
        score += bombCount * 5.0
        score += (10 - turns) * 0.6
        return score
    }
}
