package com.music.bitchord.playback

import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.FloatAudioProcessor
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

class SoundShapingProcessor {
    @Volatile var enabled: Boolean = false
    @Volatile var gainDb: Int = 0
    @Volatile var bassDb: Int = 0
    @Volatile var trebleDb: Int = 0
    @Volatile var vocalDb: Int = 0

    private var sampleRate = 44100
    private var lowL = 0f; private var lowR = 0f
    private var airL = 0f; private var airR = 0f
    private var vocalLpL = 0f; private var vocalLpR = 0f
    private var vocalBpL = 0f; private var vocalBpR = 0f

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        reset()
    }

    fun reset() {
        lowL = 0f; lowR = 0f; airL = 0f; airR = 0f
        vocalLpL = 0f; vocalLpR = 0f; vocalBpL = 0f; vocalBpR = 0f
    }

    private fun db(v: Int): Float = 10f.pow(v.coerceIn(-12, 12) / 20f)

    fun process(block: AudioBlock) {
        if (!enabled) return
        if (gainDb == 0 && bassDb == 0 && trebleDb == 0 && vocalDb == 0) return
        val g = db(gainDb)
        val bass = bassDb.coerceIn(-12, 12) / 12f
        val treble = trebleDb.coerceIn(-12, 12) / 12f
        val vocal = vocalDb.coerceIn(-12, 12) / 12f

        val data = block.samples
        val frames = block.frameCount
        val ch = block.channelCount.coerceAtLeast(1)
        val lowA = (2f * Math.PI.toFloat() * 120f / sampleRate).coerceIn(0.001f, 1f)
        val airA = (2f * Math.PI.toFloat() * 6000f / sampleRate).coerceIn(0.001f, 1f)
        val vocalA = (2f * Math.PI.toFloat() * 2500f / sampleRate).coerceIn(0.001f, 1f)
        for (i in 0 until frames) {
            val li = i * ch
            val ri = if (ch > 1) li + 1 else li
            var l = data[li]
            var r = data[ri]

            lowL += lowA * (l - lowL); lowR += lowA * (r - lowR)
            airL += airA * (l - airL); airR += airA * (r - airR)
            val highL = l - airL; val highR = r - airR

            vocalLpL += vocalA * (l - vocalLpL); vocalLpR += vocalA * (r - vocalLpR)
            vocalBpL += (vocalA * 0.45f) * (vocalLpL - vocalBpL); vocalBpR += (vocalA * 0.45f) * (vocalLpR - vocalBpR)
            val vBandL = vocalLpL - vocalBpL
            val vBandR = vocalLpR - vocalBpR

            l = l + lowL * bass * 0.35f + highL * treble * 0.30f + vBandL * vocal * 0.45f
            r = r + lowR * bass * 0.35f + highR * treble * 0.30f + vBandR * vocal * 0.45f
            l *= g
            r *= g

            fun sc(v: Float): Float {
                val a = abs(v)
                return if (a <= 1f) v else sign(v) * (1f + (a - 1f) / (1f + (a - 1f) * 2f))
            }
            data[li] = sc(l)
            if (ch > 1) data[ri] = sc(r)
        }
    }
}
