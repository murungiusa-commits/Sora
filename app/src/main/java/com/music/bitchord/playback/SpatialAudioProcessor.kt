package com.music.bitchord.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.PcmBoundary
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Real-time spatial audio (beta).
 * 1 = Dolby Atmos (dedicated enveloping renderer)
 * 2 = BarrMusic Surround-Sound (Apple-like depth: clean, layered, no direction gimmicks)
 * 3 = Cinema 4DX
 * 5 = DTS:X
 * 6 = RTS: 3D (flagship 3D dome engine)
 */
@UnstableApi
class SpatialAudioProcessor : BaseAudioProcessor() {

    @Volatile var enabled: Boolean = false
    @Volatile var mode: Int = 0
    @Volatile var direction: Int = 0
    @Volatile var motion: Boolean = true
    @Volatile var dtsxWidth: Int = 65
    @Volatile var dtsxBassPunch: Boolean = true
    @Volatile var spatialX: Float = 0f
    @Volatile var spatialY: Float = 0f
    /** BARRX: PRO distance: 0 = close/in-head, 1 = far/room. */
    @Volatile var spatialDistance: Float = 0.45f
    /** RTS: 3D slow auto-orbit + organic wander around the head. */
    @Volatile var autoMotion: Boolean = false
    /** RTS: 3D auto-orbit radius: 0.20 = near centre (more bleed), 1 = outer rim. */
    @Volatile var orbitRadius: Float = 0.95f

    private var sampleRate: Int = 0
    private var channelCount: Int = 0

    private var dL = FloatArray(0)
    private var dR = FloatArray(0)
    private var i0 = 0; private var i1 = 0; private var i2 = 0; private var i3 = 0; private var i4 = 0
    private var eL = FloatArray(0)
    private var eR = FloatArray(0)
    private var e1 = 0; private var e2 = 0; private var e3 = 0

    private var lpBL = 0f; private var lpBR = 0f
    private var ap1L = 0f; private var ap1R = 0f
    private var ap2L = 0f; private var ap2R = 0f
    private var ap3L = 0f; private var ap3R = 0f
    private var airLpL = 0f; private var airLpR = 0f
    // DTS:X states
    private var sideHpL = 0f; private var sideHpR = 0f
    private var dtsxLowL = 0f; private var dtsxLowR = 0f
    private var dtsxMudL = 0f; private var dtsxMudR = 0f
    private var dtsxAirL = 0f; private var dtsxAirR = 0f
    private var dtsxCrossL = 0f; private var dtsxCrossR = 0f

    // Dolby Atmos: wide side field, height cloud, diffuse tail, clarity.
    private var atSide1 = 0f; private var atSide2 = 0f
    private var atAp1L = 0f; private var atAp1R = 0f
    private var atAp2L = 0f; private var atAp2R = 0f
    private var atAp3L = 0f; private var atAp3R = 0f
    private var atReflLpL = 0f; private var atReflLpR = 0f
    private var atReflHpL = 0f; private var atReflHpR = 0f
    private var atTailLpL = 0f; private var atTailLpR = 0f
    private var atAirLpL = 0f; private var atAirLpR = 0f
    private var atMudL = 0f; private var atMudR = 0f

    // BARRX: PRO state: dome reflections, diffuse tail, head model, motion.
    private var bxSide1 = 0f; private var bxSide2 = 0f
    private var bxReflLpL = 0f; private var bxReflLpR = 0f
    private var bxReflHpL = 0f; private var bxReflHpR = 0f
    private var bxTailLpL = 0f; private var bxTailLpR = 0f
    private var bxShadowL = 0f; private var bxShadowR = 0f
    private var bxMudL = 0f; private var bxMudR = 0f
    private var bxAirLpL = 0f; private var bxAirLpR = 0f
    private var bxRearLpL = 0f; private var bxRearLpR = 0f
    private var bxLimGain = 1f
    private var itdL = FloatArray(0); private var itdR = FloatArray(0)
    private var itdW = 0
    private var motionSec = 0f

    private val limiter = PeakLimiter()

    fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        limiter.configure(sampleRate)
        if (channelCount != 2 || sampleRate <= 0) {
            dL = FloatArray(0); dR = FloatArray(0); eL = FloatArray(0); eR = FloatArray(0)
            itdL = FloatArray(0); itdR = FloatArray(0)
            resetState(); return
        }
        fun ms(m: Float) = (sampleRate * m / 1000f).roundToInt().coerceAtLeast(1)
        val maxD = ms(48f)
        if (dL.size != maxD) { dL = FloatArray(maxD); dR = FloatArray(maxD) }
        val maxE = ms(120f)
        if (eL.size != maxE) { eL = FloatArray(maxE); eR = FloatArray(maxE) }
        val itdLen = (sampleRate * 0.0012f).roundToInt().coerceAtLeast(64)
        if (itdL.size != itdLen) { itdL = FloatArray(itdLen); itdR = FloatArray(itdLen) }
        resetIndices(); onFlush()
    }

    private fun resetState() {
        lpBL = 0f; lpBR = 0f
        ap1L = 0f; ap1R = 0f; ap2L = 0f; ap2R = 0f; ap3L = 0f; ap3R = 0f
        airLpL = 0f; airLpR = 0f
        sideHpL = 0f; sideHpR = 0f
        dtsxLowL = 0f; dtsxLowR = 0f; dtsxMudL = 0f; dtsxMudR = 0f
        dtsxAirL = 0f; dtsxAirR = 0f; dtsxCrossL = 0f; dtsxCrossR = 0f
        atSide1 = 0f; atSide2 = 0f
        atAp1L = 0f; atAp1R = 0f; atAp2L = 0f; atAp2R = 0f; atAp3L = 0f; atAp3R = 0f
        atReflLpL = 0f; atReflLpR = 0f; atReflHpL = 0f; atReflHpR = 0f
        atTailLpL = 0f; atTailLpR = 0f; atAirLpL = 0f; atAirLpR = 0f
        atMudL = 0f; atMudR = 0f
        bxSide1 = 0f; bxSide2 = 0f
        bxReflLpL = 0f; bxReflLpR = 0f; bxReflHpL = 0f; bxReflHpR = 0f
        bxTailLpL = 0f; bxTailLpR = 0f
        bxShadowL = 0f; bxShadowR = 0f
        bxMudL = 0f; bxMudR = 0f; bxAirLpL = 0f; bxAirLpR = 0f
        bxRearLpL = 0f; bxRearLpR = 0f
        bxLimGain = 1f
        motionSec = 0f
    }

    private fun resetIndices() {
        i0 = 0
        itdW = 0
        if (dL.isNotEmpty() && sampleRate > 0) {
            fun ms(m: Float) = (sampleRate * m / 1000f).roundToInt().coerceIn(1, dL.size - 1)
            i1 = ms(7f); i2 = ms(13f); i3 = ms(21f); i4 = ms(34f)
        } else { i1 = 0; i2 = 0; i3 = 0; i4 = 0 }
        if (eL.isNotEmpty() && sampleRate > 0) {
            fun ms(m: Float) = (sampleRate * m / 1000f).roundToInt().coerceIn(1, eL.size - 1)
            e1 = ms(29f); e2 = ms(53f); e3 = ms(97f)
        } else { e1 = 0; e2 = 0; e3 = 0 }
    }

    fun process(block: AudioBlock) {
        if (!enabled || block.frameCount == 0 || block.channelCount != 2) return
        if (dL.isEmpty() || eL.isEmpty()) return
        val n = block.frameCount * 2
        var i = 0
        while (i < n) {
            val l = block.samples[i]
            val r = block.samples[i + 1]
            val out = processSample(l, r)
            block.samples[i] = out.first
            block.samples[i + 1] = out.second
            i += 2
        }
    }

    private fun processSample(left: Float, right: Float): Pair<Float, Float> {
        if (!left.isFinite() || !right.isFinite()) return 0f to 0f
        val atmos = mode == 1
        val surround = mode == 2
        val cinema = mode == 3
        val sony360 = mode == 4
        val dtsx = mode == 5
        val barrx = mode == 6

        // Keep bass tight/centered.
        val bassA = 0.06f
        lpBL += bassA * (left - lpBL); lpBR += bassA * (right - lpBR)
        val bass = (lpBL + lpBR) * 0.5f
        val mL = left - lpBL
        val mR = right - lpBR

        val mid = (mL + mR) * 0.5f
        val side = (mL - mR) * 0.5f

        if (atmos) {
            // Dedicated Dolby Atmos headphone renderer: clear centred vocal
            // anchor, wide enveloping side field, overhead/height cloud,
            // cross-fed diffuse dome tail, mono bass and airy clarity.
            val inL = mL * 0.90f
            val inR = mR * 0.90f
            val monoSig = (inL + inR) * 0.5f
            val sideSig = (inL - inR) * 0.5f

            // 1) Wide side field, high-passed so bass stays anchored/centred.
            atSide1 += 0.045f * (sideSig - atSide1)
            val shp1 = sideSig - atSide1
            atSide2 += 0.038f * (shp1 - atSide2)
            val sideClean = shp1 - atSide2
            val wL = monoSig * 1.04f + sideClean * 2.10f
            val wR = monoSig * 1.04f - sideClean * 2.10f

            // 2) All-pass diffusion spreads point sources around the head
            //    without adding echo.
            val c1 = 0.30f; val c2 = -0.24f; val c3 = 0.16f
            val y1L = c1 * wL + atAp1L; atAp1L = wL - c1 * y1L
            val y1R = c1 * wR + atAp1R; atAp1R = wR - c1 * y1R
            val y2L = c2 * y1L + atAp2L; atAp2L = y1L - c2 * y2L
            val y2R = c2 * y1R + atAp2R; atAp2R = y1R - c2 * y2R
            val y3L = c3 * y2L + atAp3L; atAp3L = y2L - c3 * y3L
            val y3R = c3 * y2R + atAp3R; atAp3R = y2R - c3 * y3R
            val dffL = wL * 0.70f + y3L * 0.30f
            val dffR = wR * 0.70f + y3R * 0.30f

            // 3) Early reflection cloud: overhead, side and rear objects.
            dL[i0] = dffL; dR[i0] = dffR
            val dl1 = dL[i1]; val dr1 = dR[i1]
            val dl2 = dL[i2]; val dr2 = dR[i2]
            val dl3 = dL[i3]; val dr3 = dR[i3]
            val dl4 = dL[i4]; val dr4 = dR[i4]
            var earlyL = dffL * 0.20f + dl1 * 0.05f + dr2 * 0.15f + dl3 * 0.10f +
                dr4 * 0.13f + (dl2 - dr3) * 0.09f
            var earlyR = dffR * 0.20f + dr1 * 0.05f + dl2 * 0.15f + dr3 * 0.10f +
                dl4 * 0.13f + (dr2 - dl3) * 0.09f
            atReflLpL += 0.30f * (earlyL - atReflLpL); atReflLpR += 0.30f * (earlyR - atReflLpR)
            atReflHpL += 0.045f * (atReflLpL - atReflHpL); atReflHpR += 0.045f * (atReflLpR - atReflHpR)
            earlyL = atReflLpL - atReflHpL
            earlyR = atReflLpR - atReflHpR

            // 4) Lush cross-fed diffuse tail (3-stage FDN).
            eL[e1] = dffL * 0.32f + eR[e2] * 0.42f + eL[e3] * 0.20f
            eR[e1] = dffR * 0.32f + eL[e2] * 0.42f + eR[e3] * 0.20f
            var tailL = eL[e2] * 0.55f + eR[e3] * 0.35f + eL[e3] * 0.22f
            var tailR = eR[e2] * 0.55f + eL[e3] * 0.35f + eR[e3] * 0.22f
            atTailLpL += 0.22f * (tailL - atTailLpL); atTailLpR += 0.22f * (tailR - atTailLpR)
            tailL = atTailLpL; tailR = atTailLpR

            // 5) Mix: crisp dry anchor, enveloping early + tail, mono bass.
            var outL = dffL * 0.86f + earlyL * 0.78f + tailL * 0.48f + bass * 0.98f
            var outR = dffR * 0.86f + earlyR * 0.78f + tailR * 0.48f + bass * 0.98f

            // 6) Headphone clarity: trim low-mid mud, lift air/presence.
            atMudL += 0.045f * (outL - atMudL); atMudR += 0.045f * (outR - atMudR)
            atAirLpL += 0.30f * (outL - atAirLpL); atAirLpR += 0.30f * (outR - atAirLpR)
            val airL = outL - atAirLpL
            val airR = outR - atAirLpR
            outL = (outL - atMudL * 0.06f + airL * 0.08f) * 0.80f
            outR = (outR - atMudR * 0.06f + airR * 0.08f) * 0.80f

            // 7) Soft peak limiter for a clean, consistent level.
            val ceiling = 0.88f
            fun softLimit(v: Float): Float {
                val av = abs(v)
                return if (av <= ceiling) v else (ceiling + (1f - ceiling) * kotlin.math.tanh((av - ceiling) / (1f - ceiling))) * kotlin.math.sign(v)
            }
            outL = softLimit(outL)
            outR = softLimit(outR)

            i0 = (i0 + 1) % dL.size; i1 = (i1 + 1) % dL.size; i2 = (i2 + 1) % dL.size; i3 = (i3 + 1) % dL.size; i4 = (i4 + 1) % dL.size
            e1 = (e1 + 1) % eL.size; e2 = (e2 + 1) % eL.size; e3 = (e3 + 1) % eL.size
            return outL to outR
        }

        if (barrx) {
            val dist = spatialDistance.coerceIn(0f, 1f)
            val userX = spatialX.coerceIn(-1f, 1f)
            val userY = spatialY.coerceIn(-1f, 1f)
            var x = userX
            var y = userY
            if (autoMotion) {
                // Slow circular orbit around the dome (~16 s per lap). The
                // radius follows the listener's drag: near the rim for a tight
                // peripheral spin, or toward the centre for more bleed in both
                // ears. Never zero, so it keeps circling.
                motionSec += 1f / sampleRate.coerceAtLeast(1)
                val t = motionSec
                val angle = t * 0.3927f + 0.10f * kotlin.math.sin(t * 0.37f + 0.8f) +
                    userX * 0.70f + userY * 0.35f
                val base = orbitRadius.coerceIn(0.20f, 1f)
                val radius = (base * (1f + 0.04f * kotlin.math.sin(t * 0.61f + 0.3f) +
                    0.015f * kotlin.math.sin(t * 1.43f))).coerceIn(0.15f, 1f)
                x = (radius * kotlin.math.cos(angle)).coerceIn(-1f, 1f)
                y = (radius * kotlin.math.sin(angle)).coerceIn(-1f, 1f)
            } else {
                motionSec = 0f
            }
            val front = ((y + 1f) * 0.5f).coerceIn(0f, 1f) // -1 back .. 1 front
            val rear = 1f - front
            val absX = abs(x)

            // 1) High-passed mid/side with a clean high-passed side field.
            //    Using mL/mR (bass already removed) keeps the bass from being
            //    counted twice and keeps the low end clean and centred.
            val inL = mL * 0.74f
            val inR = mR * 0.74f
            val monoSig = (inL + inR) * 0.5f
            val sideSig = (inL - inR) * 0.5f
            bxSide1 += 0.040f * (sideSig - bxSide1)
            val sideHp = sideSig - bxSide1
            bxSide2 += 0.040f * (sideHp - bxSide2)
            val sideClean = sideHp - bxSide2
            val width = 1.30f + 0.30f * dist + 0.20f * rear + 0.15f * absX
            val midGain = 0.92f - 0.05f * dist
            val wL = monoSig * midGain + sideClean * width
            val wR = monoSig * midGain - sideClean * width

            // 2) All-pass diffusion layering the image into depth, no echo.
            val c1 = 0.30f; val c2 = -0.22f; val c3 = 0.14f
            val y1L = c1 * wL + ap1L; ap1L = wL - c1 * y1L
            val y1R = c1 * wR + ap1R; ap1R = wR - c1 * y1R
            val y2L = c2 * y1L + ap2L; ap2L = y1L - c2 * y2L
            val y2R = c2 * y1R + ap2R; ap2R = y1R - c2 * y2R
            val y3L = c3 * y2L + ap3L; ap3L = y2L - c3 * y3L
            val y3R = c3 * y2R + ap3R; ap3R = y2R - c3 * y3R
            val diffMix = 0.34f
            val dffL = wL * (1f - diffMix) + y3L * diffMix
            val dffR = wR * (1f - diffMix) + y3R * diffMix

            // 3) Dome early reflections: angle-spread, crossfed, gently damped.
            dL[i0] = dffL; dR[i0] = dffR
            val dl1 = dL[i1]; val dr1 = dR[i1]
            val dl2 = dL[i2]; val dr2 = dR[i2]
            val dl3 = dL[i3]; val dr3 = dR[i3]
            val dl4 = dL[i4]; val dr4 = dR[i4]
            val nearAmt = 1f - dist
            var reflL = dl1 * (0.09f + 0.03f * nearAmt) +
                dr2 * (0.07f + 0.03f * front) +
                dl3 * (0.06f + 0.05f * rear) +
                dr4 * (0.08f + 0.06f * rear)
            var reflR = dr1 * (0.09f + 0.03f * nearAmt) +
                dl2 * (0.07f + 0.03f * front) +
                dr3 * (0.06f + 0.05f * rear) +
                dl4 * (0.08f + 0.06f * rear)
            val spread = 0.94f + 0.16f * rear + 0.10f * absX
            reflL *= spread; reflR *= spread
            val reflLpA = (0.30f - 0.10f * dist - 0.06f * rear).coerceAtLeast(0.08f)
            bxReflLpL += reflLpA * (reflL - bxReflLpL); bxReflLpR += reflLpA * (reflR - bxReflLpR)
            reflL = bxReflLpL; reflR = bxReflLpR
            bxReflHpL += 0.050f * (reflL - bxReflHpL); bxReflHpR += 0.050f * (reflR - bxReflHpR)
            reflL -= bxReflHpL; reflR -= bxReflHpR

            // 4) Lush diffuse dome tail (crossfed FDN), darker with distance.
            eL[e1] = dffL * 0.24f + eL[e2] * 0.36f + eR[e3] * 0.12f
            eR[e1] = dffR * 0.24f + eR[e2] * 0.36f + eL[e3] * 0.12f
            val tailL = eL[e2] * 0.52f + eR[e3] * 0.28f + eL[e3] * 0.20f
            val tailR = eR[e2] * 0.52f + eL[e3] * 0.28f + eR[e3] * 0.20f
            val tailLpA = (0.18f - 0.06f * dist).coerceAtLeast(0.07f)
            bxTailLpL += tailLpA * (tailL - bxTailLpL); bxTailLpR += tailLpA * (tailR - bxTailLpR)

            // 5) Mix dry + reflections + tail. Close = tactile and in-head;
            //    far = recessed, wetter, roomier.
            val dryG = 0.86f - 0.16f * dist
            val wetG = 0.14f + 0.40f * dist
            val tailG = 0.16f + 0.44f * dist
            var outL = dffL * dryG + reflL * wetG + bxTailLpL * tailG
            var outR = dffR * dryG + reflR * wetG + bxTailLpR * tailG

            // Tight centered bass, added once at a controlled level.
            val bassG = 0.78f
            outL += bass * bassG
            outR += bass * bassG

            // 6) Head model: interaural time + level difference, and a
            //    frequency-dependent head shadow on the far ear.
            if (itdL.isNotEmpty() && itdL.size == itdR.size) {
                itdL[itdW] = outL; itdR[itdW] = outR
                val maxItd = (sampleRate * 0.00062f).coerceIn(1f, (itdL.size - 3).toFloat())
                val itdSamples = maxItd * absX
                val size = itdL.size
                val delayL = if (x > 0f) itdSamples else 0f
                val delayR = if (x < 0f) itdSamples else 0f
                fun readFrac(buf: FloatArray, delay: Float): Float {
                    val di = delay.toInt()
                    val frac = delay - di
                    val a = ((itdW - di) % size + size) % size
                    val b = ((itdW - di - 1) % size + size) % size
                    return buf[a] * (1f - frac) + buf[b] * frac
                }
                var earL = readFrac(itdL, delayL)
                var earR = readFrac(itdR, delayR)
                val shadowLAmt = if (x > 0f) absX else 0f
                val shadowRAmt = if (x < 0f) absX else 0f
                val sCoefL = 1f - 0.82f * shadowLAmt
                val sCoefR = 1f - 0.80f * shadowRAmt
                bxShadowL += sCoefL * (earL - bxShadowL)
                bxShadowR += sCoefR * (earR - bxShadowR)
                earL = bxShadowL; earR = bxShadowR
                val pan = x * 0.36f
                val gainL = (1f - pan).coerceIn(0.45f, 1.45f)
                val gainR = (1f + pan).coerceIn(0.45f, 1.45f)
                outL = earL * gainL
                outR = earR * gainR
                itdW = (itdW + 1) % size
            }

            // 7) Front/back tone cue: the back of the dome is darker/warmer.
            val rearLpA = (0.22f - 0.05f * dist).coerceAtLeast(0.08f)
            bxRearLpL += rearLpA * (outL - bxRearLpL); bxRearLpR += rearLpA * (outR - bxRearLpR)
            val rearMix = 0.30f * rear
            outL = outL * (1f - rearMix) + bxRearLpL * rearMix
            outR = outR * (1f - rearMix) + bxRearLpR * rearMix

            // 8) Clarity: gentle crisp air, clean low-mids, softer top when far.
            bxMudL += 0.045f * (outL - bxMudL); bxMudR += 0.045f * (outR - bxMudR)
            bxAirLpL += 0.30f * (outL - bxAirLpL); bxAirLpR += 0.30f * (outR - bxAirLpR)
            val airL = outL - bxAirLpL
            val airR = outR - bxAirLpR
            val airAmt = (0.10f - 0.04f * dist) * (0.80f + 0.25f * front)
            val mudCut = 0.05f + 0.03f * dist
            outL = outL - bxMudL * mudCut + airL * airAmt
            outR = outR - bxMudR * mudCut + airR * airAmt

            // 9) RTS: 3D runs 3 dB under the other modes for a softer, cleaner
            //    balance, then a smooth stereo-linked limiter catches any rare
            //    peaks with gain reduction instead of waveshaper crunch.
            val master = 0.708f // -3 dB
            outL *= master
            outR *= master
            val ceiling = 0.90f
            val peak = max(abs(outL), abs(outR))
            val targetGain = if (peak > ceiling) ceiling / peak else 1f
            if (targetGain < bxLimGain) {
                bxLimGain = targetGain
            } else {
                bxLimGain += 0.0008f * (targetGain - bxLimGain)
            }
            outL *= bxLimGain
            outR *= bxLimGain

            i0 = (i0 + 1) % dL.size; i1 = (i1 + 1) % dL.size; i2 = (i2 + 1) % dL.size; i3 = (i3 + 1) % dL.size; i4 = (i4 + 1) % dL.size
            e1 = (e1 + 1) % eL.size; e2 = (e2 + 1) % eL.size; e3 = (e3 + 1) % eL.size
            return outL to outR
        }

        if (dtsx) {
            val w = (dtsxWidth.coerceIn(0, 100) / 100f)
            // 1) Input preamp headroom (-3 dB) for a quieter, lighter feel.
            val inL = left * 0.708f
            val inR = right * 0.708f

            // 2) Mid/side widening (keeps vocals anchored, spreads instruments).
            val m = (inL + inR) * 0.5f
            val s = (inL - inR) * 0.5f
            // Side HPF at ~200Hz (2nd-order via cascaded one-pole HP) to keep bass mono/tight.
            val hpA = 0.055f
            sideHpL += hpA * (s - sideHpL)
            val sHp1 = s - sideHpL
            sideHpR += hpA * (sHp1 - sideHpR)
            val sHp = sHp1 - sideHpR
            val sideBoost = 1f + (0.55f * w) // clearly spatial, still smooth
            val midTrim = 1f - (0.04f * w)
            val wL = m * midTrim + sHp * sideBoost
            val wR = m * midTrim - sHp * sideBoost

            // 3) Depth: gentle all-pass diffusion + crossfed early reflections.
            val c1 = 0.16f; val c2 = -0.12f
            val y1L = c1 * wL + ap1L; ap1L = wL - c1 * y1L
            val y1R = c1 * wR + ap1R; ap1R = wR - c1 * y1R
            val y2L = c2 * y1L + ap2L; ap2L = y1L - c2 * y2L
            val y2R = c2 * y1R + ap2R; ap2R = y1R - c2 * y2R
            val diffMix = 0.18f * w
            val dffL = wL * (1f - diffMix) + y2L * diffMix
            val dffR = wR * (1f - diffMix) + y2R * diffMix

            dL[i0] = dffL; dR[i0] = dffR
            fun tap(buf: FloatArray, idx: Int) = buf[idx]
            val dl1 = tap(dL, i1); val dr1 = tap(dR, i1)
            val dl2 = tap(dL, i2); val dr2 = tap(dR, i2)
            val dl3 = tap(dL, i3); val dr3 = tap(dR, i3)
            val dl4 = tap(dL, i4); val dr4 = tap(dR, i4)
            val early = 0.10f * w
            val cross = 0.14f * w
            var wetL = dl1 * early + dl3 * (early * 0.65f) + dr2 * cross + dr4 * (cross * 0.75f)
            var wetR = dr1 * early + dr3 * (early * 0.65f) + dl2 * cross + dl4 * (cross * 0.75f)
            // LPF ~2.8k to keep reflections smooth.
            val lpA = 0.28f
            dtsxAirL += lpA * (wetL - dtsxAirL); dtsxAirR += lpA * (wetR - dtsxAirR)
            wetL = dtsxAirL; wetR = dtsxAirR
            // HPF ~250Hz (one-pole) to avoid muddy space.
            val hpRefA = 0.08f
            dtsxCrossL += hpRefA * (wetL - dtsxCrossL); dtsxCrossR += hpRefA * (wetR - dtsxCrossR)
            wetL -= dtsxCrossL; wetR -= dtsxCrossR
            var outL = dffL + wetL
            var outR = dffR + wetR

            // 4) Smooth clarity EQ: light low lift, gentle mud cut, soft air for crispness.
            val lowA = 0.026f
            dtsxLowL += lowA * (outL - dtsxLowL); dtsxLowR += lowA * (outR - dtsxLowR)
            val mudA = 0.11f
            dtsxMudL += mudA * (outL - dtsxMudL); dtsxMudR += mudA * (outR - dtsxMudR)
            val airL = outL - dtsxMudL
            val airR = outR - dtsxMudR
            outL = outL + dtsxLowL * 0.12f - dtsxMudL * 0.05f + airL * 0.05f
            outR = outR + dtsxLowR * 0.12f - dtsxMudR * 0.05f + airR * 0.05f

            // 5) Soft peak limiter (-1 dB ceiling) for a calmer level.
            val ceiling = 0.891f
            fun softLimit(x: Float): Float {
                val ax = kotlin.math.abs(x)
                return if (ax <= ceiling) x else (ceiling + (1f - ceiling) * kotlin.math.tanh((ax - ceiling) / (1f - ceiling))) * kotlin.math.sign(x)
            }
            outL = softLimit(outL)
            outR = softLimit(outR)

            i0 = (i0 + 1) % dL.size; i1 = (i1 + 1) % dL.size; i2 = (i2 + 1) % dL.size; i3 = (i3 + 1) % dL.size; i4 = (i4 + 1) % dL.size
            e1 = (e1 + 1) % eL.size; e2 = (e2 + 1) % eL.size; e3 = (e3 + 1) % eL.size
            return outL to outR
        }
        // Width/depth. Atmos: wider instruments but vocals (mid) remain clear/front.
        val sideGain = when { sony360 -> 1.80f; cinema -> 3.60f; surround -> 1.85f; atmos -> 2.05f; else -> 1.25f }
        val midGain = when { sony360 -> 0.96f; cinema -> 0.88f; surround -> 0.98f; atmos -> 1.02f; else -> 0.98f }
        val wL = mid * midGain + side * sideGain
        val wR = mid * midGain - side * sideGain

        // All-pass diffusion for depth/layering without obvious echo.
        val c1 = 0.18f; val c2 = -0.14f; val c3 = 0.10f
        val y1L = c1 * wL + ap1L; ap1L = wL - c1 * y1L
        val y1R = c1 * wR + ap1R; ap1R = wR - c1 * y1R
        val y2L = c2 * y1L + ap2L; ap2L = y1L - c2 * y2L
        val y2R = c2 * y1R + ap2R; ap2R = y1R - c2 * y2R
        val y3L = c3 * y2L + ap3L; ap3L = y2L - c3 * y3L
        val y3R = c3 * y2R + ap3R; ap3R = y2R - c3 * y3R
        val diffMix = when { sony360 -> 0.30f; cinema -> 0.72f; surround -> 0.34f; atmos -> 0.26f; else -> 0.18f }
        val dffL = wL * (1f - diffMix) + y3L * diffMix
        val dffR = wR * (1f - diffMix) + y3R * diffMix

        // Gentle micro-delays for 3D depth (very low level to keep HQ).
        dL[i0] = dffL; dR[i0] = dffR
        fun tap(buf: FloatArray, idx: Int) = buf[idx]
        val dl1 = tap(dL, i1); val dr1 = tap(dR, i1)
        val dl2 = tap(dL, i2); val dr2 = tap(dR, i2)
        val dl3 = tap(dL, i3); val dr3 = tap(dR, i3)
        val dl4 = tap(dL, i4); val dr4 = tap(dR, i4)

        val early = when { sony360 -> 0.12f; cinema -> 0.34f; surround -> 0.10f; atmos -> 0.08f; else -> 0.05f }
        val cross = when { sony360 -> 0.10f; cinema -> 0.28f; surround -> 0.07f; atmos -> 0.05f; else -> 0.03f }
        var earlyL = dl1 * early + dl3 * (early * 0.7f) + dr2 * cross + dr4 * (cross * 0.8f)
        var earlyR = dr1 * early + dr3 * (early * 0.7f) + dl2 * cross + dl4 * (cross * 0.8f)
        if (cinema) {
            // 4DX: place different delay taps at distinct  - angles -  around the head.
            // Left/front, right/front, left/rear, right/rear, far-left, far-right.
            val frontL = dl1 * 0.18f + dr2 * 0.05f
            val frontR = dr1 * 0.18f + dl2 * 0.05f
            val rearL  = dr3 * 0.22f + dl4 * 0.10f
            val rearR  = dl3 * 0.22f + dr4 * 0.10f
            val sideL  = dl2 * 0.16f + dr4 * 0.12f
            val sideR  = dr2 * 0.16f + dl4 * 0.12f
            earlyL = frontL + rearL + sideL
            earlyR = frontR + rearR + sideR
        } else if (sony360) {
            // 360 Reality Audio: spherical bubble ÃƒÆ’Â¢ÃƒÂ¢Ã¢â‚¬Å¡Â¬ÃƒÂ¢Ã¢â€šÂ¬Â objects around, above, and below.
            // Front objects stay clear; side/rear get wider delays;  - height -  is a
            // diffuse airy layer from decorrelated taps.
            val frontL = dffL * 0.18f + dl1 * 0.10f + dr2 * 0.04f
            val frontR = dffR * 0.18f + dr1 * 0.10f + dl2 * 0.04f
            val sideL  = dl2 * 0.18f + dr3 * 0.12f
            val sideR  = dr2 * 0.18f + dl3 * 0.12f
            val rearL  = dr4 * 0.20f + dl3 * 0.08f
            val rearR  = dl4 * 0.20f + dr3 * 0.08f
            val heightL = (dl3 - dr4) * 0.10f + (dr2 * 0.06f)
            val heightR = (dr3 - dl4) * 0.10f + (dl2 * 0.06f)
            earlyL = frontL + sideL + rearL + heightL
            earlyR = frontR + sideR + rearR + heightR
        } else if (atmos) {
            // Premium Dolby Atmos dome: vocals/front anchored, instruments around/behind.
            val frontL = dffL * 0.22f + dl1 * 0.04f
            val frontR = dffR * 0.22f + dr1 * 0.04f
            val sideL  = dl2 * 0.14f + side * 0.10f
            val sideR  = dr2 * 0.14f - side * 0.10f
            val rearL  = dr3 * 0.11f + dl4 * 0.05f
            val rearR  = dl3 * 0.11f + dr4 * 0.05f
            val heightL = (dl2 - dr3) * 0.06f
            val heightR = (dr2 - dl3) * 0.06f
            earlyL = frontL + sideL + rearL + heightL
            earlyR = frontR + sideR + rearR + heightR
        }

        // Soft ambience tail (diffuse, low) for  - in the song -  depth.
        eL[e1] = dffL * (if (cinema) 0.14f else 0.08f) + eR[e3] * 0.04f
        eR[e1] = dffR * (if (cinema) 0.14f else 0.08f) + eL[e3] * 0.04f
        val tail = when { sony360 -> 0.12f; cinema -> 0.34f; surround -> 0.12f; atmos -> 0.06f; else -> 0.05f }
        val tailL = eL[e2] * tail + eR[e3] * (tail * 0.45f)
        val tailR = eR[e2] * tail + eL[e3] * (tail * 0.45f)

        i0 = (i0 + 1) % dL.size; i1 = (i1 + 1) % dL.size; i2 = (i2 + 1) % dL.size; i3 = (i3 + 1) % dL.size; i4 = (i4 + 1) % dL.size
        e1 = (e1 + 1) % eL.size; e2 = (e2 + 1) % eL.size; e3 = (e3 + 1) % eL.size

        // Preserve clarity: keep dry signal dominant, add subtle air.
        val airL = dffL - airLpL; airLpL += 0.16f * (dffL - airLpL)
        val airR = dffR - airLpR; airLpR += 0.16f * (dffR - airLpR)
        val airGain = when { sony360 -> 0.025f; cinema -> 0.08f; surround -> 0.035f; atmos -> 0.025f; else -> 0.015f }

        val dry = when { sony360 -> 0.88f; cinema -> 0.62f; surround -> 0.92f; atmos -> 0.94f; else -> 0.97f }
        val bassGain = when { sony360 -> 0.99f; cinema -> 0.92f; else -> 0.96f }
        val masterGain = 0.78f
        var outL = (bass * bassGain + dffL * dry + earlyL + tailL + airL * airGain) * masterGain
        var outR = (bass * bassGain + dffR * dry + earlyR + tailR + airR * airGain) * masterGain

        if (atmos) {
            // Soft warmth/saturation for premium richness (no harsh clipping).
            outL = kotlin.math.tanh(outL * 1.05f)
            outR = kotlin.math.tanh(outR * 1.05f)
        }

        val peak = max(abs(outL), abs(outR))
        val g = if (peak > 0.985f) 0.985f / peak else 1.0f
        return (outL * g) to (outR * g)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() {
        dL.fill(0f); dR.fill(0f); eL.fill(0f); eR.fill(0f)
        itdL.fill(0f); itdR.fill(0f)
        resetState(); resetIndices(); limiter.reset()
    }

    override fun onReset() {
        dL = FloatArray(0); dR = FloatArray(0); eL = FloatArray(0); eR = FloatArray(0)
        itdL = FloatArray(0); itdR = FloatArray(0)
        resetState(); i0=0;i1=0;i2=0;i3=0;i4=0;e1=0;e2=0;e3=0; itdW = 0
        channelCount = 0; sampleRate = 0; limiter.reset()
    }

    override fun queueInput(inputBuffer: java.nio.ByteBuffer) {
        val frameCount = inputBuffer.remaining() / BYTES_PER_FRAME
        if (frameCount == 0) return
        val outputBuffer = replaceOutputBuffer(frameCount * BYTES_PER_FRAME)
        if (!enabled) { outputBuffer.put(inputBuffer); outputBuffer.flip(); return }
        inputBuffer.order(ByteOrder.nativeOrder()); outputBuffer.order(ByteOrder.nativeOrder())
        if (dL.isEmpty() || eL.isEmpty()) { outputBuffer.put(inputBuffer); outputBuffer.flip(); return }
        val invScale = 1.0f / 32768.0f
        repeat(frameCount) {
            val left = inputBuffer.short.toFloat() * invScale
            val right = inputBuffer.short.toFloat() * invScale
            var (outL, outR) = processSample(left, right)
            if (!outL.isFinite() || !outR.isFinite()) {
                // A poisoned state must never stall playback; reset and pass this
                // frame through cleanly.
                resetState()
                limiter.reset()
                outL = left
                outR = right
            }
            val peak = max(abs(outL), abs(outR))
            val limiterGain = limiter.gainFor(peak)
            val g = if (limiterGain.isFinite()) limiterGain else 1f
            outputBuffer.putShort(PcmBoundary.clamp16FromFloat(outL * g))
            outputBuffer.putShort(PcmBoundary.clamp16FromFloat(outR * g))
        }
        outputBuffer.flip()
    }

    private companion object { const val BYTES_PER_FRAME = 4 }
}




