package com.music.bitchord.data.recognition

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File

data class RecognizedSong(
    val title: String,
    val artist: String,
    val album: String? = null,
    val releaseDate: String? = null,
    val label: String? = null,
    val timecode: String? = null,
    val songLink: String? = null,
    val artworkUrl: String? = null,
)

object MusicRecognizer {
    suspend fun recognize(context: Context, apiToken: String = ""): Result<RecognizedSong> = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = File(context.cacheDir, "barr_recognize_${System.currentTimeMillis()}.m4a")
            recordSample(outFile)
            try {
                val bodyBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("return", "apple_music,spotify")
                    .addFormDataPart("file", outFile.name, outFile.asRequestBody("audio/mp4".toMediaType()))
                if (apiToken.isNotBlank()) bodyBuilder.addFormDataPart("api_token", apiToken)
                val req = Request.Builder().url("https://api.audd.io/").post(bodyBuilder.build()).build()
                okhttp3.OkHttpClient().newCall(req).execute().use { res ->
                    val text = res.body?.string().orEmpty()
                    if (!res.isSuccessful) error("Recognition failed (${res.code})")
                    parseResult(text)
                }
            } finally {
                outFile.delete()
            }
        }
    }

    private fun recordSample(outFile: File) {
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder()
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        recorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(128000)
            setAudioSamplingRate(44100)
            setOutputFile(outFile.absolutePath)
            prepare()
            start()
        }
        try {
            Thread.sleep(4000)
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
        }
    }

    private fun parseResult(text: String): RecognizedSong {
        val root = JSONObject(text)
        val status = root.optString("status")
        if (status != "success") {
            val err = root.optJSONObject("error")?.optString("error_message")
            error(err ?: "Recognition error")
        }
        val result = root.optJSONObject("result") ?: error("No match found")
        val rawTitle = result.optString("title").takeIf { it.isNotBlank() } ?: error("No match found")
        val rawArtist = result.optString("artist").takeIf { it.isNotBlank() } ?: "Unknown artist"
        val apple = result.optJSONObject("apple_music")
        val artwork = apple?.optJSONObject("artwork")?.optString("url")
            ?.replace("{w}", "1200")?.replace("{h}", "1200")
        return RecognizedSong(
            title = simplifyTitle(rawTitle),
            artist = simplifyArtist(rawArtist),
            album = result.optString("album").takeIf { it.isNotBlank() }?.let(::simplifyTitle),
            releaseDate = result.optString("release_date").takeIf { it.isNotBlank() },
            label = result.optString("label").takeIf { it.isNotBlank() },
            timecode = result.optString("timecode").takeIf { it.isNotBlank() },
            songLink = result.optString("song_link").takeIf { it.isNotBlank() },
            artworkUrl = artwork,
        )
    }

    private fun simplifyTitle(value: String): String {
        var t = value.trim()
        // Remove common non-original descriptors.
        val junk = listOf(
            "remix", "edit", "version", "remaster", "remastered", "live", "cover",
            "karaoke", "instrumental", "acoustic", "bootleg", "mix", "rework",
            "sped up", "slowed", "nightcore", "demo", "radio edit", "extended"
        )
        t = t.replace(Regex("""\s*[\(\[]([^)\]]+)[]\)]""")) { m ->
            val inner = m.groupValues[1].lowercase()
            if (junk.any { inner.contains(it) }) "" else m.value
        }
        t = t.replace(Regex("""\s*-\s*(.*)$""")) { m ->
            val inner = m.groupValues[1].lowercase()
            if (junk.any { inner.contains(it) }) "" else m.value
        }
        t = t.replace(Regex("""\s+"""), " ").trim().trim('-', '–', '—', ' ')
        return t.ifBlank { value.trim() }
    }

    private fun simplifyArtist(value: String): String {
        var a = value.trim()
        a = a.replace(Regex("""\s*(feat\.?|ft\.?|featuring|with)\s+.*$""", RegexOption.IGNORE_CASE), "")
        a = a.replace(Regex("""\s+x\s+.*$""", RegexOption.IGNORE_CASE), "")
        return a.trim().ifBlank { value.trim() }
    }
}
