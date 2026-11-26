package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CassetteDarkColorScheme = darkColorScheme(
    primary = VoltLime,
    onPrimary = ChalkWhite,
    primaryContainer = CassetteModule,
    onPrimaryContainer = ChalkWhite,
    secondary = SignalOrange,
    onSecondary = CassetteVoid,
    secondaryContainer = CassetteSlate,
    onSecondaryContainer = ChalkWhite,
    tertiary = CrtCyan,
    onTertiary = CassetteVoid,
    background = CassetteVoid,
    onBackground = ChalkWhite,
    surface = CassetteDeck,
    onSurface = ChalkWhite,
    surfaceVariant = CassetteSlate,
    onSurfaceVariant = SilverText,
    outline = TechBorder,
    outlineVariant = TechBorderBright,
    error = DangerRed,
    onError = ChalkWhite
)

val CassetteShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CassetteInkTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CassetteDarkColorScheme,
        typography = CassetteTypography,
        shapes = CassetteShapes,
        content = content
    )
}
