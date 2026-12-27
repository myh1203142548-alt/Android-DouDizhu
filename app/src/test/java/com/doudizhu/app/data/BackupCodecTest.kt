package com.doudizhu.app.data

import com.doudizhu.app.engine.RoomTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private fun sampleSnapshot(historyCount: Int = 2): BackupSnapshot {
        val records = (0 until historyCount).map { idx ->
            MatchRecord(
                id = "rec-$idx",
                timestampMs = 1_766_200_000_000L + idx * 60_000L,
                roomTierId = if (idx % 2 == 0) RoomTier.MASTER.id else RoomTier.CLASSIC.id,
                wasLandlord = idx % 2 == 0,
                won = idx % 3 != 1,
                baseBid = (idx % 3) + 1,
                bombCount = idx % 2,
                isSpring = idx == 0,
                isAntiSpring = false,
                humanDouble = if (idx % 2 == 0) 2 else 4,
                beanDelta = if (idx % 3 != 1) 1200 + idx * 100 else -600,
                beansAfter = 18_888 - idx * 50
            )
        }
        return BackupSnapshot(
            schemaVersion = BackupCodec.CURRENT_SCHEMA_VERSION,
            appId = BackupCodec.APP_ID,
            exportedAtMs = 1_766_210_000_000L,
            stats = PlayerStats(
                beans = 18_888,
                totalGames = 12,
                totalWins = 9,
                landlordGames = 5,
                landlordWins = 4,
                farmerGames = 7,
                farmerWins = 5,
                currentStreak = 3,
                bestStreak = 6,
                totalBombs = 8,
                totalSprings = 2
            ),
            settings = GameSettings(
                soundEnabled = false,
                hapticsEnabled = true,
                showCardCounterByDefault = true,
                fastAiSpeed = true,
                selectedRoomId = RoomTier.MASTER.id
            ),
            matchHistory = records
        )
    }

    @Test
    fun jsonRoundTripPreservesAllFieldsVerbatim() {
        val original = sampleSnapshot(historyCount = 3)
        val json = BackupCodec.encodeToJson(original)
        val result = BackupCodec.decodeFromJson(json)
        assertTrue("Expected Success but got $result", result is BackupParseResult.Success)
        val restored = (result as BackupParseResult.Success).snapshot
        assertEquals(original, restored)
    }

    @Test
    fun transferCodeRoundTripSurvivesWhitespaceAndLineWraps() {
        val original = sampleSnapshot(historyCount = 5)
        val code = BackupCodec.encodeToTransferCode(original)
        assertTrue(code.startsWith(BackupCodec.TRANSFER_PREFIX))

        // Simulate chat/notes wrapping the transfer code across multiple lines with spaces
        val wrapped = code.chunked(24).joinToString("\n  ")
        val result = BackupCodec.decodeFromTransferCode(wrapped)
        assertTrue("Expected Success but got $result", result is BackupParseResult.Success)
        assertEquals(original, (result as BackupParseResult.Success).snapshot)
    }

    @Test
    fun decodeAnyAutoDetectsJsonAndTransferCode() {
        val original = sampleSnapshot(historyCount = 2)
        val json = BackupCodec.encodeToJson(original)
        val code = BackupCodec.encodeToTransferCode(original)

        val fromJson = BackupCodec.decodeAny("  \n$json\n ")
        assertTrue(fromJson is BackupParseResult.Success)
        assertEquals(original, (fromJson as BackupParseResult.Success).snapshot)

        val fromCode = BackupCodec.decodeAny("  ${code.replaceFirst("DDZ1:", "ddz1:")}  ")
        assertTrue(fromCode is BackupParseResult.Success)
        assertEquals(original, (fromCode as BackupParseResult.Success).snapshot)
    }

    @Test
    fun sha256ChecksumRejectsTamperedJsonAndCorruptedTransferCode() {
        val original = sampleSnapshot(historyCount = 2)
        val json = BackupCodec.encodeToJson(original)
        val tamperedJson = json.replace("\"beans\":18888", "\"beans\":99999")
        assertTrue(BackupCodec.decodeFromJson(tamperedJson) is BackupParseResult.Error)

        val code = BackupCodec.encodeToTransferCode(original)
        val mid = code.length / 2
        val flippedChar = if (code[mid] == 'A') 'B' else 'A'
        val tamperedCode = code.substring(0, mid) + flippedChar + code.substring(mid + 1)
        assertTrue(BackupCodec.decodeFromTransferCode(tamperedCode) is BackupParseResult.Error)
    }

    @Test
    fun rejectsMalformedWrongFormatTruncatedAndFutureVersions() {
        assertTrue(BackupCodec.decodeAny("") is BackupParseResult.Error)
        assertTrue(BackupCodec.decodeAny("hello world") is BackupParseResult.Error)
        assertTrue(BackupCodec.decodeFromJson("{not json") is BackupParseResult.Error)
        assertTrue(
            BackupCodec.decodeFromJson("{\"format\":\"other_game\",\"schemaVersion\":1,\"checksum\":\"abc\",\"data\":{}}")
                is BackupParseResult.Error
        )
        assertTrue(
            BackupCodec.decodeFromJson("{\"format\":\"doudizhu_backup\",\"schemaVersion\":99,\"checksum\":\"abc\",\"data\":{}}")
                is BackupParseResult.Error
        )
        assertTrue(BackupCodec.decodeFromTransferCode("DDZ1:!!!invalid!!!") is BackupParseResult.Error)

        val code = BackupCodec.encodeToTransferCode(sampleSnapshot(1))
        val truncated = code.substring(0, code.length / 2)
        assertTrue(BackupCodec.decodeFromTransferCode(truncated) is BackupParseResult.Error)
    }

    @Test
    fun historyCapAndStandaloneMatchHistoryRoundTrip() {
        val oversized = sampleSnapshot(historyCount = BackupCodec.MAX_HISTORY_RECORDS + 25)
        val json = BackupCodec.encodeToJson(oversized)
        val restored = (BackupCodec.decodeFromJson(json) as BackupParseResult.Success).snapshot
        assertEquals(BackupCodec.MAX_HISTORY_RECORDS, restored.matchHistory.size)
        assertEquals("rec-0", restored.matchHistory.first().id)

        val standalone = BackupCodec.encodeMatchHistoryJson(oversized.matchHistory)
        val decodedList = BackupCodec.decodeMatchHistoryJson(standalone)
        assertEquals(BackupCodec.MAX_HISTORY_RECORDS, decodedList.size)
        assertEquals(oversized.matchHistory.first(), decodedList.first())
    }
}
