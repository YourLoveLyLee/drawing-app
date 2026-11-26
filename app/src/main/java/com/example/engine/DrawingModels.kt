package com.example.engine

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

enum class ToolMode(val label: String, val code: String) {
    BRUSH("BRUSH", "BRS"),
    ERASER("ERASE", "ERS"),
    SMUDGE("SMUDGE", "SMG"),
    FILL("FILL", "FIL"),
    SHAPE("SHAPE", "SHP"),
    LASSO("LASSO", "LSO"),
    TRANSFORM("XFORM", "XFM"),
    TEXT("TEXT", "TXT"),
    EYEDROPPER("PICK", "PCK")
}

enum class BrushType(
    val displayName: String,
    val code: String,
    val category: String,
    val defaultSize: Float,
    val defaultOpacity: Float,
    val defaultHardness: Float,
    val defaultSpacing: Float,
    val defaultFlow: Float,
    val defaultJitter: Float,
    val defaultStabilizer: Int,
    val defaultTaper: Boolean
) {
    TECHNICAL_PEN("Technical G-Pen", "PEN", "INK", 14f, 1.0f, 0.96f, 0.08f, 1.0f, 0f, 4, true),
    PENCIL("HB Graphite", "HB2", "SKETCH", 10f, 0.85f, 0.75f, 0.12f, 0.78f, 0.08f, 2, true),
    AIRBRUSH("Soft Airbrush", "AIR", "SHADE", 72f, 0.45f, 0.08f, 0.08f, 0.45f, 0f, 1, false),
    MARKER("Chisel Marker", "MRK", "INK", 36f, 0.85f, 0.90f, 0.08f, 0.90f, 0f, 2, false),
    WATERCOLOR("Wet Wash", "WET", "PAINT", 54f, 0.50f, 0.30f, 0.14f, 0.55f, 0.14f, 2, false),
    CALLIGRAPHY("Flat Nib", "CAL", "INK", 28f, 1.0f, 0.95f, 0.06f, 1.0f, 0f, 5, true),
    NEON_GLOW("Volt Glow", "NEO", "FX", 24f, 1.0f, 0.45f, 0.08f, 1.0f, 0f, 3, true),
    PIXEL("Retro Pixel", "PXL", "RETRO", 12f, 1.0f, 1.0f, 0.15f, 1.0f, 0f, 0, false),
    SPLATTER("Spray Mist", "SPL", "TEXTURE", 48f, 0.80f, 0.85f, 0.28f, 0.85f, 0.85f, 0, false),
    CHARCOAL("Raw Charcoal", "CHR", "SKETCH", 34f, 0.82f, 0.65f, 0.16f, 0.80f, 0.35f, 1, false),
    HALFTONE("Manga Tone", "HTN", "FX", 64f, 0.92f, 0.95f, 0.18f, 1.0f, 0f, 1, false),
    DASHED_TECH("Tech Stitch", "DSH", "RETRO", 10f, 1.0f, 0.98f, 0.42f, 1.0f, 0f, 4, false);

    fun toDefaultConfig(): BrushConfig = BrushConfig(
        type = this,
        size = defaultSize,
        opacity = defaultOpacity,
        hardness = defaultHardness,
        spacing = defaultSpacing,
        flow = defaultFlow,
        jitter = defaultJitter,
        stabilizer = defaultStabilizer,
        taperEnabled = defaultTaper,
        pressureSensitive = true
    )
}

data class BrushConfig(
    val type: BrushType = BrushType.TECHNICAL_PEN,
    val size: Float = 14f,
    val opacity: Float = 1.0f,
    val hardness: Float = 0.96f,
    val spacing: Float = 0.08f,
    val flow: Float = 1.0f,
    val jitter: Float = 0f,
    val stabilizer: Int = 4,
    val taperEnabled: Boolean = true,
    val pressureSensitive: Boolean = true
)

enum class ShapeKind(val label: String) {
    LINE("LINE"),
    ARROW("ARROW"),
    RECT_OUTLINE("RECT"),
    RECT_FILL("RECT FILL"),
    OVAL_OUTLINE("OVAL"),
    OVAL_FILL("OVAL FILL")
}

