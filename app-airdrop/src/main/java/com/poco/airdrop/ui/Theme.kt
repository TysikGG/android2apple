package com.poco.airdrop.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Semantic Material 3 tonal tokens
val AirDropBlue = Color(0xFF79B8FF)
val AirDropPrimary = Color(0xFF4C9AFF)
val StatusGreen = Color(0xFF4ADE80)
val StatusAmber = Color(0xFFFBBF24)
val StatusRed = Color(0xFFF87171)

// Tonal dark surface ladder aligned with Material 3 elevation roles
val SurfaceBg = Color(0xFF0E1116)
val SurfaceContainerLow = Color(0xFF141820)
val CardBg = Color(0xFF181D26)
val SurfaceContainerHigh = Color(0xFF202632)
val SurfaceContainerHighest = Color(0xFF283040)
val CardBorder = Color(0xFF2C3545)
val TextPrimary = Color(0xFFE6EDF6)
val TextSecondary = Color(0xFF9AA6B8)

private val DarkColorScheme = darkColorScheme(
    primary = AirDropPrimary,
    onPrimary = Color(0xFF042447),
    primaryContainer = Color(0xFF0F3B6D),
    onPrimaryContainer = Color(0xFFD6E8FF),
    secondary = StatusGreen,
    onSecondary = Color(0xFF052E16),
    secondaryContainer = Color(0xFF123824),
    onSecondaryContainer = Color(0xFFC8F7D6),
    tertiary = StatusAmber,
    onTertiary = Color(0xFF332100),
    tertiaryContainer = Color(0xFF3F2E0A),
    onTertiaryContainer = Color(0xFFFDE8B2),
    background = SurfaceBg,
    onBackground = TextPrimary,
    surface = SurfaceBg,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceContainerHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = Color(0xFF0A0D11),
    surfaceContainerLow = SurfaceContainerLow,
    surfaceContainer = CardBg,
    surfaceContainerHigh = SurfaceContainerHigh,
    surfaceContainerHighest = SurfaceContainerHighest,
    outline = Color(0xFF455063),
    outlineVariant = CardBorder,
    error = StatusRed,
    onError = Color(0xFF410E0B),
    errorContainer = Color(0xFF491819),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun PocoAirDropTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        shapes = AppShapes,
        typography = AppTypography,
        content = content,
    )
}
