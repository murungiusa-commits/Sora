package com.music.bitchord.data.model

/**
 * Puts first what a search was for.
 *
 * YouTube Music's order is a popularity order, so a cover, a live cut, a sped-up
 * edit or a reaction video can sit above the song that has the query as its
 * exact title. This keeps YouTube's order inside equal scores and only lifts
 * track rows whose title or artist actually match the query:
 *
 *  - the row whose title (ignoring feat./official/lyrics tags) is the query;
 *  - the row whose title starts with the query;
 *  - the row whose title or artist contains the query;
 *  - the row that matches the most words of the query;
 *
 * Catalogued songs (audio) win ties over video uploads, because the video
 * upload of the same song is usually a second result the listener has to pick
 * past. Browse rows (albums, artists, playlists) keep their positions.
 */
object SearchRanking {

    /** feat./ft./official video/audio/lyrics decorations, bracketed or after a dash. */
    private val DECORATION_REGEX = Regex(
        "(?i)\\s*[\\(\\[]\\s*(?:feat\\.?|ft\\.?|featuring|official\\s+(?:video|audio|music\\s+video|lyric\\s+video|visualizer)|audio|video|lyrics?|lyric\\s+video|visualizer|mv|m/v|hd|4k)\\b[^\\)\\]]*[\\)\\]]" +
            "|\\s*-\\s*(?:official\\s+(?:video|audio|music\\s+video|lyric\\s+video)|audio|video|lyric\\s+video|visualizer)\\s*$",
    )

    /** Lowercase, no decorations, punctuation collapsed to single spaces. */
    internal fun normalize(text: String): String {
        val stripped = DECORATION_REGEX.replace(text.lowercase(), " ")
        val out = StringBuilder(stripped.length)
        var space = false
        for (ch in stripped) {
            if (ch.isLetterOrDigit()) {
                out.append(ch)
                space = false
            } else if (!space) {
                out.append(' ')
                space = true
            }
        }
        return out.toString().trim()
    }

    /** [rows] with the best-matching track rows first, everything else kept in place. */
    fun rank(query: String, rows: List<SearchResult>): List<SearchResult> {
        val wanted = normalize(query)
        if (wanted.isEmpty()) return rows
        val tokens = wanted.split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return rows

        fun score(song: Song): Int {
            val title = normalize(song.title)
            val artist = normalize(song.artist)
            val combined = "$title $artist"
            val titleTokens = title.split(' ').filter { it.isNotEmpty() }
            val combinedTokens = combined.split(' ').filter { it.isNotEmpty() }
            val allTokens = tokens.all { token ->
                combinedTokens.any { it == token || (token.length >= 3 && it.startsWith(token)) }
            }
            val matched = tokens.count { token ->
                combinedTokens.any { it == token || (token.length >= 3 && it.startsWith(token)) }
            }
            val base = when {
                title == wanted -> 100
                title.startsWith(wanted) -> 80
                title.contains(wanted) -> 65
                allTokens -> 55
                else -> (matched * 40) / tokens.size
            }
            if (base == 0) return 0
            // Exact title plus the right artist beats a same-titled cover.
            val artistHit = tokens.any { token ->
                artist.split(' ').any { it == token || (token.length >= 3 && it.startsWith(token)) }
            }
            var bonus = if (artistHit) 8 else 0
            // Catalogued audio only wins a tie on a partial match; an exact
            // title match stays where YouTube put it so a video the listener
            // asked for is not pushed below its audio upload.
            if (!song.isVideo && base < 100) bonus += 4
            bonus -= (title.length - wanted.length).coerceAtLeast(0).coerceAtMost(8) / 4
            return base + bonus
        }

        val scored = rows.map { row ->
            row to when (row) {
                is SearchResult.Track -> score(row.song)
                is SearchResult.TopTrack -> score(row.song)
                is SearchResult.Browse -> -1
            }
        }
        val sortedTracks = scored
            .withIndex()
            .filter { it.value.first is SearchResult.Track && it.value.second > 0 }
            .sortedWith(compareByDescending<IndexedValue<Pair<SearchResult, Int>>> { it.value.second }.thenBy { it.index })
            .map { it.value.first }
        if (sortedTracks.size <= 1) return rows
        var next = 0
        return scored.map { (row, score) ->
            if (row is SearchResult.Track && score > 0) sortedTracks[next++] else row
        }
    }
}
