package com.music.bitchord

import android.content.Context
import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.model.Song
import java.io.File

object DebugTestSongs {
    fun install(context: Context) {
        val baseDir = File(context.filesDir, "testsongs")
        val audioAsset = "bundled/motherama/audio.mp3"
        val songs = listOf(
            Triple("debug:SoraTest", "SoraTest", "Test song with lyrics"),
            Triple("debug:SoraNoLyrics", "SoraNoLyrics", "Test song with no lyrics"),
            Triple("debug:SoraLong", "SoraLong", "Test song with a long lyric line"),
        )
        val lyrics: Map<String, String> = mapOf(
            "SoraTest" to "[00:00.00]First lyric line\n[00:05.00]Second lyric line\n[00:10.00]Third lyric line\n",
            "SoraLong" to "[00:00.00]This is a deliberately very long lyric line that should wrap across multiple visual lines in the AOD screen without being cut off or overlapping other elements\n[00:05.00]Short line\n",
        )
        val result = songs.map { (id, name, artist) ->
            val dir = File(baseDir, name).apply { mkdirs() }
            val audio = File(dir, "audio.mp3")
            if (!audio.exists() || audio.length() == 0L) {
                context.assets.open(audioAsset).use { input ->
                    audio.outputStream().use { out -> input.copyTo(out) }
                }
            }
            val lrc = File(dir, "${audio.nameWithoutExtension}.lrc")
            val lrcText = lyrics[name]
            if (lrcText != null) {
                lrc.writeText(lrcText)
            } else if (lrc.exists()) {
                lrc.delete()
            }
            Song(
                videoId = id,
                title = name,
                artist = artist,
                thumbnailUrl = null,
                durationText = "1:00",
                localUri = "file://${audio.absolutePath}",
                isVideo = false,
            )
        }
        AppSettings.setAodTimeoutSeconds(6)
        LocalMediaRepository.extraLocalMusic = { _, existing -> existing + result }
    }
}