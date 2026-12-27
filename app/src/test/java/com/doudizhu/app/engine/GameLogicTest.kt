package com.doudizhu.app.engine

import com.doudizhu.app.game.GameRules
import com.doudizhu.app.game.SeatState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameLogicTest {

    @Test
    fun deckDealProduces54UniqueCardsAcrossAllSeatsAndBottom() {
        val deal = Deck.deal(Random(42))
        assertEquals(17, deal.bottom.size)
        assertEquals(17, deal.right.size)
        assertEquals(17, deal.left.size)
        assertEquals(3, deal.bottomCards.size)

        val allIds = (deal.bottom + deal.right + deal.left + deal.bottomCards).map { it.id }.toSet()
        assertEquals(54, allIds.size)
    }

    @Test
    fun settlementDetectsSpringAntiSpringAndIsZeroSumWithAsymmetricDoubling() {
        val seats = mapOf(
            Seat.BOTTOM to SeatState(Seat.BOTTOM, "我", Role.LANDLORD, doubleMultiplier = 2),
            Seat.LEFT to SeatState(Seat.LEFT, "阿强", Role.FARMER, doubleMultiplier = 4),
            Seat.RIGHT to SeatState(Seat.RIGHT, "小美", Role.FARMER, doubleMultiplier = 1)
        )

        // Spring: landlord wins with 0 farmer plays, 1 bomb, bid 3, ante 100
        // commonMult = 3 * 2^1 * 2(spring) = 12
        // left farmer stake = 100 * 12 * 2 * 4 = 9600
        // right farmer stake = 100 * 12 * 2 * 1 = 2400
        // landlord receives +12000
        val springSettlement = GameRules.computeSettlement(
            winner = Seat.BOTTOM,
            landlordSeat = Seat.BOTTOM,
            seats = seats,
            baseBid = 3,
            baseAnte = 100,
            bombCount = 1,
            landlordPlayCount = 6,
            farmerPlayCount = 0
        )
        assertTrue(springSettlement.isSpring)
        assertFalse(springSettlement.isAntiSpring)
        assertTrue(springSettlement.humanWon)
        assertEquals(12_000, springSettlement.humanBeanDelta)
        assertEquals(0, springSettlement.seats.sumOf { it.beanDelta })

        // Anti-Spring: farmer wins when landlord only played 1 hand
        val antiSpringSettlement = GameRules.computeSettlement(
            winner = Seat.LEFT,
            landlordSeat = Seat.BOTTOM,
            seats = seats,
            baseBid = 2,
            baseAnte = 100,
            bombCount = 0,
            landlordPlayCount = 1,
            farmerPlayCount = 5
        )
        assertFalse(antiSpringSettlement.isSpring)
        assertTrue(antiSpringSettlement.isAntiSpring)
        assertFalse(antiSpringSettlement.humanWon)
        assertEquals(0, antiSpringSettlement.seats.sumOf { it.beanDelta })
    }

    @Test
    fun cardCounterTracksExactUnseenCardsAcrossDealPickupAndPlays() {
        val deal = Deck.deal(Random(99))
        val initialCounts = GameRules.computeUnseenRankCounts(
            humanHand = deal.bottom,
            playedHistory = emptyList()
        )
        // Before landlord pickup: 54 - 17 = 37 unseen cards (left + right + bottomCards)
        assertEquals(37, initialCounts.values.sum())

        // Human becomes landlord and picks up 3 bottom cards -> 34 unseen cards
        val humanLandlordHand = (deal.bottom + deal.bottomCards).sorted()
        val afterHumanPickup = GameRules.computeUnseenRankCounts(
            humanHand = humanLandlordHand,
            playedHistory = emptyList()
        )
        assertEquals(34, afterHumanPickup.values.sum())

        // Human plays 2 cards -> unseen stays 34
        val humanPlay = humanLandlordHand.take(2)
        val afterHumanPlay = GameRules.computeUnseenRankCounts(
            humanHand = humanLandlordHand.drop(2),
            playedHistory = humanPlay
        )
        assertEquals(34, afterHumanPlay.values.sum())

        // AI plays 3 cards -> unseen drops to 31
        val aiPlay = deal.left.take(3)
        val afterAiPlay = GameRules.computeUnseenRankCounts(
            humanHand = humanLandlordHand.drop(2),
            playedHistory = humanPlay + aiPlay
        )
        assertEquals(31, afterAiPlay.values.sum())
    }
}
