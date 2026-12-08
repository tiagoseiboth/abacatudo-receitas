package com.abacatudo.receitas.domain.calculator

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeightRecalcPolicyTest {

    @Test
    fun `suggests recalculation only when auto goal is active and delta reaches 1kg`() {
        assertFalse(WeightRecalcPolicy.shouldSuggestRecalculation(75.0, 74.4, useAutoGoal = true))
        assertTrue(WeightRecalcPolicy.shouldSuggestRecalculation(75.0, 74.0, useAutoGoal = true))
        assertTrue(WeightRecalcPolicy.shouldSuggestRecalculation(75.0, 76.2, useAutoGoal = true))
        assertFalse(WeightRecalcPolicy.shouldSuggestRecalculation(75.0, 70.0, useAutoGoal = false))
        assertFalse(WeightRecalcPolicy.shouldSuggestRecalculation(null, 70.0, useAutoGoal = true))
    }
}
