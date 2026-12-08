package com.abacatudo.receitas.ui.screens.perfil

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.SettingsDataStore
import com.abacatudo.receitas.data.local.ThemePreference
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.BodyMetricsRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.calculator.GoalCalculator
import com.abacatudo.receitas.domain.calculator.WaterGoalCalculator
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/** Estado do teste de conexão com a API do Gemini. */
sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(val message: String) : ConnectionTestState
    data class Error(val message: String) : ConnectionTestState
}

/** Estado completo da tela de Perfil e Configurações. */
data class PerfilUiState(
    val isLoading: Boolean = true,
    val useAutoGoal: Boolean = true,
    val sex: BiologicalSex = BiologicalSex.FEMALE,
    val ageText: String = "30",
    val heightText: String = "165",
    val weightText: String = "70",
    val activityLevel: ActivityLevel = ActivityLevel.MODERATE,
    val goalPace: GoalPace = GoalPace.MODERATE_500,
    val autoPreviewGoal: DailyGoal = GoalCalculator.calculate(
        sex = BiologicalSex.FEMALE,
        age = 30,
        heightCm = 165,
        weightKg = 70.0,
        activityLevel = ActivityLevel.MODERATE,
        goalPace = GoalPace.MODERATE_500,
    ),
    val manualKcalText: String = "2000",
    val manualProteinText: String = "150",
    val manualCarbsText: String = "200",
    val manualFatText: String = "67",
    val waterGoalText: String = "",
    val autoWaterGoalMl: Int = WaterGoalCalculator.calculateDailyGoalMl(70.0),
    val bodyFatPercentText: String = "",
    val goalValidationError: String? = null,
    val goalSaveMessage: String? = null,
    val isSavingGoal: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val geminiApiKeyInput: String = "",
    val hasStoredApiKey: Boolean = false,
    val apiKeySaveMessage: String? = null,
    val connectionTestState: ConnectionTestState = ConnectionTestState.Idle,
    val tacoFoodCount: Int = 0,
    val customFoodCount: Int = 0,
    val customFoods: List<com.abacatudo.receitas.data.local.entity.FoodItemEntity> = emptyList(),
    val recipeCount: Int = 0,
    val customFoodMessage: String? = null,
)

