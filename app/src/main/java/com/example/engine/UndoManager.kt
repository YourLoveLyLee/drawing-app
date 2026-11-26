package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import java.io.ByteArrayOutputStream

sealed interface UndoAction {
    fun undo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int?
    fun redo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int?
    fun release() {}
}

/**
 * Ultra-lightweight dirty-region undo/redo for brush, eraser, smudge, and shape strokes.
 * Stores only the bounding box of pixels changed during the stroke!
 */
class DirtyRectAction(
    private val layerId: Long,
    private val dirtyRect: Rect,
    private val beforeCrop: Bitmap,
    private val afterCrop: Bitmap
) : UndoAction {
    override fun undo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int? {
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx < 0) return null
        restoreCrop(layers[idx].bitmap, beforeCrop, dirtyRect)
        return idx
    }

    override fun redo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int? {
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx < 0) return null
        restoreCrop(layers[idx].bitmap, afterCrop, dirtyRect)
        return idx
    }

    private fun restoreCrop(target: Bitmap, crop: Bitmap, rect: Rect) {
        val cw = crop.width
        val ch = crop.height
        val pixels = IntArray(cw * ch)
        crop.getPixels(pixels, 0, cw, 0, 0, cw, ch)
        target.setPixels(pixels, 0, cw, rect.left, rect.top, cw, ch)
    }

    override fun release() {
        if (!beforeCrop.isRecycled) beforeCrop.recycle()
        if (!afterCrop.isRecycled) afterCrop.recycle()
    }
}

/**
 * Compressed PNG full-layer snapshot for flood fill, transform, text stamp, and FX filters.
 */
class FullLayerPngAction(
    private val layerId: Long,
    private val beforePng: ByteArray,
    private val afterPng: ByteArray
) : UndoAction {
    override fun undo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int? {
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx < 0) return null
        replacePixelsFromPng(layers[idx].bitmap, beforePng)
        return idx
    }

    override fun redo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int? {
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx < 0) return null
        replacePixelsFromPng(layers[idx].bitmap, afterPng)
        return idx
    }

    private fun replacePixelsFromPng(target: Bitmap, pngBytes: ByteArray) {
        val decoded = android.graphics.BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
            ?: return
        target.eraseColor(android.graphics.Color.TRANSPARENT)
        Canvas(target).drawBitmap(decoded, 0f, 0f, null)
        decoded.recycle()
    }
}

data class LayerSnapshot(
    val id: Long,
    val name: String,
    val pngBytes: ByteArray,
    val opacity: Float,
    val blendMode: LayerBlendMode,
    val isVisible: Boolean,
    val isLocked: Boolean,
    val isAlphaLocked: Boolean,
    val isClipped: Boolean,
    val isReference: Boolean
)

/**
 * Structural layer stack undo/redo (add, delete, duplicate, merge, flatten, reorder).
 */
class LayerStackAction(
    private val beforeSnapshots: List<LayerSnapshot>,
    private val beforeActiveIndex: Int,
    private val afterSnapshots: List<LayerSnapshot>,
    private val afterActiveIndex: Int
) : UndoAction {
    override fun undo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int {
        restoreList(layers, beforeSnapshots, width, height)
        return beforeActiveIndex.coerceIn(0, layers.lastIndex.coerceAtLeast(0))
    }

    override fun redo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int {
        restoreList(layers, afterSnapshots, width, height)
        return afterActiveIndex.coerceIn(0, layers.lastIndex.coerceAtLeast(0))
    }

    private fun restoreList(
        layers: MutableList<CanvasLayer>,
        snapshots: List<LayerSnapshot>,
        width: Int,
        height: Int
    ) {
        layers.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
        layers.clear()
        for (snap in snapshots) {
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val decoded = android.graphics.BitmapFactory.decodeByteArray(snap.pngBytes, 0, snap.pngBytes.size)
            if (decoded != null) {
                Canvas(bmp).drawBitmap(decoded, 0f, 0f, null)
                decoded.recycle()
            }
            layers.add(
                CanvasLayer(
                    id = snap.id,
                    name = snap.name,
                    bitmap = bmp,
                    opacity = snap.opacity,
                    blendMode = snap.blendMode,
                    isVisible = snap.isVisible,
                    isLocked = snap.isLocked,
                    isAlphaLocked = snap.isAlphaLocked,
                    isClipped = snap.isClipped,
                    isReference = snap.isReference
                )
            )
        }
    }
}

class UndoManager(private val maxSteps: Int = 28) {
    private val undoStack = ArrayDeque<UndoAction>()
    private val redoStack = ArrayDeque<UndoAction>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun push(action: UndoAction) {
        redoStack.forEach { it.release() }
        redoStack.clear()
        undoStack.addLast(action)
        while (undoStack.size > maxSteps) {
            undoStack.removeFirst().release()
        }
    }

    fun undo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int? {
        val action = undoStack.removeLastOrNull() ?: return null
        val activeIdx = action.undo(layers, width, height)
        redoStack.addLast(action)
        return activeIdx
    }

    fun redo(layers: MutableList<CanvasLayer>, width: Int, height: Int): Int? {
        val action = redoStack.removeLastOrNull() ?: return null
        val activeIdx = action.redo(layers, width, height)
        undoStack.addLast(action)
        return activeIdx
    }

    fun clear() {
        undoStack.forEach { it.release() }
        redoStack.forEach { it.release() }
        undoStack.clear()
        redoStack.clear()
    }

    companion object {
        fun compressBitmapToPng(bitmap: Bitmap): ByteArray {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            return stream.toByteArray()
        }

        fun snapshotLayers(layers: List<CanvasLayer>): List<LayerSnapshot> =
            layers.map { layer ->
                LayerSnapshot(
                    id = layer.id,
                    name = layer.name,
                    pngBytes = compressBitmapToPng(layer.bitmap),
                    opacity = layer.opacity,
                    blendMode = layer.blendMode,
                    isVisible = layer.isVisible,
                    isLocked = layer.isLocked,
                    isAlphaLocked = layer.isAlphaLocked,
                    isClipped = layer.isClipped,
                    isReference = layer.isReference
                )
            }
    }
}
