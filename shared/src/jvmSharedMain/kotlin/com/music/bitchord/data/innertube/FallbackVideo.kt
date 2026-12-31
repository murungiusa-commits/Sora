package com.music.bitchord.data.innertube

import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/**
 * Music video pictures from public mirror APIs — Invidious and Piped — used
 * when YouTube's own clients (InnerTubeX) and NewPipe have no video stream.
 *
 * Both APIs answer with direct googlevideo URLs. Invidious' formatStreams are
 * already muxed (video + audio in one MP4), which is ideal for downloads; its
 * adaptiveFormats and Piped's streams give video-only pictures for playback
 * and for muxing.
 */
object FallbackVideo {

    private const val TAG = "FallbackVideo"
    private const val TIMEOUT_MS = 7_000L

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    class Mirror(
        val url: String,
        val headers: Map<String, String>,
        val width: Int,
        val height: Int,
        val mimeType: String,
        /** True when the stream already carries both audio and video. */
        val muxed: Boolean,
        val source: String,
    ) {
        val aspect: Float get() = if (height > 0) width.toFloat() / height else 0f
    }

    private val INVIDIOUS_HOSTS = listOf(
        "yt.chocolatemoo53.com",
        "invidious.tiekoetter.com",
        "invidious.nerdvpn.de",
        "inv.nadeko.net",
        "yewtu.be",
        "invidious.fdn.fr",
        "invidious.projectsegfau.lt",
    )

    private val PIPED_HOSTS = listOf(
        "pipedapi.kavin.rocks",
        "pipedapi.adminforge.de",
        "api.piped.yt",
        "pipedapi.leptons.xyz",
        "pipedapi.reallyaweso.me",
        "pipedapi.nosebs.ru",
        "pipedapi.r4fo.com",
        "pipedapi.moomoo.me",
    )

    /**
     * Finds a picture for [videoId], at most [maxHeight] tall.
     *
     * With [muxedOnly] only a stream that already carries audio is accepted,
     * which is what a video download needs when it cannot mux its own audio.
     * Otherwise a muxed stream is preferred and a video-only one is the
     * fallback.
     */
    suspend fun find(videoId: String, maxHeight: Int, muxedOnly: Boolean = false): Mirror? =
        coroutineScope {
            val deferreds = INVIDIOUS_HOSTS.map { host ->
                async { runCatching { tryInvidious(host, videoId, maxHeight, muxedOnly) }.getOrNull() }
            } + PIPED_HOSTS.map { host ->
                async { runCatching { tryPiped(host, videoId, maxHeight, muxedOnly) }.getOrNull() }
            }
            // Return the first mirror that answers, so one slow or dead instance
            // no longer holds the whole lookup back.
            while (deferreds.any { it.isActive }) {
                val result = select<Mirror?> {
                    deferreds.filter { it.isActive }.forEach { deferred ->
                        deferred.onAwait { it }
                    }
                }
                if (result != null) {
                    deferreds.forEach { it.cancel() }
                    return@coroutineScope result
                }
            }
            null
        }

    private suspend fun tryInvidious(
        host: String,
        videoId: String,
        maxHeight: Int,
        muxedOnly: Boolean,
    ): Mirror? {
        val text = get("https://$host/api/v1/videos/$videoId") ?: return null
        val found = parseInvidious(host, text, maxHeight, muxedOnly) ?: return null
        TrackLog.d(TAG, "Invidious $host: ${found.width}x${found.height} muxed=${found.muxed}")
        return found
    }

    private suspend fun tryPiped(
        host: String,
        videoId: String,
        maxHeight: Int,
        muxedOnly: Boolean,
    ): Mirror? {
        val text = get("https://$host/streams/$videoId") ?: return null
        val found = parsePiped(host, text, maxHeight, muxedOnly) ?: return null
        TrackLog.d(TAG, "Piped $host: ${found.width}x${found.height} muxed=${found.muxed}")
        return found
    }

