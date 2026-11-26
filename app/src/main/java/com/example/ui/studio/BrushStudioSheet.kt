package com.example.ui.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.engine.BrushConfig
import com.example.engine.BrushType
import com.example.engine.StrokeEngine
import com.example.ui.components.CassetteChip
import com.example.ui.components.CassettePanel
import com.example.ui.theme.CassetteDeck
import com.example.ui.theme.CassetteElevated
import com.example.ui.theme.CassetteSlate
import com.example.ui.theme.CassetteVoid
import com.example.ui.theme.ChalkWhite
import com.example.ui.theme.SilverText
import com.example.ui.theme.TechBorder
import com.example.ui.theme.VoltLime
import kotlin.math.roundToInt

@Composable
fun BrushStudioSheet(
    brushConfig: BrushConfig,
    activeColorArgb: Int,
    strokeEngine: StrokeEngine,
    onSelectBrush: (BrushType) -> Unit,
    onUpdateConfig: ((BrushConfig) -> BrushConfig) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Library, 1 = Settings

    // Generate live stroke preview bitmap
    val previewBitmap = remember(brushConfig, activeColorArgb) {
        val previewColor = if (
            android.graphics.Color.red(activeColorArgb) < 40 &&
            android.graphics.Color.green(activeColorArgb) < 40 &&
            android.graphics.Color.blue(activeColorArgb) < 40
        ) {
            0xFFF2F3F5.toInt() // Make dark ink visible on dark preview pad
        } else {
            activeColorArgb
        }
        strokeEngine.renderBrushPreview(460, 120, brushConfig, previewColor).asImageBitmap()
    }

    CassettePanel(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 500.dp)
            .testTag("brush_studio_panel"),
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
                Text("Brushes", style = MaterialTheme.typography.titleMedium, color = ChalkWhite)

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CassetteChip(
                        label = "Library",
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 }
                    )
                    CassetteChip(
                        label = "Tune",
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 }
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Brush Studio", tint = SilverText, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Quiet Live Stroke Preview Pad
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CassetteVoid)
                    .border(0.5.dp, TechBorder, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = "Brush Preview",
                    modifier = Modifier.fillMaxWidth().height(58.dp),
                    contentScale = ContentScale.Fit
                )
                Text(
                    text = "${brushConfig.type.displayName} · ${brushConfig.size.roundToInt()} px",
                    style = MaterialTheme.typography.labelSmall,
                    color = SilverText.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            if (activeTab == 0) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 310.dp)
                ) {
                    items(BrushType.entries, key = { it.name }) { brush ->
                        val isSelected = brush == brushConfig.type
                        Surface(
                            onClick = { onSelectBrush(brush) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) CassetteElevated else CassetteSlate,
                            border = BorderStroke(
                                width = if (isSelected) 1.dp else 0.5.dp,
                                color = if (isSelected) VoltLime else TechBorder
                            ),
                            modifier = Modifier.testTag("brush_item_${brush.name}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = brush.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) ChalkWhite else ChalkWhite.copy(alpha = 0.88f),
                                    maxLines = 1
                                )
                                Text(
                                    text = brush.category.lowercase().replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) VoltLime else SilverText
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 310.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BrushParamSlider(
                        label = "Size",
                        valueText = "${brushConfig.size.roundToInt()} px",
                        value = brushConfig.size,
                        range = 1f..220f,
                        onValueChange = { v -> onUpdateConfig { it.copy(size = v) } }
                    )
                    BrushParamSlider(
                        label = "Opacity",
                        valueText = "${(brushConfig.opacity * 100).roundToInt()}%",
                        value = brushConfig.opacity,
                        range = 0.02f..1f,
                        onValueChange = { v -> onUpdateConfig { it.copy(opacity = v) } }
                    )
                    BrushParamSlider(
                        label = "Stabilizer",
                        valueText = "${brushConfig.stabilizer}",
                        value = brushConfig.stabilizer.toFloat(),
                        range = 0f..10f,
                        steps = 9,
                        onValueChange = { v -> onUpdateConfig { it.copy(stabilizer = v.roundToInt()) } }
                    )
                    BrushParamSlider(
                        label = "Flow",
                        valueText = "${(brushConfig.flow * 100).roundToInt()}%",
                        value = brushConfig.flow,
                        range = 0.1f..1f,
                        onValueChange = { v -> onUpdateConfig { it.copy(flow = v) } }
                    )
                    BrushParamSlider(
                        label = "Hardness",
                        valueText = "${(brushConfig.hardness * 100).roundToInt()}%",
                        value = brushConfig.hardness,
                        range = 0.05f..1f,
                        onValueChange = { v -> onUpdateConfig { it.copy(hardness = v) } }
                    )
                    BrushParamSlider(
                        label = "Spacing",
                        valueText = "${(brushConfig.spacing * 100).roundToInt()}%",
                        value = brushConfig.spacing,
                        range = 0.04f..0.75f,
                        onValueChange = { v -> onUpdateConfig { it.copy(spacing = v) } }
                    )
                    BrushParamSlider(
                        label = "Jitter",
                        valueText = "${(brushConfig.jitter * 100).roundToInt()}%",
                        value = brushConfig.jitter,
                        range = 0f..1f,
                        onValueChange = { v -> onUpdateConfig { it.copy(jitter = v) } }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Taper", style = MaterialTheme.typography.bodyMedium, color = ChalkWhite)
                            Switch(
                                checked = brushConfig.taperEnabled,
                                onCheckedChange = { checked -> onUpdateConfig { it.copy(taperEnabled = checked) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = ChalkWhite, checkedTrackColor = VoltLime)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Pressure", style = MaterialTheme.typography.bodyMedium, color = ChalkWhite)
                            Switch(
                                checked = brushConfig.pressureSensitive,
                                onCheckedChange = { checked -> onUpdateConfig { it.copy(pressureSensitive = checked) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = ChalkWhite, checkedTrackColor = VoltLime)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrushParamSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = SilverText)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = ChalkWhite)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = ChalkWhite,
                activeTrackColor = VoltLime,
                inactiveTrackColor = CassetteSlate
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}
