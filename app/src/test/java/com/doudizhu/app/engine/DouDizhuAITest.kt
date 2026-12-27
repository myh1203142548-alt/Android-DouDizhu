package com.doudizhu.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DouDizhuAITest {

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
    fun biddingScalesWithHandStrengthAndRespectsCurrentHighest() {
        val monsterHand = cards(
            Rank.RED_JOKER, Rank.BLACK_JOKER,
            Rank.TWO, Rank.TWO, Rank.TWO,
            Rank.ACE, Rank.ACE, Rank.ACE, Rank.ACE,
            Rank.KING, Rank.QUEEN, Rank.JACK, Rank.TEN, Rank.NINE,
            Rank.EIGHT, Rank.SEVEN, Rank.SIX
        )
        val weakHand = cards(
            Rank.THREE, Rank.FOUR, Rank.SIX, Rank.SEVEN, Rank.NINE,
            Rank.TEN, Rank.JACK, Rank.THREE, Rank.FIVE, Rank.SEVEN,
            Rank.NINE, Rank.JACK, Rank.FOUR, Rank.SIX, Rank.EIGHT,
            Rank.TEN, Rank.QUEEN
        )

        val monsterBid = DouDizhuAI.decideBid(monsterHand, 0, Difficulty.HARD, Random(1))
        val weakBid = DouDizhuAI.decideBid(weakHand, 0, Difficulty.HARD, Random(1))
        assertEquals(3, monsterBid)
        assertEquals(0, weakBid)

        val mustBeZeroOrHigher = DouDizhuAI.decideBid(monsterHand, 3, Difficulty.HARD, Random(1))
        assertEquals(0, mustBeZeroOrHigher)
    }

    @Test
    fun aiWinsImmediatelyInOneTurn() {
        val straight = cards(Rank.FIVE, Rank.SIX, Rank.SEVEN, Rank.EIGHT, Rank.NINE)
        val leadCtx = AIContext(
            seat = Seat.RIGHT,
            hand = straight,
            role = Role.FARMER,
            landlordSeat = Seat.BOTTOM,
            lastPlay = null,
            lastPlaySeat = null,
            remainingCounts = mapOf(Seat.BOTTOM to 8, Seat.RIGHT to 5, Seat.LEFT to 7),
            playedCards = emptyList(),
            difficulty = Difficulty.HARD
        )
        val play = DouDizhuAI.decidePlay(leadCtx)
        assertNotNull(play)
        assertEquals(HandType.STRAIGHT, play?.type)
        assertEquals(5, play?.cards?.size)
    }

    @Test
    fun hardFarmerDoesNotOvertakeStrongTeammatePlayWhenTeammateAlmostOut() {
        val myHand = cards(Rank.RED_JOKER, Rank.TWO, Rank.THREE, Rank.FOUR, Rank.FIVE)
        val matePlay = HandEvaluator.evaluate(cards(Rank.ACE))!!
        val ctx = AIContext(
            seat = Seat.RIGHT,
            hand = myHand,
            role = Role.FARMER,
            landlordSeat = Seat.BOTTOM,
            lastPlay = matePlay,
            lastPlaySeat = Seat.LEFT,
            remainingCounts = mapOf(Seat.BOTTOM to 6, Seat.RIGHT to 5, Seat.LEFT to 2),
            playedCards = emptyList(),
            difficulty = Difficulty.HARD
        )
        val decision = DouDizhuAI.decidePlay(ctx)
        assertNull("Farmer should let 2-card teammate keep the lead", decision)
    }

    @Test
    fun hardGatekeeperBlocksOneCardOpponentWithHighestSingle() {
        val myHand = cards(Rank.THREE, Rank.SEVEN, Rank.ACE, Rank.TWO)
        val ctx = AIContext(
            seat = Seat.LEFT,
            hand = myHand,
            role = Role.FARMER,
            landlordSeat = Seat.BOTTOM, // Next seat after LEFT is BOTTOM (1 card left)
            lastPlay = null,
            lastPlaySeat = null,
            remainingCounts = mapOf(Seat.BOTTOM to 1, Seat.RIGHT to 5, Seat.LEFT to 4),
            playedCards = emptyList(),
            difficulty = Difficulty.HARD
        )
        val lead = DouDizhuAI.decidePlay(ctx)
        assertNotNull(lead)
        assertEquals(HandType.SINGLE, lead?.type)
        assertEquals(Rank.TWO, lead?.mainRank)
    }

    @Test
    fun fiftyFullAiGamesCompleteLegallyWithoutExceptions() {
        val difficulties = listOf(Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD)
        for (gameIdx in 0 until 50) {
            val rng = Random(1000 + gameIdx)
            val difficulty = difficulties[gameIdx % difficulties.size]
            val deal = Deck.deal(rng)

            val hands = mutableMapOf(
                Seat.BOTTOM to deal.bottom.toMutableList(),
                Seat.RIGHT to deal.right.toMutableList(),
                Seat.LEFT to deal.left.toMutableList()
            )

            // Bidding
            var highestBid = 0
            var landlordSeat: Seat? = null
            var bidder = Seat.entries[gameIdx % 3]
            for (step in 0 until 3) {
                val bid = DouDizhuAI.decideBid(hands.getValue(bidder), highestBid, difficulty, rng)
                assertTrue(bid == 0 || (bid in 1..3 && bid > highestBid))
                if (bid > highestBid) {
                    highestBid = bid
                    landlordSeat = bidder
                    if (bid == 3) break
                }
                bidder = bidder.next()
            }
            val finalLandlord = landlordSeat ?: Seat.BOTTOM
            hands.getValue(finalLandlord).addAll(deal.bottomCards)
            hands.getValue(finalLandlord).sort()

            val roles = Seat.entries.associateWith { s ->
                if (s == finalLandlord) Role.LANDLORD else Role.FARMER
            }

            // Play loop
            val playedCards = ArrayList<Card>(54)
            var currentSeat = finalLandlord
            var lastPlay: PlayedHand? = null
            var lastPlaySeat: Seat? = null
            var turns = 0
            var winner: Seat? = null

            while (turns < 200 && winner == null) {
                turns++
                if (lastPlaySeat == currentSeat) {
                    lastPlay = null
                    lastPlaySeat = null
                }
                val currentHand = hands.getValue(currentSeat)
                val ctx = AIContext(
                    seat = currentSeat,
                    hand = currentHand.toList(),
                    role = roles.getValue(currentSeat),
                    landlordSeat = finalLandlord,
                    lastPlay = lastPlay,
                    lastPlaySeat = lastPlaySeat,
                    remainingCounts = hands.mapValues { it.value.size },
                    playedCards = playedCards.toList(),
                    difficulty = difficulty
                )
                val move = DouDizhuAI.decidePlay(ctx, rng)
                if (lastPlay == null) {
                    assertNotNull("Leading AI must never pass (game $gameIdx)", move)
                }
                if (move != null) {
                    assertNotNull(HandEvaluator.evaluate(move.cards, lastPlay))
                    if (lastPlay != null) {
                        assertTrue(HandEvaluator.canBeat(move, lastPlay))
                    }
                    val cardIds = move.cards.map { it.id }.toSet()
                    assertTrue(currentHand.map { it.id }.containsAll(cardIds))
                    currentHand.removeAll { it.id in cardIds }
                    playedCards.addAll(move.cards)
                    lastPlay = move
                    lastPlaySeat = currentSeat

                    // Card conservation invariant
                    val totalRemaining = hands.values.sumOf { it.size }
                    assertEquals(54, totalRemaining + playedCards.size)

                    if (currentHand.isEmpty()) {
                        winner = currentSeat
                    }
                }
                currentSeat = currentSeat.next()
            }

            assertNotNull("Game $gameIdx failed to finish within 200 turns", winner)
        }
    }
}
