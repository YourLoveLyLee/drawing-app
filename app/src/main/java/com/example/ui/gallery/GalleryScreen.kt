package com.example.ui.gallery

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ProjectWithLayers
import com.example.engine.BackgroundPaperPresets
import com.example.engine.CanvasPreset
import com.example.engine.DefaultCanvasPresets
import com.example.ui.components.ChamferMediumShape
import com.example.ui.components.ChamferSmallShape
import com.example.ui.theme.CassetteDeck
import com.example.ui.theme.CassetteElevated
import com.example.ui.theme.CassetteModule
import com.example.ui.theme.CassetteSlate
import com.example.ui.theme.CassetteVoid
import com.example.ui.theme.ChalkWhite
import com.example.ui.theme.DangerRed
import com.example.ui.theme.SilverText
import com.example.ui.theme.TechBorder
import com.example.ui.theme.TechBorderBright
import com.example.ui.theme.VoltLime
import com.example.viewmodel.GalleryViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onOpenProject: (Long) -> Unit
) {
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var showNewCanvasDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectWithLayers?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectWithLayers?>(null) }
    var importError by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importPhotoAsProject(
                uri = uri,
                onCreated = onOpenProject,
                onError = { importError = true }
            )
        }
    }

    Scaffold(
        containerColor = CassetteVoid,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(CassetteVoid)
        ) {
            // Ultra-minimal Procreate-style Gallery Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Cassette Ink",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ChalkWhite
                    )
                    Text(
                        text = if (projects.isEmpty()) "Gallery" else "${projects.size} Artworks",
                        style = MaterialTheme.typography.labelSmall,
                        color = SilverText
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = CassetteSlate,
                        border = BorderStroke(0.5.dp, TechBorder),
                        modifier = Modifier.testTag("import_photo_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = "Import Photo",
                                tint = SilverText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Photo", style = MaterialTheme.typography.bodyMedium, color = ChalkWhite)
                        }
                    }

                    Surface(
                        onClick = { showNewCanvasDialog = true },
                        shape = CircleShape,
                        color = VoltLime,
                        modifier = Modifier
                            .size(42.dp)
                            .testTag("new_canvas_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "New Canvas",
                                tint = ChalkWhite,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (isBusy) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = VoltLime,
                    trackColor = CassetteSlate
                )
            }

            // Quiet Preset Quick-Start Strip
            QuickPresetStrip(
                onPresetClick = { preset ->
                    val tapeIndex = projects.size + 1
                    viewModel.createProject(
                        title = "Artwork $tapeIndex",
                        width = preset.width,
                        height = preset.height,
                        backgroundColor = android.graphics.Color.WHITE,
                        onCreated = onOpenProject
                    )
                }
            )

            // Artwork Grid or Minimal Empty State
            if (projects.isEmpty()) {
                EmptyDeckState(
                    onCreateTape = { showNewCanvasDialog = true },
                    onImportPhoto = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(
                        items = projects,
                        key = { _, item -> item.project.id }
                    ) { _, item ->
                        MinimalArtworkCard(
                            item = item,
                            onClick = { onOpenProject(item.project.id) },
                            onDuplicate = { viewModel.duplicateProject(item.project.id) },
                            onRename = { renameTarget = item },
                            onDelete = { deleteTarget = item }
                        )
                    }
                }
            }
        }
    }

    if (showNewCanvasDialog) {
        NewCanvasDialog(
            nextTapeNumber = projects.size + 1,
            onDismiss = { showNewCanvasDialog = false },
            onCreate = { title, w, h, bg ->
                showNewCanvasDialog = false
                viewModel.createProject(title, w, h, bg, onOpenProject)
            }
        )
    }

    renameTarget?.let { target ->
        RenameTapeDialog(
            currentTitle = target.project.title,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle ->
                viewModel.renameProject(target.project.id, newTitle)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = CassetteDeck,
            titleContentColor = ChalkWhite,
            textContentColor = SilverText,
            shape = ChamferMediumShape,
            title = { Text("Delete Artwork?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Remove '${target.project.title}' and its ${target.layers.size} layers?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteProject(target.project.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = ChalkWhite),
                    shape = ChamferSmallShape
                ) {
                    Text("Delete", style = MaterialTheme.typography.bodyMedium)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = SilverText)
                }
            }
        )
    }

    if (importError) {
        AlertDialog(
            onDismissRequest = { importError = false },
            containerColor = CassetteDeck,
            shape = ChamferMediumShape,
            title = { Text("Import Failed", color = ChalkWhite) },
            text = { Text("Unable to decode the selected image.", color = SilverText) },
            confirmButton = {
                TextButton(onClick = { importError = false }) {
                    Text("OK", color = VoltLime)
                }
            }
        )
    }
}

