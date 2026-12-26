package com.music.bitchord.data.lyrics

import android.content.Context
import android.content.SharedPreferences

/**
 * Lyrics the listener imported for a song from their own file. Stored as text
 * against the song's id, so the same import works for local files, downloaded
 * tracks and catalogue songs alike, and survives app restarts.
 */
object LocalLyrics {

    private const val PREFS = "local_lyrics"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun textFor(context: Context, videoId: String): String? =
        runCatching { prefs(context).getString(videoId, null) }.getOrNull()

    fun put(context: Context, videoId: String, raw: String) {
        runCatching { prefs(context).edit().putString(videoId, raw).apply() }
    }

    fun clear(context: Context, videoId: String) {
        runCatching { prefs(context).edit().remove(videoId).apply() }
    }
}
