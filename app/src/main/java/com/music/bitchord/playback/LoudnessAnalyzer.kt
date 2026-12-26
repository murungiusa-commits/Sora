package com.music.bitchord.playback

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import android.util.Log
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.playback.smart.AudioDecoder
import com.music.bitchord.playback.smart.LocalAudioSource
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.tan

/**
 * Loudness normalization for tracks that are already on the device — local
 * files, downloads and uploads.
 *
 * A streamed YouTube track carries YouTube's own normalization figure, which
 * [StreamResolver.loudnessDbFor] hands out. A local file has no such thing, so
 * this measures the file itself with the BS.1770 integrated loudness standard
 * (the same standard YouTube and ReplayGain use) and stores the difference
 * from the target in [LocalLoudness]. From there [PlaybackService] feeds it
 * through exactly the same [LoudnessProcessor] gain, limiter and crossfade
 * path as a streamed track, so the audible result matches.
 *
 * [LocalLoudness] is a plain [ConcurrentHashMap] on purpose: the audio thread
 * reads it through `loudnessGainFor`, which must never block.
 */
object LocalLoudness {

    private const val TAG = "LocalLoudness"
    private const val PREFS = "local_loudness"
    private val values = ConcurrentHashMap<String, Double>()
    private var loaded = false
    private var appContext: Context? = null

    /** Loads the cached figures once. Cheap; safe to call from any app thread. */
    @Synchronized
    fun init(context: Context) {
        appContext = context.applicationContext
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.all.forEach { (key, value) ->
            (value as? Float)?.let { values[key] = it.toDouble() }
        }
    }

    /** The measured correction in the same sense as YouTube's figure: LUFS minus target. */
    fun loudnessDbFor(mediaId: String): Double? = values[mediaId]

    fun put(context: Context, mediaId: String, loudnessDb: Double) {
        init(context)
        val previous = values.put(mediaId, loudnessDb)
        if (previous != null && kotlin.math.abs(previous - loudnessDb) < 0.05) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putFloat(mediaId, loudnessDb.toFloat()).apply()
    }

    /** Forgets every measured figure (used when the user clears app data). */
    fun clear(context: Context) {
        values.clear()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /**
     * Whether [mediaId] already has a *measured* local figure, from memory or
     * from an earlier session. A streamed YouTube figure does not count: a
     * downloaded file is still measured once so its own loudness wins over the
     * catalogue estimate.
     */
    fun isKnown(context: Context, mediaId: String): Boolean {
        init(context)
        return values.containsKey(mediaId)
    }
}

/**
 * Measures one file's integrated loudness and returns the correction `LUFS -
 * target`, in decibels, in the same sign convention as YouTube's `loudnessDb`
 * (a loud master gives a positive number, and [LoudnessProcessor] turns that
 * into negative gain). Returns null on any decode failure.
 */
object LoudnessAnalyzer {

    private const val TAG = "LocalLoudness"

    /** What YouTube normalizes to; the value every streamed track is levelled against. */
    const val TARGET_LUFS = -14.0

    /**
     * Measures the integrated loudness of [uri] using BS.1770-4.
     *
     * Decoding runs on the caller's IO thread and streams through the codec one
     * buffer at a time: no whole-track PCM array is kept in memory, which
     * matters on the 32-bit devices this build targets.
     */
    fun measureLoudnessDb(context: Context, uri: String, durationSeconds: Double = 0.0): Double? {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return null
        val source = LocalAudioSource.open(context.contentResolver, parsed) ?: run {
            Log.w(TAG, "Cannot open $uri for loudness measurement")
            return null
        }
        return try {
            val lufs = measureLufs(context, source, durationSeconds) ?: run {
                Log.w(TAG, "Could not measure loudness for $uri")
                return null
            }
            if (!lufs.isFinite()) return null
            val db = (lufs - TARGET_LUFS).coerceIn(-30.0, 30.0)
            Log.i(TAG, "Measured $uri: ${String.format(java.util.Locale.US, "%.1f", lufs)} LUFS, $db dB correction")
            db
        } catch (error: Exception) {
            Log.w(TAG, "Loudness measurement failed for $uri: ${error.message}")
            null
        } finally {
            runCatching { source.close() }
        }
    }

    /**
     * Samples up to four 30-second windows (start, middle and end of the track)
     * instead of decoding the whole file. It runs in a fraction of the time on
     * a 32-bit phone, and gating the windows together still gives the same
     * integrated figure for the track's recording level.
     */
    private fun measureLufs(context: Context, source: MediaDataSource, fallbackSeconds: Double): Double? {
        // Some containers do not report a duration through MediaExtractor. The
        // player's own length is a good fallback, so loudness still works there.
        val duration = AudioDecoder.containerDurationSeconds(source)?.takeIf { it > 0.0 }
            ?: fallbackSeconds.takeIf { it > 0.0 }
            ?: return null
        if (duration <= 0.0) return null
        val meter = Bs1770Meter()
        var processedAny = false
        val windows: List<Pair<Double, Double>> = if (duration <= 90.0) {
            listOf(0.0 to (duration + 1.0))
        } else {
            val length = 30.0
            listOf(0.05, 0.35, 0.65, 0.85).mapNotNull { fraction ->
                val start = (duration * fraction).coerceAtLeast(0.0)
                val end = (start + length).coerceAtMost(duration + 0.5)
                if (end - start > 5.0) start to end else null
            }
        }
        for ((start, end) in windows) {
            AudioDecoder.streamRegionStereo(
                source = source,
                startSeconds = start,
                endSeconds = end,
            ) { left, right, sampleRate ->
                if (sampleRate > 0 && left.isNotEmpty()) {
                    meter.configure(sampleRate)
                    meter.feed(left, right)
                    processedAny = true
                }
            }
        }
        if (!processedAny) return null
        return meter.integratedLufs()
    }

