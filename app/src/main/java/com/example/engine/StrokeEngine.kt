package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class SymmetryPoint(val x: Float, val y: Float, val angleDeg: Float, val mirrored: Boolean)

object SymmetryMath {
    fun expand(x: Float, y: Float, canvasW: Int, canvasH: Int, mode: SymmetryMode): List<SymmetryPoint> {
        val cx = canvasW * 0.5f
        val cy = canvasH * 0.5f
        return when (mode) {
            SymmetryMode.NONE -> listOf(SymmetryPoint(x, y, 0f, false))
            SymmetryMode.VERTICAL -> listOf(
                SymmetryPoint(x, y, 0f, false),
                SymmetryPoint(canvasW - x, y, 0f, true)
            )
            SymmetryMode.HORIZONTAL -> listOf(
                SymmetryPoint(x, y, 0f, false),
                SymmetryPoint(x, canvasH - y, 0f, true)
            )
            SymmetryMode.QUAD -> listOf(
                SymmetryPoint(x, y, 0f, false),
                SymmetryPoint(canvasW - x, y, 0f, true),
                SymmetryPoint(x, canvasH - y, 0f, true),
                SymmetryPoint(canvasW - x, canvasH - y, 0f, false)
            )
            SymmetryMode.RADIAL_6, SymmetryMode.RADIAL_8, SymmetryMode.RADIAL_12 -> {
                val n = mode.axesCount
                val dx = x - cx
                val dy = y - cy
                val r = hypot(dx, dy)
                val baseAngle = atan2(dy, dx)
                val step = (2.0 * PI) / n
                buildList(n) {
                    for (i in 0 until n) {
                        val theta = baseAngle + i * step
                        val px = cx + (r * cos(theta)).toFloat()
                        val py = cy + (r * sin(theta)).toFloat()
                        add(SymmetryPoint(px, py, Math.toDegrees(i * step).toFloat(), false))
                    }
                }
            }
        }
    }
}

/**
 * Zero-lag incremental bitmap dab-stamping stroke engine with quadratic smoothing,
 * EMA stabilization, pressure/velocity dynamics, smudge sampling, symmetry, and dirty-rect tracking.
 */
class StrokeEngine {
    private var backupBitmap: Bitmap? = null
    private var activeTargetBitmap: Bitmap? = null
    private var activeCanvas: Canvas? = null
    private var activeLayerId: Long = -1L

    private var isEraser = false
    private var isSmudge = false
    private var isAlphaLocked = false
    private var isStylusStroke = false
    private var baseColor: Int = Color.BLACK
    private var brush: BrushConfig = BrushConfig()
    private var symmetry: SymmetryMode = SymmetryMode.NONE
    private var selectionClipPath: Path? = null

    // Smoothing & stabilizer state
    private var stabilizedX = 0f
    private var stabilizedY = 0f
    private var prevMidX = 0f
    private var prevMidY = 0f
    private var lastAnchorX = 0f
    private var lastAnchorY = 0f
    private var lastPressure = 1f
    private var lastTimestampMs = 0L
    private var distanceCarry = 0f
    private var totalDistance = 0f
    private var dabCounter = 0

    // Dirty bounding box in canvas coordinates
    private var dirtyLeft = Float.MAX_VALUE
    private var dirtyTop = Float.MAX_VALUE
    private var dirtyRight = -Float.MAX_VALUE
    private var dirtyBottom = -Float.MAX_VALUE

