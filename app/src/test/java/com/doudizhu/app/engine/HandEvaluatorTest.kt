package com.doudizhu.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandEvaluatorTest {

    private val deck = Deck.createFullDeck()

    private fun cards(vararg ranks: Rank): List<Card> {
        val usedIds = HashSet<Int>()
        return ranks.map { rank ->
            val card = deck.first { it.rank == rank && it.id !in usedIds }
            usedIds.add(card.id)
            card
        }
    }

    @Test
    fun recognizesAll14HandTypes() {
        val single = HandEvaluator.evaluate(cards(Rank.SEVEN))
        assertEquals(HandType.SINGLE, single?.type)
        assertEquals(Rank.SEVEN, single?.mainRank)

        val pair = HandEvaluator.evaluate(cards(Rank.JACK, Rank.JACK))
        assertEquals(HandType.PAIR, pair?.type)
        assertEquals(Rank.JACK, pair?.mainRank)

        val triple = HandEvaluator.evaluate(cards(Rank.EIGHT, Rank.EIGHT, Rank.EIGHT))
        assertEquals(HandType.TRIPLE, triple?.type)
        assertEquals(Rank.EIGHT, triple?.mainRank)

        val tripleOne = HandEvaluator.evaluate(cards(Rank.NINE, Rank.NINE, Rank.NINE, Rank.FOUR))
        assertEquals(HandType.TRIPLE_WITH_SINGLE, tripleOne?.type)
        assertEquals(Rank.NINE, tripleOne?.mainRank)

        val tripleTwo = HandEvaluator.evaluate(cards(Rank.KING, Rank.KING, Rank.KING, Rank.FIVE, Rank.FIVE))
        assertEquals(HandType.TRIPLE_WITH_PAIR, tripleTwo?.type)
        assertEquals(Rank.KING, tripleTwo?.mainRank)

        val straight = HandEvaluator.evaluate(cards(Rank.TEN, Rank.JACK, Rank.QUEEN, Rank.KING, Rank.ACE))
        assertEquals(HandType.STRAIGHT, straight?.type)
        assertEquals(Rank.ACE, straight?.mainRank)
        assertEquals(5, straight?.sequenceLength)

        val doubleStraight = HandEvaluator.evaluate(
            cards(Rank.THREE, Rank.THREE, Rank.FOUR, Rank.FOUR, Rank.FIVE, Rank.FIVE)
        )
        assertEquals(HandType.DOUBLE_STRAIGHT, doubleStraight?.type)
        assertEquals(Rank.FIVE, doubleStraight?.mainRank)
        assertEquals(3, doubleStraight?.sequenceLength)

        val airplane = HandEvaluator.evaluate(
            cards(Rank.SIX, Rank.SIX, Rank.SIX, Rank.SEVEN, Rank.SEVEN, Rank.SEVEN)
        )
        assertEquals(HandType.AIRPLANE, airplane?.type)
        assertEquals(Rank.SEVEN, airplane?.mainRank)
        assertEquals(2, airplane?.sequenceLength)

        val airplaneSingles = HandEvaluator.evaluate(
            cards(
                Rank.FOUR, Rank.FOUR, Rank.FOUR,
                Rank.FIVE, Rank.FIVE, Rank.FIVE,
                Rank.THREE, Rank.NINE
            )
        )
        assertEquals(HandType.AIRPLANE_WITH_SINGLES, airplaneSingles?.type)
        assertEquals(Rank.FIVE, airplaneSingles?.mainRank)
        assertEquals(2, airplaneSingles?.sequenceLength)

        val airplanePairs = HandEvaluator.evaluate(
            cards(
                Rank.SEVEN, Rank.SEVEN, Rank.SEVEN,
                Rank.EIGHT, Rank.EIGHT, Rank.EIGHT,
                Rank.THREE, Rank.THREE,
                Rank.JACK, Rank.JACK
            )
        )
        assertEquals(HandType.AIRPLANE_WITH_PAIRS, airplanePairs?.type)
        assertEquals(Rank.EIGHT, airplanePairs?.mainRank)
        assertEquals(2, airplanePairs?.sequenceLength)

        val fourTwoSingles = HandEvaluator.evaluate(
            cards(Rank.TEN, Rank.TEN, Rank.TEN, Rank.TEN, Rank.THREE, Rank.SEVEN)
        )
        assertEquals(HandType.FOUR_WITH_TWO_SINGLES, fourTwoSingles?.type)
        assertEquals(Rank.TEN, fourTwoSingles?.mainRank)

        val fourTwoPairs = HandEvaluator.evaluate(
            cards(Rank.QUEEN, Rank.QUEEN, Rank.QUEEN, Rank.QUEEN, Rank.FOUR, Rank.FOUR, Rank.SIX, Rank.SIX)
        )
        assertEquals(HandType.FOUR_WITH_TWO_PAIRS, fourTwoPairs?.type)
        assertEquals(Rank.QUEEN, fourTwoPairs?.mainRank)

        val bomb = HandEvaluator.evaluate(cards(Rank.ACE, Rank.ACE, Rank.ACE, Rank.ACE))
        assertEquals(HandType.BOMB, bomb?.type)
        assertEquals(Rank.ACE, bomb?.mainRank)

        val rocket = HandEvaluator.evaluate(cards(Rank.BLACK_JOKER, Rank.RED_JOKER))
        assertEquals(HandType.ROCKET, rocket?.type)
    }

    @Test
    fun rejectsInvalidPatterns() {
        // Straight cannot include 2 or Jokers
        assertNull(HandEvaluator.evaluate(cards(Rank.JACK, Rank.QUEEN, Rank.KING, Rank.ACE, Rank.TWO)))
        assertNull(HandEvaluator.evaluate(cards(Rank.TEN, Rank.JACK, Rank.QUEEN, Rank.KING, Rank.BLACK_JOKER)))

        // Straight must be >= 5 cards
        assertNull(HandEvaluator.evaluate(cards(Rank.THREE, Rank.FOUR, Rank.FIVE, Rank.SIX)))

        // Double straight must be >= 3 pairs and exclude 2
        assertNull(HandEvaluator.evaluate(cards(Rank.THREE, Rank.THREE, Rank.FOUR, Rank.FOUR)))
        assertNull(HandEvaluator.evaluate(cards(Rank.KING, Rank.KING, Rank.ACE, Rank.ACE, Rank.TWO, Rank.TWO)))

        // Non-consecutive airplane invalid
        assertNull(HandEvaluator.evaluate(cards(Rank.THREE, Rank.THREE, Rank.THREE, Rank.FIVE, Rank.FIVE, Rank.FIVE)))

        // Four of a kind must NEVER evaluate as TRIPLE_WITH_SINGLE
        val bombAll = HandEvaluator.evaluateAll(cards(Rank.FIVE, Rank.FIVE, Rank.FIVE, Rank.FIVE))
        assertEquals(1, bombAll.size)
        assertEquals(HandType.BOMB, bombAll.first().type)

        // Mismatched airplane wings
        assertNull(
            HandEvaluator.evaluate(
                cards(Rank.THREE, Rank.THREE, Rank.THREE, Rank.FOUR, Rank.FOUR, Rank.FOUR, Rank.SIX)
            )
        )
    }

    @Test
    fun resolvesAmbiguousPatternsProperly() {
        // 333 444 555 666 -> leads as 4-plane, and can also beat a 3-plane + 3 singles!
        val twelveCards = cards(
            Rank.THREE, Rank.THREE, Rank.THREE,
            Rank.FOUR, Rank.FOUR, Rank.FOUR,
            Rank.FIVE, Rank.FIVE, Rank.FIVE,
            Rank.SIX, Rank.SIX, Rank.SIX
        )
        val leadEval = HandEvaluator.evaluate(twelveCards)
        assertNotNull(leadEval)
        assertEquals(HandType.AIRPLANE, leadEval?.type)
        assertEquals(4, leadEval?.sequenceLength)

        val target3Plane = HandEvaluator.evaluate(
            cards(
                Rank.THREE, Rank.THREE, Rank.THREE,
                Rank.FOUR, Rank.FOUR, Rank.FOUR,
                Rank.FIVE, Rank.FIVE, Rank.FIVE,
                Rank.SEVEN, Rank.EIGHT, Rank.NINE
            )
        )!!
        val beatingEval = HandEvaluator.evaluate(twelveCards, targetToBeat = target3Plane)
        assertNotNull(beatingEval)
        assertEquals(HandType.AIRPLANE_WITH_SINGLES, beatingEval?.type)
        assertEquals(Rank.SIX, beatingEval?.mainRank)
        assertEquals(3, beatingEval?.sequenceLength)

        // 5555 33 -> FOUR_WITH_TWO_SINGLES
        val fourWithPairAsTwoSingles = HandEvaluator.evaluate(
            cards(Rank.FIVE, Rank.FIVE, Rank.FIVE, Rank.FIVE, Rank.THREE, Rank.THREE)
        )
        assertEquals(HandType.FOUR_WITH_TWO_SINGLES, fourWithPairAsTwoSingles?.type)
        assertEquals(Rank.FIVE, fourWithPairAsTwoSingles?.mainRank)

        // 3333 4444 -> ambiguous: both AIRPLANE_WITH_SINGLES(len=2, mainRank=4) and FOUR_WITH_TWO_PAIRS(mainRank=4)
        val doubleQuad = cards(
            Rank.THREE, Rank.THREE, Rank.THREE, Rank.THREE,
            Rank.FOUR, Rank.FOUR, Rank.FOUR, Rank.FOUR
        )
        val doubleQuadAll = HandEvaluator.evaluateAll(doubleQuad)
        assertTrue(doubleQuadAll.any { it.type == HandType.FOUR_WITH_TWO_PAIRS && it.mainRank == Rank.FOUR })
        assertTrue(doubleQuadAll.any { it.type == HandType.AIRPLANE_WITH_SINGLES && it.mainRank == Rank.FOUR && it.sequenceLength == 2 })

        val targetFourPairs3 = HandEvaluator.evaluate(
            cards(Rank.THREE, Rank.THREE, Rank.THREE, Rank.THREE, Rank.FIVE, Rank.FIVE, Rank.SIX, Rank.SIX)
        )!!
        val beatingFourPairs = HandEvaluator.evaluate(doubleQuad, targetToBeat = targetFourPairs3)
        assertEquals(HandType.FOUR_WITH_TWO_PAIRS, beatingFourPairs?.type)
        assertEquals(Rank.FOUR, beatingFourPairs?.mainRank)
    }

    @Test
    fun canBeatMatrix() {
        val single5 = HandEvaluator.evaluate(cards(Rank.FIVE))!!
        val singleAce = HandEvaluator.evaluate(cards(Rank.ACE))!!
        val singleTwo = HandEvaluator.evaluate(cards(Rank.TWO))!!
        val pairFour = HandEvaluator.evaluate(cards(Rank.FOUR, Rank.FOUR))!!
        val straight5 = HandEvaluator.evaluate(cards(Rank.THREE, Rank.FOUR, Rank.FIVE, Rank.SIX, Rank.SEVEN))!!
        val straight6 = HandEvaluator.evaluate(cards(Rank.FOUR, Rank.FIVE, Rank.SIX, Rank.SEVEN, Rank.EIGHT, Rank.NINE))!!
        val bomb3 = HandEvaluator.evaluate(cards(Rank.THREE, Rank.THREE, Rank.THREE, Rank.THREE))!!
        val bombKing = HandEvaluator.evaluate(cards(Rank.KING, Rank.KING, Rank.KING, Rank.KING))!!
        val rocket = HandEvaluator.evaluate(cards(Rank.BLACK_JOKER, Rank.RED_JOKER))!!

        assertTrue(HandEvaluator.canBeat(singleAce, single5))
        assertTrue(HandEvaluator.canBeat(singleTwo, singleAce))
        assertFalse(HandEvaluator.canBeat(single5, singleAce))
        assertFalse(HandEvaluator.canBeat(pairFour, single5))
        assertFalse(HandEvaluator.canBeat(straight6, straight5))

        assertTrue(HandEvaluator.canBeat(bomb3, singleTwo))
        assertTrue(HandEvaluator.canBeat(bomb3, straight5))
        assertTrue(HandEvaluator.canBeat(bombKing, bomb3))
        assertFalse(HandEvaluator.canBeat(bomb3, bombKing))

        assertTrue(HandEvaluator.canBeat(rocket, bombKing))
        assertFalse(HandEvaluator.canBeat(bombKing, rocket))
    }
}
