package com.doudizhu.app.lan

import com.doudizhu.app.engine.AIContext
import com.doudizhu.app.engine.Deck
import com.doudizhu.app.engine.Difficulty
import com.doudizhu.app.engine.DouDizhuAI
import com.doudizhu.app.engine.HandType
import com.doudizhu.app.engine.PlayedHand
import com.doudizhu.app.engine.Rank
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.EffectStyle
import com.doudizhu.app.game.GamePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

class LanMultiplayerTest {

    private val deckById = Deck.createFullDeck().associateBy { it.id }

    @Test
    fun seatMapperRoundTripsAllPerspectives() {
        for (viewer in 0..2) {
            for (target in 0..2) {
                val local = SeatMapper.canonicalToLocal(target, viewer)
                assertEquals(target, SeatMapper.localToCanonical(local, viewer))
            }
            assertEquals(Seat.BOTTOM, SeatMapper.canonicalToLocal(viewer, viewer))
            assertEquals(Seat.RIGHT, SeatMapper.canonicalToLocal((viewer + 1) % 3, viewer))
            assertEquals(Seat.LEFT, SeatMapper.canonicalToLocal((viewer + 2) % 3, viewer))
        }
    }

    @Test
    fun jsonCodecRoundTripsAllMessageTypesAndBeacons() {
        val lobby = LanLobbyState(
            roomId = "room-1",
            roomName = "好友欢乐桌",
            roomTierId = RoomTier.CLASSIC.id,
            hostIp = "192.168.43.1",
            tcpPort = LanConstants.DEFAULT_TCP_PORT,
            seats = listOf(
                LanLobbySeat(0, "房主\n测试", isHost = true, isHuman = true, connected = true, beans = 12000),
                LanLobbySeat(1, "小明", isHost = false, isHuman = true, connected = true, beans = 9800),
                LanLobbySeat(2, "小美", isHost = false, isHuman = false, connected = false, beans = 16200)
            ),
            inMatch = false
        )
        val engine = LanMatchEngine()
        engine.configureSeats(lobby.seats, RoomTier.CLASSIC)
        val snap = engine.startNewRound(Random(11), forcedStartingBidder = 0)

        val messages: List<LanMessage> = listOf(
            LanMessage.Hello("玩家甲", 10000),
            LanMessage.ActionBid(2),
            LanMessage.ActionDouble(4),
            LanMessage.ActionPlay(listOf(0, 1, 2)),
            LanMessage.ActionPass,
            LanMessage.Ping(123456789L),
            LanMessage.Leave,
            LanMessage.Welcome(1, "欢乐桌", RoomTier.MASTER.id, "房主"),
            LanMessage.ErrorMsg("房间已满"),
            LanMessage.LobbySync(lobby),
            LanMessage.StateSync(snap),
            LanMessage.Pong(987654321L),
            LanMessage.RoomClosed("房主解散")
        )

        for (msg in messages) {
            val encoded = LanJsonCodec.encodeMessage(msg)
            assertFalse("NDJSON message must be single-line: $encoded", encoded.contains('\n'))
            val decoded = LanJsonCodec.decodeMessage(encoded)
            assertEquals("Round-trip mismatch for $msg", msg, decoded)
        }

        val probe = LanJsonCodec.encodeDiscoverProbe()
        assertTrue(LanJsonCodec.isDiscoverProbe(probe))
        assertFalse(LanJsonCodec.isDiscoverProbe("{\"hello\":1}"))

        val beacon = LanRoomBeacon(
            roomId = "r-42",
            roomName = "热点房",
            hostName = "阿强",
            hostIp = "0.0.0.0",
            tcpPort = 45888,
            roomTierId = RoomTier.MASTER.id,
            humanCount = 2,
            maxHumans = 3
        )
        val beaconJson = LanJsonCodec.encodeBeacon(beacon)
        val parsedBeacon = LanJsonCodec.decodeBeacon(beaconJson, senderIp = "192.168.43.1", nowMs = 555L)
        assertNotNull(parsedBeacon)
        assertEquals("192.168.43.1", parsedBeacon?.hostIp)
        assertEquals(2, parsedBeacon?.humanCount)
        assertEquals(555L, parsedBeacon?.lastSeenMs)
        assertNull(LanJsonCodec.decodeMessage("{bad json"))
    }

