package com.example.ui.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.BackgroundPaperPresets
import com.example.engine.CanvasLayer
import com.example.engine.LayerBlendMode
import com.example.ui.components.CassetteChip
import com.example.ui.components.CassettePanel
import com.example.ui.theme.CassetteDeck
import com.example.ui.theme.CassetteElevated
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
import kotlin.math.roundToInt

@Composable
fun LayerStackPanel(
    layers: List<CanvasLayer>,
    activeLayerIndex: Int,
    backgroundColor: Int,
    canvasRevision: Long,
    onSelectLayer: (Int) -> Unit,
    onAddLayer: () -> Unit,
    onImportPhotoLayer: () -> Unit,
    onDuplicateLayer: (Int) -> Unit,
    onDeleteLayer: (Int) -> Unit,
    onClearLayer: (Int) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onMergeDown: (Int) -> Unit,
    onFlattenAll: () -> Unit,
    onUpdateLayer: (Int, (CanvasLayer) -> CanvasLayer) -> Unit,
    onChangeBackground: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeLayer = layers.getOrNull(activeLayerIndex)
    val reversedIndices = remember(layers.size) { (layers.lastIndex downTo 0).toList() }

    CassettePanel(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 540.dp)
            .testTag("layer_stack_panel"),
        shape = RoundedCornerShape(18.dp),
        containerColor = CassetteDeck.copy(alpha = 0.94f)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Minimal Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Layers", style = MaterialTheme.typography.titleMedium, color = ChalkWhite)
                    Text(
                        text = "${layers.size}/24",
                        style = MaterialTheme.typography.labelSmall,
                        color = SilverText
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onImportPhotoLayer,
                        modifier = Modifier.size(36.dp).testTag("import_layer_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = "Import Photo Layer", tint = SilverText, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onAddLayer,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(VoltLime.copy(alpha = 0.18f))
                            .testTag("add_layer_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Layer", tint = VoltLime, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Layers", tint = SilverText, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Active Layer Opacity & Blend Mode Controls
            if (activeLayer != null) {
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CassetteSlate)
                        .border(0.5.dp, TechBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${activeLayer.name} · Opacity",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverText
                        )
                        Text(
                            text = "${(activeLayer.opacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = ChalkWhite
                        )
                    }
                    Slider(
                        value = activeLayer.opacity,
                        onValueChange = { op ->
                            onUpdateLayer(activeLayerIndex) { it.copy(opacity = op) }
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = ChalkWhite,
                            activeTrackColor = VoltLime,
                            inactiveTrackColor = CassetteVoid
                        ),
                        modifier = Modifier.height(26.dp)
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LayerBlendMode.entries.forEach { mode ->
                            CassetteChip(
                                label = mode.label,
                                selected = activeLayer.blendMode == mode,
                                onClick = {
                                    onUpdateLayer(activeLayerIndex) { it.copy(blendMode = mode) }
                                },
                                accentColor = VoltLime
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Layer Cards List
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 250.dp)
            ) {
                itemsIndexed(reversedIndices, key = { _, idx -> layers[idx].id }) { _, realIndex ->
                    val layer = layers[realIndex]
                    LayerRowCard(
                        layer = layer,
                        isSelected = realIndex == activeLayerIndex,
                        canMoveUp = realIndex < layers.lastIndex,
                        canMoveDown = realIndex > 0,
                        canDelete = layers.size > 1,
                        canvasRevision = canvasRevision,
                        onSelect = { onSelectLayer(realIndex) },
                        onToggleVisible = { onUpdateLayer(realIndex) { it.copy(isVisible = !it.isVisible) } },
                        onToggleAlphaLock = { onUpdateLayer(realIndex) { it.copy(isAlphaLocked = !it.isAlphaLocked) } },
                        onToggleClip = { onUpdateLayer(realIndex) { it.copy(isClipped = !it.isClipped) } },
                        onToggleLock = { onUpdateLayer(realIndex) { it.copy(isLocked = !it.isLocked) } },
                        onMoveUp = { onMoveUp(realIndex) },
                        onMoveDown = { onMoveDown(realIndex) },
                        onDuplicate = { onDuplicateLayer(realIndex) },
                        onMergeDown = { onMergeDown(realIndex) },
                        onClear = { onClearLayer(realIndex) },
                        onDelete = { onDeleteLayer(realIndex) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Background Color & Flatten Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CassetteSlate)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Paper", style = MaterialTheme.typography.labelSmall, color = SilverText)
                    BackgroundPaperPresets.forEach { (_, argb) ->
                        val active = backgroundColor == argb
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(
                                    if (argb == android.graphics.Color.TRANSPARENT) CassetteVoid
                                    else Color(argb)
                                )
                                .border(
                                    width = if (active) 2.dp else 0.5.dp,
                                    color = if (active) VoltLime else TechBorderBright,
                                    shape = CircleShape
                                )
                                .clickable { onChangeBackground(argb) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (argb == android.graphics.Color.TRANSPARENT) {
                                Text("α", style = MaterialTheme.typography.labelSmall, color = SilverText)
                            }
                        }
                    }
                }

                if (layers.size > 1) {
                    Surface(
                        onClick = onFlattenAll,
                        shape = RoundedCornerShape(8.dp),
                        color = CassetteElevated,
                        border = BorderStroke(0.5.dp, TechBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Layers, null, tint = SilverText, modifier = Modifier.size(14.dp))
                            Text("Flatten", style = MaterialTheme.typography.labelSmall, color = ChalkWhite)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayerRowCard(
    layer: CanvasLayer,
    isSelected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canDelete: Boolean,
    canvasRevision: Long,
    onSelect: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleAlphaLock: () -> Unit,
    onToggleClip: () -> Unit,
    onToggleLock: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDuplicate: () -> Unit,
    onMergeDown: () -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbImg = remember(layer.id, canvasRevision) {
        if (!layer.bitmap.isRecycled) {
            val scale = 64f / maxOf(layer.bitmap.width, layer.bitmap.height).coerceAtLeast(1)
            val tw = (layer.bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val th = (layer.bitmap.height * scale).roundToInt().coerceAtLeast(1)
            android.graphics.Bitmap.createScaledBitmap(layer.bitmap, tw, th, true).asImageBitmap()
        } else null
    }

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) CassetteElevated else CassetteSlate,
        border = BorderStroke(
            width = if (isSelected) 1.dp else 0.5.dp,
            color = if (isSelected) VoltLime else TechBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (layer.isClipped) 16.dp else 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (layer.isClipped) {
                Icon(
                    imageVector = Icons.Default.SubdirectoryArrowRight,
                    contentDescription = "Clipped Mask",
                    tint = VoltLime,
                    modifier = Modifier.size(16.dp)
                )
            }

            // Layer Thumbnail
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(CassetteVoid)
                    .border(0.5.dp, TechBorder, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (thumbImg != null) {
                    Image(
                        bitmap = thumbImg,
                        contentDescription = layer.name,
                        modifier = Modifier.size(36.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            // Name & Subtle Metadata
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = layer.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (layer.isVisible) ChalkWhite else SilverText.copy(alpha = 0.5f),
                    maxLines = 1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${layer.blendMode.label} · ${(layer.opacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = SilverText
                    )
                    if (layer.isAlphaLocked) {
                        Text("Alpha Lock", style = MaterialTheme.typography.labelSmall, color = CrtCyan)
                    }
                    if (layer.isLocked) {
                        Text("Locked", style = MaterialTheme.typography.labelSmall, color = SignalOrange)
                    }
                }
            }

            // Quick Actions
            IconButton(onClick = onToggleVisible, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = "Toggle Visibility",
                    tint = if (layer.isVisible) ChalkWhite else SilverText.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Layer Options", tint = SilverText, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = CassetteElevated
                ) {
                    DropdownMenuItem(
                        text = { Text(if (layer.isAlphaLocked) "Disable Alpha Lock" else "Alpha Lock", color = ChalkWhite) },
                        onClick = { menuExpanded = false; onToggleAlphaLock() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (layer.isClipped) "Release Clipping Mask" else "Clipping Mask", color = ChalkWhite) },
                        onClick = { menuExpanded = false; onToggleClip() }
                    )
                    DropdownMenuItem(
                        text = { Text(if (layer.isLocked) "Unlock Layer" else "Lock Layer", color = ChalkWhite) },
                        leadingIcon = {
                            Icon(if (layer.isLocked) Icons.Default.LockOpen else Icons.Default.Lock, null, tint = SilverText)
                        },
                        onClick = { menuExpanded = false; onToggleLock() }
                    )
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text("Move Up", color = ChalkWhite) },
                            leadingIcon = { Icon(Icons.Default.ArrowUpward, null, tint = ChalkWhite) },
                            onClick = { menuExpanded = false; onMoveUp() }
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text("Move Down", color = ChalkWhite) },
                            leadingIcon = { Icon(Icons.Default.ArrowDownward, null, tint = ChalkWhite) },
                            onClick = { menuExpanded = false; onMoveDown() }
                        )
                        DropdownMenuItem(
                            text = { Text("Merge Down", color = VoltLime) },
                            leadingIcon = { Icon(Icons.Default.Merge, null, tint = VoltLime) },
                            onClick = { menuExpanded = false; onMergeDown() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Duplicate", color = ChalkWhite) },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = ChalkWhite) },
                        onClick = { menuExpanded = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("Clear", color = SignalOrange) },
                        leadingIcon = { Icon(Icons.Default.CleaningServices, null, tint = SignalOrange) },
                        onClick = { menuExpanded = false; onClear() }
                    )
                    if (canDelete) {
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
}
