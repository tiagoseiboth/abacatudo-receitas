package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import kotlinx.serialization.Serializable

/** Categorias padronizadas de erro em operações online (scraping, código de barras e IA). */
enum class RemoteErrorKind {
    OFFLINE,
    MISSING_API_KEY,
    INVALID_API_KEY,
    RATE_LIMITED,
    TIMEOUT,
    PARSE_ERROR,
    SCRAPE_BLOCKED,
    NETWORK_ERROR,
    NOT_FOUND,
    IMAGE_TOO_LARGE,
    INVALID_IMAGE,
}

/** Resultado tipado para chamadas de rede com mensagem amigável em pt-BR em caso de falha. */
sealed interface RemoteResult<out T> {
    data class Success<T>(val data: T) : RemoteResult<T>
    data class Error(val kind: RemoteErrorKind, val messagePtBr: String) : RemoteResult<Nothing>
}

/** Ingrediente retornado pelo Gemini em busca de novas receitas. */
@Serializable
data class AiRecipeIngredient(
    val name: String,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
)

/** Receita candidata sugerida pelo Gemini com instruções e macros estimados. */
@Serializable
data class AiRecipeCandidate(
    val title: String,
    val servingsYield: Double,
    val prepInstructions: String,
    val ingredients: List<AiRecipeIngredient>,
)

/** Ingrediente refinado pelo Gemini a partir de linhas de texto importadas. */
@Serializable
data class AiRefinedIngredient(
    val rawLine: String,
    val name: String,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
)

/** Sugestão pontual de troca ou ajuste mais saudável com impacto calórico estimado. */
@Serializable
data class HealthyTipSwap(
    val suggestion: String,
    val calorieImpact: String,
)

/** Resultado estruturado de dicas nutricionais para uma receita. */
@Serializable
data class HealthyTipsResult(
    val resumoEquilibrio: String,
    val sugestoesMaisSaudavel: List<HealthyTipSwap>,
    val combinacoesSaudaveis: List<String>,
)

/** Item alimentar detectado em foto de prato ou frase livre em pt-BR. */
@Serializable
data class AiDetectedFoodItem(
    val name: String,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
    val confidence: String = "MEDIUM",
)

/** Resultado estruturado da análise visual de uma foto de prato. */
@Serializable
data class AiPlateAnalysisResult(
    val mealSummary: String = "",
    val items: List<AiDetectedFoodItem> = emptyList(),
)

/** Dados nutricionais extraídos de foto de rótulo e normalizados para 100 g ou 100 ml. */
@Serializable
data class AiNutritionLabelResult(
    val productName: String,
    val brand: String = "",
    val servingSizeDescription: String = "",
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double = 0.0,
    val barcode: String? = null,
)

/** Sugestão de refeição/preparo adequada ao saldo restante de calorias e macros do dia. */
@Serializable
data class AiMealSuggestion(
    val title: String,
    val reason: String = "",
    val servingsYield: Double = 1.0,
    val prepInstructions: String = "",
    val ingredients: List<AiRecipeIngredient> = emptyList(),
)

/** Contrato para os recursos online opcionais de nutrição, visão e receitas com IA. */
interface AiNutritionService {
    /** Último modelo Gemini que respondeu com sucesso nesta sessão, se disponível. */
    val lastUsedModel: String?
        get() = null

    suspend fun testConnection(apiKey: String): RemoteResult<Unit>

    suspend fun searchRecipes(query: String): RemoteResult<List<AiRecipeCandidate>>

    suspend fun refineImportedIngredients(
        title: String,
        rawIngredients: List<String>,
    ): RemoteResult<List<AiRefinedIngredient>>

    suspend fun generateHealthyTips(
        recipeTitle: String,
        servingsYield: Double,
        perServing: NutritionSummary,
        ingredientSummaries: List<String>,
        dailyGoal: DailyGoal,
    ): RemoteResult<HealthyTipsResult>

    suspend fun analyzePlatePhoto(
        imageBytes: ByteArray,
        mealType: MealType? = null,
        hint: String? = null,
    ): RemoteResult<AiPlateAnalysisResult>

    suspend fun extractNutritionLabel(
        imageBytes: ByteArray,
        barcode: String? = null,
    ): RemoteResult<AiNutritionLabelResult>

    suspend fun parseNaturalMealText(
        text: String,
        mealType: MealType? = null,
    ): RemoteResult<List<AiDetectedFoodItem>>

    suspend fun suggestForRemainingMacros(
        remaining: NutritionSummary,
        mealType: MealType,
        proteinPreference: ProteinType? = null,
    ): RemoteResult<List<AiMealSuggestion>>

    suspend fun suggestRecipesFromFridge(
        ingredientsText: String,
        imageBytes: ByteArray? = null,
    ): RemoteResult<List<AiRecipeCandidate>>
}