    // Reusable paints
    private val dabPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clearXfer = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val srcAtopXfer = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)

    // Smudge pixel carry buffer per symmetry branch
    private var smudgeBuffers: Array<IntArray?> = emptyArray()
    private var smudgeSampleSize = 0

    fun isStrokeActive(): Boolean = activeTargetBitmap != null

    val currentPressure: Float get() = lastPressure

    fun beginStroke(
        layer: CanvasLayer,
        x: Float,
        y: Float,
        pressure: Float,
        timestampMs: Long,
        colorArgb: Int,
        brushConfig: BrushConfig,
        eraser: Boolean,
        smudge: Boolean,
        symmetryMode: SymmetryMode,
        clipPath: Path?,
        isStylus: Boolean = false
    ) {
        val bmp = layer.bitmap
        val w = bmp.width
        val h = bmp.height

        // Prepare single reusable backup bitmap for dirty-rect undo
        if (backupBitmap == null || backupBitmap!!.width != w || backupBitmap!!.height != h) {
            backupBitmap?.recycle()
            backupBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }
        backupBitmap!!.eraseColor(Color.TRANSPARENT)
        Canvas(backupBitmap!!).drawBitmap(bmp, 0f, 0f, null)

        activeTargetBitmap = bmp
        activeCanvas = Canvas(bmp)
        activeLayerId = layer.id

        isEraser = eraser
        isSmudge = smudge
        isAlphaLocked = layer.isAlphaLocked
        isStylusStroke = isStylus
        baseColor = colorArgb
        brush = brushConfig
        symmetry = symmetryMode
        selectionClipPath = clipPath

        stabilizedX = x
        stabilizedY = y
        lastAnchorX = x
        lastAnchorY = y
        prevMidX = x
        prevMidY = y
        lastPressure = computeInitialPressure(pressure)
        lastTimestampMs = timestampMs
        distanceCarry = 0f
        totalDistance = 0f
        dabCounter = 0

        dirtyLeft = Float.MAX_VALUE
        dirtyTop = Float.MAX_VALUE
        dirtyRight = -Float.MAX_VALUE
        dirtyBottom = -Float.MAX_VALUE

        if (isSmudge) {
            val radius = (brush.size * 0.5f).roundToInt().coerceIn(2, 90)
            smudgeSampleSize = radius * 2 + 1
            val branches = SymmetryMath.expand(x, y, w, h, symmetry)
            smudgeBuffers = Array(branches.size) { null }
            branches.forEachIndexed { idx, pt ->
                smudgeBuffers[idx] = captureCircularPatch(bmp, pt.x.roundToInt(), pt.y.roundToInt(), radius)
            }
        } else {
            stampAllSymmetry(x, y, 0f, lastPressure)
        }
    }

    fun moveStroke(x: Float, y: Float, pressure: Float, timestampMs: Long) {
        if (activeTargetBitmap == null) return

        // Exponential Moving Average stabilizer (0 = raw, 10 = ultra smooth)
        val alpha = when (brush.stabilizer.coerceIn(0, 10)) {
            0 -> 1.0f
            else -> (1f - brush.stabilizer * 0.082f).coerceIn(0.14f, 1.0f)
        }
        val nextX = stabilizedX + (x - stabilizedX) * alpha
        val nextY = stabilizedY + (y - stabilizedY) * alpha
        stabilizedX = nextX
        stabilizedY = nextY

        val dt = (timestampMs - lastTimestampMs).coerceAtLeast(1L)
        val segDist = hypot(nextX - lastAnchorX, nextY - lastAnchorY)
        if (segDist < 0.35f) return

        val velocity = segDist / dt.toFloat() // px per ms
        val targetPressure = computeDynamicPressure(pressure, velocity)

        // Quadratic Bezier smoothing: prevMid -> (lastAnchor control) -> newMid
        val midX = (lastAnchorX + nextX) * 0.5f
        val midY = (lastAnchorY + nextY) * 0.5f

        walkQuadraticBezier(
            x0 = prevMidX,
            y0 = prevMidY,
            cx = lastAnchorX,
            cy = lastAnchorY,
            x1 = midX,
            y1 = midY,
            p0 = lastPressure,
            p1 = targetPressure
        )

        prevMidX = midX
        prevMidY = midY
        lastAnchorX = nextX
        lastAnchorY = nextY
        lastPressure = targetPressure
        lastTimestampMs = timestampMs
    }

    fun endStroke(): DirtyRectAction? {
        val target = activeTargetBitmap ?: return null
        val backup = backupBitmap ?: return null

        // Flush final tail from prevMid to lastAnchor
        if (hypot(lastAnchorX - prevMidX, lastAnchorY - prevMidY) > 0.5f) {
            val endPressure = if (brush.taperEnabled) (lastPressure * 0.55f).coerceAtLeast(0.25f) else lastPressure
            walkQuadraticBezier(
                x0 = prevMidX,
                y0 = prevMidY,
                cx = (prevMidX + lastAnchorX) * 0.5f,
                cy = (prevMidY + lastAnchorY) * 0.5f,
                x1 = lastAnchorX,
                y1 = lastAnchorY,
                p0 = lastPressure,
                p1 = endPressure
            )
        }

        val w = target.width
        val h = target.height
        val pad = 4
        val left = floor(dirtyLeft - pad).toInt().coerceIn(0, w)
        val top = floor(dirtyTop - pad).toInt().coerceIn(0, h)
        val right = ceil(dirtyRight + pad).toInt().coerceIn(0, w)
        val bottom = ceil(dirtyBottom + pad).toInt().coerceIn(0, h)

        val action = if (right > left && bottom > top) {
            val rect = Rect(left, top, right, bottom)
            val rw = rect.width()
            val rh = rect.height()
            val beforeCrop = Bitmap.createBitmap(backup, left, top, rw, rh)
            val afterCrop = Bitmap.createBitmap(target, left, top, rw, rh)
            DirtyRectAction(activeLayerId, rect, beforeCrop, afterCrop)
        } else {
            null
        }

        activeTargetBitmap = null
        activeCanvas = null
        activeLayerId = -1L
        smudgeBuffers = emptyArray()
        return action
    }

    fun cancelStroke() {
        val target = activeTargetBitmap ?: return
        val backup = backupBitmap ?: return
        target.eraseColor(Color.TRANSPARENT)
        Canvas(target).drawBitmap(backup, 0f, 0f, null)
        activeTargetBitmap = null
        activeCanvas = null
        activeLayerId = -1L
        smudgeBuffers = emptyArray()
    }

    private fun computeInitialPressure(rawPressure: Float): Float {
        if (!brush.pressureSensitive) return 1f
        if (isStylusStroke) {
            return rawPressure.coerceIn(0.08f, 1.0f).pow(0.85f)
        }
        return if (rawPressure in 0.05f..0.98f) rawPressure.coerceIn(0.22f, 1.0f) else 0.72f
    }

    private fun computeDynamicPressure(rawPressure: Float, velocityPxMs: Float): Float {
        if (!brush.pressureSensitive) return 1.0f
        if (isStylusStroke) {
            val curved = rawPressure.coerceIn(0.08f, 1.0f).pow(0.85f)
            return (lastPressure * 0.25f + curved * 0.75f)
        }
        // Capacitive touch with hardware pressure area variation
        if (rawPressure in 0.05f..0.98f) {
            return (lastPressure * 0.35f + rawPressure.coerceIn(0.18f, 1.0f) * 0.65f)
        }
        // Velocity-based taper for standard finger touch: fast flick -> finer, steady -> full
        val velFactor = (1.0f - (velocityPxMs * 0.14f)).coerceIn(0.42f, 1.0f)
        return (lastPressure * 0.58f + velFactor * 0.42f)
    }

    private fun walkQuadraticBezier(
        x0: Float, y0: Float,
        cx: Float, cy: Float,
        x1: Float, y1: Float,
        p0: Float, p1: Float
    ) {
        val chord = hypot(x1 - x0, y1 - y0)
        val poly = hypot(cx - x0, cy - y0) + hypot(x1 - cx, y1 - cy)
        val approxLen = (chord + poly) * 0.5f
        if (approxLen < 0.05f) return

        val subSteps = (approxLen / 2f).roundToInt().coerceIn(2, 64)
        var prevX = x0
        var prevY = y0
        val stepSize = max(1.0f, brush.size * brush.spacing.coerceIn(0.04f, 0.85f))

        for (i in 1..subSteps) {
            val t = i.toFloat() / subSteps
            val invT = 1f - t
            val qx = invT * invT * x0 + 2f * invT * t * cx + t * t * x1
            val qy = invT * invT * y0 + 2f * invT * t * cy + t * t * y1
            val seg = hypot(qx - prevX, qy - prevY)
            if (seg <= 0.001f) continue

            val dirAngle = Math.toDegrees(atan2((qy - prevY).toDouble(), (qx - prevX).toDouble())).toFloat()
            var consumed = 0f

            while (distanceCarry + (seg - consumed) >= stepSize) {
                val needed = stepSize - distanceCarry
                val frac = (consumed + needed) / seg
                val sx = prevX + (qx - prevX) * frac
                val sy = prevY + (qy - prevY) * frac
                val pr = p0 + (p1 - p0) * t

                totalDistance += stepSize
                if (isSmudge) {
                    smudgeStep(sx, sy)
                } else {
                    stampAllSymmetry(sx, sy, dirAngle, pr)
                }

                consumed += needed
                distanceCarry = 0f
            }
            distanceCarry += (seg - consumed)
            prevX = qx
            prevY = qy
        }
    }

    private fun stampAllSymmetry(x: Float, y: Float, angleDeg: Float, pressure: Float) {
        val canvas = activeCanvas ?: return
        val bmp = activeTargetBitmap ?: return
        val pts = SymmetryMath.expand(x, y, bmp.width, bmp.height, symmetry)

        val saveCount = canvas.save()
        if (selectionClipPath != null) {
            canvas.clipPath(selectionClipPath!!)
        }

        for (pt in pts) {
            stampDab(canvas, pt.x, pt.y, angleDeg + pt.angleDeg, pressure)
        }

        canvas.restoreToCount(saveCount)
        dabCounter++
    }

    private fun expandDirty(cx: Float, cy: Float, radius: Float) {
        dirtyLeft = min(dirtyLeft, cx - radius - 2f)
        dirtyTop = min(dirtyTop, cy - radius - 2f)
        dirtyRight = max(dirtyRight, cx + radius + 2f)
        dirtyBottom = max(dirtyBottom, cy + radius + 2f)
    }

    private fun configureBasePaint(alphaFactor: Float) {
        dabPaint.reset()
        dabPaint.isAntiAlias = brush.type != BrushType.PIXEL
        if (isEraser) {
            dabPaint.color = Color.BLACK
            dabPaint.xfermode = clearXfer
            dabPaint.alpha = (alphaFactor.coerceIn(0f, 1f) * 255f).roundToInt()
        } else {
            val baseA = Color.alpha(baseColor) / 255f
            val finalA = (baseA * alphaFactor).coerceIn(0f, 1f)
            dabPaint.color = (baseColor and 0x00FFFFFF) or ((finalA * 255f).roundToInt() shl 24)
            dabPaint.xfermode = if (isAlphaLocked) srcAtopXfer else null
        }
    }

    private fun stampDab(canvas: Canvas, x: Float, y: Float, angleDeg: Float, pressure: Float) {
        val sizeScale = when {
            brush.type == BrushType.PIXEL -> 1.0f
            !brush.pressureSensitive -> 1.0f
            brush.taperEnabled || isStylusStroke -> (0.20f + 0.80f * pressure).coerceIn(0.16f, 1.0f)
            else -> 1.0f
        }
        val radius = max(0.6f, (brush.size * 0.5f) * sizeScale)
        val combinedAlpha = (brush.opacity * brush.flow).coerceIn(0.01f, 1f)
        val pressureAlphaMult = if (brush.pressureSensitive) (0.28f + 0.72f * pressure) else 1.0f

        // Jitter displacement
        var dx = x
        var dy = y
        if (brush.jitter > 0.01f) {
            val spread = radius * brush.jitter * 1.4f
            val h1 = hashFloat(dabCounter * 31 + 7) * 2f - 1f
            val h2 = hashFloat(dabCounter * 57 + 13) * 2f - 1f
            dx += h1 * spread
            dy += h2 * spread
        }

        when (brush.type) {
            BrushType.TECHNICAL_PEN -> {
                configureBasePaint(combinedAlpha)
                canvas.drawCircle(dx, dy, radius, dabPaint)
                expandDirty(dx, dy, radius)
            }

            BrushType.PENCIL -> {
                val grainCount = max(5, (radius * 1.1f).roundToInt().coerceAtMost(26))
                configureBasePaint(combinedAlpha * pressureAlphaMult)
                for (g in 0 until grainCount) {
                    val a = hashFloat(dabCounter * 97 + g * 13) * (2f * PI.toFloat())
                    val rDist = sqrt(hashFloat(dabCounter * 131 + g * 19)) * radius
                    val gx = dx + cos(a) * rDist
                    val gy = dy + sin(a) * rDist
                    val dotR = max(0.7f, radius * (0.14f + 0.22f * hashFloat(dabCounter * 17 + g * 7)))
                    canvas.drawCircle(gx, gy, dotR, dabPaint)
                }
                expandDirty(dx, dy, radius * 1.1f)
            }

            BrushType.AIRBRUSH -> {
                configureBasePaint(combinedAlpha * 0.26f * pressureAlphaMult)
                val centerColor = dabPaint.color
                val edgeColor = centerColor and 0x00FFFFFF
                val softRadius = max(2f, radius * (1.25f - brush.hardness * 0.35f))
                if (!isEraser) {
                    dabPaint.shader = RadialGradient(
                        dx, dy, softRadius,
                        intArrayOf(centerColor, centerColor and 0x80FFFFFF.toInt(), edgeColor),
                        floatArrayOf(0f, brush.hardness.coerceIn(0.05f, 0.7f), 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawCircle(dx, dy, softRadius, dabPaint)
                dabPaint.shader = null
                expandDirty(dx, dy, softRadius)
            }

            BrushType.MARKER -> {
                configureBasePaint(combinedAlpha * 0.65f * (0.65f + 0.35f * pressureAlphaMult))
                canvas.save()
                canvas.rotate(-22f + angleDeg * 0.1f, dx, dy)
                val w = radius * 1.1f
                val h = radius * 0.72f
                canvas.drawRoundRect(dx - w, dy - h, dx + w, dy + h, radius * 0.25f, radius * 0.25f, dabPaint)
                canvas.restore()
                expandDirty(dx, dy, radius * 1.2f)
            }

            BrushType.WATERCOLOR -> {
                val wetR = radius * (0.88f + 0.24f * hashFloat(dabCounter * 23))
                configureBasePaint(combinedAlpha * 0.24f * pressureAlphaMult)
                canvas.drawCircle(dx, dy, wetR, dabPaint)
                // Subtle pigment edge pooling
                configureBasePaint(combinedAlpha * 0.15f * pressureAlphaMult)
                dabPaint.style = Paint.Style.STROKE
                dabPaint.strokeWidth = max(1f, wetR * 0.12f)
                canvas.drawCircle(dx, dy, wetR * 0.94f, dabPaint)
                dabPaint.style = Paint.Style.FILL
                expandDirty(dx, dy, wetR * 1.15f)
            }

            BrushType.CALLIGRAPHY -> {
                configureBasePaint(combinedAlpha)
                canvas.save()
                canvas.rotate(-38f + angleDeg * 0.2f, dx, dy)
                val rx = radius * 1.15f
                val ry = max(1f, radius * 0.34f)
                canvas.drawOval(dx - rx, dy - ry, dx + rx, dy + ry, dabPaint)
                canvas.restore()
                expandDirty(dx, dy, radius * 1.25f)
            }

            BrushType.NEON_GLOW -> {
                if (isEraser) {
                    configureBasePaint(combinedAlpha)
                    canvas.drawCircle(dx, dy, radius, dabPaint)
                    expandDirty(dx, dy, radius)
                } else {
                    val haloR = radius * 1.95f
                    val haloColor = (baseColor and 0x00FFFFFF) or
                        (((combinedAlpha * 0.28f).coerceIn(0f, 1f) * 255f).roundToInt() shl 24)
                    dabPaint.reset()
                    dabPaint.isAntiAlias = true
                    dabPaint.xfermode = if (isAlphaLocked) srcAtopXfer else null
                    dabPaint.shader = RadialGradient(
                        dx, dy, haloR,
                        intArrayOf(haloColor, haloColor and 0x44FFFFFF, haloColor and 0x00FFFFFF),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(dx, dy, haloR, dabPaint)
                    dabPaint.shader = null
                    // Bright inner filament core
                    dabPaint.color = blendTowardsWhite(baseColor, 0.72f, (combinedAlpha * 255f).roundToInt())
                    canvas.drawCircle(dx, dy, max(1f, radius * 0.48f), dabPaint)
                    expandDirty(dx, dy, haloR)
                }
            }

            BrushType.PIXEL -> {
                configureBasePaint(combinedAlpha)
                dabPaint.isAntiAlias = false
                val pxSize = max(1f, brush.size.roundToInt().toFloat())
                val snapX = floor(dx / pxSize) * pxSize
                val snapY = floor(dy / pxSize) * pxSize
                canvas.drawRect(snapX, snapY, snapX + pxSize, snapY + pxSize, dabPaint)
                expandDirty(snapX + pxSize * 0.5f, snapY + pxSize * 0.5f, pxSize)
            }

            BrushType.SPLATTER -> {
                val count = 7
                for (i in 0 until count) {
                    val ang = hashFloat(dabCounter * 41 + i * 17) * (2f * PI.toFloat())
                    val dist = hashFloat(dabCounter * 73 + i * 29) * radius * 1.45f
                    val dotR = max(0.8f, radius * (0.08f + 0.22f * hashFloat(dabCounter * 19 + i * 11)))
                    val alphaVar = combinedAlpha * (0.45f + 0.55f * hashFloat(dabCounter * 53 + i))
                    configureBasePaint(alphaVar)
                    val px = dx + cos(ang) * dist
                    val py = dy + sin(ang) * dist
                    canvas.drawCircle(px, py, dotR, dabPaint)
                }
                expandDirty(dx, dy, radius * 1.75f)
            }

            BrushType.CHARCOAL -> {
                val chunks = max(8, (radius * 0.9f).roundToInt().coerceAtMost(24))
                for (i in 0 until chunks) {
                    val ox = (hashFloat(dabCounter * 61 + i * 23) * 2f - 1f) * radius
                    val oy = (hashFloat(dabCounter * 89 + i * 37) * 2f - 1f) * radius
                    if (ox * ox + oy * oy > radius * radius) continue
                    val cw = max(1.2f, radius * (0.16f + 0.24f * hashFloat(dabCounter * 11 + i)))
                    configureBasePaint(combinedAlpha * pressureAlphaMult * (0.35f + 0.55f * hashFloat(dabCounter * 43 + i)))
                    canvas.drawRect(dx + ox - cw * 0.5f, dy + oy - cw * 0.4f, dx + ox + cw * 0.5f, dy + oy + cw * 0.4f, dabPaint)
                }
                expandDirty(dx, dy, radius * 1.2f)
            }

            BrushType.HALFTONE -> {
                configureBasePaint(combinedAlpha)
                val gridStep = max(6f, radius * 0.28f)
                val minGx = floor((dx - radius) / gridStep) * gridStep
                val maxGx = ceil((dx + radius) / gridStep) * gridStep
                val minGy = floor((dy - radius) / gridStep) * gridStep
                val maxGy = ceil((dy + radius) / gridStep) * gridStep
                var gy = minGy
                while (gy <= maxGy) {
                    var gx = minGx
                    while (gx <= maxGx) {
                        val d = hypot(gx - dx, gy - dy)
                        if (d <= radius) {
                            val falloff = (1f - (d / radius) * 0.55f).coerceIn(0.25f, 1f)
                            canvas.drawCircle(gx, gy, gridStep * 0.36f * falloff, dabPaint)
                        }
                        gx += gridStep
                    }
                    gy += gridStep
                }
                expandDirty(dx, dy, radius + gridStep)
            }

            BrushType.DASHED_TECH -> {
                if (dabCounter % 3 != 2) {
                    configureBasePaint(combinedAlpha)
                    canvas.save()
                    canvas.rotate(angleDeg, dx, dy)
                    canvas.drawRoundRect(
                        dx - radius * 0.95f, dy - radius * 0.45f,
                        dx + radius * 0.95f, dy + radius * 0.45f,
                        radius * 0.2f, radius * 0.2f,
                        dabPaint
                    )
                    canvas.restore()
                    expandDirty(dx, dy, radius * 1.1f)
                }
            }
        }
    }

    private fun smudgeStep(x: Float, y: Float) {
        val bmp = activeTargetBitmap ?: return
        val radius = (brush.size * 0.5f).roundToInt().coerceIn(2, 90)
        val branches = SymmetryMath.expand(x, y, bmp.width, bmp.height, symmetry)
        val strength = (brush.flow * brush.opacity * 0.65f).coerceIn(0.08f, 0.85f)

        branches.forEachIndexed { idx, pt ->
            val buf = smudgeBuffers.getOrNull(idx) ?: return@forEachIndexed
            val cx = pt.x.roundToInt()
            val cy = pt.y.roundToInt()
            smearPatch(bmp, cx, cy, radius, buf, strength)
            expandDirty(pt.x, pt.y, radius.toFloat() + 2f)
        }
    }

    private fun captureCircularPatch(bmp: Bitmap, cx: Int, cy: Int, r: Int): IntArray {
        val side = r * 2 + 1
        val out = IntArray(side * side)
        val w = bmp.width
        val h = bmp.height
        val x0 = (cx - r).coerceIn(0, w - 1)
        val y0 = (cy - r).coerceIn(0, h - 1)
        val x1 = (cx + r).coerceIn(0, w - 1)
        val y1 = (cy + r).coerceIn(0, h - 1)
        val rw = x1 - x0 + 1
        val rh = y1 - y0 + 1
        if (rw <= 0 || rh <= 0) return out

        val tmp = IntArray(rw * rh)
        bmp.getPixels(tmp, 0, rw, x0, y0, rw, rh)
        for (py in y0..y1) {
            for (px in x0..x1) {
                val localX = px - (cx - r)
                val localY = py - (cy - r)
                out[localY * side + localX] = tmp[(py - y0) * rw + (px - x0)]
            }
        }
        return out
    }

    private fun smearPatch(
        bmp: Bitmap,
        cx: Int,
        cy: Int,
        r: Int,
        carryBuf: IntArray,
        strength: Float
    ) {
        val w = bmp.width
        val h = bmp.height
        val side = r * 2 + 1
        if (carryBuf.size != side * side) return

        val x0 = (cx - r).coerceIn(0, w - 1)
        val y0 = (cy - r).coerceIn(0, h - 1)
        val x1 = (cx + r).coerceIn(0, w - 1)
        val y1 = (cy + r).coerceIn(0, h - 1)
        val rw = x1 - x0 + 1
        val rh = y1 - y0 + 1
        if (rw <= 0 || rh <= 0) return

        val dst = IntArray(rw * rh)
        bmp.getPixels(dst, 0, rw, x0, y0, rw, rh)
        val rSq = (r * r).toFloat()

        for (py in y0..y1) {
            val dy = (py - cy).toFloat()
            val localY = py - (cy - r)
            for (px in x0..x1) {
                val dx = (px - cx).toFloat()
                val dSq = dx * dx + dy * dy
                if (dSq > rSq) continue

                val falloff = (1f - sqrt(dSq) / r.toFloat()).coerceIn(0f, 1f)
                val blendT = strength * falloff
                val dstIdx = (py - y0) * rw + (px - x0)
                val bufIdx = localY * side + (px - (cx - r))

                val targetCol = dst[dstIdx]
                val carryCol = carryBuf[bufIdx]

                if (isAlphaLocked && ((targetCol ushr 24) and 0xFF) == 0) continue

                val mixed = lerpArgb(targetCol, carryCol, blendT)
                dst[dstIdx] = if (isAlphaLocked) {
                    (targetCol and 0xFF000000.toInt()) or (mixed and 0x00FFFFFF)
                } else {
                    mixed
                }
                // Feed partial target back into carry buffer so pigment gradually fades naturally
                carryBuf[bufIdx] = lerpArgb(carryCol, targetCol, 0.22f * falloff)
            }
        }
        bmp.setPixels(dst, 0, rw, x0, y0, rw, rh)
    }

    private fun lerpArgb(a: Int, b: Int, t: Float): Int {
        val inv = 1f - t
        val aa = ((a ushr 24) and 0xFF) * inv + ((b ushr 24) and 0xFF) * t
        val ar = ((a ushr 16) and 0xFF) * inv + ((b ushr 16) and 0xFF) * t
        val ag = ((a ushr 8) and 0xFF) * inv + ((b ushr 8) and 0xFF) * t
        val ab = (a and 0xFF) * inv + (b and 0xFF) * t
        return (aa.roundToInt().coerceIn(0, 255) shl 24) or
            (ar.roundToInt().coerceIn(0, 255) shl 16) or
            (ag.roundToInt().coerceIn(0, 255) shl 8) or
            ab.roundToInt().coerceIn(0, 255)
    }

    private fun blendTowardsWhite(argb: Int, amount: Float, alphaByte: Int): Int {
        val r = ((argb ushr 16) and 0xFF)
        val g = ((argb ushr 8) and 0xFF)
        val b = (argb and 0xFF)
        val nr = (r + (255 - r) * amount).roundToInt().coerceIn(0, 255)
        val ng = (g + (255 - g) * amount).roundToInt().coerceIn(0, 255)
        val nb = (b + (255 - b) * amount).roundToInt().coerceIn(0, 255)
        return (alphaByte.coerceIn(0, 255) shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    private fun hashFloat(seed: Int): Float {
        var x = seed xor 0x27d4eb2d
        x = (x xor (x ushr 15)) * -2048144789
        x = (x xor (x ushr 13)) * -1028477387
        x = x xor (x ushr 16)
        return ((x ushr 8) and 0xFFFFFF) / 16777215f
    }

    /**
     * Renders a clean S-curve brush preview onto a small preview Bitmap for the Brush Studio.
     */
    fun renderBrushPreview(width: Int, height: Int, brushConfig: BrushConfig, colorArgb: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val previewLayer = CanvasLayer(
            id = 0L,
            name = "preview",
            bitmap = bmp
        )
        val previewEngine = StrokeEngine()
        val steps = 48
        val padX = width * 0.12f
        val spanX = width - padX * 2f
        val midY = height * 0.5f
        val ampY = height * 0.28f

        val clampedConfig = brushConfig.copy(
            size = brushConfig.size.coerceIn(4f, height * 0.42f),
            stabilizer = 0
        )

        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val px = padX + spanX * t
            val py = midY - sin(t * 2f * PI.toFloat()) * ampY
            val pressure = sin(t * PI.toFloat()).coerceIn(0.25f, 1.0f)
            if (i == 0) {
                previewEngine.beginStroke(
                    layer = previewLayer,
                    x = px,
                    y = py,
                    pressure = pressure,
                    timestampMs = 0L,
                    colorArgb = colorArgb,
                    brushConfig = clampedConfig,
                    eraser = false,
                    smudge = false,
                    symmetryMode = SymmetryMode.NONE,
                    clipPath = null
                )
            } else {
                previewEngine.moveStroke(px, py, pressure, i * 12L)
            }
        }
        previewEngine.endStroke()?.release()
        return bmp
    }
}
