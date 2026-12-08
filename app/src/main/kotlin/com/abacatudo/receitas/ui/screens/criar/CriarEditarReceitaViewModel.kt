package com.abacatudo.receitas.ui.screens.criar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** Item de ingrediente em edição na tela de criação/edição de receita. */
data class EditableIngredientUiState(
    val localKey: String,
    val foodItemId: Long?,
    val displayName: String,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val kcalTotal: Double,
    val proteinTotalG: Double,
    val carbsTotalG: Double,
    val fatTotalG: Double,
    val fiberTotalG: Double,
    val resolutionStatus: IngredientResolutionStatus,
    val foodPer100g: NutritionSummary? = null,
    val availableMeasures: List<HouseholdMeasure> = emptyList(),
)

/** Alimento disponível no autocomplete com suas medidas caseiras decodificadas. */
data class FoodCatalogOptionUiState(
    val food: FoodItemEntity,
    val householdMeasures: List<HouseholdMeasure>,
)

/** Estado completo do editor manual de receitas. */
data class CriarEditarReceitaUiState(
    val isLoading: Boolean = true,
    val isEditMode: Boolean = false,
    val isCloningBuiltin: Boolean = false,
    val title: String = "",
    val servingsYieldText: String = "1",
    val prepInstructions: String = "",
    val ingredients: List<EditableIngredientUiState> = emptyList(),
    val nutritionBreakdown: RecipeNutritionBreakdown = RecipeNutritionCalculator.calculateRecipe(emptyList(), 1.0),
    val foodSearchQuery: String = "",
    val filteredFoods: List<FoodCatalogOptionUiState> = emptyList(),
    val newlyCreatedFood: FoodCatalogOptionUiState? = null,
    val isSaving: Boolean = false,
    val savedRecipeId: Long? = null,
    val validationError: String? = null,
    val feedbackMessage: String? = null,
)

