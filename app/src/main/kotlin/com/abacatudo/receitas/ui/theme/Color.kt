package com.abacatudo.receitas.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light palette tokens
val AvocadoLightBackground = Color(0xFFF5FBE9)
val AvocadoLightCardSurface = Color(0xFFFFFFFF)
val AvocadoLightBorder = Color(0xFFDCEBC7)
val AvocadoGreenPrimary = Color(0xFF568F2D)
val AvocadoGreenDark = Color(0xFF3A661C)
val AvocadoLightContainer = Color(0xFFDFF2B8)
val AvocadoLightTextPrimary = Color(0xFF1C2E14)
val AvocadoLightTextSecondary = Color(0xFF4B6440)

// Dark palette tokens
val AvocadoDarkBackground = Color(0xFF121A10)
val AvocadoDarkCardSurface = Color(0xFF1A2617)
val AvocadoDarkBorder = Color(0xFF2A3C24)
val AvocadoDarkPrimary = Color(0xFFA7D96C)
val AvocadoDarkOnPrimary = Color(0xFF14240D)
val AvocadoDarkContainer = Color(0xFF28421B)
val AvocadoDarkTextPrimary = Color(0xFFEAF4DF)
val AvocadoDarkTextSecondary = Color(0xFFB5C9A8)

// Shared macro & mascot accent tokens
val MacroProteinColor = Color(0xFF2B8A6E)
val MacroCarbsColor = Color(0xFFE5A91A)
val MacroFatColor = Color(0xFFDF4E42)
val AvocadoPitAccentColor = Color(0xFF8C4B1E)
val WaterAccentLight = Color(0xFF1E88B8)
val WaterAccentDark = Color(0xFF5FC2EC)

@Immutable
data class AbacatudoMacroColors(
    val proteinColor: Color,
    val carbsColor: Color,
    val fatColor: Color,
    val pitAccentColor: Color,
    val cardBorderColor: Color,
    val waterColor: Color = WaterAccentLight,
)

val AvocadoLightMacroColors = AbacatudoMacroColors(
    proteinColor = MacroProteinColor,
    carbsColor = MacroCarbsColor,
    fatColor = MacroFatColor,
    pitAccentColor = AvocadoPitAccentColor,
    cardBorderColor = AvocadoLightBorder,
    waterColor = WaterAccentLight,
)

val AvocadoDarkMacroColors = AbacatudoMacroColors(
    proteinColor = MacroProteinColor,
    carbsColor = MacroCarbsColor,
    fatColor = MacroFatColor,
    pitAccentColor = AvocadoPitAccentColor,
    cardBorderColor = AvocadoDarkBorder,
    waterColor = WaterAccentDark,
)

val AvocadoLightColors: ColorScheme = lightColorScheme(
    primary = AvocadoGreenPrimary,
    onPrimary = Color.White,
    primaryContainer = AvocadoLightContainer,
    onPrimaryContainer = AvocadoGreenDark,
    secondary = AvocadoGreenDark,
    onSecondary = Color.White,
    secondaryContainer = AvocadoLightContainer,
    onSecondaryContainer = AvocadoLightTextPrimary,
    tertiary = AvocadoPitAccentColor,
    onTertiary = Color.White,
    background = AvocadoLightBackground,
    onBackground = AvocadoLightTextPrimary,
    surface = AvocadoLightCardSurface,
    onSurface = AvocadoLightTextPrimary,
    surfaceVariant = Color(0xFFEBF5D9),
    onSurfaceVariant = AvocadoLightTextSecondary,
    surfaceContainerLowest = AvocadoLightCardSurface,
    surfaceContainerLow = AvocadoLightCardSurface,
    surfaceContainer = AvocadoLightCardSurface,
    surfaceContainerHigh = Color(0xFFF0F7E2),
    surfaceContainerHighest = Color(0xFFE8F2D6),
    outline = AvocadoLightBorder,
    outlineVariant = AvocadoLightBorder,
    error = MacroFatColor,
    onError = Color.White,
)

val AvocadoDarkColors: ColorScheme = darkColorScheme(
    primary = AvocadoDarkPrimary,
    onPrimary = AvocadoDarkOnPrimary,
    primaryContainer = AvocadoDarkContainer,
    onPrimaryContainer = AvocadoLightContainer,
    secondary = Color(0xFF8BBF54),
    onSecondary = AvocadoDarkOnPrimary,
    secondaryContainer = AvocadoDarkContainer,
    onSecondaryContainer = AvocadoDarkTextPrimary,
    tertiary = Color(0xFFD08D5B),
    onTertiary = AvocadoDarkOnPrimary,
    background = AvocadoDarkBackground,
    onBackground = AvocadoDarkTextPrimary,
    surface = AvocadoDarkCardSurface,
    onSurface = AvocadoDarkTextPrimary,
    surfaceVariant = Color(0xFF22321E),
    onSurfaceVariant = AvocadoDarkTextSecondary,
    surfaceContainerLowest = AvocadoDarkBackground,
    surfaceContainerLow = AvocadoDarkCardSurface,
    surfaceContainer = AvocadoDarkCardSurface,
    surfaceContainerHigh = Color(0xFF21301D),
    surfaceContainerHighest = Color(0xFF273822),
    outline = AvocadoDarkBorder,
    outlineVariant = AvocadoDarkBorder,
    error = Color(0xFFFF7B70),
    onError = Color(0xFF3B0906),
)
