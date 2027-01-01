package com.music.bitchord.ui.aod

import com.music.bitchord.data.settings.AodAllowedMode

/**
 * Pure timeout logic for automatic always on display.
 *
 * Counts from the last touch inside the app. It only fires while the app is in
 * the foreground, and only while a song is playing when [AodAllowedMode.PLAYING_ONLY]
 * is selected. A timeout of zero or less means "never automatic".
 */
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

/**
 * Maps the "match main lyrics style" switch to whether AOD should reuse the
 * main lyrics effects. When false, AOD uses a calm dim style.
 */
object AodLyricStyle {
    fun useMainStyle(matchMainLyricsStyle: Boolean): Boolean = matchMainLyricsStyle
}