/** ViewModel da tela de criação e edição manual de receitas. */
class CriarEditarReceitaViewModel(
    private val recipeId: Long?,
    private val recipeRepository: RecipeRepository,
    private val foodRepository: FoodRepository,
    private val clockProvider: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _foodSearchQuery = MutableStateFlow("")
    private var nextKeyCounter = 1L
    private var loadedExistingRecipe: RecipeEntity? = null

    private val _uiState = MutableStateFlow(
        CriarEditarReceitaUiState(
            isLoading = recipeId != null,
            isEditMode = recipeId != null,
        ),
    )
    val uiState: StateFlow<CriarEditarReceitaUiState> = _uiState.asStateFlow()

    init {
        observeFoodCatalog()
        if (recipeId != null) {
            loadRecipeForEdit(recipeId)
        } else {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    private fun observeFoodCatalog() {
        viewModelScope.launch {
            combine(
                _foodSearchQuery,
                foodRepository.observeAllFoods(),
            ) { query, allFoods ->
                val filtered = allFoods.filter { food ->
                    FoodRepository.matchesSearchQuery(food, query)
                }.map { food ->
                    FoodCatalogOptionUiState(
                        food = food,
                        householdMeasures = foodRepository.decodeMeasures(food.householdMeasuresJson),
                    )
                }
                query to filtered
            }.collectLatest { (query, foods) ->
                _uiState.update {
                    it.copy(
                        foodSearchQuery = query,
                        filteredFoods = foods,
                    )
                }
            }
        }
    }

    private fun loadRecipeForEdit(id: Long) {
        viewModelScope.launch {
            val existing = recipeRepository.getRecipe(id)
            if (existing == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isEditMode = false,
                        validationError = "Receita não encontrada para edição.",
                    )
                }
                return@launch
            }

            loadedExistingRecipe = existing.recipe
            val isBuiltin = existing.recipe.source == RecipeSource.BUILTIN
            val editableIngredients = existing.ingredients.map { item ->
                val linkedFood = item.foodItemId?.let { foodRepository.getById(it) }
                val foodPer100g = linkedFood?.let {
                    NutritionSummary(
                        kcal = it.kcalPer100g,
                        proteinG = it.proteinPer100g,
                        carbsG = it.carbsPer100g,
                        fatG = it.fatPer100g,
                        fiberG = it.fiberPer100g,
                    )
                }
                val measures = linkedFood?.let { foodRepository.decodeMeasures(it.householdMeasuresJson) }
                    ?: emptyList()
                EditableIngredientUiState(
                    localKey = nextLocalKey(),
                    foodItemId = item.foodItemId,
                    displayName = item.displayName,
                    amountInGrams = item.amountInGrams,
                    displayUnit = item.displayUnit,
                    displayQuantity = item.displayQuantity,
                    kcalTotal = item.kcalTotal,
                    proteinTotalG = item.proteinTotalG,
                    carbsTotalG = item.carbsTotalG,
                    fatTotalG = item.fatTotalG,
                    fiberTotalG = item.fiberTotalG,
                    resolutionStatus = item.resolutionStatus,
                    foodPer100g = foodPer100g,
                    availableMeasures = measures,
                )
            }

            val servingsText = formatQuantity(existing.recipe.servingsYield)
            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    isEditMode = true,
                    isCloningBuiltin = isBuiltin,
                    title = existing.recipe.title,
                    servingsYieldText = servingsText,
                    prepInstructions = existing.recipe.prepInstructions,
                    ingredients = editableIngredients,
                    nutritionBreakdown = calculateBreakdown(editableIngredients, servingsText),
                )
            }
        }
    }

    fun onTitleChange(value: String) {
        _uiState.update { it.copy(title = value, validationError = null) }
    }

    fun onServingsYieldChange(value: String) {
        _uiState.update { state ->
            state.copy(
                servingsYieldText = value,
                nutritionBreakdown = calculateBreakdown(state.ingredients, value),
                validationError = null,
            )
        }
    }

    fun onPrepInstructionsChange(value: String) {
        _uiState.update { it.copy(prepInstructions = value) }
    }

    fun onFoodSearchQueryChange(query: String) {
        _foodSearchQuery.value = query
    }

    fun addFoodIngredient(
        food: FoodItemEntity,
        quantity: Double,
        selectedMeasure: HouseholdMeasure? = null,
    ): Boolean {
        if (!quantity.isFinite() || quantity <= 0.0) {
            _uiState.update {
                it.copy(validationError = "Informe uma quantidade maior que zero para o ingrediente.")
            }
            return false
        }

        val amountInGrams = if (selectedMeasure == null) quantity else quantity * selectedMeasure.grams
        if (!amountInGrams.isFinite() || amountInGrams <= 0.0) {
            _uiState.update {
                it.copy(validationError = "Informe uma quantidade maior que zero para o ingrediente.")
            }
            return false
        }

        val foodPer100g = NutritionSummary(
            kcal = food.kcalPer100g,
            proteinG = food.proteinPer100g,
            carbsG = food.carbsPer100g,
            fatG = food.fatPer100g,
            fiberG = food.fiberPer100g,
        )
        val macros = RecipeNutritionCalculator.calculateIngredient(foodPer100g, amountInGrams)
        val measures = foodRepository.decodeMeasures(food.householdMeasuresJson)

        val newItem = EditableIngredientUiState(
            localKey = nextLocalKey(),
            foodItemId = food.id,
            displayName = food.name,
            amountInGrams = amountInGrams,
            displayUnit = selectedMeasure?.name ?: "g",
            displayQuantity = quantity,
            kcalTotal = macros.kcal,
            proteinTotalG = macros.proteinG,
            carbsTotalG = macros.carbsG,
            fatTotalG = macros.fatG,
            fiberTotalG = macros.fiberG,
            resolutionStatus = if (food.isCustom) {
                IngredientResolutionStatus.CUSTOM_FOOD
            } else {
                IngredientResolutionStatus.MATCHED_TACO
            },
            foodPer100g = foodPer100g,
            availableMeasures = measures,
        )

        _uiState.update { state ->
            val updated = state.ingredients + newItem
            state.copy(
                ingredients = updated,
                nutritionBreakdown = calculateBreakdown(updated, state.servingsYieldText),
                validationError = null,
            )
        }
        return true
    }

    fun updateIngredientAmount(
        localKey: String,
        newQuantity: Double,
        selectedMeasure: HouseholdMeasure? = null,
    ): Boolean {
        if (!newQuantity.isFinite() || newQuantity <= 0.0) {
            _uiState.update {
                it.copy(validationError = "Informe uma quantidade maior que zero para o ingrediente.")
            }
            return false
        }

        val newGrams = if (selectedMeasure == null) newQuantity else newQuantity * selectedMeasure.grams
        if (!newGrams.isFinite() || newGrams <= 0.0) {
            _uiState.update {
                it.copy(validationError = "Informe uma quantidade maior que zero para o ingrediente.")
            }
            return false
        }

        _uiState.update { state ->
            val updated = state.ingredients.map { item ->
                if (item.localKey != localKey) {
                    item
                } else {
                    val newMacros = if (item.foodPer100g != null) {
                        RecipeNutritionCalculator.calculateIngredient(item.foodPer100g, newGrams)
                    } else if (item.amountInGrams > 0.0) {
                        val ratio = newGrams / item.amountInGrams
                        NutritionSummary(
                            kcal = item.kcalTotal * ratio,
                            proteinG = item.proteinTotalG * ratio,
                            carbsG = item.carbsTotalG * ratio,
                            fatG = item.fatTotalG * ratio,
                            fiberG = item.fiberTotalG * ratio,
                        )
                    } else {
                        NutritionSummary.ZERO
                    }
                    item.copy(
                        amountInGrams = newGrams,
                        displayUnit = selectedMeasure?.name ?: "g",
                        displayQuantity = newQuantity,
                        kcalTotal = newMacros.kcal,
                        proteinTotalG = newMacros.proteinG,
                        carbsTotalG = newMacros.carbsG,
                        fatTotalG = newMacros.fatG,
                        fiberTotalG = newMacros.fiberG,
                    )
                }
            }
            state.copy(
                ingredients = updated,
                nutritionBreakdown = calculateBreakdown(updated, state.servingsYieldText),
                validationError = null,
            )
        }
        return true
    }

    fun removeIngredient(localKey: String) {
        _uiState.update { state ->
            val updated = state.ingredients.filterNot { it.localKey == localKey }
            state.copy(
                ingredients = updated,
                nutritionBreakdown = calculateBreakdown(updated, state.servingsYieldText),
                validationError = null,
            )
        }
    }

    fun createCustomFood(
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        fiberPer100g: Double,
        unitName: String? = null,
        unitGrams: Double? = null,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            _uiState.update { it.copy(validationError = "Informe o nome do alimento.") }
            return
        }
        val measures = if (!unitName.isNullOrBlank() && unitGrams != null && unitGrams > 0.0) {
            listOf(HouseholdMeasure(name = unitName.trim(), grams = unitGrams))
        } else {
            emptyList()
        }

        viewModelScope.launch {
            val id = foodRepository.createCustomFood(
                name = cleanName,
                kcalPer100g = kcalPer100g,
                proteinPer100g = proteinPer100g,
                carbsPer100g = carbsPer100g,
                fatPer100g = fatPer100g,
                fiberPer100g = fiberPer100g,
                householdMeasures = measures,
                createdAt = clockProvider(),
            )
            val createdFood = foodRepository.getById(id)
            _uiState.update { state ->
                state.copy(
                    newlyCreatedFood = createdFood?.let {
                        FoodCatalogOptionUiState(
                            food = it,
                            householdMeasures = foodRepository.decodeMeasures(it.householdMeasuresJson),
                        )
                    },
                    feedbackMessage = "Alimento \"$cleanName\" cadastrado e pronto para uso!",
                    validationError = null,
                )
            }
        }
    }

    fun consumeNewlyCreatedFood() {
        _uiState.update { it.copy(newlyCreatedFood = null) }
    }

    fun saveRecipe(): Boolean {
        val current = _uiState.value
        val cleanTitle = current.title.trim()
        if (cleanTitle.isEmpty()) {
            _uiState.update { it.copy(validationError = "Informe o título da receita.") }
            return false
        }

        val parsedYield = parsePositiveDecimal(current.servingsYieldText)
        if (parsedYield == null) {
            _uiState.update { it.copy(validationError = "Informe um rendimento em porções maior que zero.") }
            return false
        }

        if (current.ingredients.isEmpty() || current.ingredients.any { it.amountInGrams <= 0.0 }) {
            _uiState.update {
                it.copy(validationError = "Adicione pelo menos 1 ingrediente com quantidade maior que zero.")
            }
            return false
        }

        _uiState.update { it.copy(isSaving = true, validationError = null) }
        viewModelScope.launch {
            val now = clockProvider()
            val existing = loadedExistingRecipe
            val ingredientEntities = current.ingredients.map { item ->
                RecipeIngredientEntity(
                    recipeId = existing?.id ?: 0L,
                    foodItemId = item.foodItemId,
                    displayName = item.displayName.trim(),
                    amountInGrams = item.amountInGrams,
                    displayUnit = item.displayUnit,
                    displayQuantity = item.displayQuantity,
                    kcalTotal = item.kcalTotal,
                    proteinTotalG = item.proteinTotalG,
                    carbsTotalG = item.carbsTotalG,
                    fatTotalG = item.fatTotalG,
                    fiberTotalG = item.fiberTotalG,
                    resolutionStatus = item.resolutionStatus,
                )
            }

            val savedId = if (existing != null && existing.source != RecipeSource.BUILTIN) {
                val updatedRecipe = existing.copy(
                    title = cleanTitle,
                    normalizedTitle = TextNormalizer.normalize(cleanTitle),
                    servingsYield = parsedYield,
                    prepInstructions = current.prepInstructions.trim(),
                    isInLibrary = true,
                    updatedAt = now,
                )
                recipeRepository.updateRecipe(updatedRecipe, ingredientEntities)
                existing.id
            } else {
                val newRecipe = RecipeEntity(
                    title = cleanTitle,
                    normalizedTitle = TextNormalizer.normalize(cleanTitle),
                    servingsYield = parsedYield,
                    prepInstructions = current.prepInstructions.trim(),
                    source = RecipeSource.MANUAL,
                    sourceUrl = null,
                    isInLibrary = true,
                    isFavorite = existing?.isFavorite ?: false,
                    createdAt = now,
                    updatedAt = now,
                )
                recipeRepository.saveRecipe(newRecipe, ingredientEntities)
            }

            _uiState.update {
                it.copy(
                    isSaving = false,
                    savedRecipeId = savedId,
                    feedbackMessage = "Receita salva na biblioteca!",
                )
            }
        }
        return true
    }

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, validationError = null) }
    }

    private fun nextLocalKey(): String = "ing_${nextKeyCounter++}"

    private fun parsePositiveDecimal(raw: String): Double? {
        val value = raw.trim().replace(',', '.').toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun calculateBreakdown(
        ingredients: List<EditableIngredientUiState>,
        servingsYieldText: String,
    ): RecipeNutritionBreakdown {
        val servings = parsePositiveDecimal(servingsYieldText) ?: 1.0
        return RecipeNutritionCalculator.calculateRecipe(
            ingredients = ingredients.map {
                NutritionSummary(
                    kcal = it.kcalTotal,
                    proteinG = it.proteinTotalG,
                    carbsG = it.carbsTotalG,
                    fatG = it.fatTotalG,
                    fiberG = it.fiberTotalG,
                )
            },
            servingsYield = servings,
        )
    }

    private fun formatQuantity(value: Double): String {
        val roundedInt = value.toInt()
        return if (kotlin.math.abs(value - roundedInt) < 0.001) {
            roundedInt.toString()
        } else {
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)
        }
    }
}
