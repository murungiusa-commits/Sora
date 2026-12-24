package com.music.bitchord.data

import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings

/**
 * Best-effort filter for likely AI-generated music.
 *
 * YouTube Music does not expose a reliable "AI-generated" flag, so this uses
 * conservative text heuristics. It is intentionally biased toward avoiding false
 * positives; some AI tracks will slip through.
 */
object AiMusicFilter {

    private val strongPatterns = listOf(
        Regex("""(?i)\bai[\s\-_]*(cover|version|remix|song|music|generated|made|remake|sings?|singing|vocals?)\b"""),
        Regex("""(?i)\b(a\.i\.?)[\s\-_]*(cover|version|remix|song|music|generated|made|remake|sings?|singing|vocals?)\b"""),
        Regex("""(?i)\b(made|created|generated|produced)\s+(with|by|using)\s+(ai|a\.i\.?|suno|udio|artificial intelligence)\b"""),
        Regex("""(?i)\b(suno|udio|suno\.ai|udio\.com)\b"""),
        Regex("""(?i)#\s*(ai\s*music|ai\s*cover|aimusic|aicover|aigenerated|aisong|suno|udio)\b"""),
        Regex("""(?i)\b(ai\s*music\s*video)\b"""),
        Regex("""(?i)(\(|\[|\{)\s*(ai|a\.i\.?|ai generated|ai cover|ai version|suno|udio)\s*(\)|\]|\})"""),
        Regex("""(?i)\b(artificial intelligence)\s*(cover|version|remix|song|music|generated|made)\b"""),
        Regex("""(?i)\bai[- ]generated\b"""),
        Regex("""(?i)\b(ai\s*artist|ai\s*rapper|ai\s*singer)\b"""),
    )

    private val artistPatterns = listOf(
        Regex("""(?i)^(suno|udio)\b"""),
        Regex("""(?i)\b(ai\s*music|ai\s*songs?|ai\s*covers?)\b"""),
        Regex("""(?i)\b(suno ai|udio ai)\b"""),
    )

    fun isEnabled(): Boolean = AppSettings.hideAiMusic.value

    fun isLikelyAi(song: Song): Boolean {
        return isLikelyAiText(song.title, song.artist, song.albumName.orEmpty())
    }

    fun isLikelyAiText(title: String?, artist: String?, album: String? = null): Boolean {
        val t = title.orEmpty()
        val a = artist.orEmpty()
        val al = album.orEmpty()
        val haystack = "$t $a $al"
        if (strongPatterns.any { it.containsMatchIn(haystack) }) return true
        if (artistPatterns.any { it.containsMatchIn(a) }) return true
        // Common pattern: "Artist AI" / "X (AI Cover)" in title.
        if (Regex("""(?i)(^|[\[(\s])ai\s*cover([\])\s]|$)""").containsMatchIn(t)) return true
        // Parenthesized/plain AI marker in title.
        if (Regex("""(?i)(\(|\[|\{)\s*ai\s*(\)|\]|\})""").containsMatchIn(t)) return true
        return false
    }

    fun shouldHide(song: Song): Boolean = isEnabled() && isLikelyAi(song)

    fun <T> filterSongs(items: List<T>, songOf: (T) -> Song?): List<T> {
        if (!isEnabled()) return items
        return items.filter { item -> songOf(item)?.let(::isLikelyAi) != true }
    }

    fun filter(items: List<Song>): List<Song> {
        if (!isEnabled()) return items
        return items.filterNot(::isLikelyAi)
    }

    fun filterSearchResults(items: List<SearchResult>): List<SearchResult> {
        if (!isEnabled()) return items
        return items.filter { row ->
            when (row) {
                is SearchResult.TopTrack -> !isLikelyAi(row.song)
                is SearchResult.Track -> !isLikelyAi(row.song)
                is SearchResult.Browse -> true
            }
        }
    }
}
