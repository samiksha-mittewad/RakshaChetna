package com.rakshachetna.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val defaults = Typography()

internal val SafetyTypography = defaults.copy(
    headlineLarge = defaults.headlineLarge.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.7).sp
    ),
    headlineSmall = defaults.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = defaults.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = defaults.labelLarge.copy(fontWeight = FontWeight.SemiBold)
)
