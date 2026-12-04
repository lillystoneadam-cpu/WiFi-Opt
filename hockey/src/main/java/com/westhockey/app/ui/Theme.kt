package com.westhockey.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Turf = Color(0xFF0B3D91)
val TurfDark = Color(0xFF8FB3FF)
val Lime = Color(0xFF7CB342)
val WinColour = Color(0xFF2E7D32)
val DrawColour = Color(0xFFF9A825)
val LossColour = Color(0xFFC62828)

private val Light = lightColorScheme(
    primary = Turf,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E2FF),
    onPrimaryContainer = Color(0xFF001A43),
    secondary = Color(0xFF4C7A1F),
    secondaryContainer = Color(0xFFD5F0B5),
    tertiary = Color(0xFF00796B),
)

private val Dark = darkColorScheme(
    primary = TurfDark,
    onPrimary = Color(0xFF002E6C),
    primaryContainer = Color(0xFF1B3F7A),
    onPrimaryContainer = Color(0xFFD9E2FF),
    secondary = Color(0xFFB0D58A),
    secondaryContainer = Color(0xFF365314),
    tertiary = Color(0xFF6FD8C6),
)

@Composable
fun WestHockeyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

fun outcomeColour(c: Char) = when (c) { 'W' -> WinColour; 'D' -> DrawColour; else -> LossColour }
