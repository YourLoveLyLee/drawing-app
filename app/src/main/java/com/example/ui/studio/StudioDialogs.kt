package com.example.ui.studio

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.data.ExportFormat
import com.example.engine.ImageFilterEngine
import com.example.engine.TextStampState
import com.example.ui.components.CassetteChip
import com.example.ui.theme.CassetteDeck
import com.example.ui.theme.CassetteElevated
import com.example.ui.theme.CassetteSlate
import com.example.ui.theme.CassetteVoid
import com.example.ui.theme.ChalkWhite
import com.example.ui.theme.SilverText
import com.example.ui.theme.TechBorder
import com.example.ui.theme.VoltLime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SignalFxDialog(
    sourceBitmap: Bitmap,
    onApply: (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    var fxTab by remember { mutableIntStateOf(0) } // 0=HSB, 1=Blur, 2=Posterize, 3=Mono, 4=Invert
    var hueShift by remember { mutableFloatStateOf(0f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var blurRadius by remember { mutableFloatStateOf(6f) }
    var posterLevels by remember { mutableFloatStateOf(5f) }

    val previewSrc = remember(sourceBitmap) {
        val scale = (320f / maxOf(sourceBitmap.width, sourceBitmap.height)).coerceAtMost(1f)
        val pw = (sourceBitmap.width * scale).roundToInt().coerceAtLeast(1)
        val ph = (sourceBitmap.height * scale).roundToInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(sourceBitmap, pw, ph, true)
    }
    var previewOut by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(fxTab, hueShift, saturation, brightness, blurRadius, posterLevels) {
        val result = withContext(Dispatchers.Default) {
            when (fxTab) {
                0 -> ImageFilterEngine.applyHsb(previewSrc, hueShift, saturation, brightness)
                1 -> ImageFilterEngine.applyBlur(previewSrc, blurRadius.roundToInt())
                2 -> ImageFilterEngine.applyPosterize(previewSrc, posterLevels.roundToInt())
                3 -> ImageFilterEngine.applyMonochrome(previewSrc)
                else -> ImageFilterEngine.applyInvert(previewSrc)
            }
        }
        val old = previewOut
        previewOut = result
        old?.recycle()
    }

    DisposableEffect(Unit) {
        onDispose {
            previewSrc.recycle()
            previewOut?.recycle()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CassetteDeck,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text("Adjustments", style = MaterialTheme.typography.titleLarge, color = ChalkWhite)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CassetteVoid)
                        .border(0.5.dp, TechBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    previewOut?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Filter Preview",
                            modifier = Modifier.fillMaxWidth().height(136.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("HSB", "Blur", "Posterize", "Mono", "Invert").forEachIndexed { idx, label ->
                        CassetteChip(
                            label = label,
                            selected = fxTab == idx,
                            onClick = { fxTab = idx }
                        )
                    }
                }

                when (fxTab) {
                    0 -> {
                        FxSlider("Hue", "${hueShift.roundToInt()}°", hueShift, -180f..180f) { hueShift = it }
                        FxSlider("Saturation", "${(saturation * 100).roundToInt()}%", saturation, 0f..2f) { saturation = it }
                        FxSlider("Brightness", "${(brightness * 100).roundToInt()}%", brightness, -0.5f..0.5f) { brightness = it }
                    }
                    1 -> FxSlider("Radius", "${blurRadius.roundToInt()} px", blurRadius, 1f..28f) { blurRadius = it }
                    2 -> FxSlider("Levels", "${posterLevels.roundToInt()}", posterLevels, 2f..12f) { posterLevels = it }
                    else -> Text(
                        text = if (fxTab == 3) "Converts the active layer to monochrome luminance." else "Inverts colors while preserving transparency.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverText
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val fullResult = when (fxTab) {
                        0 -> ImageFilterEngine.applyHsb(sourceBitmap, hueShift, saturation, brightness)
                        1 -> ImageFilterEngine.applyBlur(sourceBitmap, blurRadius.roundToInt())
                        2 -> ImageFilterEngine.applyPosterize(sourceBitmap, posterLevels.roundToInt())
                        3 -> ImageFilterEngine.applyMonochrome(sourceBitmap)
                        else -> ImageFilterEngine.applyInvert(sourceBitmap)
                    }
                    onApply(fullResult)
                },
                colors = ButtonDefaults.buttonColors(containerColor = VoltLime, contentColor = ChalkWhite),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Apply", style = MaterialTheme.typography.labelLarge)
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
private fun FxSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = SilverText)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = ChalkWhite)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = ChalkWhite, activeTrackColor = VoltLime, inactiveTrackColor = CassetteSlate),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
fun TimelapseReplayDialog(
    frames: List<Bitmap>,
    onDismiss: () -> Unit
) {
    var currentIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var speedMultiplier by remember { mutableIntStateOf(2) }

    LaunchedEffect(isPlaying, speedMultiplier, frames.size) {
        if (!isPlaying || frames.size <= 1) return@LaunchedEffect
        while (isPlaying) {
            delay((240L / speedMultiplier).coerceAtLeast(45L))
            currentIndex = (currentIndex + 1) % frames.size
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CassetteDeck,
        shape = RoundedCornerShape(18.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Time-lapse Replay", style = MaterialTheme.typography.titleLarge, color = ChalkWhite)
                Text("${currentIndex + 1}/${frames.size.coerceAtLeast(1)}", style = MaterialTheme.typography.labelSmall, color = SilverText)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CassetteVoid)
                        .border(0.5.dp, TechBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = frames.getOrNull(currentIndex)
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Timelapse Frame",
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Text("No frames recorded yet", style = MaterialTheme.typography.bodyMedium, color = SilverText)
                    }
                }

                if (frames.size > 1) {
                    Slider(
                        value = currentIndex.toFloat(),
                        onValueChange = {
                            isPlaying = false
                            currentIndex = it.roundToInt().coerceIn(0, frames.lastIndex)
                        },
                        valueRange = 0f..frames.lastIndex.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = ChalkWhite, activeTrackColor = VoltLime, inactiveTrackColor = CassetteSlate),
                        modifier = Modifier.height(28.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { isPlaying = !isPlaying },
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(VoltLime)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = ChalkWhite
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 4).forEach { spd ->
                            CassetteChip(
                                label = "${spd}x",
                                selected = speedMultiplier == spd,
                                onClick = { speedMultiplier = spd }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = VoltLime, style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
fun TextStampDialog(
    state: TextStampState,
    onUpdate: ((TextStampState) -> TextStampState) -> Unit,
    onCommit: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CassetteDeck,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text("Add Text", style = MaterialTheme.typography.titleLarge, color = ChalkWhite)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.text,
                    onValueChange = { txt -> onUpdate { it.copy(text = txt) } },
                    label = { Text("Text") },
                    maxLines = 3,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VoltLime,
                        unfocusedBorderColor = TechBorder,
                        focusedTextColor = ChalkWhite,
                        unfocusedTextColor = ChalkWhite
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Typeface", style = MaterialTheme.typography.labelSmall, color = SilverText)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Chakra", "Grotesk", "Mono", "Serif").forEachIndexed { idx, label ->
                        CassetteChip(
                            label = label,
                            selected = state.fontIndex == idx,
                            onClick = { onUpdate { it.copy(fontIndex = idx) } }
                        )
                    }
                }

                FxSlider("Size", "${state.fontSizePx.roundToInt()} px", state.fontSizePx, 20f..280f) { s ->
                    onUpdate { it.copy(fontSizePx = s) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Bold", style = MaterialTheme.typography.bodyMedium, color = ChalkWhite)
                        Switch(
                            checked = state.isBold,
                            onCheckedChange = { b -> onUpdate { it.copy(isBold = b) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = ChalkWhite, checkedTrackColor = VoltLime)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Italic", style = MaterialTheme.typography.bodyMedium, color = ChalkWhite)
                        Switch(
                            checked = state.isItalic,
                            onCheckedChange = { i -> onUpdate { it.copy(isItalic = i) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = ChalkWhite, checkedTrackColor = VoltLime)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onCommit,
                colors = ButtonDefaults.buttonColors(containerColor = VoltLime, contentColor = ChalkWhite),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Add", style = MaterialTheme.typography.labelLarge)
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
fun ExportDialog(
    projectTitle: String,
    width: Int,
    height: Int,
    onExportGallery: (ExportFormat) -> Unit,
    onShare: (ExportFormat) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFormat by remember { mutableStateOf(ExportFormat.PNG_SOLID) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CassetteDeck,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text("Share & Export", style = MaterialTheme.typography.titleLarge, color = ChalkWhite)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "$projectTitle · ${width}×${height} px",
                    style = MaterialTheme.typography.labelMedium,
                    color = SilverText
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportFormat.entries.forEach { fmt ->
                        val active = fmt == selectedFormat
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CassetteElevated else CassetteSlate)
                                .border(
                                    width = if (active) 1.dp else 0.5.dp,
                                    color = if (active) VoltLime else TechBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { selectedFormat = fmt }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = fmt.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (active) ChalkWhite else SilverText,
                                modifier = Modifier.weight(1f)
                            )
                            if (active) {
                                Icon(Icons.Default.Check, null, tint = VoltLime, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onShare(selectedFormat) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, TechBorder)
                ) {
                    Icon(Icons.Default.Share, null, tint = ChalkWhite, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share", color = ChalkWhite, style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = { onExportGallery(selectedFormat) },
                    colors = ButtonDefaults.buttonColors(containerColor = VoltLime, contentColor = ChalkWhite),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SilverText)
            }
        }
    )
}
