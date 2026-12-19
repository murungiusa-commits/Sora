/*
 * Software blur fallback for Android 10–11 (API 29–30).
 *
 * On API 31+ the backdrop uses RenderEffect (hardware blur via RenderNode).
 * Below that we capture the recorded layer to a bitmap, blur it in software
 * (three-pass separable box blur, a cheap Gaussian stand-in), and draw the
 * result. The lens (refraction) stays disabled — it needs RuntimeShader
 * (API 33+). Vibrancy (color matrix), highlight and shadow (Paint mask
 * filter) already work on all APIs.
 */
package com.music.bitchord.ui.components.backdrop.effects

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Captures [GraphicsLayer] to a bitmap and blurs it in software. [onBlurReady]
 * is called on the scope's dispatcher with the blurred bitmap, which the
 * caller owns (and must recycle).
 *
 * [scope] should be the modifier node's coroutine scope: `toImageBitmap()` is
 * a suspend function and must run on the UI dispatcher.
 */
internal fun GraphicsLayer.captureAndBlur(
    scope: CoroutineScope,
    radiusPx: Float,
    onBlurReady: (Bitmap) -> Unit
) {
    if (radiusPx <= 0f) return

    scope.launch {
        val source = toImageBitmap().asAndroidBitmap()
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return@launch

        val work = source.copy(Bitmap.Config.ARGB_8888, true) ?: return@launch
        val pixels = IntArray(width * height)
        val scratch = IntArray(width * height)
        work.getPixels(pixels, 0, width, 0, 0, width, height)

        // Three box passes approximate a Gaussian closely enough for a blur
        // that is then drawn over a tinted, low-opacity glass surface.
        val r = radiusPx.toInt().coerceAtLeast(1)
        repeat(3) {
            boxBlurPass(pixels, scratch, width, height, r, horizontal = true)
            boxBlurPass(scratch, pixels, width, height, r, horizontal = false)
        }

        work.setPixels(pixels, 0, width, 0, 0, width, height)
        onBlurReady(work)
    }
}

/**
 * One separable box-blur pass from [src] to [dst]. All four channels are
 * averaged, so transparent regions stay transparent instead of turning black.
 */
private fun boxBlurPass(
    src: IntArray,
    dst: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean
) {
    val window = radius * 2 + 1
    if (horizontal) {
        for (y in 0 until height) {
            val base = y * width
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val c = src[base + i.coerceIn(0, width - 1)]
                a += (c ushr 24) and 0xFF
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
            }
            for (x in 0 until width) {
                dst[base + x] = pack(a / window, r / window, g / window, b / window)
                val left = src[base + (x - radius).coerceIn(0, width - 1)]
                val right = src[base + (x + radius + 1).coerceIn(0, width - 1)]
                a += ((right ushr 24) and 0xFF) - ((left ushr 24) and 0xFF)
                r += ((right shr 16) and 0xFF) - ((left shr 16) and 0xFF)
                g += ((right shr 8) and 0xFF) - ((left shr 8) and 0xFF)
                b += (right and 0xFF) - (left and 0xFF)
            }
        }
    } else {
        for (x in 0 until width) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val c = src[i.coerceIn(0, height - 1) * width + x]
                a += (c ushr 24) and 0xFF
                r += (c shr 16) and 0xFF
                g += (c shr 8) and 0xFF
                b += c and 0xFF
            }
            for (y in 0 until height) {
                dst[y * width + x] = pack(a / window, r / window, g / window, b / window)
                val top = src[(y - radius).coerceIn(0, height - 1) * width + x]
                val bottom = src[(y + radius + 1).coerceIn(0, height - 1) * width + x]
                a += ((bottom ushr 24) and 0xFF) - ((top ushr 24) and 0xFF)
                r += ((bottom shr 16) and 0xFF) - ((top shr 16) and 0xFF)
                g += ((bottom shr 8) and 0xFF) - ((top shr 8) and 0xFF)
                b += (bottom and 0xFF) - (top and 0xFF)
            }
        }
    }
}

private fun pack(a: Int, r: Int, g: Int, b: Int): Int =
    (a shl 24) or (r shl 16) or (g shl 8) or b

/**
 * Draws a blurred backdrop bitmap the way [drawLayer] would draw the recorded
 * layer: the bitmap already contains the effect padding, so it is placed at
 * (-padding, -padding) inside the 1/scale transform that stretches the
 * low-resolution layer back over the surface.
 */
internal fun DrawScope.drawSoftwareBlurredBackdrop(
    bitmap: Bitmap,
    scale: Float,
    padding: Float
) {
    val canvas = drawContext.canvas.nativeCanvas
    val paint = Paint().apply { isFilterBitmap = true }
    canvas.save()
    try {
        if (scale != 1f) {
            canvas.scale(1f / scale, 1f / scale)
        }
        if (padding != 0f) {
            canvas.translate(-padding, -padding)
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
    } finally {
        canvas.restore()
    }
}