/** ViewModel da tela de Perfil: metas nutricionais e hídricas, composição, tema, chave Gemini e alimentos locais. */
class PerfilViewModel(
    private val profileRepository: ProfileRepository,
    private val foodRepository: FoodRepository,
    private val recipeRepository: RecipeRepository,
    private val aiNutritionService: AiNutritionService,
    private val themePreferenceFlow: Flow<ThemePreference>,
    private val geminiApiKeyFlow: Flow<String>,
    private val saveThemePreference: suspend (ThemePreference) -> Unit,
    private val saveGeminiApiKey: suspend (String) -> Unit,
    private val bodyMetricsRepository: BodyMetricsRepository? = null,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    constructor(
        profileRepository: ProfileRepository,
        foodRepository: FoodRepository,
        recipeRepository: RecipeRepository,
        settingsDataStore: SettingsDataStore,
        aiNutritionService: AiNutritionService,
        bodyMetricsRepository: BodyMetricsRepository? = null,
    ) : this(
        profileRepository = profileRepository,
        foodRepository = foodRepository,
        recipeRepository = recipeRepository,
        aiNutritionService = aiNutritionService,
        themePreferenceFlow = settingsDataStore.themePreferenceFlow,
        geminiApiKeyFlow = settingsDataStore.geminiApiKeyFlow,
        saveThemePreference = settingsDataStore::saveThemePreference,
        saveGeminiApiKey = settingsDataStore::saveGeminiApiKey,
        bodyMetricsRepository = bodyMetricsRepository,
    )

    private val _uiState = MutableStateFlow(PerfilUiState())
    val uiState: StateFlow<PerfilUiState> = _uiState.asStateFlow()

    private var hasInitializedProfile = false
    private var hasInitializedApiKey = false

    init {
        observeProfile()
        observeTheme()
        observeApiKey()
        observeLocalCounts()
    }

    private fun observeProfile() {
        viewModelScope.launch {
            profileRepository.observeProfile().collectLatest { profile ->
                if (profile == null) {
                    _uiState.update { it.copy(isLoading = false) }
                    return@collectLatest
                }
                if (!hasInitializedProfile) {
                    hasInitializedProfile = true
                    val preview = profileRepository.calculateAutoGoal(
                        sex = profile.sex,
                        age = profile.age,
                        heightCm = profile.heightCm,
                        weightKg = profile.weightKg,
                        activityLevel = profile.activityLevel,
                        goalPace = profile.goalPace,
                    )
                    val latestFat = bodyMetricsRepository?.getLatest()?.bodyFatPercent
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            useAutoGoal = profile.useAutoGoal,
                            sex = profile.sex,
                            ageText = profile.age.toString(),
                            heightText = profile.heightCm.toString(),
                            weightText = formatWeight(profile.weightKg),
                            activityLevel = profile.activityLevel,
                            goalPace = profile.goalPace,
                            autoPreviewGoal = preview,
                            manualKcalText = profile.calorieGoal.toString(),
                            manualProteinText = profile.proteinGoalG.toString(),
                            manualCarbsText = profile.carbsGoalG.toString(),
                            manualFatText = profile.fatGoalG.toString(),
                            waterGoalText = profile.waterGoalMl?.toString().orEmpty(),
                            autoWaterGoalMl = WaterGoalCalculator.calculateDailyGoalMl(profile.weightKg),
                            bodyFatPercentText = latestFat?.let { formatWeight(it) }.orEmpty(),
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    private fun observeTheme() {
        viewModelScope.launch {
            themePreferenceFlow.collectLatest { pref ->
                _uiState.update { it.copy(themePreference = pref) }
            }
        }
    }

    private fun observeApiKey() {
        viewModelScope.launch {
            geminiApiKeyFlow.collectLatest { key ->
                if (!hasInitializedApiKey) {
                    hasInitializedApiKey = true
                    _uiState.update {
                        it.copy(
                            geminiApiKeyInput = key,
                            hasStoredApiKey = key.isNotBlank(),
                        )
                    }
                } else {
                    _uiState.update { it.copy(hasStoredApiKey = key.isNotBlank()) }
                }
            }
        }
    }

    private fun observeLocalCounts() {
        viewModelScope.launch {
            foodRepository.observeAllFoods().collectLatest { foods ->
                val tacoCount = foods.count { !it.isCustom }
                val customList = foods.filter { it.isCustom }
                _uiState.update {
                    it.copy(
                        tacoFoodCount = tacoCount,
                        customFoodCount = customList.size,
                        customFoods = customList,
                    )
                }
            }
        }
        viewModelScope.launch {
            recipeRepository.observeLibraryRecipes().collectLatest { recipes ->
                _uiState.update { it.copy(recipeCount = recipes.size) }
            }
        }
    }

    fun onUseAutoGoalChange(useAuto: Boolean) {
        _uiState.update { state ->
            state.copy(
                useAutoGoal = useAuto,
                goalValidationError = null,
                goalSaveMessage = null,
            )
        }
    }

    fun onSexChange(sex: BiologicalSex) = updateAutoFields { it.copy(sex = sex) }

    fun onAgeChange(value: String) = updateAutoFields { it.copy(ageText = value) }

    fun onHeightChange(value: String) = updateAutoFields { it.copy(heightText = value) }

    fun onWeightChange(value: String) = updateAutoFields { it.copy(weightText = value) }

    fun onActivityLevelChange(level: ActivityLevel) = updateAutoFields { it.copy(activityLevel = level) }

    fun onGoalPaceChange(pace: GoalPace) = updateAutoFields { it.copy(goalPace = pace) }

    fun onManualKcalChange(value: String) {
        _uiState.update { it.copy(manualKcalText = value, goalValidationError = null, goalSaveMessage = null) }
    }

    fun onManualProteinChange(value: String) {
        _uiState.update { it.copy(manualProteinText = value, goalValidationError = null, goalSaveMessage = null) }
    }

    fun onManualCarbsChange(value: String) {
        _uiState.update { it.copy(manualCarbsText = value, goalValidationError = null, goalSaveMessage = null) }
    }

    fun onManualFatChange(value: String) {
        _uiState.update { it.copy(manualFatText = value, goalValidationError = null, goalSaveMessage = null) }
    }

    fun onWaterGoalChange(value: String) {
        _uiState.update { it.copy(waterGoalText = value, goalValidationError = null, goalSaveMessage = null) }
    }

    fun onBodyFatPercentChange(value: String) {
        _uiState.update { it.copy(bodyFatPercentText = value, goalValidationError = null, goalSaveMessage = null) }
    }

    fun saveGoals() {
        val state = _uiState.value
        if (state.isSavingGoal) return

        val biometrics = parseBiometrics(state)
        if (state.useAutoGoal && biometrics == null) {
            _uiState.update {
                it.copy(
                    goalValidationError = validateBiometrics(state),
                    goalSaveMessage = null,
                )
            }
            return
        }

        val trimmedWater = state.waterGoalText.trim()
        val parsedWaterGoalMl = if (trimmedWater.isEmpty()) {
            null
        } else {
            val value = trimmedWater.toIntOrNull()
            if (value == null || value !in 500..10000) {
                _uiState.update {
                    it.copy(
                        goalValidationError = "Informe uma meta de água entre 500 e 10.000 ml ou deixe em branco para automático.",
                        goalSaveMessage = null,
                    )
                }
                return
            }
            value
        }

        val trimmedFat = state.bodyFatPercentText.trim()
        val parsedBodyFatPercent = if (trimmedFat.isEmpty()) {
            null
        } else {
            val value = trimmedFat.replace(',', '.').toDoubleOrNull()
            if (value == null || !value.isFinite() || value !in 1.0..75.0) {
                _uiState.update {
                    it.copy(
                        goalValidationError = "Informe uma taxa de gordura corporal válida entre 1% e 75%.",
                        goalSaveMessage = null,
                    )
                }
                return
            }
            value
        }

        val manualGoals = if (!state.useAutoGoal) {
            val kcal = state.manualKcalText.trim().toIntOrNull()
            val prot = state.manualProteinText.trim().toIntOrNull()
            val carbs = state.manualCarbsText.trim().toIntOrNull()
            val fat = state.manualFatText.trim().toIntOrNull()
            if (kcal == null || kcal !in 500..10000) {
                _uiState.update {
                    it.copy(goalValidationError = "Informe uma meta calórica entre 500 e 10.000 kcal.")
                }
                return
            }
            if (prot == null || prot < 0 || carbs == null || carbs < 0 || fat == null || fat < 0) {
                _uiState.update {
                    it.copy(goalValidationError = "Informe valores numéricos válidos (≥ 0 g) para os macros.")
                }
                return
            }
            DailyGoal(
                calorieGoal = kcal,
                proteinGoalG = prot,
                carbsGoalG = carbs,
                fatGoalG = fat,
            )
        } else {
            null
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingGoal = true, goalValidationError = null, goalSaveMessage = null) }
            try {
                val existingProfile = profileRepository.getProfile()
                val safeBiometrics = biometrics ?: ParsedBiometrics(
                    age = existingProfile?.age ?: 30,
                    heightCm = existingProfile?.heightCm ?: 165,
                    weightKg = existingProfile?.weightKg ?: 70.0,
                )
                val targetGoal = if (state.useAutoGoal) {
                    profileRepository.calculateAutoGoal(
                        sex = state.sex,
                        age = safeBiometrics.age,
                        heightCm = safeBiometrics.heightCm,
                        weightKg = safeBiometrics.weightKg,
                        activityLevel = state.activityLevel,
                        goalPace = state.goalPace,
                    )
                } else {
                    manualGoals!!
                }

                profileRepository.saveProfile(
                    UserProfileEntity(
                        id = 1,
                        sex = state.sex,
                        age = safeBiometrics.age,
                        heightCm = safeBiometrics.heightCm,
                        weightKg = safeBiometrics.weightKg,
                        activityLevel = state.activityLevel,
                        goalPace = state.goalPace,
                        useAutoGoal = state.useAutoGoal,
                        calorieGoal = targetGoal.calorieGoal,
                        proteinGoalG = targetGoal.proteinGoalG,
                        carbsGoalG = targetGoal.carbsGoalG,
                        fatGoalG = targetGoal.fatGoalG,
                        onboardingCompleted = true,
                        waterGoalMl = parsedWaterGoalMl,
                    ),
                )

                val weightChanged = existingProfile == null || existingProfile.weightKg != safeBiometrics.weightKg
                if (bodyMetricsRepository != null && (weightChanged || parsedBodyFatPercent != null)) {
                    bodyMetricsRepository.recordMetric(
                        date = todayProvider().toString(),
                        weightKg = safeBiometrics.weightKg,
                        bodyFatPercent = parsedBodyFatPercent,
                    )
                }

                _uiState.update {
                    it.copy(
                        autoPreviewGoal = if (state.useAutoGoal) targetGoal else it.autoPreviewGoal,
                        autoWaterGoalMl = WaterGoalCalculator.calculateDailyGoalMl(safeBiometrics.weightKg),
                        manualKcalText = targetGoal.calorieGoal.toString(),
                        manualProteinText = targetGoal.proteinGoalG.toString(),
                        manualCarbsText = targetGoal.carbsGoalG.toString(),
                        manualFatText = targetGoal.fatGoalG.toString(),
                        goalSaveMessage = "Metas salvas com sucesso!",
                    )
                }
            } finally {
                _uiState.update { it.copy(isSavingGoal = false) }
            }
        }
    }

    fun onThemePreferenceChange(preference: ThemePreference) {
        _uiState.update { it.copy(themePreference = preference) }
        viewModelScope.launch {
            saveThemePreference(preference)
        }
    }

    fun onGeminiApiKeyChange(value: String) {
        _uiState.update {
            it.copy(
                geminiApiKeyInput = value,
                apiKeySaveMessage = null,
                connectionTestState = ConnectionTestState.Idle,
            )
        }
    }

    fun saveGeminiApiKey() {
        val cleaned = _uiState.value.geminiApiKeyInput.trim()
        viewModelScope.launch {
            saveGeminiApiKey.invoke(cleaned)
            _uiState.update {
                it.copy(
                    geminiApiKeyInput = cleaned,
                    hasStoredApiKey = cleaned.isNotEmpty(),
                    apiKeySaveMessage = if (cleaned.isEmpty()) {
                        "Chave da API removida."
                    } else {
                        "Chave da API salva com segurança."
                    },
                )
            }
        }
    }

    fun testGeminiConnection() {
        if (_uiState.value.connectionTestState is ConnectionTestState.Testing) return
        val keyToTest = _uiState.value.geminiApiKeyInput.trim()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    connectionTestState = ConnectionTestState.Testing,
                    apiKeySaveMessage = null,
                )
            }
            val resultState = when (val result = aiNutritionService.testConnection(keyToTest)) {
                is RemoteResult.Success -> {
                    val modelSuffix = aiNutritionService.lastUsedModel
                        ?.takeIf { it.isNotBlank() }
                        ?.let { " ($it)" }
                        .orEmpty()
                    ConnectionTestState.Success("Conexão com o Gemini funcionando!$modelSuffix")
                }
                is RemoteResult.Error -> ConnectionTestState.Error(result.messagePtBr)
            }
            _uiState.update { it.copy(connectionTestState = resultState) }
        }
    }

    fun createCustomFood(
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        fiberPer100g: Double,
        unitName: String?,
        unitGrams: Double?,
    ) {
        viewModelScope.launch {
            val measures = if (!unitName.isNullOrBlank() && unitGrams != null && unitGrams > 0.0) {
                listOf(HouseholdMeasure(name = unitName.trim(), grams = unitGrams))
            } else {
                emptyList()
            }
            foodRepository.createCustomFood(
                name = name,
                kcalPer100g = kcalPer100g,
                proteinPer100g = proteinPer100g,
                carbsPer100g = carbsPer100g,
                fatPer100g = fatPer100g,
                fiberPer100g = fiberPer100g,
                householdMeasures = measures,
            )
            _uiState.update {
                it.copy(customFoodMessage = "Alimento \"${name.trim()}\" cadastrado!")
            }
        }
    }

    fun updateCustomFood(
        foodId: Long,
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        fiberPer100g: Double,
        unitName: String?,
        unitGrams: Double?,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val existing = foodRepository.getById(foodId) ?: return@launch
            val measures = if (!unitName.isNullOrBlank() && unitGrams != null && unitGrams > 0.0) {
                listOf(HouseholdMeasure(name = unitName.trim(), grams = unitGrams))
            } else {
                emptyList()
            }
            foodRepository.updateFood(
                existing.copy(
                    name = cleanName,
                    kcalPer100g = kcalPer100g.coerceAtLeast(0.0),
                    proteinPer100g = proteinPer100g.coerceAtLeast(0.0),
                    carbsPer100g = carbsPer100g.coerceAtLeast(0.0),
                    fatPer100g = fatPer100g.coerceAtLeast(0.0),
                    fiberPer100g = fiberPer100g.coerceAtLeast(0.0),
                    householdMeasuresJson = foodRepository.encodeMeasures(measures),
                ),
            )
            _uiState.update {
                it.copy(customFoodMessage = "Alimento \"$cleanName\" atualizado!")
            }
        }
    }

    fun decodeCustomFoodMeasures(food: com.abacatudo.receitas.data.local.entity.FoodItemEntity): List<HouseholdMeasure> =
        foodRepository.decodeMeasures(food.householdMeasuresJson)

    fun clearFeedbackMessages() {
        _uiState.update {
            it.copy(
                goalSaveMessage = null,
                apiKeySaveMessage = null,
                customFoodMessage = null,
            )
        }
    }

    fun deleteCustomFood(foodId: Long) {
        viewModelScope.launch {
            foodRepository.deleteFood(foodId)
            _uiState.update { it.copy(customFoodMessage = "Alimento removido.") }
        }
    }

    private fun updateAutoFields(transform: (PerfilUiState) -> PerfilUiState) {
        _uiState.update { prev ->
            val next = transform(prev)
            val error = if (next.useAutoGoal) validateBiometrics(next) else null
            val parsed = parseBiometrics(next)
            val preview = if (parsed != null) {
                profileRepository.calculateAutoGoal(
                    sex = next.sex,
                    age = parsed.age,
                    heightCm = parsed.heightCm,
                    weightKg = parsed.weightKg,
                    activityLevel = next.activityLevel,
                    goalPace = next.goalPace,
                )
            } else {
                next.autoPreviewGoal
            }
            val parsedWeight = next.weightText.trim().replace(',', '.').toDoubleOrNull()
                ?.takeIf { it.isFinite() && it in 25.0..350.0 }
            val autoWater = parsedWeight?.let { WaterGoalCalculator.calculateDailyGoalMl(it) }
                ?: next.autoWaterGoalMl
            next.copy(
                autoPreviewGoal = preview,
                autoWaterGoalMl = autoWater,
                goalValidationError = error,
                goalSaveMessage = null,
            )
        }
    }

    private fun validateBiometrics(state: PerfilUiState): String? {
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

    private fun parseBiometrics(state: PerfilUiState): ParsedBiometrics? {
        if (validateBiometrics(state) != null) return null
        return ParsedBiometrics(
            age = state.ageText.trim().toInt(),
            heightCm = state.heightText.trim().toInt(),
            weightKg = state.weightText.trim().replace(',', '.').toDouble(),
        )
    }

    private fun formatWeight(weightKg: Double): String =
        if (weightKg % 1.0 == 0.0) {
            weightKg.toInt().toString()
        } else {
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f", weightKg)
        }

    private data class ParsedBiometrics(
        val age: Int,
        val heightCm: Int,
        val weightKg: Double,
    )
}
