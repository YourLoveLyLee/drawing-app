package com.example.ui.studio

import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import com.example.engine.GuideMode
import com.example.engine.ShapeKind
import com.example.engine.SymmetryMode
import com.example.engine.ToolMode
import com.example.ui.theme.CassetteVoid
import com.example.ui.theme.ChalkWhite
import com.example.ui.theme.CrtCyan
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.VoltLime
import com.example.viewmodel.StudioUiState
import com.example.viewmodel.StudioViewModel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CanvasViewport(
    viewModel: StudioViewModel,
    uiState: StudioUiState,
    zoomScale: Float,
    panX: Float,
    panY: Float,
    rotationDeg: Float,
    onViewportTransform: (zoom: Float, panX: Float, panY: Float, rotDeg: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var lastTouchScreenPos by remember { mutableStateOf<Offset?>(null) }

    // Animated marching ants phase for lasso selection
    val infinite = rememberInfiniteTransition(label = "ants")
    val antsPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 28f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "antsPhase"
    )

    val nativePaint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val transformPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val checkerPaintLight = remember { Paint().apply { color = 0xFF282B34.toInt() } }
    val checkerPaintDark = remember { Paint().apply { color = 0xFF1F222A.toInt() } }

    fun screenToCanvas(sx: Float, sy: Float): Offset {
        val vpW = viewportSize.width.toFloat().coerceAtLeast(1f)
        val vpH = viewportSize.height.toFloat().coerceAtLeast(1f)
        val rx = sx - (vpW * 0.5f + panX)
        val ry = sy - (vpH * 0.5f + panY)
        val rad = Math.toRadians((-rotationDeg).toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        var dx = (rx * cosR - ry * sinR) / zoomScale
        val dy = (rx * sinR + ry * cosR) / zoomScale
        if (uiState.isViewFlippedH) dx = -dx
        return Offset(
            dx + uiState.canvasWidth * 0.5f,
            dy + uiState.canvasHeight * 0.5f
        )
    }

    fun canvasToScreen(cx: Float, cy: Float): Offset {
        val vpW = viewportSize.width.toFloat().coerceAtLeast(1f)
        val vpH = viewportSize.height.toFloat().coerceAtLeast(1f)
        var dx = cx - uiState.canvasWidth * 0.5f
        val dy = cy - uiState.canvasHeight * 0.5f
        if (uiState.isViewFlippedH) dx = -dx
        dx *= zoomScale
        val sdy = dy * zoomScale
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        val rx = dx * cosR - sdy * sinR
        val ry = dx * sinR + sdy * cosR
        return Offset(vpW * 0.5f + panX + rx, vpH * 0.5f + panY + ry)
    }

    // Track current viewport params in state-independent refs for gesture lambda
    val latestZoom = remember { mutableFloatStateOf(zoomScale) }
    val latestPanX = remember { mutableFloatStateOf(panX) }
    val latestPanY = remember { mutableFloatStateOf(panY) }
    val latestRot = remember { mutableFloatStateOf(rotationDeg) }
    latestZoom.floatValue = zoomScale
    latestPanX.floatValue = panX
    latestPanY.floatValue = panY
    latestRot.floatValue = rotationDeg

    val latestState = remember { mutableStateOf(uiState) }
    latestState.value = uiState

    val latestVpSize = remember { mutableStateOf(viewportSize) }
    latestVpSize.value = viewportSize

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CassetteVoid)
            .onSizeChanged { viewportSize = it }
            .testTag("drawing_canvas_viewport")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val downTime = System.currentTimeMillis()
                    val firstDownPos = firstDown.position
                    val isStylus = firstDown.type == PointerType.Stylus
                    var maxPointers = 1
                    var maxMoveDist = 0f
                    var isDrawingStarted = false
                    var isMultiTouchNav = false

                    fun mapScreenToCanvas(pos: Offset): Offset {
                        val st = latestState.value
                        val vp = latestVpSize.value
                        val vpW = vp.width.toFloat().coerceAtLeast(1f)
                        val vpH = vp.height.toFloat().coerceAtLeast(1f)
                        val rx = pos.x - (vpW * 0.5f + latestPanX.floatValue)
                        val ry = pos.y - (vpH * 0.5f + latestPanY.floatValue)
                        val rad = Math.toRadians((-latestRot.floatValue).toDouble())
                        val cosR = cos(rad).toFloat()
                        val sinR = sin(rad).toFloat()
                        var dx = (rx * cosR - ry * sinR) / latestZoom.floatValue
                        val dy = (rx * sinR + ry * cosR) / latestZoom.floatValue
                        if (st.isViewFlippedH) dx = -dx
                        return Offset(dx + st.canvasWidth * 0.5f, dy + st.canvasHeight * 0.5f)
                    }

                    lastTouchScreenPos = firstDownPos
                    val st0 = latestState.value

                    // Stylus starts painting immediately; finger waits briefly or starts on slight move
                    if (isStylus || st0.toolMode == ToolMode.FILL || st0.toolMode == ToolMode.EYEDROPPER) {
                        val cPt = mapScreenToCanvas(firstDownPos)
                        viewModel.onCanvasPointerDown(cPt.x, cPt.y, firstDown.pressure, downTime, isStylus)
                        isDrawingStarted = true
                    } else if (st0.toolMode != ToolMode.TRANSFORM) {
                        val cPt = mapScreenToCanvas(firstDownPos)
                        viewModel.onCanvasPointerDown(cPt.x, cPt.y, firstDown.pressure, downTime, isStylus)
                        isDrawingStarted = true
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val activeChanges = event.changes.filter { it.pressed }
                        maxPointers = max(maxPointers, event.changes.size)

                        if (activeChanges.isEmpty()) {
                            // Gesture finished
                            val elapsed = System.currentTimeMillis() - downTime
                            if (!isStylus && maxMoveDist < 22f && elapsed < 290L) {
                                if (maxPointers == 2) {
                                    viewModel.cancelActiveGestureStroke()
                                    viewModel.undo()
                                    isDrawingStarted = false
                                } else if (maxPointers >= 3) {
                                    viewModel.cancelActiveGestureStroke()
                                    viewModel.redo()
                                    isDrawingStarted = false
                                }
                            }
                            if (isDrawingStarted && !isMultiTouchNav) {
                                viewModel.onCanvasPointerUp()
                            }
                            lastTouchScreenPos = null
                            break
                        }

                        // If stylus is active, ignore stray palm/finger touches and consume historical sub-samples
                        if (isStylus) {
                            val stylusChange = activeChanges.firstOrNull { it.type == PointerType.Stylus }
                                ?: activeChanges.first()
                            lastTouchScreenPos = stylusChange.position
                            for (hist in stylusChange.historical) {
                                val hPt = mapScreenToCanvas(hist.position)
                                viewModel.onCanvasPointerMove(
                                    hPt.x,
                                    hPt.y,
                                    stylusChange.pressure,
                                    hist.uptimeMillis
                                )
                            }
                            val cPt = mapScreenToCanvas(stylusChange.position)
                            viewModel.onCanvasPointerMove(
                                cPt.x,
                                cPt.y,
                                stylusChange.pressure,
                                stylusChange.uptimeMillis
                            )
                            stylusChange.consume()
                            continue
                        }

                        if (activeChanges.size >= 2) {
                            // Multi-touch detected
                            if (!isMultiTouchNav) {
                                isMultiTouchNav = true
                                if (isDrawingStarted) {
                                    viewModel.cancelActiveGestureStroke()
                                    isDrawingStarted = false
                                }
                            }

                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val rotChange = event.calculateRotation()
                            maxMoveDist += hypot(panChange.x, panChange.y)

                            if (latestState.value.toolMode == ToolMode.TRANSFORM &&
                                latestState.value.transformSession != null
                            ) {
                                // Transform active layer/selection with 2-finger pinch/rotate/drag
                                val rad = Math.toRadians((-latestRot.floatValue).toDouble())
                                val dx = (panChange.x * cos(rad) - panChange.y * sin(rad)).toFloat() / latestZoom.floatValue
                                val dy = (panChange.x * sin(rad) + panChange.y * cos(rad)).toFloat() / latestZoom.floatValue
                                val flipSign = if (latestState.value.isViewFlippedH) -1f else 1f
                                viewModel.updateTransform(
                                    dx = dx * flipSign,
                                    dy = dy,
                                    scaleFactor = zoomChange,
                                    dRotDeg = rotChange * flipSign
                                )
                            } else {
                                // Viewport pinch-zoom, pan, and canvas rotate
                                val newZoom = (latestZoom.floatValue * zoomChange).coerceIn(0.18f, 20f)
                                val newPanX = latestPanX.floatValue + panChange.x
                                val newPanY = latestPanY.floatValue + panChange.y
                                var newRot = latestRot.floatValue + rotChange
                                // Gentle snap near 0 / 90 / 180 / 270 degrees
                                val mod90 = ((newRot % 90f) + 90f) % 90f
                                if (abs(rotChange) < 1.2f && (mod90 < 1.5f || mod90 > 88.5f)) {
                                    newRot = (newRot / 90f).roundToInt() * 90f
                                }
                                latestZoom.floatValue = newZoom
                                latestPanX.floatValue = newPanX
                                latestPanY.floatValue = newPanY
                                latestRot.floatValue = newRot
                                onViewportTransform(newZoom, newPanX, newPanY, newRot)
                            }
                            activeChanges.forEach { it.consume() }
                        } else if (!isMultiTouchNav) {
                            // Single finger move
                            val change = activeChanges.first()
                            val delta = change.position - change.previousPosition
                            maxMoveDist += hypot(delta.x, delta.y)
                            lastTouchScreenPos = change.position

                            if (latestState.value.toolMode == ToolMode.TRANSFORM &&
                                latestState.value.transformSession != null
                            ) {
                                val rad = Math.toRadians((-latestRot.floatValue).toDouble())
                                val dx = (delta.x * cos(rad) - delta.y * sin(rad)).toFloat() / latestZoom.floatValue
                                val dy = (delta.x * sin(rad) + delta.y * cos(rad)).toFloat() / latestZoom.floatValue
                                val flipSign = if (latestState.value.isViewFlippedH) -1f else 1f
                                viewModel.updateTransform(dx * flipSign, dy, 1f, 0f)
                            } else if (isDrawingStarted) {
                                for (hist in change.historical) {
                                    val hPt = mapScreenToCanvas(hist.position)
                                    viewModel.onCanvasPointerMove(
                                        hPt.x,
                                        hPt.y,
                                        change.pressure,
                                        hist.uptimeMillis
                                    )
                                }
                                val cPt = mapScreenToCanvas(change.position)
                                viewModel.onCanvasPointerMove(
                                    cPt.x,
                                    cPt.y,
                                    change.pressure,
                                    change.uptimeMillis
                                )
                            }
                            change.consume()
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subscribe to pixel/layer changes
            val rev = uiState.canvasRevision
            @Suppress("UNUSED_VARIABLE")
            val unusedRev = rev

            val cw = uiState.canvasWidth.toFloat()
            val ch = uiState.canvasHeight.toFloat()
            if (cw <= 0f || ch <= 0f) return@Canvas

            val vpW = size.width
            val vpH = size.height

            drawIntoCanvas { composeCanvas ->
                val nc = composeCanvas.nativeCanvas
                nc.save()
                nc.translate(vpW * 0.5f + panX, vpH * 0.5f + panY)
                nc.rotate(rotationDeg)
                nc.scale(
                    zoomScale * (if (uiState.isViewFlippedH) -1f else 1f),
                    zoomScale
                )
                nc.translate(-cw * 0.5f, -ch * 0.5f)

                // Subtle canvas frame border & drop shadow
                val borderPaint = Paint().apply {
                    color = 0xFF3A404F.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = (2f / zoomScale).coerceAtLeast(0.5f)
                }

                // Clip to canvas bounds
                nc.save()
                nc.clipRect(0f, 0f, cw, ch)

                // Checkerboard transparency background
                val tileSize = max(16f, min(cw, ch) / 28f)
                val cols = kotlin.math.ceil(cw / tileSize).toInt()
                val rows = kotlin.math.ceil(ch / tileSize).toInt()
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val p = if ((r + c) % 2 == 0) checkerPaintLight else checkerPaintDark
                        nc.drawRect(
                            c * tileSize,
                            r * tileSize,
                            (c + 1) * tileSize,
                            (r + 1) * tileSize,
                            p
                        )
                    }
                }

                // Paper background color
                if (AndroidColor.alpha(uiState.backgroundColor) > 0) {
                    val bgPaint = Paint().apply { color = uiState.backgroundColor }
                    nc.drawRect(0f, 0f, cw, ch, bgPaint)
                }

                // 1. Pre-composited layers below active group
                viewModel.belowCacheBitmap?.let { below ->
                    if (!below.isRecycled) {
                        nc.drawBitmap(below, 0f, 0f, nativePaint)
                    }
                }

                // 2. Active layer / active clipping group (or floating Transform session)
                val session = uiState.transformSession
                if (session != null) {
                    val activeLayer = uiState.layers.getOrNull(uiState.activeLayerIndex)
                    if (activeLayer != null && activeLayer.isVisible) {
                        transformPaint.reset()
                        transformPaint.isAntiAlias = true
                        transformPaint.isFilterBitmap = true
                        transformPaint.alpha = (activeLayer.opacity * 255f).roundToInt()
                        activeLayer.blendMode.applyToPaint(transformPaint)

                        session.baseWithoutSelection?.let { base ->
                            nc.drawBitmap(base, 0f, 0f, transformPaint)
                        }
                        val mtx = viewModel.buildTransformMatrix(session)
                        nc.drawBitmap(session.sourceCrop, mtx, transformPaint)
                    }
                } else {
                    val groupLayers = viewModel.getActiveGroupLayers()
                    if (viewModel.activeGroupHasClipping) {
                        viewModel.compositor.compositeRange(
                            groupLayers,
                            0,
                            groupLayers.lastIndex,
                            nc,
                            uiState.canvasWidth,
                            uiState.canvasHeight
                        )
                    } else {
                        groupLayers.forEach { layer ->
                            if (layer.isVisible && layer.opacity > 0.001f && !layer.bitmap.isRecycled) {
                                nativePaint.reset()
                                nativePaint.isFilterBitmap = zoomScale < 4f
                                nativePaint.alpha = (layer.opacity * 255f).roundToInt()
                                layer.blendMode.applyToPaint(nativePaint)
                                nc.drawBitmap(layer.bitmap, 0f, 0f, nativePaint)
                            }
                        }
                    }
                }

                // 3. Pre-composited layers above active group
                viewModel.aboveCacheBitmap?.let { above ->
                    if (!above.isRecycled) {
                        nc.drawBitmap(above, 0f, 0f, nativePaint)
                    }
                }

                // 4. Pixel grid at >= 600% zoom
                if (zoomScale >= 6.0f && cw <= 512f && ch <= 512f) {
                    val pxPaint = Paint().apply {
                        color = 0x33FFFFFF
                        strokeWidth = 1f / zoomScale
                    }
                    for (x in 1 until uiState.canvasWidth) {
                        nc.drawLine(x.toFloat(), 0f, x.toFloat(), ch, pxPaint)
                    }
                    for (y in 1 until uiState.canvasHeight) {
                        nc.drawLine(0f, y.toFloat(), cw, y.toFloat(), pxPaint)
                    }
                }

                nc.restore() // unclip canvas bounds
                nc.drawRect(0f, 0f, cw, ch, borderPaint)
                nc.restore()
            }

            // 5. Overlays in Screen Space (Guides, Symmetry Axes, Shape Preview, Lasso, Transform Box)
            drawGuidesOverlay(uiState.guideMode, cw, ch, ::canvasToScreen)
            drawSymmetryOverlay(uiState.symmetryMode, cw, ch, ::canvasToScreen)

            // Shape drag preview
            val sStart = uiState.shapePreviewStart
            val sEnd = uiState.shapePreviewEnd
            if (sStart != null && sEnd != null) {
                val p1 = canvasToScreen(sStart.x, sStart.y)
                val p2 = canvasToScreen(sEnd.x, sEnd.y)
                val strokePx = (uiState.shapeStrokeWidth * zoomScale).coerceAtLeast(2f)
                when (uiState.shapeKind) {
                    ShapeKind.LINE, ShapeKind.ARROW -> {
                        drawLine(Color(uiState.activeColorArgb), p1, p2, strokeWidth = strokePx, cap = StrokeCap.Round)
                    }
                    ShapeKind.RECT_OUTLINE, ShapeKind.RECT_FILL -> {
                        val tl = Offset(min(p1.x, p2.x), min(p1.y, p2.y))
                        val sz = Size(abs(p2.x - p1.x), abs(p2.y - p1.y))
                        drawRect(
                            color = Color(uiState.activeColorArgb),
                            topLeft = tl,
                            size = sz,
                            style = if (uiState.shapeKind == ShapeKind.RECT_FILL) {
                                androidx.compose.ui.graphics.drawscope.Fill
                            } else {
                                Stroke(width = strokePx)
                            }
                        )
                    }
                    ShapeKind.OVAL_OUTLINE, ShapeKind.OVAL_FILL -> {
                        val tl = Offset(min(p1.x, p2.x), min(p1.y, p2.y))
                        val sz = Size(abs(p2.x - p1.x), abs(p2.y - p1.y))
                        drawOval(
                            color = Color(uiState.activeColorArgb),
                            topLeft = tl,
                            size = sz,
                            style = if (uiState.shapeKind == ShapeKind.OVAL_FILL) {
                                androidx.compose.ui.graphics.drawscope.Fill
                            } else {
                                Stroke(width = strokePx)
                            }
                        )
                    }
                }
            }

            // Lasso marching ants
            if (uiState.lassoScreenPoints.size >= 2) {
                val path = Path()
                val first = canvasToScreen(uiState.lassoScreenPoints.first().x, uiState.lassoScreenPoints.first().y)
                path.moveTo(first.x, first.y)
                for (i in 1 until uiState.lassoScreenPoints.size) {
                    val pt = canvasToScreen(uiState.lassoScreenPoints[i].x, uiState.lassoScreenPoints[i].y)
                    path.lineTo(pt.x, pt.y)
                }
                if (uiState.hasSelection) path.close()

                drawPath(
                    path = path,
                    color = Color.Black.copy(alpha = 0.65f),
                    style = Stroke(width = 3f)
                )
                drawPath(
                    path = path,
                    color = CrtCyan,
                    style = Stroke(
                        width = 2.2f,
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                            floatArrayOf(14f, 14f),
                            phase = antsPhase
                        )
                    )
                )
            }

            // Transform bounding box
            uiState.transformSession?.let { sess ->
                val b = sess.cropBounds
                val corners = listOf(
                    Offset(b.left.toFloat(), b.top.toFloat()),
                    Offset(b.right.toFloat(), b.top.toFloat()),
                    Offset(b.right.toFloat(), b.bottom.toFloat()),
                    Offset(b.left.toFloat(), b.bottom.toFloat())
                ).map { pt ->
                    val cx = b.exactCenterX()
                    val cy = b.exactCenterY()
                    val dx = (pt.x - cx) * sess.scale * (if (sess.flipH) -1f else 1f)
                    val dy = (pt.y - cy) * sess.scale * (if (sess.flipV) -1f else 1f)
                    val rad = Math.toRadians(sess.rotationDeg.toDouble())
                    val rx = (dx * cos(rad) - dy * sin(rad)).toFloat() + cx + sess.translateX
                    val ry = (dx * sin(rad) + dy * cos(rad)).toFloat() + cy + sess.translateY
                    canvasToScreen(rx, ry)
                }
                val boxPath = Path().apply {
                    moveTo(corners[0].x, corners[0].y)
                    lineTo(corners[1].x, corners[1].y)
                    lineTo(corners[2].x, corners[2].y)
                    lineTo(corners[3].x, corners[3].y)
                    close()
                }
                drawPath(boxPath, color = VoltLime, style = Stroke(width = 2.5f))
                corners.forEach { corner ->
                    drawCircle(color = CassetteVoid, radius = 10f, center = corner)
                    drawCircle(color = VoltLime, radius = 7f, center = corner)
                }
            }

            // Eyedropper magnifying loupe
            uiState.eyedropperSample?.let { sample ->
                val touch = lastTouchScreenPos ?: canvasToScreen(sample.canvasX, sample.canvasY)
                val loupeCenter = Offset(touch.x, (touch.y - 120f).coerceAtLeast(90f))
                drawCircle(color = Color(sample.colorArgb), radius = 44f, center = loupeCenter)
                drawCircle(color = ChalkWhite, radius = 44f, center = loupeCenter, style = Stroke(5f))
                drawCircle(color = VoltLime, radius = 50f, center = loupeCenter, style = Stroke(2f))
                drawCircle(color = VoltLime, radius = 6f, center = touch, style = Stroke(2f))
            }

            // Live Pressure & Brush Diameter Cursor Ring while painting
            val livePressure = uiState.activeStrokePressure
            val touchPos = lastTouchScreenPos
            if (livePressure != null && touchPos != null &&
                (uiState.toolMode == ToolMode.BRUSH || uiState.toolMode == ToolMode.ERASER || uiState.toolMode == ToolMode.SMUDGE)
            ) {
                val baseSize = if (uiState.toolMode == ToolMode.ERASER) uiState.eraserSize else uiState.brushConfig.size
                val maxR = (baseSize * 0.5f * zoomScale).coerceIn(6f, 240f)
                val activeR = (maxR * (0.20f + 0.80f * livePressure)).coerceIn(3f, maxR)
                drawCircle(
                    color = ChalkWhite.copy(alpha = 0.22f),
                    radius = maxR,
                    center = touchPos,
                    style = Stroke(width = 1.2f)
                )
                drawCircle(
                    color = if (uiState.toolMode == ToolMode.ERASER) SignalOrange.copy(alpha = 0.85f) else VoltLime.copy(alpha = 0.85f),
                    radius = activeR,
                    center = touchPos,
                    style = Stroke(width = 1.6f)
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGuidesOverlay(
    mode: GuideMode,
    cw: Float,
    ch: Float,
    toScreen: (Float, Float) -> Offset
) {
    if (mode == GuideMode.NONE) return
    val guideColor = ChalkWhite.copy(alpha = 0.28f)
    when (mode) {
        GuideMode.RULE_OF_THIRDS -> {
            for (i in 1..2) {
                val x = cw * (i / 3f)
                drawLine(guideColor, toScreen(x, 0f), toScreen(x, ch), strokeWidth = 1.5f)
                val y = ch * (i / 3f)
                drawLine(guideColor, toScreen(0f, y), toScreen(cw, y), strokeWidth = 1.5f)
            }
        }
        GuideMode.SQUARE_GRID -> {
            val step = max(64f, min(cw, ch) / 10f)
            var x = step
            while (x < cw) {
                drawLine(guideColor, toScreen(x, 0f), toScreen(x, ch), strokeWidth = 1f)
                x += step
            }
            var y = step
            while (y < ch) {
                drawLine(guideColor, toScreen(0f, y), toScreen(cw, y), strokeWidth = 1f)
                y += step
            }
        }
        GuideMode.ISOMETRIC -> {
            val step = max(80f, min(cw, ch) / 8f)
            val slope = 0.57735f // tan(30 deg)
            var offset = -ch
            while (offset < cw + ch) {
                drawLine(guideColor, toScreen(offset, 0f), toScreen(offset + ch / slope, ch), strokeWidth = 1f)
                drawLine(guideColor, toScreen(offset, 0f), toScreen(offset - ch / slope, ch), strokeWidth = 1f)
                offset += step
            }
        }
        GuideMode.NONE -> Unit
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSymmetryOverlay(
    mode: SymmetryMode,
    cw: Float,
    ch: Float,
    toScreen: (Float, Float) -> Offset
) {
    if (mode == SymmetryMode.NONE) return
    val symColor = CrtCyan.copy(alpha = 0.72f)
    val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
    val cx = cw * 0.5f
    val cy = ch * 0.5f

    when (mode) {
        SymmetryMode.VERTICAL -> {
            drawLine(symColor, toScreen(cx, 0f), toScreen(cx, ch), strokeWidth = 2f, pathEffect = dash)
        }
        SymmetryMode.HORIZONTAL -> {
            drawLine(symColor, toScreen(0f, cy), toScreen(cw, cy), strokeWidth = 2f, pathEffect = dash)
        }
        SymmetryMode.QUAD -> {
            drawLine(symColor, toScreen(cx, 0f), toScreen(cx, ch), strokeWidth = 2f, pathEffect = dash)
            drawLine(symColor, toScreen(0f, cy), toScreen(cw, cy), strokeWidth = 2f, pathEffect = dash)
        }
        SymmetryMode.RADIAL_6, SymmetryMode.RADIAL_8, SymmetryMode.RADIAL_12 -> {
            val radius = hypot(cw, ch) * 0.6f
            val n = mode.axesCount
            val centerSc = toScreen(cx, cy)
            for (i in 0 until n) {
                val theta = i * (2.0 * PI / n)
                val ex = cx + (radius * cos(theta)).toFloat()
                val ey = cy + (radius * sin(theta)).toFloat()
                drawLine(symColor, centerSc, toScreen(ex, ey), strokeWidth = 1.6f, pathEffect = dash)
            }
            drawCircle(SignalOrange, radius = 6f, center = centerSc)
        }
        SymmetryMode.NONE -> Unit
    }
}
