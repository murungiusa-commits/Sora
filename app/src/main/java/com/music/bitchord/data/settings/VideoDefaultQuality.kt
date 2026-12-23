package com.music.bitchord.data.settings

/**
 * The default height ceiling for music video pictures.
 *
 * [AUTO] leaves the choice to the connection — 1080p on Wi-Fi, 480p on mobile
 * data. A fixed height caps the video at that rendition (or the nearest one it
 * offers below it). [HIGHEST] takes the best the video offers, which the player
 * steps down from if the phone's decoder cannot handle it.
 */
enum class VideoDefaultQuality(val capHeight: Int) {
    AUTO(0),
    P144(144),
    P240(240),
    P360(360),
    P480(480),
    P720(720),
    P1080(1080),
    HIGHEST(4320);

    /** The choice as it reads on screen. */
    fun label(): String = when (this) {
        AUTO -> "Auto"
        HIGHEST -> "Highest"
        else -> "${capHeight}p"
    }

    companion object {
        fun fromCap(cap: Int): VideoDefaultQuality =
            entries.firstOrNull { it.capHeight == cap } ?: AUTO
    }
}
