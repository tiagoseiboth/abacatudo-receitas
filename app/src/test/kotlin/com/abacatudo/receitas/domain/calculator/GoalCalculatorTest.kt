package com.abacatudo.receitas.domain.calculator

import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.MealType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalCalculatorTest {

    @Test
    fun `mifflin st jeor male moderate activity moderate deficit calculates calories and 30 40 30 macros`() {
        val goal = GoalCalculator.calculate(
            sex = BiologicalSex.MALE,
            age = 30,
            heightCm = 175,
            weightKg = 80.0,
            activityLevel = ActivityLevel.MODERATE,
            goalPace = GoalPace.MODERATE_500,
        )

        // BMR = 10*80 + 6.25*175 - 5*30 + 5 = 1748.75
        // TDEE = 1748.75 * 1.55 = 2710.5625 -> - 500 = 2210.5625 -> 2211 kcal
        assertEquals(2211, goal.calorieGoal)
        assertEquals(166, goal.proteinGoalG)
        assertEquals(221, goal.carbsGoalG)
        assertEquals(74, goal.fatGoalG)
        assertFalse(goal.hitSafetyFloor)
    }

    @Test
    fun `mifflin st jeor female moderate activity moderate deficit calculates calories and macros`() {
        val goal = GoalCalculator.calculate(
            sex = BiologicalSex.FEMALE,
            age = 28,
            heightCm = 165,
            weightKg = 65.0,
            activityLevel = ActivityLevel.MODERATE,
            goalPace = GoalPace.MODERATE_500,
        )

        // BMR = 10*65 + 6.25*165 - 5*28 - 161 = 1380.25
        // TDEE = 1380.25 * 1.55 = 2139.3875 -> - 500 = 1639.3875 -> 1639 kcal
        assertEquals(1639, goal.calorieGoal)
        assertEquals(123, goal.proteinGoalG)
        assertEquals(164, goal.carbsGoalG)
        assertEquals(55, goal.fatGoalG)
        assertFalse(goal.hitSafetyFloor)
    }

    @Test
    fun `aggressive deficit clamps female goal at 1200 kcal safety floor with flag`() {
        val goal = GoalCalculator.calculate(
            sex = BiologicalSex.FEMALE,
            age = 35,
            heightCm = 155,
            weightKg = 48.0,
            activityLevel = ActivityLevel.SEDENTARY,
            goalPace = GoalPace.INTENSE_750,
        )

        assertEquals(1200, goal.calorieGoal)
        assertEquals(90, goal.proteinGoalG)
        assertEquals(120, goal.carbsGoalG)
        assertEquals(40, goal.fatGoalG)
        assertTrue(goal.hitSafetyFloor)
    }

    @Test
    fun `aggressive deficit clamps male goal at 1500 kcal safety floor with flag`() {
        val goal = GoalCalculator.calculate(
            sex = BiologicalSex.MALE,
            age = 40,
            heightCm = 165,
            weightKg = 55.0,
            activityLevel = ActivityLevel.SEDENTARY,
            goalPace = GoalPace.INTENSE_750,
        )

        assertEquals(1500, goal.calorieGoal)
        assertEquals(113, goal.proteinGoalG)
        assertEquals(150, goal.carbsGoalG)
        assertEquals(50, goal.fatGoalG)
        assertTrue(goal.hitSafetyFloor)
    }

    @Test
    fun `maintain pace keeps full tdee with hitSafetyFloor false`() {
        val goal = GoalCalculator.calculate(
            sex = BiologicalSex.MALE,
            age = 30,
            heightCm = 175,
            weightKg = 80.0,
            activityLevel = ActivityLevel.LIGHT,
            goalPace = GoalPace.MAINTAIN,
        )

        // BMR = 1748.75 * 1.375 = 2404.53125 -> 2405
        assertEquals(2405, goal.calorieGoal)
        assertFalse(goal.hitSafetyFloor)
    }

    @Test
    fun `domain models expose expected factors labels and household measure serialization`() {
        assertEquals(1.20, ActivityLevel.SEDENTARY.factor, 0.0001)
        assertEquals(1.375, ActivityLevel.LIGHT.factor, 0.0001)
        assertEquals(1.55, ActivityLevel.MODERATE.factor, 0.0001)
        assertEquals(1.725, ActivityLevel.INTENSE.factor, 0.0001)

        assertEquals(0, GoalPace.MAINTAIN.dailyDeficitKcal)
        assertEquals(250, GoalPace.LIGHT_250.dailyDeficitKcal)
        assertEquals(500, GoalPace.MODERATE_500.dailyDeficitKcal)
        assertEquals(750, GoalPace.INTENSE_750.dailyDeficitKcal)

        assertTrue(ActivityLevel.entries.all { it.labelPtBr.isNotBlank() })
        assertTrue(GoalPace.entries.all { it.labelPtBr.isNotBlank() })
        assertTrue(MealType.entries.all { it.labelPtBr.isNotBlank() })

        val measure = HouseholdMeasure(name = "colher de sopa", grams = 15.0)
        val encoded = Json.encodeToString(measure)
        val decoded = Json.decodeFromString<HouseholdMeasure>(encoded)
        assertEquals(measure, decoded)
    }
}
