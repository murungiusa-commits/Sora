package com.music.bitchord.extras

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UserPlaylist

enum class Mood(val label: String, val emoji: String, val query: String) {
    CHILL("Chill", "😌", "chill relaxed songs"),
    HYPE("Hype", "🔥", "hype party bangers"),
    SAD("Sad", "🌧", "sad emotional songs"),
    FOCUS("Focus", "🎯", "focus instrumental study music"),
}

enum class PartyEnergy(val label: String, val emoji: String, val subtitle: String) {
    HYPE("Hype", "🔥", "High-energy club transitions"),
    CHILL("Chill", "😌", "Slow, smooth blends"),
    SINGALONG("Singalong", "🎤", "Crowd favourites, gentle fades"),
}

data class TimeEra(val label: String, val query: String)

val TimeEras = listOf(
    TimeEra("1960s", "top 1960s songs"),
    TimeEra("1970s", "top 1970s hits"),
    TimeEra("1980s", "top 1980s hits"),
    TimeEra("1990s", "top 1990s hits"),
    TimeEra("2000s", "top 2000s hits"),
    TimeEra("2010s", "top 2010s hits"),
    TimeEra("2016", "top 2016 songs"),
    TimeEra("2020s", "top 2020s hits"),
)

data class DoctorResult(
    val removedDuplicates: Int = 0,
    val reordered: Boolean = false,
    val addedHits: Int = 0,
    val error: String? = null,
)

data class PackDefinition(
    val id: String,
    val title: String,
    val emoji: String,
    val subtitle: String,
    val query: String,
    val favorites: Boolean = false,
)

val SmartPacks = listOf(
    PackDefinition("gym", "Gym", "💪", "High-energy workout tracks", "workout gym motivation songs"),
    PackDefinition("night_drive", "Night Drive", "🌙", "Late-night synth & cruising songs", "night drive songs synthwave"),
    PackDefinition("focus", "Focus", "🎧", "Calm deep-work instrumentals", "focus instrumental study music"),
    PackDefinition("favorites", "Favorites Backup", "❤️", "Your liked songs, ready offline", "", favorites = true),
)

suspend fun extrasSearchSongs(query: String): List<Song> {
    val rows = YtMusicRepository.search(query, SearchFilter.SONGS).getOrNull().orEmpty()
    return rows.mapNotNull { row ->
        when (row) {
            is SearchResult.TopTrack -> row.song
            is SearchResult.Track -> row.song
            else -> null
        }
    }.filter { !it.isVideo }.distinctBy { it.videoId }
}

suspend fun buildMoodMix(mood: Mood, current: Song?, history: List<Song>): List<Song> {
    val seed = listOfNotNull(current?.artist, history.firstOrNull()?.artist)
        .firstOrNull { it.isNotBlank() }
    val attempts = listOfNotNull(
        seed?.let { "$it ${mood.query}" },
        mood.query,
    )
    for (query in attempts) {
        val songs = extrasSearchSongs(query)
        if (songs.isNotEmpty()) return songs.take(20)
    }
    return emptyList()
}

suspend fun buildTimeMachine(era: TimeEra, history: List<Song>, liked: List<Song>): List<Song> {
    val seedArtist = (history + liked).map { it.artist }.firstOrNull { it.isNotBlank() }
    val queries = listOfNotNull(
        seedArtist?.let { "$it ${era.label}" },
        era.query,
        "${era.label} greatest hits",
    )
    for (query in queries) {
        val songs = extrasSearchSongs(query)
        if (songs.isNotEmpty()) return songs.take(25)
    }
    return emptyList()
}

suspend fun buildSongRadar(song: Song): List<Song> {
    val queries = listOf(
        "${song.artist} similar songs",
        "${song.title} ${song.artist} radio",
        "${song.artist} top songs",
    )
    val out = LinkedHashMap<String, Song>()
    for (query in queries) {
        extrasSearchSongs(query).forEach { if (it.videoId != song.videoId) out.putIfAbsent(it.videoId, it) }
        if (out.size >= 12) break
    }
    return out.values.take(12)
}

suspend fun runPlaylistDoctor(
    playlist: UserPlaylist,
    entries: List<Song>,
    fillHits: Boolean = true,
): DoctorResult {
    if (entries.isEmpty()) return DoctorResult(error = "This playlist has no tracks to inspect.")
    var removed = 0
    val seen = HashSet<String>()
    val duplicateEntries = ArrayList<Pair<String, String>>()
    val unique = ArrayList<Song>()
    for (song in entries) {
        if (!seen.add(song.videoId)) {
            val setVideoId = song.setVideoId
            if (setVideoId != null) duplicateEntries += setVideoId to song.videoId
        } else {
            unique += song
        }
    }
    if (duplicateEntries.isNotEmpty()) {
        val removedRes = YtMusicRepository.removeFromPlaylist(playlist.playlistId, duplicateEntries)
        if (removedRes.isFailure) {
            return DoctorResult(error = removedRes.exceptionOrNull()?.message ?: "Couldn't remove duplicates.")
        }
        removed = duplicateEntries.size
    }
    val sorted = unique.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
    var reordered = false
    val currentIds = unique.mapNotNull { it.setVideoId }
    val targetIds = sorted.mapNotNull { it.setVideoId }
    if (currentIds.size == unique.size && targetIds.size == unique.size && currentIds != targetIds) {
        val sortRes = YtMusicRepository.reorderPlaylist(playlist.playlistId, currentIds, targetIds)
        reordered = sortRes.isSuccess
    }
    var added = 0
    if (fillHits && sorted.isNotEmpty()) {
        val existing = sorted.map { it.videoId }.toMutableSet()
        val topArtists = sorted.map { it.artist }.filter { it.isNotBlank() }.distinct().take(2)
        val toAdd = ArrayList<String>()
        for (artist in topArtists) {
            val hits = extrasSearchSongs("$artist top songs")
            for (hit in hits) {
                if (toAdd.size >= 5) break
                if (existing.add(hit.videoId)) toAdd += hit.videoId
            }
            if (toAdd.size >= 5) break
        }
        if (toAdd.isNotEmpty()) {
            val addRes = YtMusicRepository.addToPlaylist(playlist.playlistId, toAdd)
            if (addRes.isSuccess) added = toAdd.size
        }
    }
    return DoctorResult(removedDuplicates = removed, reordered = reordered, addedHits = added)
}