enum class SymmetryMode(val label: String, val shortCode: String, val axesCount: Int) {
    NONE("Off", "OFF", 0),
    VERTICAL("Vertical", "V-MIR", 1),
    HORIZONTAL("Horizontal", "H-MIR", 1),
    QUAD("4-Way Quad", "QUAD", 4),
    RADIAL_6("6-Way Radial", "RAD6", 6),
    RADIAL_8("8-Way Radial", "RAD8", 8),
    RADIAL_12("12-Way Kaleid", "RAD12", 12)
}

enum class GuideMode(val label: String, val shortCode: String) {
    NONE("Off", "OFF"),
    SQUARE_GRID("Grid", "GRID"),
    RULE_OF_THIRDS("3rds", "3RDS"),
    ISOMETRIC("Isometric", "ISO")
}

enum class LayerBlendMode(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    DARKEN("Darken"),
    LIGHTEN("Lighten"),
    COLOR_DODGE("Dodge"),
    COLOR_BURN("Burn"),
    SOFT_LIGHT("Soft Light"),
    DIFFERENCE("Difference");

    fun applyToPaint(paint: Paint) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.blendMode = when (this) {
                NORMAL -> BlendMode.SRC_OVER
                MULTIPLY -> BlendMode.MULTIPLY
                SCREEN -> BlendMode.SCREEN
                OVERLAY -> BlendMode.OVERLAY
                DARKEN -> BlendMode.DARKEN
                LIGHTEN -> BlendMode.LIGHTEN
                COLOR_DODGE -> BlendMode.COLOR_DODGE
                COLOR_BURN -> BlendMode.COLOR_BURN
                SOFT_LIGHT -> BlendMode.SOFT_LIGHT
                DIFFERENCE -> BlendMode.DIFFERENCE
            }
        } else {
            val mode = when (this) {
                NORMAL -> PorterDuff.Mode.SRC_OVER
                MULTIPLY -> PorterDuff.Mode.MULTIPLY
                SCREEN -> PorterDuff.Mode.SCREEN
                OVERLAY -> PorterDuff.Mode.OVERLAY
                DARKEN -> PorterDuff.Mode.DARKEN
                LIGHTEN -> PorterDuff.Mode.LIGHTEN
                COLOR_DODGE, COLOR_BURN, SOFT_LIGHT -> PorterDuff.Mode.ADD
                DIFFERENCE -> PorterDuff.Mode.XOR
            }
            paint.xfermode = PorterDuffXfermode(mode)
        }
    }
}

data class CanvasLayer(
    val id: Long,
    val name: String,
    val bitmap: Bitmap,
    val opacity: Float = 1.0f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val isVisible: Boolean = true,
    val isLocked: Boolean = false,
    val isAlphaLocked: Boolean = false,
    val isClipped: Boolean = false,
    val isReference: Boolean = false
)

data class CanvasPreset(
    val title: String,
    val code: String,
    val width: Int,
    val height: Int
)

val DefaultCanvasPresets = listOf(
    CanvasPreset("Square Studio", "1:1", 1080, 1080),
    CanvasPreset("Mobile Wallpaper", "9:16", 1080, 1920),
    CanvasPreset("Editorial Print", "3:4", 1200, 1600),
    CanvasPreset("Widescreen Deck", "16:9", 1920, 1080),
    CanvasPreset("2K Master", "2K", 2048, 2048),
    CanvasPreset("Pixel Canvas", "PXL", 256, 256)
)

val BackgroundPaperPresets = listOf(
    "Chalk White" to Color(0xFFFFFFFF).toArgb(),
    "Warm Cream" to Color(0xFFF6F2E9).toArgb(),
    "Deck Obsidian" to Color(0xFF14161C).toArgb(),
    "Blueprint" to Color(0xFF0E1D2F).toArgb(),
    "Transparent" to Color.Transparent.toArgb()
)

data class TextStampState(
    val text: String = "TAPE // 01",
    val fontIndex: Int = 0,
    val fontSizePx: Float = 72f,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val canvasX: Float = 540f,
    val canvasY: Float = 540f
)

data class TransformSession(
    val layerId: Long,
    val originalBitmap: Bitmap,
    val sourceCrop: Bitmap,
    val cropBounds: android.graphics.Rect,
    val baseWithoutSelection: Bitmap?,
    val translateX: Float = 0f,
    val translateY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false
)
