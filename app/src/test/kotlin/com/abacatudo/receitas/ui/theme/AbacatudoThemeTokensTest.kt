package com.abacatudo.receitas.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class AbacatudoThemeTokensTest {

    @Test
    fun `light and dark palettes match avocado spec hex codes`() {
        assertEquals(Color(0xFFF5FBE9), AvocadoLightColors.background)
        assertEquals(Color(0xFF568F2D), AvocadoLightColors.primary)
        assertEquals(Color(0xFFDFF2B8), AvocadoLightColors.primaryContainer)
        assertEquals(Color(0xFF121A10), AvocadoDarkColors.background)
        assertEquals(Color(0xFFA7D96C), AvocadoDarkColors.primary)
    }

    @Test
    fun `light and dark surface and text tokens match avocado spec`() {
        assertEquals(Color(0xFFFFFFFF), AvocadoLightColors.surface)
        assertEquals(Color(0xFFDCEBC7), AvocadoLightColors.outline)
        assertEquals(Color(0xFF1C2E14), AvocadoLightColors.onBackground)
        assertEquals(Color(0xFF4B6440), AvocadoLightColors.onSurfaceVariant)

        assertEquals(Color(0xFF1A2617), AvocadoDarkColors.surface)
        assertEquals(Color(0xFF2A3C24), AvocadoDarkColors.outline)
        assertEquals(Color(0xFF14240D), AvocadoDarkColors.onPrimary)
    }

    @Test
    fun `macro and accent colors match avocado spec`() {
        assertEquals(Color(0xFF2B8A6E), AvocadoLightMacroColors.proteinColor)
        assertEquals(Color(0xFFE5A91A), AvocadoLightMacroColors.carbsColor)
        assertEquals(Color(0xFFDF4E42), AvocadoLightMacroColors.fatColor)
        assertEquals(Color(0xFF8C4B1E), AvocadoLightMacroColors.pitAccentColor)
        assertEquals(Color(0xFFDCEBC7), AvocadoLightMacroColors.cardBorderColor)
        assertEquals(Color(0xFF2A3C24), AvocadoDarkMacroColors.cardBorderColor)
    }
}
