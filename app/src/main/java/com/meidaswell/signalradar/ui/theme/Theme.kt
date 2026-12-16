package com.meidaswell.signalradar.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DarkColors = darkColorScheme(
    primary = Color(0xFF00E5FF),
    onPrimary = Color(0xFF001F24),
    primaryContainer = Color(0xFF00363D),
    onPrimaryContainer = Color(0xFF9BEFFF),
    secondary = Color(0xFF39FF14),
    onSecondary = Color(0xFF002200),
    secondaryContainer = Color(0xFF0E3B0A),
    onSecondaryContainer = Color(0xFFB6FFA8),
    tertiary = Color(0xFFFFEA00),
    onTertiary = Color(0xFF1F1A00),
    background = Color(0xFF05070A),
    onBackground = Color(0xFFE6F1F5),
    surface = Color(0xFF0E141B),
    onSurface = Color(0xFFE6F1F5),
    surfaceVariant = Color(0xFF16202B),
    onSurfaceVariant = Color(0xFFB8C7D1),
    error = Color(0xFFFF4D6D),
    onError = Color(0xFF2B0008),
    outline = Color(0xFF33424F),
    outlineVariant = Color(0xFF25323D)
)

private val LargeTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 18.sp,
        lineHeight = 25.sp
    ),
    bodySmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    labelLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun SignalRadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = LargeTypography,
        content = content
    )
}