    @Test
    fun matchEngineEnforcesHiddenCardPrivacyAcrossPhases() {
        val engine = LanMatchEngine()
        engine.configureSeats(
            listOf(
                LanLobbySeat(0, "房主", true, true, true, 10000),
                LanLobbySeat(1, "好友1", false, true, true, 10000),
                LanLobbySeat(2, "好友2", false, true, true, 10000)
            ),
            RoomTier.CLASSIC
        )

        engine.startNewRound(Random(7), forcedStartingBidder = 0)
        for (viewer in 0..2) {
            val proj = engine.projectForSeat(viewer)
            assertFalse(proj.bottomCardsRevealed)
            assertTrue(proj.bottomCardIds.isEmpty())
            for (s in proj.seats) {
                assertEquals(17, s.cardCount)
                if (s.canonicalSeat == viewer) {
                    assertEquals(17, s.cardIds.size)
                } else {
                    assertTrue("Opponent cards must be hidden during bidding", s.cardIds.isEmpty())
                }
            }
        }

        // Seat 0 bids 3 -> enters DOUBLING and reveals bottom cards
        assertTrue(engine.applyBid(0, 3))
        for (viewer in 0..2) {
            val proj = engine.projectForSeat(viewer)
            assertEquals(GamePhase.DOUBLING, proj.phase)
            assertTrue(proj.bottomCardsRevealed)
            assertEquals(3, proj.bottomCardIds.size)
            for (s in proj.seats) {
                val expectedCount = if (s.canonicalSeat == 0) 20 else 17
                assertEquals(expectedCount, s.cardCount)
                if (s.canonicalSeat == viewer) {
                    assertEquals(expectedCount, s.cardIds.size)
                } else {
                    assertTrue("Opponent cards must remain hidden during doubling", s.cardIds.isEmpty())
                }
            }
        }

        // All double -> drive to SETTLEMENT using AI
        assertTrue(engine.applyDouble(0, 1))
        assertTrue(engine.applyDouble(1, 2))
        assertTrue(engine.applyDouble(2, 1))

        var steps = 0
        while (engine.phase == GamePhase.PLAYING && steps < 200) {
            steps++
            val seat = engine.currentTurnCanonical
            val move = DouDizhuAI.decidePlay(engine.computeAiContext(seat), Random(steps))
            if (move == null) {
                assertTrue(engine.applyPass(seat))
            } else {
                assertTrue(engine.applyPlay(seat, move.cards.map { it.id }))
            }
        }

        assertEquals(GamePhase.SETTLEMENT, engine.phase)
        val endSnap = engine.projectForSeat(1)
        assertNotNull(endSnap.settlement)
        assertEquals(0, endSnap.settlement!!.seats.sumOf { it.beanDelta })
        // At settlement all remaining hands are revealed consistently
        for (s in endSnap.seats) {
            assertEquals(s.cardCount, s.cardIds.size)
        }
    }

    @Test
    fun threePlayerRealTcpMatchCompletesWithZeroSumSettlement() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val lobbyReady = CountDownLatch(1)
        val allSettled = CountDownLatch(3)

        val hostEnd = AtomicReference<LanGameSnapshot?>(null)
        val client1End = AtomicReference<LanGameSnapshot?>(null)
        val client2End = AtomicReference<LanGameSnapshot?>(null)

