package com.music.bitchord.ui.aod

import androidx.compose.runtime.Composable
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition

@Composable
fun AodScreen(
    song: Song?,
    isPlaying: Boolean,
    position: PlaybackPosition,
    lyrics: List<LyricLine>?,
    isShuffleEnabled: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleLike: () -> Unit,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onExit: () -> Unit,
    burnInShift: Boolean,
) {
    AodPlayerScreen(
        song = song,
        isPlaying = isPlaying,
        position = position,
        lyrics = lyrics,
        isShuffleEnabled = isShuffleEnabled,
        onPlayPause = onPlayPause,
        onNext = onNext,
        onPrevious = onPrevious,
        onToggleShuffle = onToggleShuffle,
        onToggleLike = onToggleLike,
        durationMs = durationMs,
        onSeek = onSeek,
        onExit = onExit,
        burnInShift = burnInShift,
    )
}
