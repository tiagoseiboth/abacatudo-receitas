package com.abacatudo.receitas.domain.calculator

import org.junit.Assert.assertEquals
import org.junit.Test

class WaterGoalCalculatorTest {

    @Test
    fun `calculateDailyGoalMl multiplies weight by 35 and rounds to nearest 50`() {
        assertEquals(2450, WaterGoalCalculator.calculateDailyGoalMl(70.0))
        assertEquals(2500, WaterGoalCalculator.calculateDailyGoalMl(72.0)) // 2520 -> 2500
        assertEquals(2550, WaterGoalCalculator.calculateDailyGoalMl(72.5)) // 2537.5 -> 2550
    }

    @Test
    fun `calculateDailyGoalMl enforces 1500ml minimum floor and handles invalid weights`() {
        assertEquals(1500, WaterGoalCalculator.calculateDailyGoalMl(40.0))
        assertEquals(2000, WaterGoalCalculator.calculateDailyGoalMl(0.0))
        assertEquals(2000, WaterGoalCalculator.calculateDailyGoalMl(-5.0))
        assertEquals(2000, WaterGoalCalculator.calculateDailyGoalMl(Double.NaN))
    }
}
