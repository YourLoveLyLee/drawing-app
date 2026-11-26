package com.example.ui.studio

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.CassetteChip
import com.example.ui.components.CassettePanel
import com.example.ui.theme.CassetteDeck
import com.example.ui.theme.CassetteSlate
import com.example.ui.theme.ChalkWhite
import com.example.ui.theme.SilverText
import com.example.ui.theme.TechBorder
import com.example.ui.theme.TechBorderBright
import com.example.ui.theme.VoltLime
import kotlin.math.roundToInt

@Composable
fun ChromaModuleSheet(
    hue: Float,
    sat: Float,
    value: Float,
    activeColorArgb: Int,
    recentColors: List<Int>,
    customSwatches: List<Int>,
    onHsvChange: (h: Float, s: Float, v: Float, recordRecent: Boolean) -> Unit,
    onSelectArgb: (Int) -> Unit,
    onSaveSwatch: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Spectrum, 1 = Sliders
    val hexFormatted = remember(activeColorArgb) {
        String.format("#%06X", activeColorArgb and 0xFFFFFF)
    }
    var hexInput by remember(hexFormatted) { mutableStateOf(hexFormatted) }

    val harmonies = remember(hue, sat, value) {
        listOf(
            AndroidColor.HSVToColor(floatArrayOf((hue + 180f) % 360f, sat, value)),
            AndroidColor.HSVToColor(floatArrayOf((hue + 30f) % 360f, sat, value)),
            AndroidColor.HSVToColor(floatArrayOf((hue + 330f) % 360f, sat, value)),
            AndroidColor.HSVToColor(floatArrayOf((hue + 120f) % 360f, sat, value)),
            AndroidColor.HSVToColor(floatArrayOf((hue + 240f) % 360f, sat, value))
        )
    }

    CassettePanel(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .testTag("chroma_module_panel"),
        shape = RoundedCornerShape(18.dp),
        containerColor = CassetteDeck.copy(alpha = 0.94f)
    ) {
        Column(
            modifier = Modifier
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(activeColorArgb))
                            .border(0.5.dp, TechBorderBright, CircleShape)
                    )
                    Text("Colors", style = MaterialTheme.typography.titleMedium, color = ChalkWhite)
                    Text(hexFormatted, style = MaterialTheme.typography.labelSmall, color = SilverText)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CassetteChip(label = "Box", selected = modeTab == 0, onClick = { modeTab = 0 })
                    CassetteChip(label = "Sliders", selected = modeTab == 1, onClick = { modeTab = 1 })
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Color Picker", tint = SilverText, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (modeTab == 0) {
                val pureHueColor = remember(hue) {
                    Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(0.5.dp, TechBorder, RoundedCornerShape(12.dp))
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(172.dp)
                            .pointerInput(hue) {
                                detectTapGestures { offset ->
                                    val s = (offset.x / size.width).coerceIn(0f, 1f)
                                    val v = 1f - (offset.y / size.height).coerceIn(0f, 1f)
                                    onHsvChange(hue, s, v, true)
                                }
                            }
                            .pointerInput(hue) {
                                detectDragGestures(
                                    onDragEnd = { onHsvChange(hue, sat, value, true) }
                                ) { change, _ ->
                                    change.consume()
                                    val s = (change.position.x / size.width).coerceIn(0f, 1f)
                                    val v = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                                    onHsvChange(hue, s, v, false)
                                }
                            }
                    ) {
                        drawRect(brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)))
                        drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        val cx = sat * size.width
                        val cy = (1f - value) * size.height
                        drawCircle(Color.Black.copy(alpha = 0.45f), radius = 13f, center = Offset(cx, cy), style = Stroke(3.5f))
                        drawCircle(Color.White, radius = 12f, center = Offset(cx, cy), style = Stroke(2.2f))
                    }
                }

                // Clean Pill Hue Bar
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .border(0.5.dp, TechBorder, RoundedCornerShape(11.dp))
                        .pointerInput(sat, value) {
                            detectTapGestures { offset ->
                                val h = ((offset.x / size.width).coerceIn(0f, 1f)) * 360f
                                onHsvChange(h, sat, value, true)
                            }
                        }
                        .pointerInput(sat, value) {
                            detectDragGestures(
                                onDragEnd = { onHsvChange(hue, sat, value, true) }
                            ) { change, _ ->
                                change.consume()
                                val h = ((change.position.x / size.width).coerceIn(0f, 1f)) * 360f
                                onHsvChange(h, sat, value, false)
                            }
                        }
                ) {
                    val spectrum = listOf(
                        Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                    )
                    drawRect(brush = Brush.horizontalGradient(spectrum))
                    val hx = ((hue / 360f).coerceIn(0f, 1f) * size.width).coerceIn(11f, size.width - 11f)
                    drawCircle(Color.Black.copy(alpha = 0.4f), radius = 9.5f, center = Offset(hx, size.height * 0.5f), style = Stroke(3f))
                    drawCircle(ChalkWhite, radius = 8.5f, center = Offset(hx, size.height * 0.5f), style = Stroke(2.2f))
                }
            } else {
                val r = AndroidColor.red(activeColorArgb)
                val g = AndroidColor.green(activeColorArgb)
                val b = AndroidColor.blue(activeColorArgb)

                RgbChannelSlider("R", r, Color(0xFFE55353)) { nr ->
                    onSelectArgb(AndroidColor.rgb(nr, g, b))
                }
                RgbChannelSlider("G", g, Color(0xFF4CD98B)) { ng ->
                    onSelectArgb(AndroidColor.rgb(r, ng, b))
                }
                RgbChannelSlider("B", b, Color(0xFF4A9EFF)) { nb ->
                    onSelectArgb(AndroidColor.rgb(r, g, nb))
                }

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        hexInput = raw.uppercase().take(7)
                        val clean = hexInput.removePrefix("#")
                        if (clean.length == 6) {
                            runCatching {
                                val parsed = clean.toInt(16) or (0xFF shl 24)
                                onSelectArgb(parsed)
                            }
                        }
                    },
                    label = { Text("Hex") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VoltLime,
                        unfocusedBorderColor = TechBorder,
                        focusedTextColor = ChalkWhite,
                        unfocusedTextColor = ChalkWhite
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Harmony Dots
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Harmony", style = MaterialTheme.typography.labelSmall, color = SilverText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    harmonies.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(0.5.dp, TechBorderBright, CircleShape)
                                .clickable { onSelectArgb(argb) }
                        )
                    }
                }
            }

            // Recent Colors
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("History", style = MaterialTheme.typography.labelSmall, color = SilverText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    recentColors.forEach { argb ->
                        val isCur = (argb and 0xFFFFFF) == (activeColorArgb and 0xFFFFFF)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (isCur) 2.dp else 0.5.dp,
                                    color = if (isCur) VoltLime else TechBorderBright,
                                    shape = CircleShape
                                )
                                .clickable { onSelectArgb(argb) }
                        )
                    }
                }
            }

            // Saved Swatches
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Palette", style = MaterialTheme.typography.labelSmall, color = SilverText)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CassetteSlate)
                            .clickable(onClick = onSaveSwatch)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Add, null, tint = VoltLime, modifier = Modifier.size(14.dp))
                        Text("Save", style = MaterialTheme.typography.labelSmall, color = ChalkWhite)
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    customSwatches.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(argb))
                                .border(0.5.dp, TechBorderBright, RoundedCornerShape(8.dp))
                                .clickable { onSelectArgb(argb) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RgbChannelSlider(
    channel: String,
    value: Int,
    color: Color,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(channel, style = MaterialTheme.typography.labelMedium, color = SilverText, modifier = Modifier.width(14.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(thumbColor = ChalkWhite, activeTrackColor = color, inactiveTrackColor = CassetteSlate),
            modifier = Modifier.weight(1f).height(26.dp)
        )
        Text(value.toString(), style = MaterialTheme.typography.labelSmall, color = ChalkWhite, modifier = Modifier.width(28.dp))
    }
}
