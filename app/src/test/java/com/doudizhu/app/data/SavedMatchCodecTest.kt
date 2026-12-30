package com.doudizhu.app.data

import com.doudizhu.app.engine.HandType
import com.doudizhu.app.engine.Rank
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import com.doudizhu.app.game.GamePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class SavedMatchCodecTest {

    private fun sampleBiddingMatch(): SavedMatchSnapshot = SavedMatchSnapshot(
        savedAtMs = 1_766_900_000_000L,
        roomTierId = RoomTier.NOVICE.id,
        phase = GamePhase.BIDDING,
        seats = listOf(
            SavedSeatSnapshot(
                seat = Seat.BOTTOM,
                name = "我",
                role = Role.UNDECIDED,
                cardIds = (0..16).toList(),
                beans = 12_000
            ),
            SavedSeatSnapshot(
                seat = Seat.LEFT,
                name = "阿强",
                role = Role.UNDECIDED,
                cardIds = (17..33).toList(),
                statusBubble = "叫1分",
                beans = 14_800
            ),
            SavedSeatSnapshot(
                seat = Seat.RIGHT,
                name = "小美",
                role = Role.UNDECIDED,
                cardIds = (34..50).toList(),
                statusBubble = "不叫",
                beans = 16_200
            )
        ),
        bottomCardIds = listOf(51, 52, 53),
        bottomCardsRevealed = false,
        currentTurn = Seat.BOTTOM,
        landlordSeat = null,
        startingBidder = Seat.LEFT,
        redealCount = 1,
        highestBid = 1,
        highestBidder = Seat.LEFT,
        bidCount = 2,
        doubledSeats = emptySet(),
        cardCounterVisible = false
    )

    private fun sampleDoublingMatch(): SavedMatchSnapshot = SavedMatchSnapshot(
        savedAtMs = 1_766_900_100_000L,
        roomTierId = RoomTier.CLASSIC.id,
        phase = GamePhase.DOUBLING,
        seats = listOf(
            SavedSeatSnapshot(
                seat = Seat.BOTTOM,
                name = "我",
                role = Role.LANDLORD,
                cardIds = (0..16).toList() + listOf(51, 52, 53),
                doubleMultiplier = 2,
                statusBubble = "加倍 ×2",
                beans = 10_000
            ),
            SavedSeatSnapshot(
                seat = Seat.LEFT,
                name = "阿强",
                role = Role.FARMER,
                cardIds = (17..33).toList(),
                doubleMultiplier = 1,
                beans = 14_800
            ),
            SavedSeatSnapshot(
                seat = Seat.RIGHT,
                name = "小美",
                role = Role.FARMER,
                cardIds = (34..50).toList(),
                doubleMultiplier = 4,
                statusBubble = "超级加倍 ×4",
                beans = 16_200
            )
        ),
        bottomCardIds = listOf(51, 52, 53),
        bottomCardsRevealed = true,
        currentTurn = Seat.BOTTOM,
        landlordSeat = Seat.BOTTOM,
        startingBidder = Seat.BOTTOM,
        redealCount = 0,
        highestBid = 3,
        highestBidder = Seat.BOTTOM,
        bidCount = 3,
        doubledSeats = setOf(Seat.RIGHT, Seat.BOTTOM),
        cardCounterVisible = true
    )

    private fun samplePlayingMatch(): SavedMatchSnapshot = SavedMatchSnapshot(
        savedAtMs = 1_766_900_200_000L,
        roomTierId = RoomTier.MASTER.id,
        phase = GamePhase.PLAYING,
        seats = listOf(
            SavedSeatSnapshot(
                seat = Seat.BOTTOM,
                name = "我",
                role = Role.LANDLORD,
                cardIds = (4..16).toList() + listOf(51, 52, 53),
                lastPlayedCardIds = listOf(0, 1, 2, 3),
                lastPlayedType = HandType.BOMB,
                lastPlayedMainRank = Rank.THREE.value,
                lastPlayedSeqLen = 1,
                doubleMultiplier = 2,
                beans = 18_000,
                isAlarming = false
            ),
            SavedSeatSnapshot(
                seat = Seat.LEFT,
                name = "阿强",
                role = Role.FARMER,
                cardIds = (18..33).toList(),
                statusBubble = "不出",
                doubleMultiplier = 1,
                beans = 14_200,
                isAlarming = false
            ),
            SavedSeatSnapshot(
                seat = Seat.RIGHT,
                name = "小美",
                role = Role.FARMER,
                cardIds = (35..50).toList(),
                lastPlayedCardIds = listOf(34),
                lastPlayedType = HandType.SINGLE,
                lastPlayedMainRank = Rank.JACK.value,
                lastPlayedSeqLen = 1,
                doubleMultiplier = 4,
                beans = 16_800,
                isAlarming = false
            )
        ),
        bottomCardIds = listOf(51, 52, 53),
        bottomCardsRevealed = true,
        currentTurn = Seat.RIGHT,
        landlordSeat = Seat.BOTTOM,
        startingBidder = Seat.RIGHT,
        redealCount = 2,
        highestBid = 2,
        highestBidder = Seat.BOTTOM,
        bidCount = 3,
        doubledSeats = setOf(Seat.BOTTOM, Seat.LEFT, Seat.RIGHT),
        lastTablePlayCardIds = listOf(0, 1, 2, 3),
        lastTablePlayType = HandType.BOMB,
        lastTablePlayMainRank = Rank.THREE.value,
        lastTablePlaySeqLen = 1,
        lastTablePlaySeat = Seat.BOTTOM,
        bombCount = 1,
        landlordPlayCount = 1,
        farmerPlayCount = 2,
        playedHistoryIds = listOf(17, 34, 0, 1, 2, 3),
        cardCounterVisible = true
    )

    private fun sampleBackup(savedMatch: SavedMatchSnapshot?): BackupSnapshot = BackupSnapshot(
        schemaVersion = BackupCodec.CURRENT_SCHEMA_VERSION,
        appId = BackupCodec.APP_ID,
        exportedAtMs = 1_766_900_300_000L,
        stats = PlayerStats(
            beans = 18_000,
            totalGames = 5,
            totalWins = 3,
            landlordGames = 2,
            landlordWins = 1,
            farmerGames = 3,
            farmerWins = 2,
            currentStreak = 2,
            bestStreak = 3,
            totalBombs = 4,
            totalSprings = 1
        ),
        settings = GameSettings(
            soundEnabled = true,
            hapticsEnabled = false,
            showCardCounterByDefault = true,
            fastAiSpeed = false,
            selectedRoomId = RoomTier.MASTER.id
        ),
        matchHistory = emptyList(),
        savedMatch = savedMatch
    )

    @Test
    fun standaloneSavedMatchRoundTripAllActivePhases() {
        for (sample in listOf(sampleBiddingMatch(), sampleDoublingMatch(), samplePlayingMatch())) {
            val expected = SavedMatchValidator.sanitize(sample)
            assertNotNull(expected)
            val json = BackupCodec.encodeSavedMatchJson(sample)
            val restored = BackupCodec.decodeSavedMatchJson(json)
            assertEquals(expected, restored)
        }
    }

    @Test
    fun backupSnapshotWithSavedMatchRoundTripAndTamperRejection() {
        val original = sampleBackup(samplePlayingMatch())
        val expectedSaved = SavedMatchValidator.sanitize(samplePlayingMatch())

        val json = BackupCodec.encodeToJson(original)
        assertTrue(json.contains("\"savedMatch\":"))
        val jsonResult = BackupCodec.decodeFromJson(json)
        assertTrue("Expected Success but got $jsonResult", jsonResult is BackupParseResult.Success)
        assertEquals(expectedSaved, (jsonResult as BackupParseResult.Success).snapshot.savedMatch)

        val code = BackupCodec.encodeToTransferCode(original)
        val codeResult = BackupCodec.decodeFromTransferCode(code)
        assertTrue("Expected Success but got $codeResult", codeResult is BackupParseResult.Success)
        assertEquals(expectedSaved, (codeResult as BackupParseResult.Success).snapshot.savedMatch)

        // Tamper one card ID inside savedMatch -> SHA-256 must reject it
        val tampered = json.replace("\"playedHistoryIds\":[17,34,0,1,2,3]", "\"playedHistoryIds\":[17,34,0,1,2,4]")
        assertTrue(BackupCodec.decodeFromJson(tampered) is BackupParseResult.Error)
    }

    @Test
    fun legacyV1BackupWithoutSavedMatchFieldRemainsCompatible() {
        val dataJson = "{" +
            "\"schemaVersion\":1," +
            "\"appId\":\"com.doudizhu.app\"," +
            "\"exportedAtMs\":1766210000000," +
            "\"stats\":{\"beans\":10000,\"totalGames\":1,\"totalWins\":1,\"landlordGames\":1,\"landlordWins\":1,\"farmerGames\":0,\"farmerWins\":0,\"currentStreak\":1,\"bestStreak\":1,\"totalBombs\":0,\"totalSprings\":0}," +
            "\"settings\":{\"soundEnabled\":true,\"hapticsEnabled\":true,\"showCardCounterByDefault\":false,\"fastAiSpeed\":false,\"selectedRoomId\":\"classic\"}," +
            "\"matchHistory\":[]" +
            "}"
        val digest = MessageDigest.getInstance("SHA-256").digest(dataJson.toByteArray(Charsets.UTF_8))
        val checksum = digest.joinToString("") { "%02x".format(it) }
        val legacyJson = "{\"format\":\"doudizhu_backup\",\"schemaVersion\":1,\"checksum\":\"$checksum\",\"data\":$dataJson}"

        val result = BackupCodec.decodeFromJson(legacyJson)
        assertTrue("Expected legacy v1 Success but got $result", result is BackupParseResult.Success)
        assertNull((result as BackupParseResult.Success).snapshot.savedMatch)

        // Encoding a snapshot with savedMatch == null must omit the key completely
        val encodedNull = BackupCodec.encodeToJson(sampleBackup(null))
        assertTrue(!encodedNull.contains("savedMatch"))
    }

    @Test
    fun validatorRejectsInvalidStatesAndBrokenCardConservation() {
        val playing = samplePlayingMatch()

        // Duplicate card ID across hands
        val duplicateSeats = playing.seats.map {
            if (it.seat == Seat.LEFT) it.copy(cardIds = it.cardIds.drop(1) + playing.humanSeat.cardIds.first()) else it
        }
        assertNull(SavedMatchValidator.sanitize(playing.copy(seats = duplicateSeats)))

        // Total cards != 54
        assertNull(SavedMatchValidator.sanitize(playing.copy(playedHistoryIds = playing.playedHistoryIds.drop(1))))

        // Empty seat hand in PLAYING
        val emptyHumanSeats = playing.seats.map {
            if (it.seat == Seat.BOTTOM) it.copy(cardIds = emptyList()) else it
        }
        assertNull(SavedMatchValidator.sanitize(playing.copy(seats = emptyHumanSeats)))

        // BIDDING with bidCount == 3 (transient all-passed state)
        assertNull(SavedMatchValidator.sanitize(sampleBiddingMatch().copy(bidCount = 3)))

        // DOUBLING with doubledSeats.size == 3 (transient transition state)
        assertNull(
            SavedMatchValidator.sanitize(
                sampleDoublingMatch().copy(doubledSeats = setOf(Seat.BOTTOM, Seat.LEFT, Seat.RIGHT))
            )
        )

        // lastTablePlayCardIds not present in playedHistoryIds
        assertNull(
            SavedMatchValidator.sanitize(
                playing.copy(lastTablePlayCardIds = listOf(51))
            )
        )

        // Out-of-range card ID (54 and -1)
        val outOfRangeHigh = playing.seats.map {
            if (it.seat == Seat.BOTTOM) it.copy(cardIds = it.cardIds.drop(1) + 54) else it
        }
        assertNull(SavedMatchValidator.sanitize(playing.copy(seats = outOfRangeHigh)))

        val outOfRangeLow = playing.seats.map {
            if (it.seat == Seat.BOTTOM) it.copy(cardIds = it.cardIds.drop(1) + -1) else it
        }
        assertNull(SavedMatchValidator.sanitize(playing.copy(seats = outOfRangeLow)))
    }
}
