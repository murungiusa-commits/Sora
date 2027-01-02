package com.music.bitchord.ui.aod

import com.music.bitchord.data.lyrics.LyricWord
import com.music.bitchord.data.settings.AodAllowedMode

enum class AodClockStyle { PLAIN, BOLD, THIN, RETRO }

object AodClockStyles {
    val all: List<AodClockStyle> = AodClockStyle.entries
    fun parse(name: String): AodClockStyle =
        runCatching { AodClockStyle.valueOf(name.uppercase()) }.getOrDefault(AodClockStyle.PLAIN)
}

object AodAccents {
    val all: List<String> = listOf("teal", "pink", "purple", "blue", "white")
    fun normalize(name: String): String = if (name in all) name else "teal"
}

object AodTimeout {
    fun shouldTrigger(
        timeoutSeconds: Int,
        allowedMode: AodAllowedMode,
        isForeground: Boolean,
        isPlaying: Boolean,
        elapsedSinceLastTouchMs: Long,
    ): Boolean {
        if (timeoutSeconds <= 0) return false
        if (!isForeground) return false
        if (allowedMode == AodAllowedMode.PLAYING_ONLY && !isPlaying) return false
        return elapsedSinceLastTouchMs >= timeoutSeconds * 1000L
    }
}

object AodLyricStyle {
    fun useMainStyle(matchMainLyricsStyle: Boolean): Boolean = matchMainLyricsStyle
}

object AodWordHighlight {
    fun currentWordIndex(words: List<LyricWord>, positionMs: Long): Int {
        if (words.isEmpty()) return -1
        var index = -1
        words.forEachIndexed { i, word ->
            if (positionMs >= word.startMs) index = i
        }
        return index
    }
}

object AodDimAfter {
    fun shouldDim(dimAfterSeconds: Int, elapsedSinceTouchMs: Long): Boolean {
        if (dimAfterSeconds <= 0) return false
        return elapsedSinceTouchMs >= dimAfterSeconds * 1000L
    }
}