    /**
     * Streaming BS.1770-4 integrated loudness meter.
     *
     * K-weighting is the standard two-stage filter (high shelf then RLB
     * high-pass); blocks are 400 ms with a 100 ms hop (75% overlap), gated at
     * -70 LUFS absolute and -10 LU relative to the ungated mean. Only the
     * per-hop sum of squares is held, never the samples themselves.
     */
    private class Bs1770Meter {
        private var sampleRate = 0
        private var channels = 2
        private var left = Biquad()
        private var right = Biquad()
        private var hopSamples = 0
        private var hopTarget = 0
        private var hopEnergyLeft = 0.0
        private var hopEnergyRight = 0.0
        private var hopCount = 0
        private var hopFrames = 0
        /** Energies of the last four hops (400 ms window over 100 ms hops). */
        private val recent = ArrayDeque<Double>()
        private val blockEnergies = ArrayList<Double>()

        fun configure(rate: Int) {
            if (rate == sampleRate) return
            sampleRate = rate
            left = Biquad.forRate(rate)
            right = Biquad.forRate(rate)
            hopTarget = maxOf(1, (rate * 0.1).toInt())
            hopSamples = 0
            hopEnergyLeft = 0.0
            hopEnergyRight = 0.0
            hopCount = 0
            hopFrames = 0
            recent.clear()
            blockEnergies.clear()
        }

        fun feed(leftSamples: FloatArray, rightSamples: FloatArray?) {
            channels = if (rightSamples == null) 1 else 2
            val frames = leftSamples.size
            for (index in 0 until frames) {
                val l = left.process(leftSamples[index].toDouble()).let { it * it }
                val r = if (rightSamples != null) right.process(rightSamples[index].toDouble()).let { it * it } else 0.0
                hopEnergyLeft += l
                hopEnergyRight += r
                hopFrames++
                if (hopFrames >= hopTarget) {
                    recent.addLast(hopEnergyLeft + hopEnergyRight)
                    if (recent.size > 4) recent.removeFirst()
                    if (recent.size == 4) {
                        // Mean square over the 400 ms block, summed over channels.
                        val blockPower = recent.sum() / (hopTarget * 4.0)
                        blockEnergies += blockPower
                    }
                    hopEnergyLeft = 0.0
                    hopEnergyRight = 0.0
                    hopFrames = 0
                    hopCount++
                }
            }
        }

        fun integratedLufs(): Double? {
            if (blockEnergies.isEmpty()) return null
            val absoluteGate = 10.0.pow((-70.0 + 0.691) / 10.0)
            val gated = blockEnergies.filter { it > absoluteGate }
            if (gated.isEmpty()) return null
            val mean = gated.average()
            val relativeGate = mean * 10.0.pow(-10.0 / 10.0)
            val finalBlocks = gated.filter { it > relativeGate }
            if (finalBlocks.isEmpty()) return null
            val loudness = -0.691 + 10.0 * log10(finalBlocks.average())
            return loudness.takeIf { it.isFinite() }
        }
    }

    /** One K-weighting channel: high-shelf pre-filter feeding the RLB high-pass. */
    private class Biquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
        private var a1 = 0.0; private var a2 = 0.0
        private var s1 = 0.0; private var s2 = 0.0
        // RLB stage state.
        private var r1 = 0.0; private var r2 = 0.0

        fun process(input: Double): Double {
            val y = b0 * input + s1
            s1 = b1 * input - a1 * y + s2
            s2 = b2 * input - a2 * y
            val out = c0 * y + r1
            r1 = c1 * y - d1 * out + r2
            r2 = c2 * y - d2 * out
            return out
        }

        private var c0 = 1.0; private var c1 = 0.0; private var c2 = 0.0
        private var d1 = 0.0; private var d2 = 0.0

        init {
            // Defaults for 48 kHz so a meter used before configure still works.
            setRate(48000.0)
        }

        private fun setRate(rate: Double) {
            // Stage 1: high-shelf pre-filter (BS.1770-4 constants).
            val f0 = 1681.974450955533
            val gainDb = 3.999843853973347
            val q = 0.7071752369554196
            val k = tan(Math.PI * f0 / rate)
            val vh = 10.0.pow(gainDb / 20.0)
            val vb = vh.pow(0.4996667741545416)
            val a0 = 1.0 + k / q + k * k
            b0 = (vh + vb * k / q + k * k) / a0
            b1 = 2.0 * (k * k - vh) / a0
            b2 = (vh - vb * k / q + k * k) / a0
            a1 = 2.0 * (k * k - 1.0) / a0
            a2 = (1.0 - k / q + k * k) / a0

            // Stage 2: RLB high-pass.
            val f1 = 38.13547087602444
            val q1 = 0.5003270373238773
            val k1 = tan(Math.PI * f1 / rate)
            val a01 = 1.0 + k1 / q1 + k1 * k1
            c0 = 1.0 / a01
            c1 = -2.0 / a01
            c2 = 1.0 / a01
            d1 = 2.0 * (k1 * k1 - 1.0) / a01
            d2 = (1.0 - k1 / q1 + k1 * k1) / a01
        }

        companion object {
            fun forRate(rate: Int): Biquad = Biquad().also { it.setRate(rate.toDouble()) }
        }
    }
}
