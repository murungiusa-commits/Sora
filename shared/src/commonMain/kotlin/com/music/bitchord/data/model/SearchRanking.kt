package com.music.bitchord.data.model

/**
 * Puts first what a search was for.
 *
 * Popular music apps (Spotify, Apple Music, YouTube Music's own tabs) rank by
 * relevance, then popularity: the exact title/artist match is the top result,
 * the original recording comes before covers and edits, and the catalogue song
 * comes before its video twin. YouTube's promoted card is usually right, but
 * it is not guaranteed to match the query — so this scores every track row
 * (including the promoted card) and only keeps that card when it really is the
 * best answer.
 *
 *  - the row whose title (ignoring feat./official/lyrics tags) is the query;
 *  - the row whose title starts with the query;
 *  - the row whose title or artist contains the query;
 *  - the row that matches the most words of the query;
 *
 * Catalogued songs (audio) win ties over video uploads, because the video
 * upload of the same song is usually a second result the listener has to pick
 * past, and covers are often videos. Browse rows (albums, artists, playlists)
 * keep their positions.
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

    /** A row's relevance and position in YouTube's original order. */
    private class ScoredRow(
        val index: Int,
        val row: SearchResult,
        val song: Song?,
        val score: Int,
    ) {
        val isVideo: Boolean get() = song?.isVideo == true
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
            // Video uploads are demoted so random videos do not jump above the
            // song the listener searched for. A weak partial match on a video
            // is dropped altogether.
            if (song.isVideo) {
                if (!allTokens) return 0
                bonus -= 8
            }
            bonus -= (title.length - wanted.length).coerceAtLeast(0).coerceAtMost(8) / 4
            return (base + bonus).coerceAtLeast(0)
        }

        val entries = rows.mapIndexed { index, row ->
            val song = when (row) {
                is SearchResult.Track -> row.song
                is SearchResult.TopTrack -> row.song
                is SearchResult.Browse -> null
            }
            ScoredRow(index, row, song, song?.let(::score) ?: 0)
        }
        // When a strong audio match exists, unmatched videos are dropped so
        // random video uploads cannot show up in the results.
        val hasStrongAudio = entries.any { it.song != null && !it.isVideo && it.score >= 80 }
        val filtered = if (hasStrongAudio) entries.filterNot { it.isVideo && it.score == 0 } else entries
        val trackEntries = filtered.filter { it.song != null }
        if (trackEntries.isEmpty()) return rows

        // Best answer: highest relevance, then catalogue audio over a video on
        // a tie (the song is what was searched for; the video is its visual
        // twin or a cover), then YouTube's own order.
        val best = trackEntries.minWithOrNull(
            compareByDescending<ScoredRow> { it.score }
                .thenBy { it.isVideo }
                .thenBy { it.index },
        ) ?: return rows

        val currentTop = trackEntries.firstOrNull { it.row is SearchResult.TopTrack }
        // Keep YouTube's promoted card when it is a strong match; replace it
        // when it does not match the query at all, or when it is a video and a
        // catalogue song answers the query just as well. Without a promoted
        // card, only a strong match earns the Top Result slot.
        val topEntry = when {
            currentTop == null -> best.takeIf { it.score >= 80 }
            best.score > currentTop.score -> best.takeIf { it.score > 0 }
            best.score == currentTop.score && currentTop.isVideo && !best.isVideo -> best
            else -> currentTop
        } ?: return rows

        // Every track that is not the Top Result, in relevance order.
        val sortedTracks = trackEntries
            .filter { it !== topEntry }
            .sortedWith(
                compareByDescending<ScoredRow> { it.score }
                    .thenBy { it.isVideo }
                    .thenBy { it.index },
            )
            .map { row ->
                val song = row.song ?: return@map row.row
                when (row.row) {
                    is SearchResult.TopTrack -> SearchResult.Track(song)
                    else -> row.row
                }
            }

        var next = 0
        return filtered.map { entry ->
            when {
                entry === topEntry -> SearchResult.TopTrack(entry.song ?: return@map entry.row)
                entry.row is SearchResult.Browse -> entry.row
                else -> sortedTracks[next++]
            }
        }
    }
}
