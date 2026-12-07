package com.cikti.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Acik = lightColorScheme(
    primary = Color(0xFFD9530A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE2D2),
    onPrimaryContainer = Color(0xFF4A1A00),
    inversePrimary = Color(0xFFFFB590),
    secondary = Color(0xFF77574A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE6DC),
    onSecondaryContainer = Color(0xFF2C160D),
    tertiary = Color(0xFF5E6135),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE4E6AE),
    onTertiaryContainer = Color(0xFF1B1D00),
    background = Color(0xFFFBF8F6),
    onBackground = Color(0xFF201A17),
    surface = Color(0xFFFBF8F6),
    onSurface = Color(0xFF201A17),
    surfaceVariant = Color(0xFFF3EBE6),
    onSurfaceVariant = Color(0xFF53443D),
    surfaceTint = Color(0xFFD9530A),
    inverseSurface = Color(0xFF362F2C),
    inverseOnSurface = Color(0xFFFBEEE9),
    outline = Color(0xFF85736B),
    outlineVariant = Color(0xFFD8C2B9),
    surfaceBright = Color(0xFFFBF8F6),
    surfaceDim = Color(0xFFE0D8D4),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F2EF),
    surfaceContainer = Color(0xFFF3ECE8),
    surfaceContainerHigh = Color(0xFFEDE6E2),
    surfaceContainerHighest = Color(0xFFE7E0DC),
)

private val Koyu = darkColorScheme(
    primary = Color(0xFFFFB590),
    onPrimary = Color(0xFF552000),
    primaryContainer = Color(0xFF7A3000),
    onPrimaryContainer = Color(0xFFFFDBCB),
    inversePrimary = Color(0xFFD9530A),
    secondary = Color(0xFFE7BDAD),
    onSecondary = Color(0xFF442A1F),
    secondaryContainer = Color(0xFF5D4034),
    onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFFC8CA94),
    onTertiary = Color(0xFF30320B),
    tertiaryContainer = Color(0xFF464920),
    onTertiaryContainer = Color(0xFFE4E6AE),
    background = Color(0xFF181210),
    onBackground = Color(0xFFEDE0DA),
    surface = Color(0xFF181210),
    onSurface = Color(0xFFEDE0DA),
    surfaceVariant = Color(0xFF53443D),
    onSurfaceVariant = Color(0xFFD8C2B9),
    surfaceTint = Color(0xFFFFB590),
    inverseSurface = Color(0xFFEDE0DA),
    inverseOnSurface = Color(0xFF362F2C),
    outline = Color(0xFFA08D85),
    outlineVariant = Color(0xFF53443D),
    surfaceBright = Color(0xFF3F3734),
    surfaceDim = Color(0xFF181210),
    surfaceContainerLowest = Color(0xFF120D0B),
    surfaceContainerLow = Color(0xFF201A17),
    surfaceContainer = Color(0xFF241E1B),
    surfaceContainerHigh = Color(0xFF2F2825),
    surfaceContainerHighest = Color(0xFF3A332F),
)

val Yesil = Color(0xFF2E7D32)
val Amber = Color(0xFFB26A00)

@Composable
fun CiktiTema(icerik: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Koyu else Acik, content = icerik)
}
