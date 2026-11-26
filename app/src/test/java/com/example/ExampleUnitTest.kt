package com.example

import com.example.engine.BrushType
import com.example.engine.DefaultCanvasPresets
import com.example.engine.LayerBlendMode
import com.example.engine.SymmetryMath
import com.example.engine.SymmetryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun symmetry_expansion_counts_are_exact() {
        assertEquals(1, SymmetryMath.expand(10f, 10f, 100, 100, SymmetryMode.NONE).size)
        assertEquals(2, SymmetryMath.expand(10f, 10f, 100, 100, SymmetryMode.VERTICAL).size)
        assertEquals(2, SymmetryMath.expand(10f, 10f, 100, 100, SymmetryMode.HORIZONTAL).size)
        assertEquals(4, SymmetryMath.expand(10f, 10f, 100, 100, SymmetryMode.QUAD).size)
        assertEquals(6, SymmetryMath.expand(10f, 10f, 100, 100, SymmetryMode.RADIAL_6).size)
        assertEquals(8, SymmetryMath.expand(10f, 10f, 100, 100, SymmetryMode.RADIAL_8).size)
        assertEquals(12, SymmetryMath.expand(10f, 10f, 100, 100, SymmetryMode.RADIAL_12).size)
    }

    @Test
    fun vertical_symmetry_mirrors_x_accurately() {
        val pts = SymmetryMath.expand(25f, 40f, 100, 200, SymmetryMode.VERTICAL)
        assertEquals(25f, pts[0].x, 0.001f)
        assertEquals(75f, pts[1].x, 0.001f)
        assertEquals(40f, pts[1].y, 0.001f)
    }

    @Test
    fun brush_presets_and_blend_modes_are_complete() {
        assertEquals(12, BrushType.entries.size)
        assertEquals(10, LayerBlendMode.entries.size)
        assertTrue(DefaultCanvasPresets.isNotEmpty())
        BrushType.entries.forEach { type ->
            val cfg = type.toDefaultConfig()
            assertTrue(cfg.size > 0f)
            assertTrue(cfg.opacity in 0f..1f)
        }
    }
}
