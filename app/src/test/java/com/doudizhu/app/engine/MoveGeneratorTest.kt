package com.doudizhu.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveGeneratorTest {

    private val deck = Deck.createFullDeck()

    private fun cards(vararg ranks: Rank): List<Card> {
        val used = HashSet<Int>()
        return ranks.map { r ->
            val c = deck.first { it.rank == r && it.id !in used }
            used.add(c.id)
            c
        }
    }

    @Test
    fun generatesBeatingMovesForAllTypesAndEveryMoveIsLegal() {
        val richHand = cards(
            Rank.THREE, Rank.FOUR, Rank.FIVE, Rank.SIX, Rank.SEVEN, Rank.EIGHT,
            Rank.FOUR, Rank.FIVE, Rank.SIX,
            Rank.NINE, Rank.NINE, Rank.NINE,
            Rank.TEN, Rank.TEN, Rank.TEN,
            Rank.JACK, Rank.JACK,
            Rank.KING, Rank.KING, Rank.KING, Rank.KING,
            Rank.ACE, Rank.TWO,
            Rank.BLACK_JOKER, Rank.RED_JOKER
        )

        val targets = listOf(
            HandEvaluator.evaluate(cards(Rank.SEVEN))!!,
            HandEvaluator.evaluate(cards(Rank.THREE, Rank.THREE))!!,
            HandEvaluator.evaluate(cards(Rank.SEVEN, Rank.SEVEN, Rank.SEVEN))!!,
            HandEvaluator.evaluate(cards(Rank.FIVE, Rank.FIVE, Rank.FIVE, Rank.THREE))!!,
            HandEvaluator.evaluate(cards(Rank.FIVE, Rank.FIVE, Rank.FIVE, Rank.THREE, Rank.THREE))!!,
            HandEvaluator.evaluate(cards(Rank.THREE, Rank.FOUR, Rank.FIVE, Rank.SIX, Rank.SEVEN))!!,
            HandEvaluator.evaluate(cards(Rank.THREE, Rank.THREE, Rank.FOUR, Rank.FOUR, Rank.FIVE, Rank.FIVE))!!,
            HandEvaluator.evaluate(cards(Rank.THREE, Rank.THREE, Rank.THREE, Rank.FOUR, Rank.FOUR, Rank.FOUR))!!,
            HandEvaluator.evaluate(
                cards(Rank.THREE, Rank.THREE, Rank.THREE, Rank.FOUR, Rank.FOUR, Rank.FOUR, Rank.SEVEN, Rank.EIGHT)
            )!!,
            HandEvaluator.evaluate(
                cards(
                    Rank.THREE, Rank.THREE, Rank.THREE, Rank.FOUR, Rank.FOUR, Rank.FOUR,
                    Rank.SEVEN, Rank.SEVEN, Rank.EIGHT, Rank.EIGHT
                )
            )!!,
            HandEvaluator.evaluate(cards(Rank.FOUR, Rank.FOUR, Rank.FOUR, Rank.FOUR, Rank.THREE, Rank.FIVE))!!,
            HandEvaluator.evaluate(
                cards(Rank.FOUR, Rank.FOUR, Rank.FOUR, Rank.FOUR, Rank.THREE, Rank.THREE, Rank.FIVE, Rank.FIVE)
            )!!,
            HandEvaluator.evaluate(cards(Rank.SEVEN, Rank.SEVEN, Rank.SEVEN, Rank.SEVEN))!!
        )

        for (target in targets) {
            val moves = MoveGenerator.findBeatingMoves(richHand, target)
            assertTrue("Expected moves for target ${target.type}", moves.isNotEmpty())
            for (move in moves) {
                assertTrue(
                    "Generated move ${move.type} must legally beat ${target.type}",
                    HandEvaluator.canBeat(move, target)
                )
            }
            // Rocket should always be last when target isn't rocket
            assertEquals(HandType.ROCKET, moves.last().type)
        }
    }

    @Test
    fun leadingHintSuggestsWholeHandWhenOneTurnWin() {
        val straight = cards(Rank.FIVE, Rank.SIX, Rank.SEVEN, Rank.EIGHT, Rank.NINE)
        val hints = MoveGenerator.findLeadingHints(straight)
        assertTrue(hints.isNotEmpty())
        assertEquals(HandType.STRAIGHT, hints.first().type)
        assertEquals(5, hints.first().cards.size)
    }

    @Test
    fun rocketTargetHasNoBeatingMoves() {
        val hand = cards(Rank.TWO, Rank.TWO, Rank.TWO, Rank.TWO, Rank.ACE)
        val rocket = HandEvaluator.evaluate(cards(Rank.BLACK_JOKER, Rank.RED_JOKER))!!
        assertTrue(MoveGenerator.findBeatingMoves(hand, rocket).isEmpty())
    }
}