        val hostLastSeq = AtomicLong(-1L)
        val c1LastSeq = AtomicLong(-1L)
        val c2LastSeq = AtomicLong(-1L)
        val c1Seat = java.util.concurrent.atomic.AtomicInteger(-1)
        val c2Seat = java.util.concurrent.atomic.AtomicInteger(-1)

        lateinit var host: LanHostServer
        lateinit var client1: LanClientSession
        lateinit var client2: LanClientSession

        fun drivePlayer(
            mySeat: Int,
            snap: LanGameSnapshot,
            lastSeq: AtomicLong,
            sendBid: (Int) -> Unit,
            sendDouble: (Int) -> Unit,
            sendPlay: (List<Int>) -> Unit,
            sendPass: () -> Unit
        ) {
            if (snap.seq <= lastSeq.get()) return
            lastSeq.set(snap.seq)
            val myHand = snap.seats.first { it.canonicalSeat == mySeat }.cardIds
                .mapNotNull { deckById[it] }.sorted()
            scope.launch {
                when (snap.phase) {
                    GamePhase.BIDDING -> {
                        if (snap.currentTurnCanonical == mySeat) {
                            val bid = DouDizhuAI.decideBid(myHand, snap.highestBid, Difficulty.NORMAL, Random(mySeat + snap.seq.toInt()))
                            sendBid(bid)
                        }
                    }
                    GamePhase.DOUBLING -> {
                        if (mySeat !in snap.doubledCanonicals) {
                            val role = snap.seats.first { it.canonicalSeat == mySeat }.role
                            val mult = DouDizhuAI.decideDouble(myHand, role, Difficulty.NORMAL, Random(mySeat + 10))
                            sendDouble(mult)
                        }
                    }
                    GamePhase.PLAYING -> {
                        if (snap.currentTurnCanonical == mySeat) {
                            val lastPlay = if (snap.lastTablePlayCanonical != mySeat &&
                                snap.lastTablePlayType != null &&
                                snap.lastTablePlayMainRank != null
                            ) {
                                PlayedHand(
                                    type = snap.lastTablePlayType,
                                    mainRank = Rank.fromValue(snap.lastTablePlayMainRank),
                                    cards = snap.lastTablePlayCardIds.mapNotNull { deckById[it] }.sorted(),
                                    sequenceLength = snap.lastTablePlaySeqLen
                                )
                            } else {
                                null
                            }
                            val landlord = snap.landlordCanonical ?: 0
                            val remainingMap = snap.seats.associate {
                                SeatMapper.canonicalToLocal(it.canonicalSeat, mySeat) to it.cardCount
                            }
                            val ctx = AIContext(
                                seat = Seat.BOTTOM,
                                hand = myHand,
                                role = snap.seats.first { it.canonicalSeat == mySeat }.role,
                                landlordSeat = SeatMapper.canonicalToLocal(landlord, mySeat),
                                lastPlay = lastPlay,
                                lastPlaySeat = if (lastPlay == null) null else snap.lastTablePlayCanonical?.let {
                                    SeatMapper.canonicalToLocal(it, mySeat)
                                },
                                remainingCounts = remainingMap,
                                playedCards = snap.playedHistoryIds.mapNotNull { deckById[it] },
                                difficulty = Difficulty.NORMAL
                            )
                            val move = DouDizhuAI.decidePlay(ctx, Random(mySeat + snap.seq.toInt()))
                            if (move == null) sendPass() else sendPlay(move.cards.map { it.id })
                        }
                    }
                    GamePhase.SETTLEMENT -> Unit
                    GamePhase.IDLE -> Unit
                }
            }
        }