    private suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(TIMEOUT_MS) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
                    )
                    .build()
                Http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withTimeoutOrNull null
                    response.body?.string()
                }
            } catch (e: Exception) {
                TrackLog.d(TAG, "GET $url failed: ${e.message}")
                null
            }
        }
    }

    private fun parseInvidious(host: String, text: String, maxHeight: Int, muxedOnly: Boolean): Mirror? {
        val root = json.parseToJsonElement(text).jsonObject
        if (root.str("error") != null) return null
        val fromInvidious = "Invidious (${host.substringBefore('.')})"

        // Muxed progressive streams: one MP4 with picture and sound.
        val muxed = root.arr("formatStreams").mapNotNull { item ->
            val url = item.str("url")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val type = (item.str("type") ?: item.str("mimeType") ?: "").lowercase()
            if (type.isNotEmpty() && !type.startsWith("video/mp4")) return@mapNotNull null
            if (isAv1(item.str("encoding"), type)) return@mapNotNull null
            val height = heightOf(item)
            if (height <= 0) return@mapNotNull null
            Triple(url, height, widthOf(item, height))
        }.bestWithin(maxHeight)
        if (muxed != null) {
            return Mirror(
                url = muxed.first,
                headers = PlayerClient.forStreamUrl(muxed.first).mediaHeaders(),
                width = muxed.third,
                height = muxed.second,
                mimeType = "video/mp4",
                muxed = true,
                source = fromInvidious,
            )
        }
        if (muxedOnly) return null

        val adaptive = root.arr("adaptiveFormats").mapNotNull { item ->
            val url = item.str("url")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val type = (item.str("type") ?: item.str("mimeType") ?: "").lowercase()
            if (!type.startsWith("video/mp4")) return@mapNotNull null
            if (isAv1(item.str("encoding"), type)) return@mapNotNull null
            val height = heightOf(item)
            if (height <= 0) return@mapNotNull null
            Triple(url, height, widthOf(item, height))
        }.bestWithin(maxHeight) ?: return null
        return Mirror(
            url = adaptive.first,
            headers = PlayerClient.forStreamUrl(adaptive.first).mediaHeaders(),
            width = adaptive.third,
            height = adaptive.second,
            mimeType = "video/mp4",
            muxed = false,
            source = fromInvidious,
        )
    }

    private fun parsePiped(host: String, text: String, maxHeight: Int, muxedOnly: Boolean): Mirror? {
        val root = json.parseToJsonElement(text).jsonObject
        if (root.str("error") != null) return null
        val source = "Piped (${host.substringBefore('.')})"
        class Entry(val url: String, val height: Int, val width: Int, val muxed: Boolean)

        val entries = root.arr("videoStreams").mapNotNull { item ->
            val url = item.str("url")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val format = (item.str("format") ?: item.str("mimeType") ?: "").lowercase()
            val mime = (item.str("mimeType") ?: item.str("format") ?: "").lowercase()
            if (!format.contains("mp4") && !mime.contains("mp4")) return@mapNotNull null
            if (isAv1(item.str("codec"), mime)) return@mapNotNull null
            val videoOnly = item.str("videoOnly")?.equals("true", ignoreCase = true) == true
            val height = heightOf(item)
            if (height <= 0) return@mapNotNull null
            Entry(url, height, widthOf(item, height), !videoOnly)
        }
        fun pick(list: List<Entry>): Entry? {
            if (list.isEmpty()) return null
            val fitting = list.filter { it.height <= maxHeight }
            return fitting.maxByOrNull { it.height } ?: list.minByOrNull { it.height }
        }
        pick(entries.filter { it.muxed })?.let { entry ->
            return Mirror(
                url = entry.url,
                headers = PlayerClient.forStreamUrl(entry.url).mediaHeaders(),
                width = entry.width,
                height = entry.height,
                mimeType = "video/mp4",
                muxed = true,
                source = source,
            )
        }
        if (muxedOnly) return null
        val entry = pick(entries.filter { !it.muxed }) ?: return null
        return Mirror(
            url = entry.url,
            headers = PlayerClient.forStreamUrl(entry.url).mediaHeaders(),
            width = entry.width,
            height = entry.height,
            mimeType = "video/mp4",
            muxed = false,
            source = source,
        )
    }

    /** Highest at or under [maxHeight], else the lowest offered; (url, height, width). */
    private fun List<Triple<String, Int, Int>>.bestWithin(maxHeight: Int): Triple<String, Int, Int>? {
        if (isEmpty()) return null
        val fitting = filter { it.second <= maxHeight }
        return fitting.maxByOrNull { it.second } ?: minByOrNull { it.second }
    }

    private fun isAv1(encoding: String?, type: String): Boolean {
        val enc = encoding.orEmpty().lowercase()
        val mime = type.lowercase()
        return enc.startsWith("av1") || enc.startsWith("av01") ||
            mime.contains("av01") || mime.contains("av1")
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

    private fun JsonObject.int(key: String): Int? =
        this[key]?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }

    private fun JsonObject.arr(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun heightOf(item: JsonObject): Int =
        item.int("height")
            ?: Regex("(\\d+)\\s*p", RegexOption.IGNORE_CASE).find(item.str("resolution") ?: "")
                ?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("(\\d+)\\s*p", RegexOption.IGNORE_CASE).find(item.str("qualityLabel") ?: "")
                ?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("^(\\d+)x(\\d+)$").find(item.str("size") ?: "")
                ?.groupValues?.get(2)?.toIntOrNull()
            ?: Regex("(\\d+)p").find(item.str("quality") ?: "")
                ?.groupValues?.get(1)?.toIntOrNull()
            ?: 0

    private fun widthOf(item: JsonObject, height: Int): Int {
        item.int("width")?.takeIf { it > 0 }?.let { return it }
        Regex("^(\\d+)x(\\d+)$").find(item.str("size") ?: "")
            ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        return if (height > 0) (height * 16 / 9).coerceAtLeast(1) else 0
    }
}
