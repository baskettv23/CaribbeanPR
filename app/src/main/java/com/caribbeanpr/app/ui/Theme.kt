package com.caribbeanpr.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val ElectricBlue = Color(0xFF2979FF)
val Violet = Color(0xFF9D4EDD)
val AccentBrush = Brush.horizontalGradient(listOf(ElectricBlue, Violet))

private val DarkScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    secondary = Violet,
    onSecondary = Color.White,
    tertiary = Color(0xFF00E5FF),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0D0F17),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF161A26),
    onSurfaceVariant = Color(0xFFB8BED3),
    outline = Color(0xFF2A3045),
    error = Color(0xFFFF5370),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF1565FF),
    onPrimary = Color.White,
    secondary = Color(0xFF7B2CBF),
    onSecondary = Color.White,
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF0D0F17),
    surface = Color.White,
    onSurface = Color(0xFF0D0F17),
    surfaceVariant = Color(0xFFE6E9F2),
    onSurfaceVariant = Color(0xFF4A5068),
    outline = Color(0xFFC5CAD9),
    error = Color(0xFFD32F45),
)

@Composable
fun CaribbeanTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
}
