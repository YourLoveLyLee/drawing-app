package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import kotlin.math.roundToInt

/**
 * High-performance offscreen & display compositor supporting layer opacity,
 * 10 blend modes, clipping masks, and paper/checkerboard backgrounds.
 */
class LayerCompositor {
    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val srcAtopPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    private var clipScratchBitmap: Bitmap? = null
    private var clipOverlayBitmap: Bitmap? = null

    private fun ensureScratchBitmaps(width: Int, height: Int) {
        if (clipScratchBitmap == null ||
            clipScratchBitmap!!.width != width ||
            clipScratchBitmap!!.height != height
        ) {
            clipScratchBitmap?.recycle()
            clipScratchBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
        if (clipOverlayBitmap == null ||
            clipOverlayBitmap!!.width != width ||
            clipOverlayBitmap!!.height != height
        ) {
            clipOverlayBitmap?.recycle()
            clipOverlayBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
    }

    /**
     * Renders a slice of [layers] (ordered bottom-to-top) onto [targetCanvas].
     */
    fun compositeRange(
        layers: List<CanvasLayer>,
        startIndex: Int,
        endIndexInclusive: Int,
        targetCanvas: Canvas,
        width: Int,
        height: Int
    ) {
        if (layers.isEmpty() || startIndex > endIndexInclusive) return
        val safeStart = startIndex.coerceIn(0, layers.lastIndex)
        val safeEnd = endIndexInclusive.coerceIn(safeStart, layers.lastIndex)

        var i = safeStart
        while (i <= safeEnd) {
            val baseLayer = layers[i]
            // Skip orphaned clipped layers whose base is outside or hidden
            if (baseLayer.isClipped) {
                i++
                continue
            }

            // Collect contiguous clipped layers immediately above this base layer
            var groupEnd = i
            while (groupEnd + 1 <= safeEnd && layers[groupEnd + 1].isClipped) {
                groupEnd++
            }

            if (!baseLayer.isVisible || baseLayer.opacity <= 0.001f) {
                i = groupEnd + 1
                continue
            }

            val hasVisibleClipped = (i + 1..groupEnd).any {
                layers[it].isVisible && layers[it].opacity > 0.001f
            }

            if (!hasVisibleClipped) {
                drawSingleLayer(baseLayer, targetCanvas)
            } else {
                ensureScratchBitmaps(width, height)
                val scratch = clipScratchBitmap!!
                val overlay = clipOverlayBitmap!!
                scratch.eraseColor(Color.TRANSPARENT)
                overlay.eraseColor(Color.TRANSPARENT)

                val scratchCanvas = Canvas(scratch)
                val overlayCanvas = Canvas(overlay)

                // Draw base layer into scratch at full opacity (opacity applied when compositing group)
                scratchCanvas.drawBitmap(baseLayer.bitmap, 0f, 0f, null)

                // Draw each visible clipped layer into overlay, then clip overlay by base alpha
                for (k in (i + 1)..groupEnd) {
                    val clipped = layers[k]
                    if (!clipped.isVisible || clipped.opacity <= 0.001f) continue
                    overlay.eraseColor(Color.TRANSPARENT)
                    drawSingleLayer(clipped, overlayCanvas)
                    // Mask overlay with base layer's alpha
                    overlayCanvas.drawBitmap(baseLayer.bitmap, 0f, 0f, maskPaint)
                    // Composite masked overlay onto scratch
                    val groupPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                        clipped.blendMode.applyToPaint(this)
                    }
                    scratchCanvas.drawBitmap(overlay, 0f, 0f, groupPaint)
                }

                // Draw completed clipping group onto targetCanvas using baseLayer's opacity & blend mode
                layerPaint.reset()
                layerPaint.isFilterBitmap = true
                layerPaint.alpha = (baseLayer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
                baseLayer.blendMode.applyToPaint(layerPaint)
                targetCanvas.drawBitmap(scratch, 0f, 0f, layerPaint)
            }

            i = groupEnd + 1
        }
    }

    private fun drawSingleLayer(layer: CanvasLayer, targetCanvas: Canvas) {
        if (!layer.isVisible || layer.opacity <= 0.001f) return
        layerPaint.reset()
        layerPaint.isFilterBitmap = true
        layerPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
        layer.blendMode.applyToPaint(layerPaint)
        targetCanvas.drawBitmap(layer.bitmap, 0f, 0f, layerPaint)
    }

    /**
     * Composites full artwork into a single flat Bitmap (for export, thumbnail, or reference fill).
     */
    fun flattenToBitmap(
        layers: List<CanvasLayer>,
        width: Int,
        height: Int,
        backgroundColor: Int,
        includeBackground: Boolean = true
    ): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (includeBackground && Color.alpha(backgroundColor) > 0) {
            canvas.drawColor(backgroundColor)
        }
        compositeRange(layers, 0, layers.lastIndex, canvas, width, height)
        return out
    }

    /**
     * Generates a memory-friendly thumbnail Bitmap preserving aspect ratio.
     */
    fun createThumbnail(
        layers: List<CanvasLayer>,
        width: Int,
        height: Int,
        backgroundColor: Int,
        maxDimension: Int = 420
    ): Bitmap {
        val scale = (maxDimension.toFloat() / maxOf(width, height)).coerceAtMost(1f)
        val thumbW = (width * scale).roundToInt().coerceAtLeast(1)
        val thumbH = (height * scale).roundToInt().coerceAtLeast(1)
        val flat = flattenToBitmap(layers, width, height, backgroundColor, includeBackground = true)
        val thumb = Bitmap.createScaledBitmap(flat, thumbW, thumbH, true)
        if (thumb !== flat) flat.recycle()
        return thumb
    }

    fun release() {
        clipScratchBitmap?.recycle()
        clipScratchBitmap = null
        clipOverlayBitmap?.recycle()
        clipOverlayBitmap = null
    }
}
