package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.TextPaint
import androidx.compose.ui.geometry.Offset
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppDatabase
import com.example.data.ExportFormat
import com.example.data.ProjectEntity
import com.example.data.ProjectRepository
import com.example.engine.BrushConfig
import com.example.engine.BrushType
import com.example.engine.CanvasLayer
import com.example.engine.FloodFillEngine
import com.example.engine.FullLayerPngAction
import com.example.engine.GuideMode
import com.example.engine.LayerBlendMode
import com.example.engine.LayerCompositor
import com.example.engine.LayerStackAction
import com.example.engine.ShapeKind
import com.example.engine.StrokeEngine
import com.example.engine.SymmetryMath
import com.example.engine.SymmetryMode
import com.example.engine.TextStampState
import com.example.engine.ToolMode
import com.example.engine.TransformSession
import com.example.engine.UndoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class EyedropperSample(
    val canvasX: Float,
    val canvasY: Float,
    val colorArgb: Int
)

data class StudioUiState(
    val isLoading: Boolean = true,
    val projectTitle: String = "TAPE // 001",
    val canvasWidth: Int = 1080,
    val canvasHeight: Int = 1080,
    val backgroundColor: Int = Color.WHITE,
    val layers: List<CanvasLayer> = emptyList(),
    val activeLayerIndex: Int = 0,
    val toolMode: ToolMode = ToolMode.BRUSH,
    val brushConfig: BrushConfig = BrushType.TECHNICAL_PEN.toDefaultConfig(),
    val eraserSize: Float = 28f,
    val eraserOpacity: Float = 1.0f,
    val shapeKind: ShapeKind = ShapeKind.LINE,
    val shapeStrokeWidth: Float = 8f,
    val fillTolerance: Int = 28,
    val fillExpandPx: Int = 1,
    val fillSampleAllLayers: Boolean = true,
    val symmetryMode: SymmetryMode = SymmetryMode.NONE,
    val guideMode: GuideMode = GuideMode.NONE,
    val activeHue: Float = 69f,      // Volt Lime default hue
    val activeSat: Float = 1.0f,
    val activeVal: Float = 1.0f,
    val activeColorArgb: Int = Color.BLACK,
    val recentColors: List<Int> = listOf(
        0xFF0D0E12.toInt(),
        0xFFFFFFFF.toInt(),
        0xFFD8FF00.toInt(),
        0xFFFF5E1A.toInt(),
        0xFF00E5FF.toInt(),
        0xFFFF2E7E.toInt(),
        0xFF7B61FF.toInt(),
        0xFF1EE394.toInt()
    ),
    val customSwatches: List<Int> = listOf(
        0xFF141518.toInt(), 0xFF2F3441.toInt(), 0xFF949AA8.toInt(), 0xFFF3F5F8.toInt(),
        0xFFD8FF00.toInt(), 0xFFFF5E1A.toInt(), 0xFF00E5FF.toInt(), 0xFFFF2E7E.toInt(),
        0xFFFFC700.toInt(), 0xFF1EE394.toInt(), 0xFF5D5FEF.toInt(), 0xFFFF8866.toInt()
    ),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isViewFlippedH: Boolean = false,
    val isFullscreen: Boolean = false,
    val canvasRevision: Long = 0L,
    val eyedropperSample: EyedropperSample? = null,
    val shapePreviewStart: Offset? = null,
    val shapePreviewEnd: Offset? = null,
    val lassoScreenPoints: List<Offset> = emptyList(),
    val hasSelection: Boolean = false,
    val transformSession: TransformSession? = null,
    val textStamp: TextStampState? = null,
    val activeStrokePressure: Float? = null,
    val isStylusInput: Boolean = false,
    val timelapseCount: Int = 0,
    val toastMessage: String? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = ProjectRepository(
        appContext,
        AppDatabase.getInstance(application).projectDao()
    )

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val strokeEngine = StrokeEngine()
    val compositor = LayerCompositor()
    private val undoManager = UndoManager(maxSteps = 28)

    private var currentProject: ProjectEntity? = null
    private val mutableLayers = mutableListOf<CanvasLayer>()
    private var nextLayerLocalId = 100L

    // Cached pre-composited bitmaps below & above active layer for 60-120fps painting
    var belowCacheBitmap: Bitmap? = null
        private set
    var aboveCacheBitmap: Bitmap? = null
        private set
    var activeGroupHasClipping: Boolean = false
        private set
    private var activeGroupStartIndex: Int = 0
    private var activeGroupEndIndex: Int = 0

    // Remembered per-brush configurations
    private val brushConfigs = BrushType.entries.associateWith { it.toDefaultConfig() }.toMutableMap()

    // Active Lasso selection path in canvas pixel coordinates
    var selectionPath: Path? = null
        private set
    private val activeLassoPoints = mutableListOf<Offset>()

    // Time-lapse thumbnail frames (lightweight max 360px)
    val timelapseFrames = mutableListOf<Bitmap>()

    private var autoSaveJob: Job? = null

    fun loadProject(projectId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            releaseProjectResources()

            val loaded = repository.loadProject(projectId)
            if (loaded == null) {
                _uiState.update { it.copy(isLoading = false, toastMessage = "Failed to load tape") }
                return@launch
            }

            currentProject = loaded.project
            mutableLayers.addAll(loaded.layers)
            nextLayerLocalId = (mutableLayers.maxOfOrNull { it.id } ?: 0L) + 10L

            val activeIdx = mutableLayers.lastIndex.coerceAtLeast(0)
            // Pick an initial ink color that contrasts with the paper background
            val initialColor = if (isDarkColor(loaded.project.backgroundColor)) {
                0xFFD8FF00.toInt() // Volt Lime on dark deck
            } else {
                0xFF141518.toInt() // Deep Ink on white/cream paper
            }
            val hsv = FloatArray(3)
            Color.colorToHSV(initialColor, hsv)

            rebuildLayerCaches(activeIdx)
            captureTimelapseFrame()

            _uiState.update {
                it.copy(
                    isLoading = false,
                    projectTitle = loaded.project.title,
                    canvasWidth = loaded.project.width,
                    canvasHeight = loaded.project.height,
                    backgroundColor = loaded.project.backgroundColor,
                    layers = mutableLayers.toList(),
                    activeLayerIndex = activeIdx,
                    activeHue = hsv[0],
                    activeSat = hsv[1],
                    activeVal = hsv[2],
                    activeColorArgb = initialColor,
                    canUndo = undoManager.canUndo,
                    canRedo = undoManager.canRedo,
                    timelapseCount = timelapseFrames.size,
                    canvasRevision = it.canvasRevision + 1L
                )
            }
        }
    }

    private fun isDarkColor(argb: Int): Boolean {
        if (Color.alpha(argb) < 128) return true
        val lum = (0.299 * Color.red(argb) + 0.587 * Color.green(argb) + 0.114 * Color.blue(argb)) / 255.0
        return lum < 0.45
    }

    // ---- Cache Management for Zero-Lag Compositing ----

    private fun rebuildLayerCaches(activeIndex: Int) {
        val proj = currentProject ?: return
        val w = proj.width
        val h = proj.height
        if (mutableLayers.isEmpty()) return

        val safeActive = activeIndex.coerceIn(0, mutableLayers.lastIndex)

        // Find clipping group boundaries around safeActive so clipping masks always render accurately
        var groupStart = safeActive
        while (groupStart > 0 && mutableLayers[groupStart].isClipped) {
            groupStart--
        }
        var groupEnd = safeActive
        while (groupEnd + 1 <= mutableLayers.lastIndex && mutableLayers[groupEnd + 1].isClipped) {
            groupEnd++
        }
        activeGroupStartIndex = groupStart
        activeGroupEndIndex = groupEnd
        activeGroupHasClipping = (groupStart != groupEnd) || mutableLayers[safeActive].isClipped

        if (belowCacheBitmap == null || belowCacheBitmap!!.width != w || belowCacheBitmap!!.height != h) {
            belowCacheBitmap?.recycle()
            belowCacheBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }
        if (aboveCacheBitmap == null || aboveCacheBitmap!!.width != w || aboveCacheBitmap!!.height != h) {
            aboveCacheBitmap?.recycle()
            aboveCacheBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }

        belowCacheBitmap!!.eraseColor(Color.TRANSPARENT)
        if (groupStart > 0) {
            compositor.compositeRange(
                mutableLayers,
                0,
                groupStart - 1,
                Canvas(belowCacheBitmap!!),
                w,
                h
            )
        }

        aboveCacheBitmap!!.eraseColor(Color.TRANSPARENT)
        if (groupEnd < mutableLayers.lastIndex) {
            compositor.compositeRange(
                mutableLayers,
                groupEnd + 1,
                mutableLayers.lastIndex,
                Canvas(aboveCacheBitmap!!),
                w,
                h
            )
        }
    }

    fun getActiveGroupLayers(): List<CanvasLayer> {
        if (mutableLayers.isEmpty()) return emptyList()
        val s = activeGroupStartIndex.coerceIn(0, mutableLayers.lastIndex)
        val e = activeGroupEndIndex.coerceIn(s, mutableLayers.lastIndex)
        return mutableLayers.subList(s, e + 1)
    }

    private fun bumpRevision(autoSave: Boolean = true) {
        _uiState.update {
            it.copy(
                layers = mutableLayers.toList(),
                canUndo = undoManager.canUndo,
                canRedo = undoManager.canRedo,
                timelapseCount = timelapseFrames.size,
                canvasRevision = it.canvasRevision + 1L
            )
        }
        if (autoSave) scheduleAutoSave()
    }

    // ---- Drawing & Tool Interactions ----

    private fun getEditableActiveLayer(): CanvasLayer? {
        val idx = _uiState.value.activeLayerIndex
        val layer = mutableLayers.getOrNull(idx) ?: return null
        if (layer.isLocked) {
            showToast("Layer '${layer.name}' is locked")
            return null
        }
        if (!layer.isVisible) {
            showToast("Active layer is hidden")
            return null
        }
        return layer
    }

    fun onCanvasPointerDown(
        canvasX: Float,
        canvasY: Float,
        pressure: Float,
        timestampMs: Long,
        isStylus: Boolean = false
    ) {
        val state = _uiState.value
        when (state.toolMode) {
            ToolMode.BRUSH, ToolMode.ERASER, ToolMode.SMUDGE -> {
                val layer = getEditableActiveLayer() ?: return
                val effectiveConfig = if (state.toolMode == ToolMode.ERASER) {
                    state.brushConfig.copy(
                        size = state.eraserSize,
                        opacity = state.eraserOpacity
                    )
                } else {
                    state.brushConfig
                }
                strokeEngine.beginStroke(
                    layer = layer,
                    x = canvasX,
                    y = canvasY,
                    pressure = pressure,
                    timestampMs = timestampMs,
                    colorArgb = state.activeColorArgb,
                    brushConfig = effectiveConfig,
                    eraser = state.toolMode == ToolMode.ERASER,
                    smudge = state.toolMode == ToolMode.SMUDGE,
                    symmetryMode = state.symmetryMode,
                    clipPath = selectionPath,
                    isStylus = isStylus
                )
                _uiState.update {
                    it.copy(
                        canvasRevision = it.canvasRevision + 1L,
                        activeStrokePressure = strokeEngine.currentPressure,
                        isStylusInput = isStylus
                    )
                }
            }

            ToolMode.EYEDROPPER -> {
                sampleColorAt(canvasX, canvasY)
            }

            ToolMode.FILL -> {
                val layer = getEditableActiveLayer() ?: return
                executeFloodFill(layer, canvasX.roundToInt(), canvasY.roundToInt())
            }

            ToolMode.SHAPE -> {
                if (getEditableActiveLayer() == null) return
                val pt = Offset(canvasX, canvasY)
                _uiState.update { it.copy(shapePreviewStart = pt, shapePreviewEnd = pt) }
            }

            ToolMode.LASSO -> {
                activeLassoPoints.clear()
                activeLassoPoints.add(Offset(canvasX, canvasY))
                _uiState.update { it.copy(lassoScreenPoints = activeLassoPoints.toList()) }
            }

            ToolMode.TEXT -> {
                openTextToolAt(canvasX, canvasY)
            }

            ToolMode.TRANSFORM -> {
                if (state.transformSession == null) {
                    beginTransformSession()
                }
            }
        }
    }

    fun onCanvasPointerMove(canvasX: Float, canvasY: Float, pressure: Float, timestampMs: Long) {
        val state = _uiState.value
        when (state.toolMode) {
            ToolMode.BRUSH, ToolMode.ERASER, ToolMode.SMUDGE -> {
                if (!strokeEngine.isStrokeActive()) return
                strokeEngine.moveStroke(canvasX, canvasY, pressure, timestampMs)
                _uiState.update {
                    it.copy(
                        canvasRevision = it.canvasRevision + 1L,
                        activeStrokePressure = strokeEngine.currentPressure
                    )
                }
            }

            ToolMode.EYEDROPPER -> {
                sampleColorAt(canvasX, canvasY)
            }

            ToolMode.SHAPE -> {
                if (state.shapePreviewStart != null) {
                    _uiState.update { it.copy(shapePreviewEnd = Offset(canvasX, canvasY)) }
                }
            }

            ToolMode.LASSO -> {
                val last = activeLassoPoints.lastOrNull()
                if (last == null || hypot(canvasX - last.x, canvasY - last.y) > 4f) {
                    activeLassoPoints.add(Offset(canvasX, canvasY))
                    _uiState.update { it.copy(lassoScreenPoints = activeLassoPoints.toList()) }
                }
            }

            ToolMode.TRANSFORM -> {
                state.transformSession?.let { session ->
                    // Handled via dedicated gesture callbacks in CanvasViewport
                }
            }

            else -> Unit
        }
    }

    fun onCanvasPointerUp() {
        val state = _uiState.value
        when (state.toolMode) {
            ToolMode.BRUSH, ToolMode.ERASER, ToolMode.SMUDGE -> {
                if (!strokeEngine.isStrokeActive()) return
                val action = strokeEngine.endStroke()
                if (action != null) {
                    undoManager.push(action)
                    captureTimelapseFrame()
                }
                _uiState.update { it.copy(activeStrokePressure = null, isStylusInput = false) }
                bumpRevision(autoSave = true)
            }

            ToolMode.EYEDROPPER -> {
                state.eyedropperSample?.let { sample ->
                    setColorFromArgb(sample.colorArgb, recordRecent = true)
                    _uiState.update {
                        it.copy(
                            eyedropperSample = null,
                            toolMode = ToolMode.BRUSH,
                            toastMessage = "Picked #${Integer.toHexString(sample.colorArgb).uppercase().takeLast(6)}"
                        )
                    }
                }
            }

            ToolMode.SHAPE -> {
                val start = state.shapePreviewStart
                val end = state.shapePreviewEnd
                _uiState.update { it.copy(shapePreviewStart = null, shapePreviewEnd = null) }
                if (start != null && end != null && hypot(end.x - start.x, end.y - start.y) > 2f) {
                    commitShape(start, end)
                }
            }

            ToolMode.LASSO -> {
                if (activeLassoPoints.size >= 3) {
                    val path = Path().apply {
                        moveTo(activeLassoPoints.first().x, activeLassoPoints.first().y)
                        for (i in 1 until activeLassoPoints.size) {
                            lineTo(activeLassoPoints[i].x, activeLassoPoints[i].y)
                        }
                        close()
                    }
                    selectionPath = path
                    _uiState.update {
                        it.copy(
                            lassoScreenPoints = activeLassoPoints.toList(),
                            hasSelection = true,
                            toastMessage = "Selection active — paint or Transform inside"
                        )
                    }
                } else {
                    clearSelection()
                }
            }

            else -> Unit
        }
    }

    fun cancelActiveGestureStroke() {
        if (strokeEngine.isStrokeActive()) {
            strokeEngine.cancelStroke()
            _uiState.update {
                it.copy(
                    canvasRevision = it.canvasRevision + 1L,
                    activeStrokePressure = null,
                    isStylusInput = false
                )
            }
        }
        _uiState.update {
            it.copy(
                shapePreviewStart = null,
                shapePreviewEnd = null,
                eyedropperSample = null
            )
        }
    }

    private fun sampleColorAt(canvasX: Float, canvasY: Float) {
        val proj = currentProject ?: return
        val px = canvasX.roundToInt().coerceIn(0, proj.width - 1)
        val py = canvasY.roundToInt().coerceIn(0, proj.height - 1)

        // Composite pixel at (px, py) across visible layers + background
        val flat1x1 = compositor.flattenToBitmap(
            mutableLayers,
            proj.width,
            proj.height,
            proj.backgroundColor,
            includeBackground = true
        )
        val sampled = flat1x1.getPixel(px, py)
        flat1x1.recycle()

        _uiState.update {
            it.copy(
                eyedropperSample = EyedropperSample(px.toFloat(), py.toFloat(), sampled)
            )
        }
    }

    private fun executeFloodFill(layer: CanvasLayer, x: Int, y: Int) {
        val state = _uiState.value
        val proj = currentProject ?: return
        viewModelScope.launch {
            val beforePng = withContext(Dispatchers.Default) {
                UndoManager.compressBitmapToPng(layer.bitmap)
            }
            val sampleBmp = if (state.fillSampleAllLayers && mutableLayers.size > 1) {
                withContext(Dispatchers.Default) {
                    compositor.flattenToBitmap(
                        mutableLayers,
                        proj.width,
                        proj.height,
                        Color.TRANSPARENT,
                        includeBackground = false
                    )
                }
            } else null

            val changed = withContext(Dispatchers.Default) {
                FloodFillEngine.floodFill(
                    targetBitmap = layer.bitmap,
                    sampleBitmap = sampleBmp,
                    startX = x,
                    startY = y,
                    fillColor = state.activeColorArgb,
                    tolerance = state.fillTolerance,
                    expandPx = state.fillExpandPx,
                    alphaLock = layer.isAlphaLocked
                )
            }
            sampleBmp?.recycle()

            if (changed) {
                val afterPng = withContext(Dispatchers.Default) {
                    UndoManager.compressBitmapToPng(layer.bitmap)
                }
                undoManager.push(FullLayerPngAction(layer.id, beforePng, afterPng))
                captureTimelapseFrame()
                bumpRevision(autoSave = true)
            }
        }
    }

    private fun commitShape(start: Offset, end: Offset) {
        val layer = getEditableActiveLayer() ?: return
        val state = _uiState.value
        val beforePng = UndoManager.compressBitmapToPng(layer.bitmap)

        val canvas = Canvas(layer.bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = state.activeColorArgb
            strokeWidth = state.shapeStrokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            style = when (state.shapeKind) {
                ShapeKind.RECT_FILL, ShapeKind.OVAL_FILL -> Paint.Style.FILL
                else -> Paint.Style.STROKE
            }
            if (layer.isAlphaLocked) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        }

        val w = layer.bitmap.width
        val h = layer.bitmap.height
        val starts = SymmetryMath.expand(start.x, start.y, w, h, state.symmetryMode)
        val ends = SymmetryMath.expand(end.x, end.y, w, h, state.symmetryMode)

        canvas.save()
        if (selectionPath != null) canvas.clipPath(selectionPath!!)

        for (i in starts.indices) {
            val s = starts[i]
            val e = ends.getOrElse(i) { s }
            val rect = RectF(min(s.x, e.x), min(s.y, e.y), max(s.x, e.x), max(s.y, e.y))
            when (state.shapeKind) {
                ShapeKind.LINE -> canvas.drawLine(s.x, s.y, e.x, e.y, paint)
                ShapeKind.RECT_OUTLINE, ShapeKind.RECT_FILL -> canvas.drawRect(rect, paint)
                ShapeKind.OVAL_OUTLINE, ShapeKind.OVAL_FILL -> canvas.drawOval(rect, paint)
                ShapeKind.ARROW -> {
                    canvas.drawLine(s.x, s.y, e.x, e.y, paint)
                    val ang = atan2((e.y - s.y).toDouble(), (e.x - s.x).toDouble())
                    val headLen = max(24f, state.shapeStrokeWidth * 3.2f)
                    val a1 = ang + Math.toRadians(150.0)
                    val a2 = ang - Math.toRadians(150.0)
                    canvas.drawLine(
                        e.x, e.y,
                        (e.x + headLen * cos(a1)).toFloat(),
                        (e.y + headLen * sin(a1)).toFloat(),
                        paint
                    )
                    canvas.drawLine(
                        e.x, e.y,
                        (e.x + headLen * cos(a2)).toFloat(),
                        (e.y + headLen * sin(a2)).toFloat(),
                        paint
                    )
                }
            }
        }
        canvas.restore()

        val afterPng = UndoManager.compressBitmapToPng(layer.bitmap)
        undoManager.push(FullLayerPngAction(layer.id, beforePng, afterPng))
        captureTimelapseFrame()
        bumpRevision(autoSave = true)
    }

    // ---- Selection & Transform Session ----

    fun clearSelection() {
        selectionPath = null
        activeLassoPoints.clear()
        _uiState.update { it.copy(lassoScreenPoints = emptyList(), hasSelection = false) }
    }

    fun deleteSelectedPixels() {
        val path = selectionPath ?: return
        val layer = getEditableActiveLayer() ?: return
        val beforePng = UndoManager.compressBitmapToPng(layer.bitmap)
        val canvas = Canvas(layer.bitmap)
        canvas.save()
        canvas.clipPath(path)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.restore()
        val afterPng = UndoManager.compressBitmapToPng(layer.bitmap)
        undoManager.push(FullLayerPngAction(layer.id, beforePng, afterPng))
        captureTimelapseFrame()
        bumpRevision(autoSave = true)
    }

    fun beginTransformSession() {
        val layer = getEditableActiveLayer() ?: return
        val w = layer.bitmap.width
        val h = layer.bitmap.height
        val originalCopy = layer.bitmap.copy(Bitmap.Config.ARGB_8888, true)

        val clip = selectionPath
        if (clip != null) {
            val boundsF = RectF()
            clip.computeBounds(boundsF, true)
            val bounds = Rect(
                boundsF.left.toInt().coerceIn(0, w - 1),
                boundsF.top.toInt().coerceIn(0, h - 1),
                boundsF.right.toInt().coerceIn(1, w),
                boundsF.bottom.toInt().coerceIn(1, h)
            )
            if (bounds.width() > 2 && bounds.height() > 2) {
                val fullMasked = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val mc = Canvas(fullMasked)
                mc.clipPath(clip)
                mc.drawBitmap(layer.bitmap, 0f, 0f, null)
                val crop = Bitmap.createBitmap(fullMasked, bounds.left, bounds.top, bounds.width(), bounds.height())
                fullMasked.recycle()

                // Clear selected area from layer while transforming
                val baseWithout = layer.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                val bc = Canvas(baseWithout)
                bc.clipPath(clip)
                bc.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

                Canvas(layer.bitmap).apply {
                    drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    drawBitmap(baseWithout, 0f, 0f, null)
                }

                _uiState.update {
                    it.copy(
                        toolMode = ToolMode.TRANSFORM,
                        transformSession = TransformSession(
                            layerId = layer.id,
                            originalBitmap = originalCopy,
                            sourceCrop = crop,
                            cropBounds = bounds,
                            baseWithoutSelection = baseWithout
                        ),
                        canvasRevision = it.canvasRevision + 1L
                    )
                }
                return
            }
        }

        // Transform whole layer
        val crop = layer.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        layer.bitmap.eraseColor(Color.TRANSPARENT)
        _uiState.update {
            it.copy(
                toolMode = ToolMode.TRANSFORM,
                transformSession = TransformSession(
                    layerId = layer.id,
                    originalBitmap = originalCopy,
                    sourceCrop = crop,
                    cropBounds = Rect(0, 0, w, h),
                    baseWithoutSelection = null
                ),
                canvasRevision = it.canvasRevision + 1L
            )
        }
    }

    fun updateTransform(dx: Float, dy: Float, scaleFactor: Float, dRotDeg: Float) {
        _uiState.update { state ->
            val s = state.transformSession ?: return@update state
            state.copy(
                transformSession = s.copy(
                    translateX = s.translateX + dx,
                    translateY = s.translateY + dy,
                    scale = (s.scale * scaleFactor).coerceIn(0.1f, 8f),
                    rotationDeg = s.rotationDeg + dRotDeg
                )
            )
        }
    }

    fun flipTransformH() {
        _uiState.update { state ->
            val s = state.transformSession ?: return@update state
            state.copy(transformSession = s.copy(flipH = !s.flipH))
        }
    }

    fun flipTransformV() {
        _uiState.update { state ->
            val s = state.transformSession ?: return@update state
            state.copy(transformSession = s.copy(flipV = !s.flipV))
        }
    }

    fun resetTransform() {
        _uiState.update { state ->
            val s = state.transformSession ?: return@update state
            state.copy(
                transformSession = s.copy(
                    translateX = 0f,
                    translateY = 0f,
                    scale = 1f,
                    rotationDeg = 0f,
                    flipH = false,
                    flipV = false
                )
            )
        }
    }

    fun commitTransform() {
        val session = _uiState.value.transformSession ?: return
        val layer = mutableLayers.firstOrNull { it.id == session.layerId } ?: return
        val beforePng = UndoManager.compressBitmapToPng(session.originalBitmap)

        layer.bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(layer.bitmap)
        session.baseWithoutSelection?.let { canvas.drawBitmap(it, 0f, 0f, null) }

        val matrix = buildTransformMatrix(session)
        canvas.drawBitmap(session.sourceCrop, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        val afterPng = UndoManager.compressBitmapToPng(layer.bitmap)
        undoManager.push(FullLayerPngAction(layer.id, beforePng, afterPng))

        session.originalBitmap.recycle()
        session.sourceCrop.recycle()
        session.baseWithoutSelection?.recycle()

        captureTimelapseFrame()
        _uiState.update { it.copy(transformSession = null, toolMode = ToolMode.BRUSH) }
        bumpRevision(autoSave = true)
    }

    fun cancelTransform() {
        val session = _uiState.value.transformSession ?: return
        val layer = mutableLayers.firstOrNull { it.id == session.layerId }
        if (layer != null) {
            layer.bitmap.eraseColor(Color.TRANSPARENT)
            Canvas(layer.bitmap).drawBitmap(session.originalBitmap, 0f, 0f, null)
        }
        session.originalBitmap.recycle()
        session.sourceCrop.recycle()
        session.baseWithoutSelection?.recycle()
        _uiState.update { it.copy(transformSession = null, toolMode = ToolMode.BRUSH, canvasRevision = it.canvasRevision + 1L) }
    }

    fun buildTransformMatrix(session: TransformSession): Matrix {
        val cx = session.cropBounds.exactCenterX()
        val cy = session.cropBounds.exactCenterY()
        val halfW = session.sourceCrop.width * 0.5f
        val halfH = session.sourceCrop.height * 0.5f
        return Matrix().apply {
            postTranslate(-halfW, -halfH)
            postScale(
                session.scale * (if (session.flipH) -1f else 1f),
                session.scale * (if (session.flipV) -1f else 1f)
            )
            postRotate(session.rotationDeg)
            postTranslate(cx + session.translateX, cy + session.translateY)
        }
    }

    // ---- Text Tool ----

    fun openTextToolAt(canvasX: Float, canvasY: Float) {
        val proj = currentProject ?: return
        _uiState.update {
            it.copy(
                textStamp = TextStampState(
                    text = "TAPE // 01",
                    fontIndex = 0,
                    fontSizePx = (min(proj.width, proj.height) * 0.08f).coerceIn(32f, 180f),
                    canvasX = canvasX.coerceIn(0f, proj.width.toFloat()),
                    canvasY = canvasY.coerceIn(0f, proj.height.toFloat())
                )
            )
        }
    }

    fun updateTextStamp(updater: (TextStampState) -> TextStampState) {
        _uiState.update { state ->
            val current = state.textStamp ?: TextStampState()
            state.copy(textStamp = updater(current))
        }
    }

    fun dismissTextStamp() {
        _uiState.update { it.copy(textStamp = null) }
    }

    fun commitTextStamp() {
        val stamp = _uiState.value.textStamp ?: return
        val layer = getEditableActiveLayer() ?: return
        if (stamp.text.isBlank()) {
            _uiState.update { it.copy(textStamp = null) }
            return
        }

        val beforePng = UndoManager.compressBitmapToPng(layer.bitmap)
        val typeface = resolveStampTypeface(stamp.fontIndex, stamp.isBold, stamp.isItalic)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = _uiState.value.activeColorArgb
            textSize = stamp.fontSizePx
            this.typeface = typeface
            textAlign = Paint.Align.CENTER
            if (layer.isAlphaLocked) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        }

        val canvas = Canvas(layer.bitmap)
        val lines = stamp.text.split("\n")
        val lineHeight = paint.fontSpacing
        val startY = stamp.canvasY - ((lines.size - 1) * lineHeight * 0.5f)
        lines.forEachIndexed { i, line ->
            canvas.drawText(line, stamp.canvasX, startY + i * lineHeight, paint)
        }

        val afterPng = UndoManager.compressBitmapToPng(layer.bitmap)
        undoManager.push(FullLayerPngAction(layer.id, beforePng, afterPng))
        captureTimelapseFrame()
        _uiState.update { it.copy(textStamp = null, toolMode = ToolMode.BRUSH) }
        bumpRevision(autoSave = true)
    }

    private fun resolveStampTypeface(fontIndex: Int, bold: Boolean, italic: Boolean): Typeface {
        val base = when (fontIndex) {
            0 -> ResourcesCompat.getFont(appContext, R.font.chakra_petch) ?: Typeface.DEFAULT_BOLD
            1 -> ResourcesCompat.getFont(appContext, R.font.space_grotesk) ?: Typeface.SANS_SERIF
            2 -> ResourcesCompat.getFont(appContext, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
            3 -> Typeface.SERIF
            else -> Typeface.SANS_SERIF
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, style)
    }

    // ---- Signal FX Filters ----

    fun getActiveLayerBitmapCopy(): Bitmap? {
        val layer = mutableLayers.getOrNull(_uiState.value.activeLayerIndex) ?: return null
        return layer.bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun applyFilteredBitmapToActiveLayer(filtered: Bitmap) {
        val layer = getEditableActiveLayer() ?: return
        val beforePng = UndoManager.compressBitmapToPng(layer.bitmap)
        layer.bitmap.eraseColor(Color.TRANSPARENT)
        Canvas(layer.bitmap).drawBitmap(filtered, 0f, 0f, null)
        val afterPng = UndoManager.compressBitmapToPng(layer.bitmap)
        undoManager.push(FullLayerPngAction(layer.id, beforePng, afterPng))
        captureTimelapseFrame()
        bumpRevision(autoSave = true)
    }

    // ---- Tool, Brush, Color, Symmetry, Guide Setters ----

    fun setToolMode(mode: ToolMode) {
        if (_uiState.value.transformSession != null && mode != ToolMode.TRANSFORM) {
            commitTransform()
        }
        if (mode == ToolMode.TRANSFORM) {
            beginTransformSession()
            return
        }
        if (mode == ToolMode.TEXT) {
            val proj = currentProject
            _uiState.update { it.copy(toolMode = mode) }
            if (proj != null) openTextToolAt(proj.width * 0.5f, proj.height * 0.5f)
            return
        }
        _uiState.update { it.copy(toolMode = mode) }
    }

    fun selectBrushType(type: BrushType) {
        val cfg = brushConfigs[type] ?: type.toDefaultConfig()
        _uiState.update { it.copy(toolMode = ToolMode.BRUSH, brushConfig = cfg) }
    }

    fun updateBrushConfig(updater: (BrushConfig) -> BrushConfig) {
        _uiState.update { state ->
            val updated = updater(state.brushConfig)
            brushConfigs[updated.type] = updated
            state.copy(brushConfig = updated)
        }
    }

    fun updateActiveSize(size: Float) {
        val clamped = size.coerceIn(1f, 220f)
        if (_uiState.value.toolMode == ToolMode.ERASER) {
            _uiState.update { it.copy(eraserSize = clamped) }
        } else {
            updateBrushConfig { it.copy(size = clamped) }
        }
    }

    fun updateActiveOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0.02f, 1.0f)
        if (_uiState.value.toolMode == ToolMode.ERASER) {
            _uiState.update { it.copy(eraserOpacity = clamped) }
        } else {
            updateBrushConfig { it.copy(opacity = clamped) }
        }
    }

    fun setShapeKind(kind: ShapeKind) = _uiState.update { it.copy(shapeKind = kind) }
    fun setShapeStrokeWidth(w: Float) = _uiState.update { it.copy(shapeStrokeWidth = w.coerceIn(1f, 80f)) }
    fun setFillTolerance(tol: Int) = _uiState.update { it.copy(fillTolerance = tol.coerceIn(0, 100)) }
    fun setFillExpand(px: Int) = _uiState.update { it.copy(fillExpandPx = px.coerceIn(0, 2)) }
    fun setFillSampleAll(sampleAll: Boolean) = _uiState.update { it.copy(fillSampleAllLayers = sampleAll) }

    fun setSymmetryMode(mode: SymmetryMode) = _uiState.update { it.copy(symmetryMode = mode) }
    fun setGuideMode(mode: GuideMode) = _uiState.update { it.copy(guideMode = mode) }
    fun toggleFlipViewH() = _uiState.update { it.copy(isViewFlippedH = !it.isViewFlippedH) }
    fun toggleFullscreen() = _uiState.update { it.copy(isFullscreen = !it.isFullscreen) }

    fun setColorFromHsv(hue: Float, sat: Float, value: Float, recordRecent: Boolean = false) {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val argb = Color.HSVToColor(floatArrayOf(h, s, v))
        _uiState.update { state ->
            val recents = if (recordRecent) {
                (listOf(argb) + state.recentColors.filter { it != argb }).take(14)
            } else {
                state.recentColors
            }
            state.copy(
                activeHue = h,
                activeSat = s,
                activeVal = v,
                activeColorArgb = argb,
                recentColors = recents
            )
        }
    }

    fun setColorFromArgb(argb: Int, recordRecent: Boolean = true) {
        val opaque = argb or (0xFF shl 24)
        val hsv = FloatArray(3)
        Color.colorToHSV(opaque, hsv)
        _uiState.update { state ->
            val recents = if (recordRecent) {
                (listOf(opaque) + state.recentColors.filter { it != opaque }).take(14)
            } else {
                state.recentColors
            }
            state.copy(
                activeHue = hsv[0],
                activeSat = hsv[1],
                activeVal = hsv[2],
                activeColorArgb = opaque,
                recentColors = recents
            )
        }
    }

    fun addCurrentColorToSwatches() {
        val c = _uiState.value.activeColorArgb
        _uiState.update { state ->
            val updated = (listOf(c) + state.customSwatches.filter { it != c }).take(18)
            state.copy(customSwatches = updated, toastMessage = "Swatch saved to rack")
        }
    }

    // ---- Layer Stack Operations ----

    fun selectLayer(index: Int) {
        if (index !in mutableLayers.indices) return
        rebuildLayerCaches(index)
        _uiState.update {
            it.copy(
                activeLayerIndex = index,
                canvasRevision = it.canvasRevision + 1L
            )
        }
    }

    fun addNewLayer() {
        val proj = currentProject ?: return
        if (mutableLayers.size >= 24) {
            showToast("Max 24 layers reached")
            return
        }
        val beforeSnaps = UndoManager.snapshotLayers(mutableLayers)
        val beforeIdx = _uiState.value.activeLayerIndex

        val insertAt = (_uiState.value.activeLayerIndex + 1).coerceIn(0, mutableLayers.size)
        val newLayer = CanvasLayer(
            id = nextLayerLocalId++,
            name = "Layer ${mutableLayers.size + 1}",
            bitmap = Bitmap.createBitmap(proj.width, proj.height, Bitmap.Config.ARGB_8888)
        )
        mutableLayers.add(insertAt, newLayer)

        val afterSnaps = UndoManager.snapshotLayers(mutableLayers)
        undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, insertAt))

        rebuildLayerCaches(insertAt)
        _uiState.update { it.copy(activeLayerIndex = insertAt) }
        bumpRevision(autoSave = true)
    }

    fun importImageAsLayer(uri: Uri) {
        val proj = currentProject ?: return
        if (mutableLayers.size >= 24) {
            showToast("Max 24 layers reached")
            return
        }
        viewModelScope.launch {
            val decoded = repository.decodeBitmapFromUri(uri, maxDim = max(proj.width, proj.height))
            if (decoded == null) {
                showToast("Could not decode photo")
                return@launch
            }
            val beforeSnaps = withContext(Dispatchers.Default) { UndoManager.snapshotLayers(mutableLayers) }
            val beforeIdx = _uiState.value.activeLayerIndex

            val layerBmp = Bitmap.createBitmap(proj.width, proj.height, Bitmap.Config.ARGB_8888)
            val scale = min(proj.width.toFloat() / decoded.width, proj.height.toFloat() / decoded.height)
            val dw = (decoded.width * scale).roundToInt().coerceAtLeast(1)
            val dh = (decoded.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(decoded, dw, dh, true)
            Canvas(layerBmp).drawBitmap(scaled, (proj.width - dw) * 0.5f, (proj.height - dh) * 0.5f, null)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()

            val insertAt = (_uiState.value.activeLayerIndex + 1).coerceIn(0, mutableLayers.size)
            mutableLayers.add(
                insertAt,
                CanvasLayer(
                    id = nextLayerLocalId++,
                    name = "Photo Layer",
                    bitmap = layerBmp
                )
            )
            val afterSnaps = withContext(Dispatchers.Default) { UndoManager.snapshotLayers(mutableLayers) }
            undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, insertAt))
            captureTimelapseFrame()
            rebuildLayerCaches(insertAt)
            _uiState.update { it.copy(activeLayerIndex = insertAt, toastMessage = "Photo imported to layer") }
            bumpRevision(autoSave = true)
        }
    }

    fun duplicateLayer(index: Int) {
        val proj = currentProject ?: return
        if (index !in mutableLayers.indices || mutableLayers.size >= 24) return
        val beforeSnaps = UndoManager.snapshotLayers(mutableLayers)
        val beforeIdx = _uiState.value.activeLayerIndex

        val src = mutableLayers[index]
        val copyBmp = src.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val newLayer = src.copy(
            id = nextLayerLocalId++,
            name = "${src.name} Copy",
            bitmap = copyBmp
        )
        mutableLayers.add(index + 1, newLayer)

        val afterSnaps = UndoManager.snapshotLayers(mutableLayers)
        undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, index + 1))
        rebuildLayerCaches(index + 1)
        _uiState.update { it.copy(activeLayerIndex = index + 1) }
        bumpRevision(autoSave = true)
    }

    fun deleteLayer(index: Int) {
        if (mutableLayers.size <= 1 || index !in mutableLayers.indices) {
            showToast("At least 1 layer is required")
            return
        }
        val beforeSnaps = UndoManager.snapshotLayers(mutableLayers)
        val beforeIdx = _uiState.value.activeLayerIndex

        val removed = mutableLayers.removeAt(index)
        removed.bitmap.recycle()
        val newActive = index.coerceIn(0, mutableLayers.lastIndex)

        val afterSnaps = UndoManager.snapshotLayers(mutableLayers)
        undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, newActive))
        rebuildLayerCaches(newActive)
        _uiState.update { it.copy(activeLayerIndex = newActive) }
        bumpRevision(autoSave = true)
    }

    fun clearLayer(index: Int) {
        val layer = mutableLayers.getOrNull(index) ?: return
        if (layer.isLocked) {
            showToast("Layer is locked")
            return
        }
        val beforePng = UndoManager.compressBitmapToPng(layer.bitmap)
        layer.bitmap.eraseColor(Color.TRANSPARENT)
        val afterPng = UndoManager.compressBitmapToPng(layer.bitmap)
        undoManager.push(FullLayerPngAction(layer.id, beforePng, afterPng))
        captureTimelapseFrame()
        bumpRevision(autoSave = true)
    }

    fun moveLayerUp(index: Int) {
        if (index !in 0 until mutableLayers.lastIndex) return
        val beforeSnaps = UndoManager.snapshotLayers(mutableLayers)
        val beforeIdx = _uiState.value.activeLayerIndex
        val item = mutableLayers.removeAt(index)
        mutableLayers.add(index + 1, item)
        val newActive = index + 1
        val afterSnaps = UndoManager.snapshotLayers(mutableLayers)
        undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, newActive))
        rebuildLayerCaches(newActive)
        _uiState.update { it.copy(activeLayerIndex = newActive) }
        bumpRevision(autoSave = true)
    }

    fun moveLayerDown(index: Int) {
        if (index !in 1..mutableLayers.lastIndex) return
        val beforeSnaps = UndoManager.snapshotLayers(mutableLayers)
        val beforeIdx = _uiState.value.activeLayerIndex
        val item = mutableLayers.removeAt(index)
        mutableLayers.add(index - 1, item)
        val newActive = index - 1
        val afterSnaps = UndoManager.snapshotLayers(mutableLayers)
        undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, newActive))
        rebuildLayerCaches(newActive)
        _uiState.update { it.copy(activeLayerIndex = newActive) }
        bumpRevision(autoSave = true)
    }

    fun mergeLayerDown(index: Int) {
        val proj = currentProject ?: return
        if (index !in 1..mutableLayers.lastIndex) return
        val top = mutableLayers[index]
        val bottom = mutableLayers[index - 1]
        if (bottom.isLocked) {
            showToast("Target layer below is locked")
            return
        }

        val beforeSnaps = UndoManager.snapshotLayers(mutableLayers)
        val beforeIdx = _uiState.value.activeLayerIndex

        val mergedBmp = Bitmap.createBitmap(proj.width, proj.height, Bitmap.Config.ARGB_8888)
        compositor.compositeRange(
            listOf(bottom.copy(isClipped = false), top.copy(isClipped = false)),
            0,
            1,
            Canvas(mergedBmp),
            proj.width,
            proj.height
        )
        bottom.bitmap.eraseColor(Color.TRANSPARENT)
        Canvas(bottom.bitmap).drawBitmap(mergedBmp, 0f, 0f, null)
        mergedBmp.recycle()

        mutableLayers[index - 1] = bottom.copy(opacity = 1.0f, blendMode = LayerBlendMode.NORMAL)
        mutableLayers.removeAt(index).bitmap.recycle()

        val newActive = index - 1
        val afterSnaps = UndoManager.snapshotLayers(mutableLayers)
        undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, newActive))
        rebuildLayerCaches(newActive)
        _uiState.update { it.copy(activeLayerIndex = newActive, toastMessage = "Merged down") }
        bumpRevision(autoSave = true)
    }

    fun flattenAllLayers() {
        val proj = currentProject ?: return
        if (mutableLayers.size <= 1) return
        val beforeSnaps = UndoManager.snapshotLayers(mutableLayers)
        val beforeIdx = _uiState.value.activeLayerIndex

        val flat = compositor.flattenToBitmap(
            mutableLayers,
            proj.width,
            proj.height,
            Color.TRANSPARENT,
            includeBackground = false
        )
        mutableLayers.forEach { it.bitmap.recycle() }
        mutableLayers.clear()
        mutableLayers.add(
            CanvasLayer(
                id = nextLayerLocalId++,
                name = "Merged Master",
                bitmap = flat
            )
        )
        val afterSnaps = UndoManager.snapshotLayers(mutableLayers)
        undoManager.push(LayerStackAction(beforeSnaps, beforeIdx, afterSnaps, 0))
        rebuildLayerCaches(0)
        _uiState.update { it.copy(activeLayerIndex = 0, toastMessage = "All layers flattened") }
        bumpRevision(autoSave = true)
    }

    fun updateLayerProps(index: Int, updater: (CanvasLayer) -> CanvasLayer) {
        val layer = mutableLayers.getOrNull(index) ?: return
        mutableLayers[index] = updater(layer)
        rebuildLayerCaches(_uiState.value.activeLayerIndex)
        bumpRevision(autoSave = true)
    }

    fun setBackgroundColor(colorArgb: Int) {
        currentProject = currentProject?.copy(backgroundColor = colorArgb)
        _uiState.update { it.copy(backgroundColor = colorArgb, canvasRevision = it.canvasRevision + 1L) }
        scheduleAutoSave()
    }

    // ---- Undo / Redo ----

    fun undo() {
        val proj = currentProject ?: return
        val newIdx = undoManager.undo(mutableLayers, proj.width, proj.height) ?: return
        val safeIdx = newIdx.coerceIn(0, mutableLayers.lastIndex.coerceAtLeast(0))
        rebuildLayerCaches(safeIdx)
        _uiState.update { it.copy(activeLayerIndex = safeIdx) }
        bumpRevision(autoSave = true)
    }

    fun redo() {
        val proj = currentProject ?: return
        val newIdx = undoManager.redo(mutableLayers, proj.width, proj.height) ?: return
        val safeIdx = newIdx.coerceIn(0, mutableLayers.lastIndex.coerceAtLeast(0))
        rebuildLayerCaches(safeIdx)
        _uiState.update { it.copy(activeLayerIndex = safeIdx) }
        bumpRevision(autoSave = true)
    }

    // ---- Time-Lapse Capture ----

    private fun captureTimelapseFrame() {
        val proj = currentProject ?: return
        val thumb = compositor.createThumbnail(
            mutableLayers,
            proj.width,
            proj.height,
            proj.backgroundColor,
            maxDimension = 360
        )
        timelapseFrames.add(thumb)
        if (timelapseFrames.size > 120) {
            // Thin older frames by removing an odd index so start->end progression remains smooth
            val removeIdx = 1
            val removed = timelapseFrames.removeAt(removeIdx)
            removed.recycle()
        }
    }

    // ---- Persistence & Export ----

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(1200)
            saveNowInternal()
        }
    }

    fun saveNow(onDone: (() -> Unit)? = null) {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            saveNowInternal()
            onDone?.invoke()
        }
    }

    private suspend fun saveNowInternal() {
        val proj = currentProject ?: return
        val snapshotLayers = mutableLayers.map { layer ->
            layer.copy(bitmap = layer.bitmap.copy(Bitmap.Config.ARGB_8888, false))
        }
        val thumb = withContext(Dispatchers.Default) {
            compositor.createThumbnail(snapshotLayers, proj.width, proj.height, proj.backgroundColor)
        }
        repository.saveProjectState(proj, snapshotLayers, thumb)
        snapshotLayers.forEach { it.bitmap.recycle() }
        thumb.recycle()
    }

    fun buildExportBitmap(includeBackground: Boolean): Bitmap? {
        val proj = currentProject ?: return null
        return compositor.flattenToBitmap(
            mutableLayers,
            proj.width,
            proj.height,
            proj.backgroundColor,
            includeBackground = includeBackground
        )
    }

    fun exportToGallery(format: ExportFormat, onRequiresSafFallback: (Bitmap, ExportFormat) -> Unit) {
        val proj = currentProject ?: return
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                buildExportBitmap(includeBackground = format != ExportFormat.PNG_TRANSPARENT)
            } ?: return@launch
            val uri = repository.exportToGallery(bmp, proj.title, format)
            if (uri != null) {
                bmp.recycle()
                showToast("Saved to Pictures/CassetteInk")
            } else {
                onRequiresSafFallback(bmp, format)
            }
        }
    }

    fun completeSafExport(uri: Uri, bitmap: Bitmap, format: ExportFormat) {
        viewModelScope.launch {
            val ok = repository.writeBitmapToUri(uri, bitmap, format)
            bitmap.recycle()
            showToast(if (ok) "Artwork exported" else "Export failed")
        }
    }

    fun createShareUri(format: ExportFormat, onReady: (Uri, String) -> Unit) {
        val proj = currentProject ?: return
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                buildExportBitmap(includeBackground = format != ExportFormat.PNG_TRANSPARENT)
            } ?: return@launch
            val uri = repository.createShareUri(bmp, proj.title, format)
            bmp.recycle()
            if (uri != null) {
                onReady(uri, format.mimeType)
            } else {
                showToast("Failed to prepare share image")
            }
        }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun releaseProjectResources() {
        autoSaveJob?.cancel()
        undoManager.clear()
        mutableLayers.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
        mutableLayers.clear()
        belowCacheBitmap?.recycle()
        belowCacheBitmap = null
        aboveCacheBitmap?.recycle()
        aboveCacheBitmap = null
        timelapseFrames.forEach { if (!it.isRecycled) it.recycle() }
        timelapseFrames.clear()
        selectionPath = null
        activeLassoPoints.clear()
    }

    override fun onCleared() {
        super.onCleared()
        releaseProjectResources()
        compositor.release()
    }
}
