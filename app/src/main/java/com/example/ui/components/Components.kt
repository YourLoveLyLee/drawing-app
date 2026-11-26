package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CassetteDeck
import com.example.ui.theme.CassetteElevated
import com.example.ui.theme.CassetteModule
import com.example.ui.theme.CassetteSlate
import com.example.ui.theme.ChalkWhite
import com.example.ui.theme.SilverText
import com.example.ui.theme.TechBorder
import com.example.ui.theme.VoltLime

val ChamferSmallShape = RoundedCornerShape(10.dp)
val ChamferMediumShape = RoundedCornerShape(16.dp)

@Composable
fun CassetteLed(
    active: Boolean,
    activeColor: Color = VoltLime,
    inactiveColor: Color = TechBorder,
    size: Dp = 5.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (active) activeColor else inactiveColor)
    )
}

@Composable
fun CassetteTag(
    text: String,
    accentColor: Color = VoltLime,
    backgroundColor: Color = CassetteSlate,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        CassetteLed(active = true, activeColor = accentColor, size = 4.dp)
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = SilverText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CassettePanel(
    modifier: Modifier = Modifier,
    shape: Shape = ChamferMediumShape,
    containerColor: Color = CassetteDeck.copy(alpha = 0.92f),
    borderColor: Color = TechBorder,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        border = BorderStroke(0.5.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 12.dp
    ) {
        content()
    }
}

@Composable
fun CassetteActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accentColor: Color = VoltLime,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit
) {
    val bg = when {
        !enabled -> CassetteSlate.copy(alpha = 0.4f)
        selected -> accentColor
        else -> CassetteSlate
    }
    val fg = when {
        !enabled -> SilverText.copy(alpha = 0.4f)
        else -> ChalkWhite
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp),
        shape = ChamferSmallShape,
        color = bg,
        contentColor = fg,
        border = if (selected) null else BorderStroke(0.5.dp, TechBorder)
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            content = content
        )
    }
}

@Composable
fun CassetteChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = VoltLime
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accentColor.copy(alpha = 0.22f) else CassetteSlate)
            .border(
                width = 0.5.dp,
                color = if (selected) accentColor else TechBorder,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) ChalkWhite else SilverText,
            maxLines = 1
        )
    }
}
