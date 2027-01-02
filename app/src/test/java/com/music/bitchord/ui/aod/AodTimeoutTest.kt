package com.music.bitchord.ui.aod

import com.music.bitchord.data.settings.AodAllowedMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AodTimeoutTest {
    @Test
    fun offNeverTriggers() {
        assertFalse(
            AodTimeout.shouldTrigger(0, AodAllowedMode.PLAYING_ONLY, true, true, 1_000_000),
        )
    }

    @Test
    fun countsFromLastTouch() {
        assertFalse(AodTimeout.shouldTrigger(10, AodAllowedMode.PLAYING_ONLY, true, true, 9_000))
        assertTrue(AodTimeout.shouldTrigger(10, AodAllowedMode.PLAYING_ONLY, true, true, 10_000))
    }

    @Test
    fun onlyForeground() {
        assertFalse(AodTimeout.shouldTrigger(10, AodAllowedMode.PLAYING_ONLY, false, true, 20_000))
    }

    @Test
    fun playingOnlyMode() {
        assertFalse(AodTimeout.shouldTrigger(10, AodAllowedMode.PLAYING_ONLY, true, false, 20_000))
        assertTrue(AodTimeout.shouldTrigger(10, AodAllowedMode.PLAYING_ONLY, true, true, 20_000))
    }

    @Test
    fun anyTimeMode() {
        assertTrue(AodTimeout.shouldTrigger(10, AodAllowedMode.ANY_TIME, true, false, 20_000))
    }

    @Test
    fun anySecondsOrMinutesValue() {
        assertTrue(AodTimeout.shouldTrigger(6, AodAllowedMode.ANY_TIME, true, false, 6_000))
        assertTrue(AodTimeout.shouldTrigger(30, AodAllowedMode.ANY_TIME, true, false, 30_000))
        assertTrue(AodTimeout.shouldTrigger(300, AodAllowedMode.ANY_TIME, true, false, 300_000))
        assertTrue(AodTimeout.shouldTrigger(900, AodAllowedMode.ANY_TIME, true, false, 900_000))
    }

    @Test
    fun offNeverTriggersAtSixOrFiveMinutes() {
        assertFalse(AodTimeout.shouldTrigger(0, AodAllowedMode.ANY_TIME, true, false, 6_000_000))
    }

    @Test
    fun touchResetsCount() {
        assertFalse(AodTimeout.shouldTrigger(6, AodAllowedMode.PLAYING_ONLY, true, true, 3_000))
        assertTrue(AodTimeout.shouldTrigger(6, AodAllowedMode.PLAYING_ONLY, true, true, 6_000))
    }

    @Test
    fun lyricStyleMapping() {
        assertTrue(AodLyricStyle.useMainStyle(true))
        assertFalse(AodLyricStyle.useMainStyle(false))
    }

    @Test
    fun clockStyleListHasFour() {
        assertEquals(4, AodClockStyles.all.size)
    }

    @Test
    fun wordByWordMapping() {
        assertEquals(-1, AodWordHighlight.currentWordIndex(emptyList(), 1000))
    }

    @Test
    fun dimAfterTiming() {
        assertFalse(AodDimAfter.shouldDim(0, 100_000))
        assertFalse(AodDimAfter.shouldDim(30, 20_000))
        assertTrue(AodDimAfter.shouldDim(30, 30_000))
    }

    @Test
    fun accentNormalize() {
        assertEquals("teal", AodAccents.normalize("teal"))
        assertEquals("teal", AodAccents.normalize("nope"))
        assertEquals("pink", AodAccents.normalize("pink"))
    }

    @Test
    fun clockStyleParse() {
        assertEquals(AodClockStyle.BOLD, AodClockStyles.parse("bold"))
        assertEquals(AodClockStyle.PLAIN, AodClockStyles.parse("garbage"))
        assertEquals(4, AodClockStyles.all.size)
    }

    @Test
    fun wordIndex() {
        val words = listOf(
            com.music.bitchord.data.lyrics.LyricWord(0, 100, "a"),
            com.music.bitchord.data.lyrics.LyricWord(200, 300, "b"),
        )
        assertEquals(0, AodWordHighlight.currentWordIndex(words, 50))
        assertEquals(1, AodWordHighlight.currentWordIndex(words, 250))
        assertEquals(-1, AodWordHighlight.currentWordIndex(emptyList(), 50))
    }
}