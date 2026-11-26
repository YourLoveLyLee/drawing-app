package com.example.ui.studio

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.ShapeLine
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExportFormat
import com.example.engine.GuideMode
import com.example.engine.ShapeKind
import com.example.engine.SymmetryMode
import com.example.engine.ToolMode
import com.example.ui.components.CassetteChip
import com.example.ui.components.CassettePanel
import com.example.ui.theme.CassetteDeck
import com.example.ui.theme.CassetteElevated
import com.example.ui.theme.CassetteModule
import com.example.ui.theme.CassetteSlate
import com.example.ui.theme.CassetteVoid
import com.example.ui.theme.ChalkWhite
import com.example.ui.theme.CrtCyan
import com.example.ui.theme.DangerRed
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SilverText
import com.example.ui.theme.TechBorder
import com.example.ui.theme.TechBorderBright
import com.example.ui.theme.VoltLime
import com.example.viewmodel.StudioUiState
import com.example.viewmodel.StudioViewModel
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

private enum class ActivePopover {
    NONE, BRUSH_STUDIO, LAYERS, CHROMA, SYMMETRY_GUIDE
}

@Composable
fun StudioScreen(
    projectId: Long,
    viewModel: StudioViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var activePopover by remember { mutableStateOf(ActivePopover.NONE) }
    var showFxDialog by remember { mutableStateOf(false) }
    var fxSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showReplayDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }

    // Viewport transform state
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomScale by remember { mutableFloatStateOf(0.8f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }
    var hasInitializedFit by remember(projectId) { mutableStateOf(false) }

    // Pending SAF export fallback
    var pendingSafBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingSafFormat by remember { mutableStateOf(ExportFormat.PNG_SOLID) }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/*")
    ) { uri ->
        val bmp = pendingSafBitmap
        if (uri != null && bmp != null) {
            viewModel.completeSafExport(uri, bmp, pendingSafFormat)
        } else {
            bmp?.recycle()
        }
        pendingSafBitmap = null
    }

    val photoLayerPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importImageAsLayer(uri)
        }
    }

    LaunchedEffect(projectId) {
        viewModel.loadProject(projectId)
    }

    fun resetFitToScreen() {
        if (containerSize.width > 0 && containerSize.height > 0 && uiState.canvasWidth > 0 && uiState.canvasHeight > 0) {
            val fitW = (containerSize.width * 0.86f) / uiState.canvasWidth
            val fitH = (containerSize.height * 0.76f) / uiState.canvasHeight
            zoomScale = min(fitW, fitH).coerceIn(0.2f, 4f)
            panX = 0f
            panY = 0f
            rotationDeg = 0f
        }
    }

    LaunchedEffect(uiState.isLoading, containerSize) {
        if (!uiState.isLoading && !hasInitializedFit && containerSize.width > 0) {
            resetFitToScreen()
            hasInitializedFit = true
        }
    }

    // Auto-dismiss toast notifications
    LaunchedEffect(uiState.toastMessage) {
        if (uiState.toastMessage != null) {
            delay(2000)
            viewModel.clearToast()
        }
    }

    // Auto-save when app pauses
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.saveNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when {
            activePopover != ActivePopover.NONE -> activePopover = ActivePopover.NONE
            uiState.transformSession != null -> viewModel.cancelTransform()
            uiState.textStamp != null -> viewModel.dismissTextStamp()
            uiState.isFullscreen -> viewModel.toggleFullscreen()
            else -> viewModel.saveNow { onNavigateBack() }
        }
    }

    val activeSize = if (uiState.toolMode == ToolMode.ERASER) uiState.eraserSize else uiState.brushConfig.size
    val activeOpacity = if (uiState.toolMode == ToolMode.ERASER) uiState.eraserOpacity else uiState.brushConfig.opacity
    var isDraggingSlider by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CassetteVoid)
            .onSizeChanged { containerSize = it }
    ) {
        if (uiState.isLoading) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(color = VoltLime, strokeWidth = 2.5.dp)
                Text("Opening canvas...", style = MaterialTheme.typography.bodyMedium, color = SilverText)
            }
            return@Box
        }

        // 1. Full-bleed Multi-touch Drawing Canvas
        CanvasViewport(
            viewModel = viewModel,
            uiState = uiState,
            zoomScale = zoomScale,
            panX = panX,
            panY = panY,
            rotationDeg = rotationDeg,
            onViewportTransform = { z, px, py, rot ->
                zoomScale = z
                panX = px
                panY = py
                rotationDeg = rot
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Procreate-Minimal Split Top Pills
        AnimatedVisibility(
            visible = !uiState.isFullscreen,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Top-Left Utility Pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CassetteDeck.copy(alpha = 0.78f),
                    border = BorderStroke(0.5.dp, TechBorder),
                    shadowElevation = 6.dp,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TopIconBtn(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Gallery",
                            tint = ChalkWhite,
                            onClick = { viewModel.saveNow { onNavigateBack() } },
                            modifier = Modifier.testTag("back_to_deck_button")
                        )

                        // Quiet zoom reset chip
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = { resetFitToScreen() })
                                .padding(horizontal = 7.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${(zoomScale * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = SilverText
                            )
                        }

                        TopIconBtn(
                            icon = Icons.Default.GridOn,
                            contentDescription = "Guides and symmetry",
                            tint = if (activePopover == ActivePopover.SYMMETRY_GUIDE ||
                                uiState.symmetryMode != SymmetryMode.NONE ||
                                uiState.guideMode != GuideMode.NONE
                            ) VoltLime else SilverText,
                            onClick = {
                                activePopover = if (activePopover == ActivePopover.SYMMETRY_GUIDE) {
                                    ActivePopover.NONE
                                } else ActivePopover.SYMMETRY_GUIDE
                            }
                        )

                        TopIconBtn(
                            icon = Icons.Default.Flip,
                            contentDescription = "Flip canvas view",
                            tint = if (uiState.isViewFlippedH) VoltLime else SilverText,
                            onClick = { viewModel.toggleFlipViewH() }
                        )

                        TopIconBtn(
                            icon = Icons.Default.AutoFixHigh,
                            contentDescription = "Adjustments",
                            tint = SilverText,
                            onClick = {
                                fxSourceBitmap = viewModel.getActiveLayerBitmapCopy()
                                if (fxSourceBitmap != null) showFxDialog = true
                            }
                        )

                        TopIconBtn(
                            icon = Icons.Default.PlayCircleOutline,
                            contentDescription = "Time-lapse replay",
                            tint = SilverText,
                            onClick = { showReplayDialog = true }
                        )

                        TopIconBtn(
                            icon = Icons.Default.SaveAlt,
                            contentDescription = "Export artwork",
                            tint = ChalkWhite,
                            onClick = { showExportDialog = true }
                        )

                        TopIconBtn(
                            icon = Icons.Default.Fullscreen,
                            contentDescription = "Hide UI",
                            tint = SilverText,
                            onClick = {
                                activePopover = ActivePopover.NONE
                                viewModel.toggleFullscreen()
                            }
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Top-Right Procreate Paint Cluster (Brush, Tune, Smudge, Eraser, Layers, Color Disk)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CassetteDeck.copy(alpha = 0.78f),
                    border = BorderStroke(0.5.dp, TechBorder),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TopIconBtn(
                            icon = Icons.Default.Brush,
                            contentDescription = "Brush",
                            tint = if (uiState.toolMode == ToolMode.BRUSH) VoltLime else SilverText,
                            selected = uiState.toolMode == ToolMode.BRUSH,
                            onClick = {
                                if (uiState.toolMode == ToolMode.BRUSH) {
                                    activePopover = if (activePopover == ActivePopover.BRUSH_STUDIO) {
                                        ActivePopover.NONE
                                    } else ActivePopover.BRUSH_STUDIO
                                } else {
                                    if (activePopover == ActivePopover.BRUSH_STUDIO) activePopover = ActivePopover.NONE
                                    viewModel.setToolMode(ToolMode.BRUSH)
                                }
                            },
                            modifier = Modifier.testTag("tool_brush")
                        )

                        TopIconBtn(
                            icon = Icons.Default.Tune,
                            contentDescription = "Brush studio",
                            tint = if (activePopover == ActivePopover.BRUSH_STUDIO) VoltLime else SilverText,
                            selected = activePopover == ActivePopover.BRUSH_STUDIO,
                            onClick = {
                                viewModel.setToolMode(ToolMode.BRUSH)
                                activePopover = if (activePopover == ActivePopover.BRUSH_STUDIO) {
                                    ActivePopover.NONE
                                } else ActivePopover.BRUSH_STUDIO
                            },
                            modifier = Modifier.testTag("open_brush_studio_button")
                        )

                        TopIconBtn(
                            icon = Icons.Default.WaterDrop,
                            contentDescription = "Smudge",
                            tint = if (uiState.toolMode == ToolMode.SMUDGE) VoltLime else SilverText,
                            selected = uiState.toolMode == ToolMode.SMUDGE,
                            onClick = {
                                activePopover = ActivePopover.NONE
                                viewModel.setToolMode(ToolMode.SMUDGE)
                            },
                            modifier = Modifier.testTag("tool_smudge")
                        )

                        TopIconBtn(
                            icon = Icons.Default.CleaningServices,
                            contentDescription = "Eraser",
                            tint = if (uiState.toolMode == ToolMode.ERASER) VoltLime else SilverText,
                            selected = uiState.toolMode == ToolMode.ERASER,
                            onClick = {
                                activePopover = ActivePopover.NONE
                                viewModel.setToolMode(ToolMode.ERASER)
                            },
                            modifier = Modifier.testTag("tool_eraser")
                        )

                        // Layers icon + compact count
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (activePopover == ActivePopover.LAYERS) VoltLime.copy(alpha = 0.18f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    activePopover = if (activePopover == ActivePopover.LAYERS) {
                                        ActivePopover.NONE
                                    } else ActivePopover.LAYERS
                                }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier.testTag("layers_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Default.Layers,
                                    contentDescription = "Layers",
                                    tint = if (activePopover == ActivePopover.LAYERS) VoltLime else ChalkWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${uiState.layers.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = if (activePopover == ActivePopover.LAYERS) VoltLime else SilverText
                                )
                            }
                        }

                        Spacer(Modifier.width(2.dp))

                        // Active Color Disk
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(uiState.activeColorArgb))
                                .border(
                                    width = if (activePopover == ActivePopover.CHROMA) 2.dp else 1.dp,
                                    color = if (activePopover == ActivePopover.CHROMA) VoltLime else ChalkWhite.copy(alpha = 0.85f),
                                    shape = CircleShape
                                )
                                .clickable {
                                    activePopover = if (activePopover == ActivePopover.CHROMA) {
                                        ActivePopover.NONE
                                    } else ActivePopover.CHROMA
                                }
                                .testTag("color_disk_button")
                        )
                    }
                }
            }
        }

        // Whisper-subtle Live Pressure Readout during active stroke
        uiState.activeStrokePressure?.let { p ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CassetteDeck.copy(alpha = 0.72f),
                border = BorderStroke(0.5.dp, TechBorder),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = if (uiState.isFullscreen) 16.dp else 58.dp, end = 12.dp)
                    .testTag("pressure_telemetry_badge")
            ) {
                Text(
                    text = "${if (uiState.isStylusInput) "Pen" else "Touch"} ${(p * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = SilverText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Fullscreen Zen exit pill
        if (uiState.isFullscreen) {
            Surface(
                onClick = { viewModel.toggleFullscreen() },
                shape = RoundedCornerShape(12.dp),
                color = CassetteDeck.copy(alpha = 0.78f),
                border = BorderStroke(0.5.dp, TechBorder),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.FullscreenExit, "Show interface", tint = ChalkWhite, modifier = Modifier.size(16.dp))
                    Text("Show UI", style = MaterialTheme.typography.labelSmall, color = ChalkWhite)
                }
            }
        }

        // 3. Procreate-Style Slim Left Sidebar (Size, Eyedropper, Opacity, Undo, Redo)
        AnimatedVisibility(
            visible = !uiState.isFullscreen && activePopover == ActivePopover.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp)
        ) {
            LeftQuickSliders(
                size = activeSize,
                opacity = activeOpacity,
                canUndo = uiState.canUndo,
                canRedo = uiState.canRedo,
                isEyedropperActive = uiState.toolMode == ToolMode.EYEDROPPER,
                onSizeChange = { viewModel.updateActiveSize(it) },
                onOpacityChange = { viewModel.updateActiveOpacity(it) },
                onDragStateChange = { isDraggingSlider = it },
                onEyedropperClick = {
                    viewModel.setToolMode(
                        if (uiState.toolMode == ToolMode.EYEDROPPER) ToolMode.BRUSH else ToolMode.EYEDROPPER
                    )
                },
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() }
            )
        }

        // Clean Live Brush Size & Opacity Preview Bubble while dragging Left Slider
        if (isDraggingSlider) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = CassetteDeck.copy(alpha = 0.90f),
                border = BorderStroke(0.5.dp, TechBorder),
                shadowElevation = 10.dp,
                modifier = Modifier.align(Alignment.Center)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val previewDiameter = (activeSize * zoomScale).coerceIn(6f, 140f)
                    Canvas(modifier = Modifier.size(80.dp)) {
                        drawCircle(
                            color = Color(uiState.activeColorArgb).copy(alpha = activeOpacity),
                            radius = (previewDiameter * 0.5f).coerceAtMost(size.minDimension * 0.48f)
                        )
                        drawCircle(
                            color = ChalkWhite.copy(alpha = 0.7f),
                            radius = (previewDiameter * 0.5f).coerceAtMost(size.minDimension * 0.48f),
                            style = Stroke(1.5f)
                        )
                    }
                    Text(
                        text = "${activeSize.roundToInt()} px · ${(activeOpacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = ChalkWhite
                    )
                }
            }
        }

        // 4. Floating Popovers (Anchored cleanly beneath Top Bar)
        Box(
            modifier = Modifier
                .align(
                    if (activePopover == ActivePopover.SYMMETRY_GUIDE) Alignment.TopStart
                    else Alignment.TopEnd
                )
                .statusBarsPadding()
                .padding(top = 56.dp, start = 12.dp, end = 12.dp, bottom = 16.dp)
                .widthIn(max = 400.dp)
        ) {
            AnimatedVisibility(
                visible = activePopover != ActivePopover.NONE,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                when (activePopover) {
                    ActivePopover.BRUSH_STUDIO -> BrushStudioSheet(
                        brushConfig = uiState.brushConfig,
                        activeColorArgb = uiState.activeColorArgb,
                        strokeEngine = viewModel.strokeEngine,
                        onSelectBrush = { viewModel.selectBrushType(it) },
                        onUpdateConfig = { viewModel.updateBrushConfig(it) },
                        onDismiss = { activePopover = ActivePopover.NONE }
                    )
                    ActivePopover.LAYERS -> LayerStackPanel(
                        layers = uiState.layers,
                        activeLayerIndex = uiState.activeLayerIndex,
                        backgroundColor = uiState.backgroundColor,
                        canvasRevision = uiState.canvasRevision,
                        onSelectLayer = { viewModel.selectLayer(it) },
                        onAddLayer = { viewModel.addNewLayer() },
                        onImportPhotoLayer = {
                            photoLayerPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onDuplicateLayer = { viewModel.duplicateLayer(it) },
                        onDeleteLayer = { viewModel.deleteLayer(it) },
                        onClearLayer = { viewModel.clearLayer(it) },
                        onMoveUp = { viewModel.moveLayerUp(it) },
                        onMoveDown = { viewModel.moveLayerDown(it) },
                        onMergeDown = { viewModel.mergeLayerDown(it) },
                        onFlattenAll = { viewModel.flattenAllLayers() },
                        onUpdateLayer = { idx, up -> viewModel.updateLayerProps(idx, up) },
                        onChangeBackground = { viewModel.setBackgroundColor(it) },
                        onDismiss = { activePopover = ActivePopover.NONE }
                    )
                    ActivePopover.CHROMA -> ChromaModuleSheet(
                        hue = uiState.activeHue,
                        sat = uiState.activeSat,
                        value = uiState.activeVal,
                        activeColorArgb = uiState.activeColorArgb,
                        recentColors = uiState.recentColors,
                        customSwatches = uiState.customSwatches,
                        onHsvChange = { h, s, v, rec -> viewModel.setColorFromHsv(h, s, v, rec) },
                        onSelectArgb = { viewModel.setColorFromArgb(it, recordRecent = true) },
                        onSaveSwatch = { viewModel.addCurrentColorToSwatches() },
                        onDismiss = { activePopover = ActivePopover.NONE }
                    )
                    ActivePopover.SYMMETRY_GUIDE -> SymmetryGuideStrip(
                        symmetryMode = uiState.symmetryMode,
                        guideMode = uiState.guideMode,
                        onSelectSymmetry = { viewModel.setSymmetryMode(it) },
                        onSelectGuide = { viewModel.setGuideMode(it) },
                        onDismiss = { activePopover = ActivePopover.NONE }
                    )
                    ActivePopover.NONE -> Unit
                }
            }
        }

        // 5. Minimal Bottom Context Strip + Quiet Secondary Tools Micro-Pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!uiState.isFullscreen && activePopover == ActivePopover.NONE) {
                ToolContextBar(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }

            AnimatedVisibility(
                visible = !uiState.isFullscreen,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it }
            ) {
                SecondaryToolsPill(
                    currentTool = uiState.toolMode,
                    onSelectTool = { tool ->
                        activePopover = ActivePopover.NONE
                        viewModel.setToolMode(tool)
                    }
                )
            }
        }

        // Toast Banner
        uiState.toastMessage?.let { msg ->
            Snackbar(
                containerColor = CassetteDeck.copy(alpha = 0.94f),
                contentColor = ChalkWhite,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 58.dp, start = 24.dp, end = 24.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    // Dialogs
    if (showFxDialog && fxSourceBitmap != null) {
        SignalFxDialog(
            sourceBitmap = fxSourceBitmap!!,
            onApply = { filtered ->
                viewModel.applyFilteredBitmapToActiveLayer(filtered)
                filtered.recycle()
                fxSourceBitmap?.recycle()
                fxSourceBitmap = null
                showFxDialog = false
            },
            onDismiss = {
                fxSourceBitmap?.recycle()
                fxSourceBitmap = null
                showFxDialog = false
            }
        )
    }

    if (showReplayDialog) {
        TimelapseReplayDialog(
            frames = viewModel.timelapseFrames,
            onDismiss = { showReplayDialog = false }
        )
    }

    uiState.textStamp?.let { stamp ->
        TextStampDialog(
            state = stamp,
            onUpdate = { viewModel.updateTextStamp(it) },
            onCommit = { viewModel.commitTextStamp() },
            onDismiss = { viewModel.dismissTextStamp() }
        )
    }

    if (showExportDialog) {
        ExportDialog(
            projectTitle = uiState.projectTitle,
            width = uiState.canvasWidth,
            height = uiState.canvasHeight,
            onExportGallery = { format ->
                showExportDialog = false
                viewModel.exportToGallery(format) { bmp, fmt ->
                    pendingSafBitmap = bmp
                    pendingSafFormat = fmt
                    val ext = fmt.extension
                    safExportLauncher.launch("${uiState.projectTitle.replace(" ", "_")}.$ext")
                }
            },
            onShare = { format ->
                showExportDialog = false
                viewModel.createShareUri(format) { uri, mime ->
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Artwork"))
                }
            },
            onDismiss = { showExportDialog = false }
        )
    }
}

@Composable
private fun TopIconBtn(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) VoltLime.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else SilverText.copy(alpha = 0.28f),
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun LeftQuickSliders(
    size: Float,
    opacity: Float,
    canUndo: Boolean,
    canRedo: Boolean,
    isEyedropperActive: Boolean,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit,
    onEyedropperClick: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Slim Procreate-style Sidebar Pill
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CassetteDeck.copy(alpha = 0.78f),
            border = BorderStroke(0.5.dp, TechBorder),
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VerticalTrackSlider(
                    fraction = ((size - 1f) / 219f).coerceIn(0f, 1f),
                    accent = ChalkWhite,
                    onFractionChange = { f -> onSizeChange(1f + f * 219f) },
                    onDragging = onDragStateChange
                )

                // Eyedropper Square/Circle
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isEyedropperActive) VoltLime else CassetteSlate)
                        .border(0.5.dp, TechBorder, RoundedCornerShape(8.dp))
                        .clickable(onClick = onEyedropperClick)
                        .testTag("quick_eyedropper_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Colorize,
                        contentDescription = "Eyedropper",
                        tint = if (isEyedropperActive) CassetteVoid else ChalkWhite,
                        modifier = Modifier.size(15.dp)
                    )
                }

                VerticalTrackSlider(
                    fraction = opacity.coerceIn(0.02f, 1f),
                    accent = ChalkWhite.copy(alpha = 0.8f),
                    onFractionChange = { f -> onOpacityChange(f.coerceIn(0.02f, 1f)) },
                    onDragging = onDragStateChange
                )
            }
        }

        // Procreate-style Undo / Redo right beneath the sidebar
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CassetteDeck.copy(alpha = 0.78f),
            border = BorderStroke(0.5.dp, TechBorder),
            shadowElevation = 4.dp
        ) {
            Column(
                modifier = Modifier.padding(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TopIconBtn(
                    icon = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = ChalkWhite,
                    enabled = canUndo,
                    onClick = onUndo,
                    modifier = Modifier.testTag("undo_button")
                )
                TopIconBtn(
                    icon = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = ChalkWhite,
                    enabled = canRedo,
                    onClick = onRedo,
                    modifier = Modifier.testTag("redo_button")
                )
            }
        }
    }
}

@Composable
private fun VerticalTrackSlider(
    fraction: Float,
    accent: Color,
    onFractionChange: (Float) -> Unit,
    onDragging: (Boolean) -> Unit
) {
    val currentFrac = remember { mutableFloatStateOf(fraction) }
    currentFrac.floatValue = fraction

    Box(
        modifier = Modifier
            .width(24.dp)
            .height(84.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(CassetteVoid.copy(alpha = 0.85f))
            .border(0.5.dp, TechBorder, RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { onDragging(true) },
                    onDragEnd = { onDragging(false) },
                    onDragCancel = { onDragging(false) }
                ) { change, dragAmount ->
                    change.consume()
                    val delta = -dragAmount / size.height.toFloat()
                    val next = (currentFrac.floatValue + delta).coerceIn(0f, 1f)
                    currentFrac.floatValue = next
                    onFractionChange(next)
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height((84f * fraction).dp)
                .background(accent.copy(alpha = 0.65f))
        )
    }
}

@Composable
private fun SecondaryToolsPill(
    currentTool: ToolMode,
    onSelectTool: (ToolMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CassetteDeck.copy(alpha = 0.76f),
        border = BorderStroke(0.5.dp, TechBorder),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SecondaryToolBtn(
                icon = Icons.Default.FormatColorFill,
                label = "Fill",
                selected = currentTool == ToolMode.FILL,
                onClick = { onSelectTool(ToolMode.FILL) },
                testTag = "tool_fill"
            )
            SecondaryToolBtn(
                icon = Icons.Default.ShapeLine,
                label = "Shape",
                selected = currentTool == ToolMode.SHAPE,
                onClick = { onSelectTool(ToolMode.SHAPE) },
                testTag = "tool_shape"
            )
            SecondaryToolBtn(
                icon = Icons.Default.Gesture,
                label = "Lasso",
                selected = currentTool == ToolMode.LASSO,
                onClick = { onSelectTool(ToolMode.LASSO) },
                testTag = "tool_lasso"
            )
            SecondaryToolBtn(
                icon = Icons.Default.OpenWith,
                label = "Move",
                selected = currentTool == ToolMode.TRANSFORM,
                onClick = { onSelectTool(ToolMode.TRANSFORM) },
                testTag = "tool_transform"
            )
            SecondaryToolBtn(
                icon = Icons.Default.TextFields,
                label = "Text",
                selected = currentTool == ToolMode.TEXT,
                onClick = { onSelectTool(ToolMode.TEXT) },
                testTag = "tool_text"
            )
        }
    }
}

@Composable
private fun SecondaryToolBtn(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) VoltLime.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) VoltLime else SilverText,
            modifier = Modifier.size(16.dp)
        )
        if (selected) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = VoltLime
            )
        }
    }
}

@Composable
private fun SymmetryGuideStrip(
    symmetryMode: SymmetryMode,
    guideMode: GuideMode,
    onSelectSymmetry: (SymmetryMode) -> Unit,
    onSelectGuide: (GuideMode) -> Unit,
    onDismiss: () -> Unit
) {
    CassettePanel(containerColor = CassetteDeck.copy(alpha = 0.94f)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Drawing Assist", style = MaterialTheme.typography.titleMedium, color = ChalkWhite)
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close Guides", tint = SilverText, modifier = Modifier.size(18.dp))
                }
            }

            Text("Symmetry", style = MaterialTheme.typography.labelSmall, color = SilverText)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SymmetryMode.entries.forEach { mode ->
                    CassetteChip(
                        label = mode.shortCode,
                        selected = symmetryMode == mode,
                        onClick = { onSelectSymmetry(mode) },
                        accentColor = VoltLime
                    )
                }
            }

            Text("Grid Overlay", style = MaterialTheme.typography.labelSmall, color = SilverText)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GuideMode.entries.forEach { mode ->
                    CassetteChip(
                        label = mode.shortCode,
                        selected = guideMode == mode,
                        onClick = { onSelectGuide(mode) },
                        accentColor = VoltLime
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolContextBar(
    uiState: StudioUiState,
    viewModel: StudioViewModel
) {
    when {
        uiState.toolMode == ToolMode.SHAPE -> {
            CassettePanel(containerColor = CassetteDeck.copy(alpha = 0.88f)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ShapeKind.entries.forEach { kind ->
                            CassetteChip(
                                label = kind.label,
                                selected = uiState.shapeKind == kind,
                                onClick = { viewModel.setShapeKind(kind) },
                                accentColor = VoltLime
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("${uiState.shapeStrokeWidth.roundToInt()} px", style = MaterialTheme.typography.labelSmall, color = SilverText)
                        Slider(
                            value = uiState.shapeStrokeWidth,
                            onValueChange = { viewModel.setShapeStrokeWidth(it) },
                            valueRange = 1f..64f,
                            colors = SliderDefaults.colors(
                                thumbColor = ChalkWhite,
                                activeTrackColor = VoltLime,
                                inactiveTrackColor = CassetteSlate
                            ),
                            modifier = Modifier.weight(1f).height(26.dp)
                        )
                    }
                }
            }
        }
        uiState.toolMode == ToolMode.FILL -> {
            CassettePanel(containerColor = CassetteDeck.copy(alpha = 0.88f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Threshold ${uiState.fillTolerance}", style = MaterialTheme.typography.labelSmall, color = SilverText)
                    Slider(
                        value = uiState.fillTolerance.toFloat(),
                        onValueChange = { viewModel.setFillTolerance(it.roundToInt()) },
                        valueRange = 0f..90f,
                        colors = SliderDefaults.colors(
                            thumbColor = ChalkWhite,
                            activeTrackColor = VoltLime,
                            inactiveTrackColor = CassetteSlate
                        ),
                        modifier = Modifier.weight(1f).height(26.dp)
                    )
                    CassetteChip(
                        label = if (uiState.fillSampleAllLayers) "All Layers" else "Active Layer",
                        selected = uiState.fillSampleAllLayers,
                        onClick = { viewModel.setFillSampleAll(!uiState.fillSampleAllLayers) },
                        accentColor = VoltLime
                    )
                }
            }
        }
        uiState.hasSelection && uiState.transformSession == null -> {
            CassettePanel(containerColor = CassetteDeck.copy(alpha = 0.88f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CassetteChip(
                        label = "Transform",
                        selected = true,
                        onClick = { viewModel.beginTransformSession() },
                        accentColor = VoltLime
                    )
                    CassetteChip(
                        label = "Clear",
                        selected = true,
                        onClick = { viewModel.deleteSelectedPixels() },
                        accentColor = SignalOrange
                    )
                    CassetteChip(
                        label = "Deselect",
                        selected = false,
                        onClick = { viewModel.clearSelection() }
                    )
                }
            }
        }
        uiState.transformSession != null -> {
            CassettePanel(containerColor = CassetteDeck.copy(alpha = 0.90f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CassetteChip(label = "Flip H", selected = uiState.transformSession.flipH, onClick = { viewModel.flipTransformH() })
                    CassetteChip(label = "Flip V", selected = uiState.transformSession.flipV, onClick = { viewModel.flipTransformV() })
                    CassetteChip(label = "Reset", selected = false, onClick = { viewModel.resetTransform() })
                    Spacer(Modifier.width(4.dp))
                    CassetteChip(label = "Cancel", selected = true, onClick = { viewModel.cancelTransform() }, accentColor = DangerRed)
                    CassetteChip(label = "Done", selected = true, onClick = { viewModel.commitTransform() }, accentColor = VoltLime)
                }
            }
        }
    }
}
