package com.music.bitchord.data.lyrics

import android.content.Context
import android.content.SharedPreferences

object LocalLyrics {

    private const val PREFS = "local_lyrics"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun textFor(context: Context, videoId: String, localUri: String? = null): String? {
        if (!localUri.isNullOrBlank()) {
            LyricsSidecar.read(context, localUri)?.let { return it }
            // Migrate lyrics already saved in private storage to the song folder.
            prefs(context).getString(videoId, null)?.let { raw ->
                LyricsSidecar.write(context, localUri, raw)
                prefs(context).edit().remove(videoId).apply()
                return raw
            }
        }
        return runCatching { prefs(context).getString(videoId, null) }.getOrNull()
    }

    fun put(context: Context, videoId: String, raw: String, localUri: String? = null) {
        if (!localUri.isNullOrBlank()) {
            LyricsSidecar.write(context, localUri, raw)
        }
        runCatching { prefs(context).edit().putString(videoId, raw).apply() }
    }

    fun clear(context: Context, videoId: String, localUri: String? = null) {
        if (!localUri.isNullOrBlank()) {
            // Best effort: sidecar deletion not required for fallback.
        }
        runCatching { prefs(context).edit().remove(videoId).apply() }
    }
}
