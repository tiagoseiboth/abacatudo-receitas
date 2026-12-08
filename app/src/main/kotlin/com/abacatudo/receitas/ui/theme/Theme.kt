package com.abacatudo.receitas.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

val LocalAbacatudoColors = staticCompositionLocalOf { AvocadoLightMacroColors }

@Composable
fun AbacatudoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // Always preserve the Avocado palette (dynamicColor disabled)
    val colorScheme = if (darkTheme) AvocadoDarkColors else AvocadoLightColors
    val macroColors = if (darkTheme) AvocadoDarkMacroColors else AvocadoLightMacroColors

    CompositionLocalProvider(LocalAbacatudoColors provides macroColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AbacatudoTypography,
            content = content,
        )
    }
}
