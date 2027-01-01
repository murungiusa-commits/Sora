package com.music.bitchord.ui.aod

import android.content.Context
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.SyncedLyricsPanel
import com.music.bitchord.ui.player.rememberLyricPlayhead
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun AodScreen(
    song: Song?,
    isPlaying: Boolean,
    position: PlaybackPosition,
    lyrics: List<LyricLine>?,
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
    BackHandler { onExit() }
    val context = LocalContext.current
    val matchStyle = AppSettings.aodMatchMainLyricsStyle.value
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(30_000)
        }
    }
    val battery = (context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
        ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

    var burnIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(burnInShift) {
        if (!burnInShift) return@LaunchedEffect
        while (true) {
            delay(60_000)
            burnIndex = (burnIndex + 1) % 4
        }
    }
    val burnX = if (burnInShift) burnIndex * 6 else 0
    val burnY = if (burnInShift) ((burnIndex + 2) % 4) * 6 else 0
    Box(
        modifier = Modifier
            .offset(x = burnX.dp, y = burnY.dp)
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Dim album art behind.
        song?.thumbnailUrl?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                alpha = 0.08f,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = now.format(DateTimeFormatter.ofPattern("HH:mm")),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 18.sp,
                )
                Text(
                    text = now.format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 14.sp,
                )
                Text(
                    text = if (battery >= 0) "$battery%" else "",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 14.sp,
                )
            }

            Spacer(Modifier.height(24.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (matchStyle && !lyrics.isNullOrEmpty()) {
                    SyncedLyricsPanel(
                        lines = lyrics,
                        trackKey = song?.videoId.orEmpty(),
                        position = position,
                        looking = true,
                        isPlaying = isPlaying,
                        onSeekToLine = onSeek,
                        controlsOpen = true,
                        onRevealControls = {},
                        onHideControls = {},
                        centerFocus = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    val current = lyrics?.lastOrNull { it.timeMs <= position.positionMs }
                    val idx = lyrics?.indexOf(current) ?: -1
                    val next = if (idx >= 0) lyrics?.getOrNull(idx + 1) else lyrics?.firstOrNull()
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = current?.text ?: song?.title.orEmpty(),
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Light,
                            textAlign = TextAlign.Center,
                        )
                        if (next != null && next.text.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = next.text,
                                color = Color.White.copy(alpha = 0.35f),
                                fontSize = 18.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            Text(
                text = "${song?.title.orEmpty()}  •  ${song?.artist.orEmpty()}",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(16.dp))

            // Controls.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Text("S", color = Color.White.copy(alpha = 0.6f))
                }
                IconButton(onClick = onPrevious) {
                    Text("⏮", color = Color.White.copy(alpha = 0.8f), fontSize = 22.sp)
                }
                IconButton(onClick = onPlayPause) {
                    Text(if (isPlaying) "⏸" else "▶", color = Color.White, fontSize = 28.sp)
                }
                IconButton(onClick = onNext) {
                    Text("⏭", color = Color.White.copy(alpha = 0.8f), fontSize = 22.sp)
                }
                IconButton(onClick = onToggleLike) {
                    Text("♥", color = Color.White.copy(alpha = 0.6f))
                }
            }

            Spacer(Modifier.height(8.dp))

            // Seek bar.
            val fraction = if (durationMs > 0) (position.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            Slider(
                value = fraction,
                onValueChange = { f -> if (durationMs > 0) onSeek((f * durationMs).toLong()) },
                modifier = Modifier.fillMaxWidth(0.8f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(0.8f),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(formatMs(position.positionMs), color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                Text(formatMs(durationMs), color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
            }

            Spacer(Modifier.height(8.dp))

            // Brightness slider.
            var brightness by remember { mutableStateOf(AppSettings.aodBrightness.value) }
            Slider(
                value = brightness,
                onValueChange = {
                    brightness = it
                    AppSettings.setAodBrightness(it)
                },
                valueRange = 0.05f..1f,
                modifier = Modifier.fillMaxWidth(0.6f),
            )

            Spacer(Modifier.height(8.dp))

            IconButton(onClick = onExit) {
                Icon(Icons.Rounded.Close, contentDescription = "Exit", tint = Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val s = (ms / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}