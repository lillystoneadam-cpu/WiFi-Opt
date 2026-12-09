package com.lillystone.under30.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Runway = Color(0xFFFFD400)
val Ink = Color(0xFF141414)
val Stamp = Color(0xFFD7262B)
val Sky = Color(0xFF1E6FE8)

private val Light = lightColorScheme(
    primary = Runway,
    onPrimary = Ink,
    primaryContainer = Color(0xFFFFF1A8),
    onPrimaryContainer = Ink,
    secondary = Sky,
    onSecondary = Color.White,
    tertiary = Stamp,
    background = Color(0xFFF5F3EE),
    onBackground = Ink,
    surface = Color(0xFFF5F3EE),
    onSurface = Ink,
    surfaceVariant = Color(0xFFEAE6DC),
    onSurfaceVariant = Color(0xFF55524B),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    outline = Color(0xFFCFC9BB),
    outlineVariant = Color(0xFFE3DED2),
)

private val Dark = darkColorScheme(
    primary = Runway,
    onPrimary = Ink,
    primaryContainer = Color(0xFF3A3200),
    onPrimaryContainer = Runway,
    secondary = Color(0xFF8AB4F8),
    onSecondary = Ink,
    tertiary = Color(0xFFFF6B6E),
    background = Color(0xFF0E0E0F),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF0E0E0F),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF242426),
    onSurfaceVariant = Color(0xFFB0ADA6),
    surfaceContainer = Color(0xFF1A1A1C),
    surfaceContainerHigh = Color(0xFF202022),
    surfaceContainerLow = Color(0xFF161618),
    outline = Color(0xFF3A3A3D),
    outlineVariant = Color(0xFF2C2C2F),
)

private val base = Typography()
private val Type = base.copy(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

val PriceStyle = TextStyle(fontWeight = FontWeight.Black, letterSpacing = (-1).sp)

@Composable
fun Under30Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = Type, content = content)
}
