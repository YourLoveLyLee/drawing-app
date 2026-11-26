package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Layer image adjustments & FX filters (HSB, Fast Box Blur, Invert, Monochrome, Posterize).
 */
object ImageFilterEngine {

    fun applyHsb(
        source: Bitmap,
        hueShiftDeg: Float,
        saturationMult: Float,
        brightnessOffset: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val hueMatrix = createHueRotateMatrix(hueShiftDeg)
        val satMatrix = ColorMatrix().apply { setSaturation(saturationMult.coerceIn(0f, 2f)) }
        val bright = (brightnessOffset * 255f).coerceIn(-255f, 255f)
        val brightMatrix = ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, bright,
                0f, 1f, 0f, 0f, bright,
                0f, 0f, 1f, 0f, bright,
                0f, 0f, 0f, 1f, 0f
            )
        )

        val combined = ColorMatrix()
        combined.postConcat(hueMatrix)
        combined.postConcat(satMatrix)
        combined.postConcat(brightMatrix)

        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(combined)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun applyMonochrome(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun applyInvert(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    fun applyPosterize(source: Bitmap, levels: Int = 5): Bitmap {
        val lv = levels.coerceIn(2, 16)
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val step = 255f / (lv - 1)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue
            val r = (((((c ushr 16) and 0xFF) / 255f) * (lv - 1)).roundToInt() * step).roundToInt().coerceIn(0, 255)
            val g = (((((c ushr 8) and 0xFF) / 255f) * (lv - 1)).roundToInt() * step).roundToInt().coerceIn(0, 255)
            val b = ((((c and 0xFF) / 255f) * (lv - 1)).roundToInt() * step).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Fast 2-pass separable box blur (approximates Gaussian cleanly in O(W*H) time).
     */
    fun applyBlur(source: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(1, 35)
        val w = source.width
        val h = source.height
        val src = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        val dst = IntArray(w * h)

        // Two passes of box blur for smooth Gaussian-like falloff
        boxBlurHorizontal(src, tmp, w, h, r)
        boxBlurVertical(tmp, dst, w, h, r)
        boxBlurHorizontal(dst, tmp, w, h, r)
        boxBlurVertical(tmp, dst, w, h, r)

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(dst, 0, w, 0, 0, w, h)
        }
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val window = r * 2 + 1
        for (y in 0 until h) {
            val rowOffset = y * w
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            for (dx in -r..r) {
                val px = dx.coerceIn(0, w - 1)
                val c = src[rowOffset + px]
                sa += (c ushr 24) and 0xFF
                sr += (c ushr 16) and 0xFF
                sg += (c ushr 8) and 0xFF
                sb += c and 0xFF
            }
            for (x in 0 until w) {
                dst[rowOffset + x] = ((sa / window) shl 24) or
                    ((sr / window) shl 16) or
                    ((sg / window) shl 8) or
                    (sb / window)
                val addX = (x + r + 1).coerceIn(0, w - 1)
                val remX = (x - r).coerceIn(0, w - 1)
                val cAdd = src[rowOffset + addX]
                val cRem = src[rowOffset + remX]
                sa += ((cAdd ushr 24) and 0xFF) - ((cRem ushr 24) and 0xFF)
                sr += ((cAdd ushr 16) and 0xFF) - ((cRem ushr 16) and 0xFF)
                sg += ((cAdd ushr 8) and 0xFF) - ((cRem ushr 8) and 0xFF)
                sb += (cAdd and 0xFF) - (cRem and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val window = r * 2 + 1
        for (x in 0 until w) {
            var sa = 0
            var sr = 0
            var sg = 0
            var sb = 0
            for (dy in -r..r) {
                val py = dy.coerceIn(0, h - 1)
                val c = src[py * w + x]
                sa += (c ushr 24) and 0xFF
                sr += (c ushr 16) and 0xFF
                sg += (c ushr 8) and 0xFF
                sb += c and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = ((sa / window) shl 24) or
                    ((sr / window) shl 16) or
                    ((sg / window) shl 8) or
                    (sb / window)
                val addY = (y + r + 1).coerceIn(0, h - 1)
                val remY = (y - r).coerceIn(0, h - 1)
                val cAdd = src[addY * w + x]
                val cRem = src[remY * w + x]
                sa += ((cAdd ushr 24) and 0xFF) - ((cRem ushr 24) and 0xFF)
                sr += ((cAdd ushr 16) and 0xFF) - ((cRem ushr 16) and 0xFF)
                sg += ((cAdd ushr 8) and 0xFF) - ((cRem ushr 8) and 0xFF)
                sb += (cAdd and 0xFF) - (cRem and 0xFF)
            }
        }
    }

    private fun createHueRotateMatrix(degrees: Float): ColorMatrix {
        val rad = Math.toRadians(degrees.toDouble())
        val cosVal = cos(rad).toFloat()
        val sinVal = sin(rad).toFloat()
        val lumR = 0.213f
        val lumG = 0.715f
        val lumB = 0.072f
        return ColorMatrix(
            floatArrayOf(
                lumR + cosVal * (1 - lumR) + sinVal * (-lumR),
                lumG + cosVal * (-lumG) + sinVal * (-lumG),
                lumB + cosVal * (-lumB) + sinVal * (1 - lumB),
                0f, 0f,
                lumR + cosVal * (-lumR) + sinVal * 0.143f,
                lumG + cosVal * (1 - lumG) + sinVal * 0.140f,
                lumB + cosVal * (-lumB) + sinVal * (-0.283f),
                0f, 0f,
                lumR + cosVal * (-lumR) + sinVal * (-(1 - lumR)),
                lumG + cosVal * (-lumG) + sinVal * lumG,
                lumB + cosVal * (1 - lumB) + sinVal * lumB,
                0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
}