@Composable
private fun QuickPresetStrip(
    onPresetClick: (CanvasPreset) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DefaultCanvasPresets.forEach { preset ->
            Surface(
                onClick = { onPresetClick(preset) },
                shape = RoundedCornerShape(8.dp),
                color = CassetteDeck,
                border = BorderStroke(0.5.dp, TechBorder),
                modifier = Modifier.testTag("quick_preset_${preset.code}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = preset.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ChalkWhite
                    )
                    Text(
                        text = preset.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = SilverText
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalArtworkCard(
    item: ProjectWithLayers,
    onClick: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val proj = item.project

    val thumbnailBitmap: ImageBitmap? = remember(proj.thumbnailPath, proj.updatedAt) {
        val file = File(proj.thumbnailPath)
        if (file.exists()) {
            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        } else null
    }

    val dateStr = remember(proj.updatedAt) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(proj.updatedAt))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_card_${proj.id}")
            .clickable(onClick = onClick)
    ) {
        // Pure Artwork Frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(CassetteDeck)
                .border(0.5.dp, TechBorder, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnailBitmap != null) {
                Image(
                    bitmap = thumbnailBitmap,
                    contentDescription = proj.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit
                )
            }
        }

        // Minimal Metadata Row Underneath
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 2.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = proj.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ChalkWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${proj.width}×${proj.height} · $dateStr",
                    style = MaterialTheme.typography.labelSmall,
                    color = SilverText
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreHoriz,
                        contentDescription = "Artwork Options",
                        tint = SilverText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = CassetteElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename", color = ChalkWhite) },
                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = SilverText) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate", color = ChalkWhite) },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = SilverText) },
                        onClick = { menuExpanded = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = DangerRed) },
                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = DangerRed) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyDeckState(
    onCreateTape: () -> Unit,
    onImportPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(CassetteDeck)
                    .border(0.5.dp, TechBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Brush, null, tint = SilverText, modifier = Modifier.size(28.dp))
            }
            Text(
                text = "Blank Studio",
                style = MaterialTheme.typography.titleLarge,
                color = ChalkWhite
            )
            Text(
                text = "Create a new canvas or import a photo to begin.",
                style = MaterialTheme.typography.bodyMedium,
                color = SilverText
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onImportPhoto,
                    shape = ChamferSmallShape,
                    border = BorderStroke(0.5.dp, TechBorderBright)
                ) {
                    Text("Import Photo", color = ChalkWhite)
                }
                Button(
                    onClick = onCreateTape,
                    shape = ChamferSmallShape,
                    colors = ButtonDefaults.buttonColors(containerColor = VoltLime, contentColor = ChalkWhite)
                ) {
                    Text("New Canvas")
                }
            }
        }
    }
}

@Composable
private fun NewCanvasDialog(
    nextTapeNumber: Int,
    onDismiss: () -> Unit,
    onCreate: (String, Int, Int, Int) -> Unit
) {
    var title by remember { mutableStateOf("Artwork $nextTapeNumber") }
    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    var widthStr by remember { mutableStateOf("1080") }
    var heightStr by remember { mutableStateOf("1080") }
    var selectedBgIdx by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CassetteDeck,
        shape = ChamferMediumShape,
        title = { Text("New Canvas", style = MaterialTheme.typography.titleLarge, color = ChalkWhite) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VoltLime,
                        unfocusedBorderColor = TechBorderBright,
                        focusedTextColor = ChalkWhite,
                        unfocusedTextColor = ChalkWhite
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DefaultCanvasPresets.forEachIndexed { idx, preset ->
                        val active = idx == selectedPresetIdx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) VoltLime.copy(alpha = 0.22f) else CassetteSlate)
                                .border(0.5.dp, if (active) VoltLime else TechBorder, RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedPresetIdx = idx
                                    widthStr = preset.width.toString()
                                    heightStr = preset.height.toString()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${preset.code} ${preset.width}×${preset.height}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChalkWhite
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthStr,
                        onValueChange = { widthStr = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text("Width") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VoltLime,
                            unfocusedBorderColor = TechBorderBright,
                            focusedTextColor = ChalkWhite,
                            unfocusedTextColor = ChalkWhite
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightStr,
                        onValueChange = { heightStr = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text("Height") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VoltLime,
                            unfocusedBorderColor = TechBorderBright,
                            focusedTextColor = ChalkWhite,
                            unfocusedTextColor = ChalkWhite
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Background", style = MaterialTheme.typography.labelSmall, color = SilverText)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BackgroundPaperPresets.forEachIndexed { idx, (_, argb) ->
                        val isSel = idx == selectedBgIdx
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (argb == android.graphics.Color.TRANSPARENT) CassetteModule
                                    else Color(argb)
                                )
                                .border(
                                    width = if (isSel) 2.dp else 0.5.dp,
                                    color = if (isSel) VoltLime else TechBorderBright,
                                    shape = CircleShape
                                )
                                .clickable { selectedBgIdx = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            if (argb == android.graphics.Color.TRANSPARENT) {
                                Text("α", style = MaterialTheme.typography.labelSmall, color = SilverText)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val w = (widthStr.toIntOrNull() ?: 1080).coerceIn(64, 2400)
                    val h = (heightStr.toIntOrNull() ?: 1080).coerceIn(64, 2400)
                    val bg = BackgroundPaperPresets[selectedBgIdx].second
                    onCreate(title, w, h, bg)
                },
                colors = ButtonDefaults.buttonColors(containerColor = VoltLime, contentColor = ChalkWhite),
                shape = ChamferSmallShape
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SilverText)
            }
        }
    )
}

@Composable
private fun RenameTapeDialog(
    currentTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CassetteDeck,
        shape = ChamferMediumShape,
        title = { Text("Rename Artwork", color = ChalkWhite, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VoltLime,
                    unfocusedBorderColor = TechBorderBright,
                    focusedTextColor = ChalkWhite,
                    unfocusedTextColor = ChalkWhite
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                colors = ButtonDefaults.buttonColors(containerColor = VoltLime, contentColor = ChalkWhite),
                shape = ChamferSmallShape
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SilverText)
            }
        }
    )
}
