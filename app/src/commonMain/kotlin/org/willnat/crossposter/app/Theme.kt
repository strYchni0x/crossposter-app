package org.willnat.crossposter.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Farben wie FullTXT: ein einziger Akzent (Neongruen) auf fast schwarzem Grund, im Hellen Dunkelgruen.
private val NeonGreen = Color(0xFF5DEF88)
private val GreenOnLight = Color(0xFF005B16)
private val Night = Color(0xFF0A0E14)
private val NightCard = Color(0xFF141A22)
private val NightDialog = Color(0xFF1A2029)

internal val DarkColors = darkColorScheme(
    primary = NeonGreen,
    onPrimary = Night,
    primaryContainer = Color(0xFF0E3D20),
    onPrimaryContainer = NeonGreen,
    inversePrimary = GreenOnLight,
    secondary = NeonGreen,
    onSecondary = Night,
    secondaryContainer = Color(0xFF16351F),
    onSecondaryContainer = Color(0xFFA8F0BF),
    tertiary = NeonGreen,
    onTertiary = Night,
    tertiaryContainer = Color(0xFF16351F),
    onTertiaryContainer = Color(0xFFA8F0BF),
    background = Night,
    onBackground = Color(0xFFEFF2F5),
    surface = Night,
    onSurface = Color(0xFFEFF2F5),
    surfaceVariant = NightCard,
    onSurfaceVariant = Color(0xFF9AA0A9),
    surfaceTint = NeonGreen,
    inverseSurface = Color(0xFFEFF2F5),
    inverseOnSurface = Night,
    // Heller als bei FullTXT, damit der Rahmen der Eingabefelder erkennbar bleibt.
    outline = Color(0xFF5F6B77),
    outlineVariant = Color(0xFF2C3641),
    surfaceBright = Color(0xFF2C3641),
    surfaceDim = Night,
    surfaceContainerLowest = Color(0xFF06090D),
    surfaceContainerLow = Color(0xFF10151C),
    surfaceContainer = NightCard,
    surfaceContainerHigh = NightDialog,
    // Karten. Muss sich von surfaceVariant unterscheiden: Material leitet die Textfarbe aus dem Farbwert ab
    // und naehme sonst das blasse onSurfaceVariant.
    surfaceContainerHighest = Color(0xFF151B23),
)

internal val LightColors = lightColorScheme(
    primary = GreenOnLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF7BF8A0),
    onPrimaryContainer = Color(0xFF002109),
    inversePrimary = NeonGreen,
    secondary = GreenOnLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC6F0CE),
    onSecondaryContainer = Color(0xFF002109),
    tertiary = GreenOnLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC6F0CE),
    onTertiaryContainer = Color(0xFF002109),
    background = Color(0xFFF7F9F8),
    onBackground = Night,
    surface = Color(0xFFF7F9F8),
    onSurface = Night,
    surfaceVariant = Color(0xFFE1E6E3),
    onSurfaceVariant = Color(0xFF424846),
    surfaceTint = GreenOnLight,
    inverseSurface = NightCard,
    inverseOnSurface = Color(0xFFEFF2F5),
    outline = Color(0xFF727872),
    outlineVariant = Color(0xFFC3C9C5),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD8DDDA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F4F2),
    surfaceContainer = Color(0xFFECF0ED),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE8EDEA),
)

@Composable
internal fun CrossposterTheme(dark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
