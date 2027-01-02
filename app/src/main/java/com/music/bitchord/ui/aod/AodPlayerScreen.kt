package com.music.bitchord.ui.aod

import android.app.Activity
import android.content.Context
import android.os.BatteryManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.SyncedLyricsPanel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private fun activityFrom(context: android.content.Context): android.app.Activity? {
    var c: android.content.Context? = context
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return c as? android.app.Activity
}

@Composable
fun AodPlayerScreen(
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
    BackHandler { onExit() }
    val context = LocalContext.current
    val matchStyle by AppSettings.aodMatchMainLyricsStyle.collectAsState()
    val accentName by AppSettings.aodAccent.collectAsState()
    val clockStyleName by AppSettings.aodClockStyle.collectAsState()
    val wordByWord by AppSettings.aodWordByWord.collectAsState()
    val doubleTapToExit by AppSettings.aodDoubleTapToExit.collectAsState()
    val dimAfterSeconds by AppSettings.aodDimAfterSeconds.collectAsState()
    val showAlbumArt by AppSettings.aodAlbumArt.collectAsState()
    val baseBrightness by AppSettings.aodBrightness.collectAsState()

    val accent = accentColor(accentName)
    val clockStyle = AodClockStyles.parse(clockStyleName)

    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(10_000)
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

    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dimmed by remember { mutableStateOf(false) }
    LaunchedEffect(dimAfterSeconds, lastTouch) {
        if (dimAfterSeconds <= 0) {
            dimmed = false
            return@LaunchedEffect
        }
        delay(dimAfterSeconds * 1000L)
        dimmed = true
    }
    LaunchedEffect(dimmed, baseBrightness) {
        val window = activityFrom(context)?.window ?: return@LaunchedEffect
        val attrs = window.attributes
        attrs.screenBrightness = (if (dimmed) baseBrightness * 0.45f else baseBrightness).coerceIn(0.05f, 1f)
        window.attributes = attrs
    }

    var showBrightness by remember { mutableStateOf(false) }

    fun touch() {
        lastTouch = System.currentTimeMillis()
        dimmed = false
    }

    Box(
        modifier = Modifier
            .offset(x = burnX.dp, y = burnY.dp)
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (showAlbumArt) {
            val artUrl = com.music.bitchord.ui.components.rememberRemoteArtworkUrl(song)
            artUrl?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    alpha = 0.08f,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .pointerInput(doubleTapToExit) {
                    detectTapGestures(
                        onDoubleTap = { if (doubleTapToExit) onExit() },
                        onTap = { touch() },
                    )
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = now.format(DateTimeFormatter.ofPattern("HH:mm")),
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = when (clockStyle) {
                        AodClockStyle.BOLD -> 76.sp
                        AodClockStyle.THIN -> 48.sp
                        AodClockStyle.RETRO -> 52.sp
                        else -> 64.sp
                    },
                    fontWeight = when (clockStyle) {
                        AodClockStyle.BOLD -> FontWeight.Bold
                        AodClockStyle.THIN -> FontWeight.Thin
                        AodClockStyle.RETRO -> FontWeight.Medium
                        else -> FontWeight.Normal
                    },
                    fontFamily = if (clockStyle == AodClockStyle.RETRO) FontFamily.Monospace else FontFamily.Default,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = now.format(DateTimeFormatter.ofPattern("EEEE, MMM d")),
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Brightness4,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (battery >= 0) "$battery%" else "",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 14.sp,
                    )
                }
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
                        centerFocus = true,
                        modifier = Modifier.fillMaxWidth().height(280.dp),
                    )
                } else {
                    val current = lyrics?.lastOrNull { it.timeMs <= position.positionMs }
                    val idx = lyrics?.indexOf(current) ?: -1
                    val previous = if (idx > 0) lyrics?.getOrNull(idx - 1) else null
                    val next = if (idx >= 0) lyrics?.getOrNull(idx + 1) else lyrics?.firstOrNull()

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = previous?.text.orEmpty(),
                            color = Color.White.copy(alpha = 0.22f),
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        AnimatedContent(
                            targetState = current?.text ?: song?.title.orEmpty(),
                            transitionSpec = {
                                (fadeIn(animationSpec = tween(280)) + slideInVertically(animationSpec = tween(280)) { it / 8 })
                                    .togetherWith(fadeOut(animationSpec = tween(220)) + slideOutVertically(animationSpec = tween(220)) { -it / 8 })
                            },
                            label = "aodLyric",
                        ) { text ->
                            val line = current
                            val styled = if (wordByWord && line != null && line.words.isNotEmpty()) {
                                buildAnnotatedString {
                                    line.words.forEachIndexed { i, word ->
                                        val sung = AodWordHighlight.currentWordIndex(line.words, position.positionMs) >= i
                                        withStyle(SpanStyle(color = if (sung) accent else Color.White.copy(alpha = 0.72f))) {
                                            append(word.text)
                                        }
                                        append(" ")
                                    }
                                }
                            } else {
                                AnnotatedString(text)
                            }
                            Text(
                                text = styled,
                                color = Color.White.copy(alpha = 0.95f),
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Text(
                            text = next?.text.orEmpty(),
                            color = Color.White.copy(alpha = 0.4f),
                            fontSize = 20.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "${song?.title.orEmpty()}  •  ${song?.artist.orEmpty()}",
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { touch(); onPrevious() }, modifier = Modifier.size(52.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Previous",
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(28.dp).graphicsLayer { scaleX = -1f },
                    )
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { touch(); onPlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                }
                IconButton(onClick = { touch(); onNext() }, modifier = Modifier.size(52.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Next",
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { touch(); onToggleShuffle() }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = BitChordIcons.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (isShuffleEnabled) accent else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = { touch(); onToggleLike() }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Favourite",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = { touch(); showBrightness = true }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Brightness4,
                        contentDescription = "Brightness",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = { touch(); AppSettings.setAodMatchMainLyricsStyle(!matchStyle) }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Lyric style",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = { touch(); onExit() }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Exit",
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            val fraction = if (durationMs > 0) (position.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(formatMs(position.positionMs), color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                Slider(
                    value = fraction,
                    onValueChange = { f -> if (durationMs > 0) { touch(); onSeek((f * durationMs).toLong()) } },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                    ),
                )
                Text(formatMs(durationMs), color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
            }
        }

        if (showBrightness) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { showBrightness = false },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .background(Color(0xFF151515))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Brightness", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    var brightness by remember { mutableStateOf(baseBrightness) }
                    Slider(
                        value = brightness,
                        onValueChange = {
                            brightness = it
                            AppSettings.setAodBrightness(it)
                            touch()
                        },
                        valueRange = 0.05f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                        ),
                    )
                }
            }
        }
    }
}

private fun accentColor(name: String): Color = when (name) {
    "pink" -> Color(0xFFFF6B9D)
    "purple" -> Color(0xFF9B7CFF)
    "blue" -> Color(0xFF5AA9FF)
    "white" -> Color.White
    else -> Color(0xFF3CC9A0)
}

private fun formatMs(ms: Long): String {
    val s = (ms / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}
