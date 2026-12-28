package com.music.bitchord.playback.smart

import android.content.Context
import android.util.Log
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Whisper tiny's weights for uploaded-song transcription, fetched once from
 * a release instead of riding in every APK — the same deal as Automix's
 * models44. English-biased multilingual tiny, int8: small enough to fetch
 * on first use, fast enough to run a whole song on a phone.
 */
object WhisperModels {

    class Model(val fileName: String, val bytes: Long, val sha256: String)

    private val releaseUrl: String
        get() = BuildConfig.ASSET_BASE_URL.trimEnd('/') + "/whisper_"

    val ENCODER = Model(
        "tiny-encoder.int8.onnx",
        WHISPER_ENCODER_BYTES,
        "d24fb083ae3b1041fc24e97971d60e280c9342201fbb67b0ab428a8b4a51a434",
    )
    val DECODER = Model(
        "tiny-decoder.int8.onnx",
        WHISPER_DECODER_BYTES,
        "d2fece8dd42771f1df975c6c0445770d0c292bf7547c2cae04a6c0cc57540925",
    )
    val TOKENS = Model(
        "tiny-tokens.txt",
        WHISPER_TOKENS_BYTES,
        "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126",
    )
    private val ALL = listOf(ENCODER, DECODER, TOKENS)

    private const val WHISPER_ENCODER_BYTES = 12_937_772L
    private const val WHISPER_DECODER_BYTES = 89_855_401L
    private const val WHISPER_TOKENS_BYTES = 816_730L

    private const val TAG = "WhisperModels"
    private const val DIR_NAME = "whisper"

    @Volatile private var dir: File? = null
    @Volatile private var ready = false

    fun install(context: Context) {
        if (dir == null) {
            dir = File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }
        }
    }

    private fun fileFor(model: Model): File =
        File(dir ?: error("WhisperModels.install was never called"), model.fileName)

    fun isPresent(model: Model): Boolean {
        val file = fileFor(model)
        return file.length() == model.bytes && sha256(file) == model.sha256
    }

    fun paths(): Triple<String, String, String>? {
        val d = dir ?: return null
        if (!ready && !ALL.all(::isPresent)) return null
        return Triple(
            File(d, ENCODER.fileName).absolutePath,
            File(d, DECODER.fileName).absolutePath,
            File(d, TOKENS.fileName).absolutePath,
        )
    }

    /** Fetches anything missing; true when every file is verified on disk. */
    suspend fun ensureReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        install(context)
        if (ready) return@withContext true
        val allPresent = ALL.all { model ->
            if (isPresent(model)) {
                true
            } else {
                download(model)
            }
        }
        ready = allPresent
        allPresent
    }

    private fun download(model: Model): Boolean {
        val target = fileFor(model)
        val partial = File(target.absolutePath + ".part")
        if (BuildConfig.ASSET_BASE_URL.isBlank()) {
            Log.w(TAG, "ASSET_BASE_URL is not set; cannot fetch ${model.fileName}")
            return false
        }
        return try {
            val request = Request.Builder().url(releaseUrl + model.fileName).build()
            Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "fetch ${model.fileName}: HTTP ${response.code}")
                    return false
                }
                val body = response.body ?: return false
                partial.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
            if (partial.length() == model.bytes && sha256(partial) == model.sha256) {
                partial.renameTo(target)
                true
            } else {
                Log.w(TAG, "${model.fileName} failed verification")
                partial.delete()
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetch ${model.fileName} failed: ${e.message}")
            partial.delete()
            false
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
