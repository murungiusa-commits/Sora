package com.music.bitchord.data.stats

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.music.bitchord.data.spotify.LocalPlaylistStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Saves the user's local playlists as a single M3U playlist in Downloads, so
 * they can be opened by other players or kept beside the JSON backup.
 *
 * Every entry also carries a `#BARRMUSIC` comment with the video id so a future
 * import can rebuild the exact playlist rather than just the titles.
 */
object PlaylistM3u {
    fun suggestedName(): String =
        "barstoolrev-playlists-${DateTimeFormatter.ofPattern("yyyy-MM-dd").format(
            Instant.now().atZone(ZoneId.systemDefault()),
        )}.m3u"

    fun build(): String = buildString {
        appendLine("#EXTM3U")
        val playlists = LocalPlaylistStore.playlists.value
        for (playlist in playlists) {
            appendLine("#PLAYLIST:${playlist.title.replace('\n', ' ').replace('\r', ' ')}")
            for (song in playlist.songs) {
                val artist = song.artist.replace('\n', ' ').replace('\r', ' ')
                val title = song.title.replace('\n', ' ').replace('\r', ' ')
                appendLine("#BARRMUSIC:${song.videoId}|$artist|$title")
                appendLine("#EXTINF:-1,$artist - $title")
                appendLine("https://music.youtube.com/watch?v=${song.videoId}")
            }
        }
    }

    suspend fun downloadToPhone(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val content = build()
            val name = suggestedName()
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "audio/x-mpegurl")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Downloads.IS_PENDING, 1)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Couldn't create file in Downloads")
            try {
                resolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error("Couldn't write file")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            name
        }
    }
}
