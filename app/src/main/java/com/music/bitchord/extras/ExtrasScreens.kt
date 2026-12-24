package com.music.bitchord.extras

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.download.Downloads
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------

@Composable
private fun ExtrasPageTitle(title: String, subtitle: String, emoji: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 34.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ExtrasCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun ChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, if (selected) accent else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) onAccent else MaterialTheme.colorScheme.onBackground,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun SongRow(
    song: Song,
    onClick: () -> Unit,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle ?: song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PrimaryAction(label: String, enabled: Boolean = true, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

@Composable
private fun SecondaryAction(label: String, enabled: Boolean = true, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ),
    ) { Text(label, fontWeight = FontWeight.SemiBold) }
}

// ---------------------------------------------------------------------------
// Catch Up Hub
// ---------------------------------------------------------------------------

@Composable
fun CatchUpHubScreen(
    contentPadding: PaddingValues,
    history: List<Song>,
    likedSongs: List<Song>,
    playlists: List<UserPlaylist>,
    currentSong: Song?,
    isPlaying: Boolean,
    onResume: () -> Unit,
    onPlaySongs: (List<Song>, Int, String) -> Unit,
    onOpenPlaylist: (UserPlaylist) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val resumeSong = currentSong ?: history.firstOrNull()
    var becauseLiked by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loadingSuggestions by remember { mutableStateOf(false) }

    LaunchedEffect(history.firstOrNull()?.videoId, likedSongs.firstOrNull()?.videoId) {
        val seed = (history + likedSongs).map { it.artist }.firstOrNull { it.isNotBlank() } ?: return@LaunchedEffect
        loadingSuggestions = true
        becauseLiked = runCatching { extrasSearchSongs("$seed new songs").take(6) }.getOrDefault(emptyList())
        loadingSuggestions = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        ExtrasPageTitle(
            "Catch Up",
            "Your comeback hub — pick up right where you left off.",
            "🎁",
        )
        Spacer(Modifier.height(18.dp))

        // Resume hero
        ExtrasCard(onClick = onResume) {
            Text(
                if (resumeSong != null) "RESUME" else "START LISTENING",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            if (resumeSong != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        AsyncImage(
                            model = resumeSong.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            resumeSong.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            resumeSong.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (isPlaying) "Playing now" else "Tap to jump back in",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            } else {
                Text(
                    "Play something and Catch Up will remember it for you.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            "Because you liked…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        if (loadingSuggestions) {
            Text("Finding fresh picks…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (becauseLiked.isEmpty()) {
            Text(
                "Listen to a few songs or like tracks and suggestions will show up here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            becauseLiked.forEachIndexed { index, song ->
                SongRow(song, onClick = { onPlaySongs(becauseLiked, index, "Because you liked") })
            }
        }

        if (likedSongs.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Missed Releases",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Play Liked",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onPlaySongs(likedSongs, 0, "Liked Music") }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            likedSongs.take(6).forEachIndexed { index, song ->
                SongRow(song, subtitle = "From your Liked Music · ${song.artist}", onClick = { onPlaySongs(likedSongs, index, "Liked Music") })
            }
        }

        if (playlists.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text(
                "Finish what you started",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            playlists.take(5).forEach { playlist ->
                ExtrasCard(
                    modifier = Modifier.padding(bottom = 8.dp),
                    onClick = { onOpenPlaylist(playlist) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            AsyncImage(
                                model = playlist.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                playlist.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                playlist.subtitle.ifBlank { "Playlist" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text("Open", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
fun CatchUpBanner(onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.08f)),
                )
            )
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🎁", fontSize = 26.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "Catch Up",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "Resume your last session and see what's new for you",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text("Open", style = MaterialTheme.typography.labelLarge, color = accent, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------------------
// Time Machine
// ---------------------------------------------------------------------------

@Composable
fun TimeMachineScreen(
    contentPadding: PaddingValues,
    history: List<Song>,
    likedSongs: List<Song>,
    onPlaySongs: (List<Song>, Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember { mutableStateOf(TimeEras.first()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var built by remember { mutableStateOf<List<Song>>(emptyList()) }
    val scope = rememberCoroutineScope()

    fun build(era: TimeEra, autoPlay: Boolean) {
        if (loading) return
        loading = true
        error = null
        built = emptyList()
        scope.launch {
            val songs = runCatching { buildTimeMachine(era, history, likedSongs) }.getOrElse { emptyList() }
            loading = false
            if (songs.isEmpty()) {
                error = "Couldn't find songs for ${era.label}. Check your connection and try again."
            } else {
                built = songs
                if (autoPlay) onPlaySongs(songs, 0, "Time Machine ${era.label}")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        ExtrasPageTitle(
            "Time Machine Mix",
            "One tap builds a throwback queue from an era you love.",
            "🎞",
        )
        Spacer(Modifier.height(18.dp))
        TimeEras.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { era ->
                    ChipButton(
                        label = era.label,
                        selected = selected == era,
                        onClick = { selected = era },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            PrimaryAction(
                label = if (loading) "Building…" else "Play ${selected.label} mix",
                enabled = !loading,
                onClick = { build(selected, autoPlay = true) },
                modifier = Modifier.weight(1f),
            )
            SecondaryAction(
                label = "Preview",
                enabled = !loading,
                onClick = { build(selected, autoPlay = false) },
                modifier = Modifier.weight(0.7f),
            )
        }
        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (built.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text(
                "${built.size} tracks from ${selected.label}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            built.forEachIndexed { index, song ->
                SongRow(song, onClick = { onPlaySongs(built, index, "Time Machine ${selected.label}") })
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

// ---------------------------------------------------------------------------
// BarrMix Party Mode / Party Mode+
// ---------------------------------------------------------------------------

@Composable
private fun MixingVisualizer(active: Boolean, accent: Color) {
    val transition = rememberInfiniteTransition(label = "partyMix")
    val heights = List(9) { index ->
        val speed = 520 + index * 70
        val h by transition.animateFloat(
            initialValue = 0.25f + (index % 3) * 0.1f,
            targetValue = 0.95f - (index % 3) * 0.08f,
            animationSpec = infiniteRepeatable(tween(speed, easing = LinearEasing), RepeatMode.Reverse),
            label = "bar$index",
        )
        h
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        heights.forEachIndexed { index, raw ->
            val level = if (active) raw else 0.18f + (index % 3) * 0.05f
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .graphicsLayer { scaleY = level; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(accent, accent.copy(alpha = 0.55f))
                        )
                    ),
            )
        }
    }
}

@Composable
fun PartyModeScreen(
    contentPadding: PaddingValues,
    currentSong: Song?,
    nextSong: Song?,
    isPlaying: Boolean,
    onNext: () -> Unit,
    onDrop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled by AppSettings.partyModeEnabled.collectAsStateWithLifecycle()
    val plus by AppSettings.partyModePlus.collectAsStateWithLifecycle()
    val energyName by AppSettings.partyEnergy.collectAsStateWithLifecycle()
    val clean by AppSettings.partyClean.collectAsStateWithLifecycle()
    val loudness by AppSettings.partyLoudness.collectAsStateWithLifecycle()
    val energy = PartyEnergy.entries.firstOrNull { it.name == energyName } ?: PartyEnergy.HYPE
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        ExtrasPageTitle(
            "BarrMix Party Mode",
            "Live DJ-style transitions that keep the room moving.",
            "🪩",
        )
        Spacer(Modifier.height(18.dp))

        ExtrasCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (enabled) "Party Mode is ON" else "Party Mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        if (enabled) "Beat-matched club transitions active" else "Enable to switch BarrMix to club blending",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { AppSettings.setPartyModeEnabled(it) },
                )
            }
            Spacer(Modifier.height(12.dp))
            MixingVisualizer(active = enabled && isPlaying, accent = accent)
            Spacer(Modifier.height(12.dp))
            Text(
                if (isPlaying) "MIXING NOW" else "READY TO MIX",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            if (currentSong != null) {
                SongRow(currentSong, onClick = {}, subtitle = "${currentSong.artist} · Now playing")
                nextSong?.let {
                    SongRow(it, onClick = onNext, subtitle = "${it.artist} · Up next — tap to skip ahead")
                }
            } else {
                Text(
                    "Start a song, then enable Party Mode to mix the room.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryAction("Skip next", onClick = onNext, modifier = Modifier.weight(1f))
                PrimaryAction(
                    if (enabled) "⚡ DROP!" else "Start Party",
                    onClick = { if (enabled) onDrop() else AppSettings.setPartyModeEnabled(true) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        ExtrasCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Party Mode+",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text("Host controls for energy, clean mode and loudness balance", style = MaterialTheme.typography.bodySmall, color = muted)
                }
                Switch(
                    checked = plus,
                    onCheckedChange = { AppSettings.setPartyModePlus(it) },
                )
            }
            AnimatedVisibility(visible = plus) {
                Column {
                    Spacer(Modifier.height(14.dp))
                    Text("Room energy", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PartyEnergy.entries.forEach { option ->
                            ChipButton(
                                label = "${option.emoji} ${option.label}",
                                selected = energy == option,
                                onClick = { AppSettings.setPartyEnergy(option.name) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(energy.subtitle, style = MaterialTheme.typography.bodySmall, color = muted)
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Clean mode", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                            Text("Explicit-lock for shared speakers", style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                        Switch(checked = clean, onCheckedChange = { AppSettings.setPartyClean(it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Loudness balance", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                            Text("Keep every track at a steady volume", style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                        Switch(checked = loudness, onCheckedChange = { AppSettings.setPartyLoudness(it) })
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Energy presets pick BarrMix transitions automatically: Hype = Club, Singalong = Smooth, Chill = DJ blend.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------------------
// Playlist Doctor
// ---------------------------------------------------------------------------

@Composable
fun PlaylistDoctorScreen(
    contentPadding: PaddingValues,
    playlists: List<UserPlaylist>,
    signedIn: Boolean,
    onLoadEntries: (UserPlaylist, (Result<List<Song>>) -> Unit) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<UserPlaylist?>(null) }
    var entries by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var fixing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<DoctorResult?>(null) }

    fun inspect(playlist: UserPlaylist) {
        selected = playlist
        entries = emptyList()
        result = null
        error = null
        loading = true
        onLoadEntries(playlist) { res ->
            loading = false
            res.onSuccess { entries = it }.onFailure { error = it.message ?: "Couldn't read this playlist." }
        }
    }

    fun runDoctor() {
        val playlist = selected ?: return
        if (fixing || entries.isEmpty()) return
        fixing = true
        error = null
        result = null
        scope.launch {
            val res = runCatching { runPlaylistDoctor(playlist, entries) }
                .getOrElse { DoctorResult(error = it.message ?: "Playlist Doctor failed.") }
            fixing = false
            result = res
            if (res.error == null) {
                onFinished()
                onLoadEntries(playlist) { refreshed ->
                    refreshed.onSuccess { entries = it }
                }
            } else {
                error = res.error
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        ExtrasPageTitle(
            "Playlist Doctor",
            "One tap cleans duplicates, tidies ordering and fills missing hits.",
            "🩺",
        )
        Spacer(Modifier.height(18.dp))
        if (!signedIn) {
            ExtrasCard {
                Text(
                    "Sign in to YouTube Music to let Playlist Doctor inspect and clean your playlists.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
            return@Column
        }
        if (playlists.isEmpty()) {
            ExtrasCard {
                Text(
                    "No playlists found yet. Create or save a playlist and come back.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Text(
                "Pick a playlist",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            playlists.forEach { playlist ->
                ExtrasCard(
                    modifier = Modifier.padding(bottom = 8.dp),
                    onClick = { inspect(playlist) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            AsyncImage(
                                model = playlist.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                playlist.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                playlist.subtitle.ifBlank { "Playlist" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selected?.playlistId == playlist.playlistId) {
                            Text("Selected", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (loading) {
            Spacer(Modifier.height(10.dp))
            Text("Checking playlist…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (selected != null && entries.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            val duplicates = entries.size - entries.distinctBy { it.videoId }.size
            val sorted = entries.distinctBy { it.videoId }.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            val orderOk = entries.distinctBy { it.videoId }.map { it.videoId } == sorted.map { it.videoId }
            ExtrasCard {
                Text(
                    selected?.title.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text("${entries.size} tracks", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (duplicates > 0) "$duplicates duplicate${if (duplicates == 1) "" else "s"} found" else "No duplicates found",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (duplicates > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (orderOk) "Ordering already tidy" else "Ordering can be tidied (by artist)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Doctor will also add up to 5 missing popular hits by the playlist's top artists.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryAction(
                    label = if (fixing) "Treating playlist…" else "Run Playlist Doctor",
                    enabled = !fixing,
                    onClick = { runDoctor() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        result?.let { res ->
            Spacer(Modifier.height(12.dp))
            ExtrasCard {
                Text("Playlist Doctor finished", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
                Text("Removed duplicates: ${res.removedDuplicates}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                Text("Reordered: ${if (res.reordered) "Yes" else "Not needed / unavailable"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                Text("Missing hits added: ${res.addedHits}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

// ---------------------------------------------------------------------------
// Song Radar
// ---------------------------------------------------------------------------

@Composable
fun SongRadarScreen(
    contentPadding: PaddingValues,
    currentSong: Song?,
    onPlaySongs: (List<Song>, Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var suggestions by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary

    fun scan() {
        val song = currentSong ?: return
        if (loading) return
        loading = true
        error = null
        scope.launch {
            val found = runCatching { buildSongRadar(song) }.getOrElse { emptyList() }
            loading = false
            suggestions = found
            if (found.isEmpty()) error = "Radar found nothing yet. Try again in a moment."
        }
    }

    LaunchedEffect(currentSong?.videoId) {
        if (currentSong != null) scan()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        ExtrasPageTitle(
            "Song Radar",
            "Spots songs around what you're playing and lines up your next picks.",
            "📡",
        )
        Spacer(Modifier.height(18.dp))
        if (currentSong == null) {
            ExtrasCard {
                Text(
                    "Play a song first and Song Radar will scan for related picks to queue next.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ExtrasCard {
                val transition = rememberInfiniteTransition(label = "radarPulse")
                val pulse by transition.animateFloat(
                    initialValue = 0.86f,
                    targetValue = 1.08f,
                    animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
                    label = "pulse",
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(120.dp)
                        .graphicsLayer { scaleX = pulse; scaleY = pulse }
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("📡", fontSize = 42.sp)
                }
                Spacer(Modifier.height(8.dp))
                SongRow(currentSong, onClick = {}, subtitle = "${currentSong.artist} · On the radar")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    SecondaryAction(if (loading) "Scanning…" else "Scan again", enabled = !loading, onClick = { scan() }, modifier = Modifier.weight(1f))
                    PrimaryAction(
                        "Add picks to queue",
                        enabled = suggestions.isNotEmpty(),
                        onClick = { if (suggestions.isNotEmpty()) onPlaySongs(suggestions, 0, "Song Radar") },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            if (suggestions.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Radar picks",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                suggestions.forEachIndexed { index, song ->
                    SongRow(song, onClick = { onPlaySongs(suggestions, index, "Song Radar") })
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

// ---------------------------------------------------------------------------
// Smart Offline Packs
// ---------------------------------------------------------------------------

@Composable
fun OfflinePacksScreen(
    contentPadding: PaddingValues,
    likedSongs: List<Song>,
    onDownload: (List<Song>, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val weekly by AppSettings.smartPacksWeekly.collectAsStateWithLifecycle()
    val lastRefresh by AppSettings.smartPacksLastRefresh.collectAsStateWithLifecycle()
    var busyPack by remember { mutableStateOf<String?>(null) }
    val status = remember { mutableStateMapOf<String, String>() }

    fun refreshPack(pack: PackDefinition) {
        if (busyPack != null) return
        busyPack = pack.id
        status[pack.id] = "Packing tracks…"
        scope.launch {
            val songs = if (pack.favorites) likedSongs else runCatching { extrasSearchSongs(pack.query).take(12) }.getOrDefault(emptyList())
            if (songs.isEmpty()) {
                status[pack.id] = if (pack.favorites) "Like some songs first so the backup has something to pack." else "Couldn't load tracks. Check your connection."
            } else {
                status[pack.id] = "Queued ${songs.size} tracks for offline"
                songs.forEach { Downloads.enqueue(context, it, "Smart Offline Pack: ${pack.title}") }
            }
            busyPack = null
        }
    }

    fun refreshAll() {
        if (busyPack != null) return
        busyPack = "all"
        scope.launch {
            var total = 0
            for (pack in SmartPacks) {
                val songs = if (pack.favorites) likedSongs else runCatching { extrasSearchSongs(pack.query).take(10) }.getOrDefault(emptyList())
                songs.forEach {
                    Downloads.enqueue(context, it, "Smart Offline Pack: ${pack.title}")
                    total++
                }
                status[pack.id] = if (songs.isEmpty()) "Nothing to pack yet" else "Queued ${songs.size} tracks"
            }
            AppSettings.markSmartPacksRefreshed()
            busyPack = null
            if (total == 0) status["all"] = "No tracks found to pack right now."
        }
    }

    LaunchedEffect(weekly, lastRefresh) {
        val now = System.currentTimeMillis()
        val week = 7L * 24 * 60 * 60 * 1000
        if (weekly && lastRefresh > 0 && now - lastRefresh > week && busyPack == null) {
            refreshAll()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        ExtrasPageTitle(
            "Smart Offline Packs",
            "One-tap bundles for the gym, night drives, focus and a favorites backup.",
            "📦",
        )
        Spacer(Modifier.height(18.dp))
        ExtrasCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Weekly auto-refresh", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                    Text(
                        if (lastRefresh <= 0L) "Packs refresh about once a week when you open this page."
                        else "Last refreshed ${((System.currentTimeMillis() - lastRefresh) / (60 * 60 * 1000L)).coerceAtLeast(0)}h ago",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = weekly, onCheckedChange = { AppSettings.setSmartPacksWeekly(it) })
            }
            Spacer(Modifier.height(10.dp))
            PrimaryAction(
                label = if (busyPack == "all") "Refreshing packs…" else "Refresh all packs",
                enabled = busyPack == null,
                onClick = { refreshAll() },
                modifier = Modifier.fillMaxWidth(),
            )
            status["all"]?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(14.dp))
        SmartPacks.forEach { pack ->
            ExtrasCard(modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(pack.emoji, fontSize = 30.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pack.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                        Text(pack.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (pack.favorites) {
                            Text("${likedSongs.size} liked songs available", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    SecondaryAction(
                        label = if (busyPack == pack.id) "…" else "Pack",
                        enabled = busyPack == null,
                        onClick = { refreshPack(pack) },
                    )
                }
                status[pack.id]?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------------------------------------------------------------------
// Mood Switcher (inline Library entry)
// ---------------------------------------------------------------------------

@Composable
fun LibraryMoodEntry(
    loading: Mood?,
    onPick: (Mood) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✨", fontSize = 18.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Mood Switcher",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    if (loading != null) "Remixing your queue…" else "Remix the queue around how you feel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Mood.entries.forEach { mood ->
                val active = loading == mood
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) accent else MaterialTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            if (active) accent else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(50),
                        )
                        .clickable(enabled = loading == null) { onPick(mood) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${mood.emoji} ${mood.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) onAccent else MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun MoodSwitcherButton(
    loading: Mood?,
    onPick: (Mood) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
    ) {
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f))
                    .padding(6.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Mood.entries.forEach { mood ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = loading == null) {
                                expanded = false
                                onPick(mood)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (loading == mood) "… ${mood.label}" else "${mood.emoji} ${mood.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(accent)
                .clickable(enabled = loading == null) { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (loading != null) "Mixing…" else "✨ Mood",
                style = MaterialTheme.typography.labelLarge,
                color = onAccent,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
