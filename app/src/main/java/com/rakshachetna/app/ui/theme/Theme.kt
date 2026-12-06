package com.rakshachetna.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEBE0FA),
    onPrimaryContainer = Color(0xFF311C53),
    secondaryContainer = Color(0xFFEAE1F3),
    onSecondaryContainer = Color(0xFF312440),
    background = Color(0xFFF8F6FA),
    onBackground = Ink,
    surface = Color(0xFFFEFCFF),
    onSurface = Ink,
    surfaceVariant = Color(0xFFECE5F0),
    onSurfaceVariant = Color(0xFF51465D),
    surfaceContainer = Color(0xFFF1ECF5),
    outlineVariant = Color(0xFFDAD0E3)
)

private val DarkColors = darkColorScheme(
    primary = Lavender,
    onPrimary = Color(0xFF31204E),
    primaryContainer = Color(0xFF402D5E),
    onPrimaryContainer = Color(0xFFF1E5FF),
    secondaryContainer = Color(0xFF42354F),
    onSecondaryContainer = Color(0xFFF0E3FC),
    background = Color(0xFF16131B),
    onBackground = Color(0xFFF0E9F4),
    surface = Color(0xFF211B29),
    onSurface = Color(0xFFF0E9F4),
    surfaceVariant = Color(0xFF342B40),
    onSurfaceVariant = Color(0xFFD0C4DA),
    surfaceContainer = Color(0xFF27202F),
    outlineVariant = Color(0xFF4E425A)
)

private val SafetyShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
internal fun RakshaChetnaTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = SafetyTypography,
        shapes = SafetyShapes,
        content = content
    )
}
