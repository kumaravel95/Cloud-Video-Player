package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.PlaybackProgress
import me.kumaravel.cloudvideoplayer.util.PlaybackProgressPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackProgressPolicyTest {

    @Test
    fun resumeRewindsFiveSeconds() {
        assertEquals(
            25_000L,
            PlaybackProgressPolicy.computeResumePositionMs(
                savedPositionMs = 30_000L,
                durationMs = 120_000L
            )
        )
    }

    @Test
    fun resumeClampsToZeroWhenNearStart() {
        assertEquals(
            0L,
            PlaybackProgressPolicy.computeResumePositionMs(
                savedPositionMs = 4_000L,
                durationMs = 120_000L
            )
        )
    }

    @Test
    fun resumeReturnsZeroWhenTooShortOrCompleted() {
        assertEquals(
            0L,
            PlaybackProgressPolicy.computeResumePositionMs(
                savedPositionMs = 2_000L,
                durationMs = 120_000L
            )
        )
        assertEquals(
            0L,
            PlaybackProgressPolicy.computeResumePositionMs(
                savedPositionMs = 115_000L,
                durationMs = 120_000L
            )
        )
    }

    @Test
    fun completionThresholdChecksRemainingAndFraction() {
        assertTrue(PlaybackProgressPolicy.isCompleted(96_000L, 100_000L))
        assertTrue(PlaybackProgressPolicy.isCompleted(1_195_000L, 1_200_000L))
        assertFalse(PlaybackProgressPolicy.isCompleted(50_000L, 100_000L))
        assertFalse(PlaybackProgressPolicy.isCompleted(50_000L, 0L))
    }

    @Test
    fun formatsTimestampsCleanly() {
        assertEquals("0:00", PlaybackProgressPolicy.formatTimestamp(0L))
        assertEquals("0:05", PlaybackProgressPolicy.formatTimestamp(5_000L))
        assertEquals("12:34", PlaybackProgressPolicy.formatTimestamp(754_000L))
        assertEquals("1:05:22", PlaybackProgressPolicy.formatTimestamp(3_922_000L))
    }

    @Test
    fun prunesOldestEntriesWhenExceedingLimit() {
        val entries = mapOf(
            "a" to PlaybackProgress(10_000L, 100_000L, updatedAtMs = 1L),
            "b" to PlaybackProgress(20_000L, 100_000L, updatedAtMs = 3L),
            "c" to PlaybackProgress(30_000L, 100_000L, updatedAtMs = 2L)
        )
        val pruned = PlaybackProgressPolicy.pruneOldEntries(entries, maxEntries = 2)
        assertEquals(setOf("b", "c"), pruned.keys)
    }
}
