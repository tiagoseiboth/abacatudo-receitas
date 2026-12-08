package com.abacatudo.receitas.ui.screens.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.domain.calculator.GoalCalculator
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.GoalPace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado da tela de boas-vindas e cálculo inicial de metas. */
data class OnboardingUiState(
    val sex: BiologicalSex = BiologicalSex.FEMALE,
    val ageText: String = "30",
    val heightText: String = "165",
    val weightText: String = "70",
    val activityLevel: ActivityLevel = ActivityLevel.MODERATE,
    val goalPace: GoalPace = GoalPace.MODERATE_500,
    val previewGoal: DailyGoal = GoalCalculator.calculate(
        sex = BiologicalSex.FEMALE,
        age = 30,
        heightCm = 165,
        weightKg = 70.0,
        activityLevel = ActivityLevel.MODERATE,
        goalPace = GoalPace.MODERATE_500,
    ),
    val validationError: String? = null,
    val isSaving: Boolean = false,
) {
    val canSaveAutoGoal: Boolean get() = validationError == null && !isSaving
}

/** ViewModel responsável pela coleta biométrica inicial e persistência da meta no onboarding. */
class OnboardingViewModel(
    private val profileRepository: ProfileRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun onSexChange(sex: BiologicalSex) {
        updateAndRecalculate { it.copy(sex = sex) }
    }

    fun onAgeChange(value: String) {
        updateAndRecalculate { it.copy(ageText = value) }
    }

    fun onHeightChange(value: String) {
        updateAndRecalculate { it.copy(heightText = value) }
    }

    fun onWeightChange(value: String) {
        updateAndRecalculate { it.copy(weightText = value) }
    }

    fun onActivityLevelChange(activityLevel: ActivityLevel) {
        updateAndRecalculate { it.copy(activityLevel = activityLevel) }
    }

    fun onGoalPaceChange(goalPace: GoalPace) {
        updateAndRecalculate { it.copy(goalPace = goalPace) }
    }

    fun saveCalculatedGoal(onSuccess: () -> Unit) {
        val current = _uiState.value
        val parsed = parseBiometrics(current) ?: return
        if (current.isSaving) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val goal = profileRepository.calculateAutoGoal(
                    sex = current.sex,
                    age = parsed.age,
                    heightCm = parsed.heightCm,
                    weightKg = parsed.weightKg,
                    activityLevel = current.activityLevel,
                    goalPace = current.goalPace,
                )
                profileRepository.saveProfile(
                    UserProfileEntity(
                        id = 1,
                        sex = current.sex,
                        age = parsed.age,
                        heightCm = parsed.heightCm,
                        weightKg = parsed.weightKg,
                        activityLevel = current.activityLevel,
                        goalPace = current.goalPace,
                        useAutoGoal = true,
                        calorieGoal = goal.calorieGoal,
                        proteinGoalG = goal.proteinGoalG,
                        carbsGoalG = goal.carbsGoalG,
                        fatGoalG = goal.fatGoalG,
                        onboardingCompleted = true,
                    ),
                )
                onSuccess()
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun skipOnboarding(onSuccess: () -> Unit) {
        val current = _uiState.value
        if (current.isSaving) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val parsed = parseBiometrics(current)
                profileRepository.saveProfile(
                    UserProfileEntity(
                        id = 1,
                        sex = current.sex,
                        age = parsed?.age ?: DEFAULT_AGE,
                        heightCm = parsed?.heightCm ?: DEFAULT_HEIGHT_CM,
                        weightKg = parsed?.weightKg ?: DEFAULT_WEIGHT_KG,
                        activityLevel = current.activityLevel,
                        goalPace = current.goalPace,
                        useAutoGoal = false,
                        calorieGoal = DEFAULT_KCAL,
                        proteinGoalG = DEFAULT_PROTEIN_G,
                        carbsGoalG = DEFAULT_CARBS_G,
                        fatGoalG = DEFAULT_FAT_G,
                        onboardingCompleted = true,
                    ),
                )
                onSuccess()
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    private fun updateAndRecalculate(transform: (OnboardingUiState) -> OnboardingUiState) {
        _uiState.update { prev ->
            val next = transform(prev)
            val error = validateBiometrics(next)
            val parsed = if (error == null) parseBiometrics(next) else null
            val recalculated = if (parsed != null) {
                profileRepository.calculateAutoGoal(
                    sex = next.sex,
                    age = parsed.age,
                    heightCm = parsed.heightCm,
                    weightKg = parsed.weightKg,
                    activityLevel = next.activityLevel,
                    goalPace = next.goalPace,
                )
            } else {
                next.previewGoal
            }
            next.copy(
                previewGoal = recalculated,
                validationError = error,
            )
        }
    }

    private fun validateBiometrics(state: OnboardingUiState): String? {
        val age = state.ageText.trim().toIntOrNull()
        if (age == null || age !in 12..120) {
            return "Informe uma idade válida entre 12 e 120 anos."
        }
        val height = state.heightText.trim().toIntOrNull()
        if (height == null || height !in 100..250) {
            return "Informe uma altura válida em cm (100 a 250)."
        }
        val weight = state.weightText.trim().replace(',', '.').toDoubleOrNull()
        if (weight == null || !weight.isFinite() || weight !in 25.0..350.0) {
            return "Informe um peso válido em kg (25 a 350)."
        }
        return null
    }

    private fun parseBiometrics(state: OnboardingUiState): ParsedBiometrics? {
        if (validateBiometrics(state) != null) return null
        return ParsedBiometrics(
            age = state.ageText.trim().toInt(),
            heightCm = state.heightText.trim().toInt(),
            weightKg = state.weightText.trim().replace(',', '.').toDouble(),
        )
    }

    private data class ParsedBiometrics(
        val age: Int,
        val heightCm: Int,
        val weightKg: Double,
    )

    private companion object {
        const val DEFAULT_AGE = 30
        const val DEFAULT_HEIGHT_CM = 170
        const val DEFAULT_WEIGHT_KG = 70.0
        const val DEFAULT_KCAL = 2000
        const val DEFAULT_PROTEIN_G = 150
        const val DEFAULT_CARBS_G = 200
        const val DEFAULT_FAT_G = 67
    }
}
