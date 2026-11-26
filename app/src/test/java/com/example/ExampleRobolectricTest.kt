package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BrushConfig
import com.example.engine.BrushType
import com.example.engine.CanvasLayer
import com.example.engine.FloodFillEngine
import com.example.engine.ImageFilterEngine
import com.example.engine.LayerBlendMode
import com.example.engine.LayerCompositor
import com.example.engine.StrokeEngine
import com.example.engine.SymmetryMath
import com.example.engine.SymmetryMode
import com.example.engine.UndoManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExampleRobolectricTest {

    @Test
    fun `app name matches Cassette Ink`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Cassette Ink", appName)
    }

    @Test
    fun `stroke engine paints pixels and supports dirty rect undo redo`() {
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val layer = CanvasLayer(id = 1L, name = "Ink", bitmap = bmp)
        val layers = mutableListOf(layer)
        val strokeEngine = StrokeEngine()
        val undoManager = UndoManager()

        strokeEngine.beginStroke(
            layer = layer,
            x = 40f,
            y = 100f,
            pressure = 1.0f,
            timestampMs = 0L,
            colorArgb = Color.RED,
            brushConfig = BrushType.TECHNICAL_PEN.toDefaultConfig().copy(size = 18f, stabilizer = 0),
            eraser = false,
            smudge = false,
            symmetryMode = SymmetryMode.VERTICAL,
            clipPath = null
        )
        strokeEngine.moveStroke(80f, 100f, 1.0f, 20L)
        val action = strokeEngine.endStroke()
        assertNotNull(action)
        undoManager.push(action!!)

        // Both original and vertically mirrored sides should be painted
        assertEquals(Color.RED, bmp.getPixel(40, 100))
        assertEquals(Color.RED, bmp.getPixel(160, 100))

        // Undo clears painted pixels
        undoManager.undo(layers, 200, 200)
        assertEquals(0, Color.alpha(bmp.getPixel(40, 100)))
        assertEquals(0, Color.alpha(bmp.getPixel(160, 100)))

        // Redo restores painted pixels
        undoManager.redo(layers, 200, 200)
        assertEquals(Color.RED, bmp.getPixel(40, 100))
        assertEquals(Color.RED, bmp.getPixel(160, 100))
    }

    @Test
    fun `flood fill respects boundary and tolerance`() {
        val bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        // Draw a black box border from (20,20) to (80,80)
        for (x in 20..80) {
            bmp.setPixel(x, 20, Color.BLACK)
            bmp.setPixel(x, 80, Color.BLACK)
        }
        for (y in 20..80) {
            bmp.setPixel(20, y, Color.BLACK)
            bmp.setPixel(80, y, Color.BLACK)
        }

        val filled = FloodFillEngine.floodFill(
            targetBitmap = bmp,
            sampleBitmap = null,
            startX = 50,
            startY = 50,
            fillColor = Color.GREEN,
            tolerance = 10,
            expandPx = 0
        )
        assertTrue(filled)
        assertEquals(Color.GREEN, bmp.getPixel(50, 50))
        assertEquals(0, bmp.getPixel(5, 5))
    }

    @Test
    fun `all 12 brush engines render cleanly without exceptions`() {
        val engine = StrokeEngine()
        BrushType.entries.forEach { type ->
            val preview = engine.renderBrushPreview(200, 60, type.toDefaultConfig(), Color.YELLOW)
            assertEquals(200, preview.width)
            assertEquals(60, preview.height)
            preview.recycle()
        }
    }

    @Test
    fun `layer compositor and filters execute cleanly`() {
        val base = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val top = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        top.setPixel(32, 32, Color.RED)

        val compositor = LayerCompositor()
        val flat = compositor.flattenToBitmap(
            layers = listOf(
                CanvasLayer(1L, "Base", base),
                CanvasLayer(2L, "Top", top, opacity = 0.8f, blendMode = LayerBlendMode.MULTIPLY, isClipped = true)
            ),
            width = 64,
            height = 64,
            backgroundColor = Color.WHITE
        )
        assertNotEquals(0, flat.getPixel(32, 32))

        val blurred = ImageFilterEngine.applyBlur(flat, 3)
        val inverted = ImageFilterEngine.applyInvert(blurred)
        assertEquals(64, inverted.width)

        compositor.release()
        base.recycle()
        top.recycle()
        flat.recycle()
        blurred.recycle()
        inverted.recycle()
    }

    @Test
    fun `symmetry math expands radial modes accurately`() {
        val pts = SymmetryMath.expand(150f, 100f, 200, 200, SymmetryMode.RADIAL_8)
        assertEquals(8, pts.size)
    }

    @Test
    fun `pressure sensitive stylus stroke scales width and coverage across brushes`() {
        val lightBmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val heavyBmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val lightLayer = CanvasLayer(1L, "Light", lightBmp)
        val heavyLayer = CanvasLayer(2L, "Heavy", heavyBmp)

        val brush = BrushType.TECHNICAL_PEN.toDefaultConfig().copy(
            size = 40f,
            stabilizer = 0,
            pressureSensitive = true,
            taperEnabled = true
        )

        val engine = StrokeEngine()
        engine.beginStroke(
            layer = lightLayer,
            x = 30f, y = 50f,
            pressure = 0.12f,
            timestampMs = 0L,
            colorArgb = Color.BLACK,
            brushConfig = brush,
            eraser = false, smudge = false,
            symmetryMode = SymmetryMode.NONE, clipPath = null,
            isStylus = true
        )
        engine.moveStroke(170f, 50f, 0.12f, 25L)
        engine.endStroke()?.release()

        engine.beginStroke(
            layer = heavyLayer,
            x = 30f, y = 50f,
            pressure = 0.96f,
            timestampMs = 0L,
            colorArgb = Color.BLACK,
            brushConfig = brush,
            eraser = false, smudge = false,
            symmetryMode = SymmetryMode.NONE, clipPath = null,
            isStylus = true
        )
        engine.moveStroke(170f, 50f, 0.96f, 25L)
        engine.endStroke()?.release()

        fun countOpaquePixels(b: Bitmap): Int {
            val px = IntArray(b.width * b.height)
            b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            return px.count { Color.alpha(it) > 20 }
        }

        val lightCount = countOpaquePixels(lightBmp)
        val heavyCount = countOpaquePixels(heavyBmp)
        assertTrue("Light stroke should draw pixels", lightCount > 50)
        assertTrue("Heavy stylus stroke ($heavyCount) should cover more pixels than light ($lightCount)", heavyCount > lightCount * 2)

        lightBmp.recycle()
        heavyBmp.recycle()
    }
}