        try {
            host = LanHostServer(
                scope = scope,
                onLobbyChanged = { lobby ->
                    if (lobby.seats.count { it.isHuman && it.connected } == 3) {
                        lobbyReady.countDown()
                    }
                },
                onHostSnapshot = { snap ->
                    if (snap.phase == GamePhase.SETTLEMENT) {
                        if (hostEnd.compareAndSet(null, snap)) allSettled.countDown()
                    } else {
                        drivePlayer(
                            0, snap, hostLastSeq,
                            host::submitHostBid, host::submitHostDouble, host::submitHostPlay, host::submitHostPass
                        )
                    }
                },
                onStatusMessage = { _, _ -> },
                aiDelayMsProvider = { 10L },
                bindPort = 0,
                enableDiscovery = false
            )
            host.startHost("测试房", "房主", 10000, RoomTier.CLASSIC)

            client1 = LanClientSession(
                scope = scope,
                onWelcome = { w -> c1Seat.set(w.assignedSeat) },
                onLobbySync = {},
                onStateSync = { snap ->
                    if (snap.phase == GamePhase.SETTLEMENT) {
                        if (client1End.compareAndSet(null, snap)) allSettled.countDown()
                    } else {
                        val seat = c1Seat.get()
                        if (seat in 1..2) {
                            drivePlayer(
                                seat, snap, c1LastSeq,
                                client1::sendBid, client1::sendDouble, client1::sendPlay, client1::sendPass
                            )
                        }
                    }
                },
                onError = {},
                onDisconnected = {}
            )
            client2 = LanClientSession(
                scope = scope,
                onWelcome = { w -> c2Seat.set(w.assignedSeat) },
                onLobbySync = {},
                onStateSync = { snap ->
                    if (snap.phase == GamePhase.SETTLEMENT) {
                        if (client2End.compareAndSet(null, snap)) allSettled.countDown()
                    } else {
                        val seat = c2Seat.get()
                        if (seat in 1..2) {
                            drivePlayer(
                                seat, snap, c2LastSeq,
                                client2::sendBid, client2::sendDouble, client2::sendPlay, client2::sendPass
                            )
                        }
                    }
                },
                onError = {},
                onDisconnected = {}
            )

            client1.connect("127.0.0.1", host.actualPort, "小明", 10000)
            client2.connect("127.0.0.1", host.actualPort, "小红", 10000)

            assertTrue("Expected 3 humans in lobby", lobbyReady.await(5, TimeUnit.SECONDS))
            host.startMatch()
            assertTrue("Expected all 3 devices to reach SETTLEMENT", allSettled.await(15, TimeUnit.SECONDS))

            val h = hostEnd.get()!!.settlement!!
            val c1 = client1End.get()!!.settlement!!
            val c2 = client2End.get()!!.settlement!!

            assertEquals(h.landlordWon, c1.landlordWon)
            assertEquals(h.landlordWon, c2.landlordWon)
            assertEquals(0, h.seats.sumOf { it.beanDelta })
            assertEquals(h.seats.map { it.beanDelta }, c1.seats.map { it.beanDelta })
            assertEquals(h.seats.map { it.beanDelta }, c2.seats.map { it.beanDelta })
        } finally {
            runCatching { client1.disconnect(false) }
            runCatching { client2.disconnect(false) }
            runCatching { host.stopHost() }
            scope.cancel()
        }
    }

    @Test
    fun twoPlayerDisconnectTriggersAiTakeoverAndCompletesMatch() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val guestJoined = CountDownLatch(1)
        val guestSawMatch = CountDownLatch(1)
        val hostSettled = CountDownLatch(1)
        val hostEnd = AtomicReference<LanGameSnapshot?>(null)
        val hostLastSeq = AtomicLong(-1L)

        lateinit var host: LanHostServer
        lateinit var guest: LanClientSession

        try {
            host = LanHostServer(
                scope = scope,
                onLobbyChanged = { lobby ->
                    if (lobby.seats.count { it.isHuman && it.connected } == 2) {
                        guestJoined.countDown()
                    }
                },
                onHostSnapshot = { snap ->
                    if (snap.phase == GamePhase.SETTLEMENT) {
                        if (hostEnd.compareAndSet(null, snap)) hostSettled.countDown()
                        return@LanHostServer
                    }
                    if (snap.seq <= hostLastSeq.get()) return@LanHostServer
                    hostLastSeq.set(snap.seq)
                    val myHand = snap.seats.first { it.canonicalSeat == 0 }.cardIds
                        .mapNotNull { deckById[it] }.sorted()
                    scope.launch {
                        when (snap.phase) {
                            GamePhase.BIDDING -> {
                                if (snap.currentTurnCanonical == 0) {
                                    host.submitHostBid(DouDizhuAI.decideBid(myHand, snap.highestBid, Difficulty.EASY))
                                }
                            }
                            GamePhase.DOUBLING -> {
                                if (0 !in snap.doubledCanonicals) {
                                    host.submitHostDouble(1)
                                }
                            }
                            GamePhase.PLAYING -> {
                                if (snap.currentTurnCanonical == 0) {
                                    val lastPlay = if (snap.lastTablePlayCanonical != 0 &&
                                        snap.lastTablePlayType != null &&
                                        snap.lastTablePlayMainRank != null
                                    ) {
                                        PlayedHand(
                                            type = snap.lastTablePlayType,
                                            mainRank = Rank.fromValue(snap.lastTablePlayMainRank),
                                            cards = snap.lastTablePlayCardIds.mapNotNull { deckById[it] }.sorted(),
                                            sequenceLength = snap.lastTablePlaySeqLen
                                        )
                                    } else null
                                    val landlord = snap.landlordCanonical ?: 0
                                    val ctx = AIContext(
                                        seat = Seat.BOTTOM,
                                        hand = myHand,
                                        role = snap.seats.first { it.canonicalSeat == 0 }.role,
                                        landlordSeat = SeatMapper.canonicalToLocal(landlord, 0),
                                        lastPlay = lastPlay,
                                        lastPlaySeat = if (lastPlay == null) null else snap.lastTablePlayCanonical?.let {
                                            SeatMapper.canonicalToLocal(it, 0)
                                        },
                                        remainingCounts = snap.seats.associate {
                                            SeatMapper.canonicalToLocal(it.canonicalSeat, 0) to it.cardCount
                                        },
                                        playedCards = snap.playedHistoryIds.mapNotNull { deckById[it] },
                                        difficulty = Difficulty.EASY
                                    )
                                    val move = DouDizhuAI.decidePlay(ctx)
                                    if (move == null) host.submitHostPass()
                                    else host.submitHostPlay(move.cards.map { it.id })
                                }
                            }
                            else -> Unit
                        }
                    }
                },
                onStatusMessage = { _, _ -> },
                aiDelayMsProvider = { 10L },
                bindPort = 0,
                enableDiscovery = false
            )
            host.startHost("二人房", "房主", 10000, RoomTier.NOVICE)

            guest = LanClientSession(
                scope = scope,
                onWelcome = {},
                onLobbySync = {},
                onStateSync = { guestSawMatch.countDown() },
                onError = {},
                onDisconnected = {}
            )
            guest.connect("127.0.0.1", host.actualPort, "掉线测试员", 10000)

            assertTrue(guestJoined.await(5, TimeUnit.SECONDS))
            host.startMatch()
            assertTrue(guestSawMatch.await(5, TimeUnit.SECONDS))

            // Abruptly disconnect Guest mid-match -> Host AI must take over and finish cleanly
            guest.disconnect(notifyServer = true)

            assertTrue("Match must finish via AI takeover after guest disconnect", hostSettled.await(15, TimeUnit.SECONDS))
            val endSnap = hostEnd.get()!!
            assertFalse(endSnap.seats.first { it.canonicalSeat == 1 }.connected)
            assertEquals(0, endSnap.settlement!!.seats.sumOf { it.beanDelta })
        } finally {
            runCatching { guest.disconnect(false) }
            runCatching { host.stopHost() }
            scope.cancel()
        }
    }
}
