package com.example.engine

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

/**
 * Fast iterative scanline flood fill with color tolerance, gap-expand (halo removal),
 * Alpha Lock respect, and optional All-Layers reference sampling.
 */
object FloodFillEngine {

    /**
     * Fills [targetBitmap] starting at ([startX], [startY]) with [fillColor].
     * If [sampleBitmap] is non-null, boundary detection samples from [sampleBitmap]
     * while writing pixels to [targetBitmap] (like Procreate ColorDrop / ibisPaint Reference).
     * Returns true if any pixels were modified.
     */
    fun floodFill(
        targetBitmap: Bitmap,
        sampleBitmap: Bitmap?,
        startX: Int,
        startY: Int,
        fillColor: Int,
        tolerance: Int = 24,
        expandPx: Int = 1,
        alphaLock: Boolean = false
    ): Boolean {
        val w = targetBitmap.width
        val h = targetBitmap.height
        if (startX !in 0 until w || startY !in 0 until h) return false

        val total = w * h
        val targetPixels = IntArray(total)
        targetBitmap.getPixels(targetPixels, 0, w, 0, 0, w, h)

        val samplePixels: IntArray = if (sampleBitmap != null && sampleBitmap.width == w && sampleBitmap.height == h) {
            IntArray(total).also { sampleBitmap.getPixels(it, 0, w, 0, 0, w, h) }
        } else {
            targetPixels
        }

        val startIdx = startY * w + startX
        if (alphaLock && Color.alpha(targetPixels[startIdx]) == 0) {
            return false
        }

        val seedColor = samplePixels[startIdx]
        if (sampleBitmap == null && seedColor == fillColor && tolerance == 0) {
            return false
        }

        val tolSq = (tolerance.coerceIn(0, 100) * 2.55f).let { t -> (t * t * 4f).toInt() }
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun matches(color: Int): Boolean {
            if (tolerance == 0) return color == seedColor
            val dr = ((color ushr 16) and 0xFF) - ((seedColor ushr 16) and 0xFF)
            val dg = ((color ushr 8) and 0xFF) - ((seedColor ushr 8) and 0xFF)
            val db = (color and 0xFF) - (seedColor and 0xFF)
            val da = ((color ushr 24) and 0xFF) - ((seedColor ushr 24) and 0xFF)
            return (dr * dr + dg * dg + db * db + da * da) <= tolSq
        }

        if (!matches(samplePixels[startIdx])) return false

        // Scanline BFS flood fill
        queue[tail++] = startIdx
        visited[startIdx] = true

        val filledIndices = IntArray(total)
        var filledCount = 0

        while (head < tail) {
            val idx = queue[head++]
            val y = idx / w
            var x = idx % w

            // Move left to edge of span
            while (x > 0) {
                val leftIdx = y * w + (x - 1)
                if (visited[leftIdx] || !matches(samplePixels[leftIdx])) break
                x--
                visited[leftIdx] = true
            }

            var spanAbove = false
            var spanBelow = false

            // Scan right across span
            while (x < w) {
                val curIdx = y * w + x
                if (curIdx != idx && visited[curIdx]) {
                    // Check if we already processed this span except when we started walking left
                }
                if (!matches(samplePixels[curIdx])) break
                visited[curIdx] = true
                filledIndices[filledCount++] = curIdx

                if (y > 0) {
                    val upIdx = (y - 1) * w + x
                    val upMatch = !visited[upIdx] && matches(samplePixels[upIdx])
                    if (!spanAbove && upMatch) {
                        visited[upIdx] = true
                        queue[tail++] = upIdx
                        spanAbove = true
                    } else if (spanAbove && !upMatch) {
                        spanAbove = false
                    }
                }

                if (y < h - 1) {
                    val downIdx = (y + 1) * w + x
                    val downMatch = !visited[downIdx] && matches(samplePixels[downIdx])
                    if (!spanBelow && downMatch) {
                        visited[downIdx] = true
                        queue[tail++] = downIdx
                        spanBelow = true
                    } else if (spanBelow && !downMatch) {
                        spanBelow = false
                    }
                }
                x++
            }
        }

        if (filledCount == 0) return false

        // Apply fill color to all visited pixels
        for (i in 0 until filledCount) {
            val pIdx = filledIndices[i]
            if (alphaLock) {
                val origA = (targetPixels[pIdx] ushr 24) and 0xFF
                if (origA == 0) continue
                val fillA = (fillColor ushr 24) and 0xFF
                val outA = (origA * fillA) / 255
                targetPixels[pIdx] = (outA shl 24) or (fillColor and 0x00FFFFFF)
            } else {
                targetPixels[pIdx] = fillColor
            }
        }

        // Optional 1-2px anti-alias gap expansion (only expands into semi-transparent or edge pixels)
        val clampedExpand = expandPx.coerceIn(0, 2)
        if (clampedExpand > 0 && !alphaLock) {
            var frontier = filledIndices
            var frontierSize = filledCount
            repeat(clampedExpand) {
                val nextFrontier = IntArray(frontierSize * 2)
                var nextSize = 0
                for (i in 0 until frontierSize) {
                    val pIdx = frontier[i]
                    val px = pIdx % w
                    val py = pIdx / w
                    val neighbors = intArrayOf(
                        if (px > 0) pIdx - 1 else -1,
                        if (px < w - 1) pIdx + 1 else -1,
                        if (py > 0) pIdx - w else -1,
                        if (py < h - 1) pIdx + w else -1
                    )
                    for (nIdx in neighbors) {
                        if (nIdx >= 0 && !visited[nIdx]) {
                            visited[nIdx] = true
                            val existing = targetPixels[nIdx]
                            val ea = (existing ushr 24) and 0xFF
                            if (ea < 200) {
                                // Blend under existing anti-aliased stroke edge
                                targetPixels[nIdx] = blendUnder(existing, fillColor)
                                if (nextSize < nextFrontier.size) {
                                    nextFrontier[nextSize++] = nIdx
                                }
                            }
                        }
                    }
                }
                frontier = nextFrontier
                frontierSize = nextSize
            }
        }

        targetBitmap.setPixels(targetPixels, 0, w, 0, 0, w, h)
        return true
    }

    private fun blendUnder(fg: Int, bg: Int): Int {
        val fa = (fg ushr 24) and 0xFF
        if (fa == 0) return bg
        if (fa == 255) return fg
        val invFa = 255 - fa
        val ba = (bg ushr 24) and 0xFF
        val fr = (fg ushr 16) and 0xFF
        val fgG = (fg ushr 8) and 0xFF
        val fb = fg and 0xFF
        val br = (bg ushr 16) and 0xFF
        val bgG = (bg ushr 8) and 0xFF
        val bb = bg and 0xFF

        val outA = fa + (ba * invFa) / 255
        if (outA == 0) return 0
        val r = (fr * fa + br * ba * invFa / 255) / outA
        val g = (fgG * fa + bgG * ba * invFa / 255) / outA
        val b = (fb * fa + bb * ba * invFa / 255) / outA
        return (outA.coerceIn(0, 255) shl 24) or
            (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or
            b.coerceIn(0, 255)
    }
}
