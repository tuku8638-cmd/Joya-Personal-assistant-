package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val JoyaDarkColorScheme = darkColorScheme(
    primary = JoyaNeonPurple,
    onPrimary = JoyaOnPrimaryDark,
    primaryContainer = JoyaSurfaceElevated,
    onPrimaryContainer = JoyaTextPrimary,
    secondary = JoyaHoloCyan,
    onSecondary = JoyaObsidian,
    secondaryContainer = Color(0xFF142A3E),
    onSecondaryContainer = JoyaHoloCyan,
    tertiary = JoyaOrchidRose,
    onTertiary = JoyaObsidian,
    background = JoyaObsidian,
    onBackground = JoyaTextPrimary,
    surface = JoyaDeepViolet,
    onSurface = JoyaTextPrimary,
    surfaceVariant = JoyaSurfaceCard,
    onSurfaceVariant = JoyaTextSecondary,
    outline = JoyaBorderViolet,
    error = JoyaCoralError,
    onError = JoyaObsidian
)

private val JoyaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun JoyaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JoyaDarkColorScheme,
        typography = Typography,
        shapes = JoyaShapes,
        content = content
    )
}
