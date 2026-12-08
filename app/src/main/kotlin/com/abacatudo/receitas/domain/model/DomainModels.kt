package com.abacatudo.receitas.domain.model

import kotlinx.serialization.Serializable

/** Sexo biológico utilizado na equação de gasto energético basal (Mifflin-St Jeor). */
enum class BiologicalSex {
    MALE,
    FEMALE,
}

/** Nível de atividade física diária e seu fator multiplicador sobre a TMB. */
enum class ActivityLevel(
    val factor: Double,
    val labelPtBr: String,
) {
    SEDENTARY(1.20, "Sedentário"),
    LIGHT(1.375, "Leve"),
    MODERATE(1.55, "Moderado"),
    INTENSE(1.725, "Intenso"),
}

/** Ritmo de objetivo calórico com o déficit diário correspondente em kcal. */
enum class GoalPace(
    val dailyDeficitKcal: Int,
    val labelPtBr: String,
) {
    MAINTAIN(0, "Manter peso"),
    LIGHT_250(250, "Leve (-250 kcal)"),
    MODERATE_500(500, "Moderado (-500 kcal)"),
    INTENSE_750(750, "Intenso (-750 kcal)"),
}

/** Tipo de refeição no diário alimentar. */
enum class MealType(val labelPtBr: String) {
    BREAKFAST("Café da manhã"),
    LUNCH("Almoço"),
    DINNER("Jantar"),
    SNACKS("Lanches"),
}

/** Origem de cadastro ou importação de uma receita. */
enum class RecipeSource {
    MANUAL,
    IMPORTED_URL,
    IMPORTED_TEXT,
    GEMINI_SEARCH,
    BUILTIN,
}

/** Estado de resolução nutricional de um ingrediente de receita. */
enum class IngredientResolutionStatus {
    MATCHED_TACO,
    CUSTOM_FOOD,
    GEMINI_ESTIMATED,
    UNRESOLVED,
}

/** Tipo de lançamento registrado no diário de refeições. */
enum class LogEntryType {
    RECIPE,
    FOOD,
}

/** Medida caseira associada a um alimento com equivalência em gramas. */
@Serializable
data class HouseholdMeasure(
    val name: String,
    val grams: Double,
)

/** Resumo nutricional em calorias e macronutrientes. */
data class NutritionSummary(
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
) {
    companion object {
        val ZERO = NutritionSummary(
            kcal = 0.0,
            proteinG = 0.0,
            carbsG = 0.0,
            fatG = 0.0,
            fiberG = 0.0,
        )
    }
}

/** Detalhamento nutricional total e por porção de uma receita. */
data class RecipeNutritionBreakdown(
    val total: NutritionSummary,
    val perServing: NutritionSummary,
    val servingsYield: Double,
)

/** Meta diária de calorias e macronutrientes calculada para o perfil do usuário. */
data class DailyGoal(
    val calorieGoal: Int,
    val proteinGoalG: Int,
    val carbsGoalG: Int,
    val fatGoalG: Int,
    val hitSafetyFloor: Boolean = false,
)

/** Categoria proteica principal de um alimento, receita ou cardápio. */
enum class ProteinType(val labelPtBr: String) {
    BOVINA("Bovina"),
    SUINA("Suína"),
    AVES("Aves"),
    PEIXE("Peixe"),
    FRUTOS_DO_MAR("Frutos do mar"),
    OVOS("Ovos"),
    VEGETAL("Vegetal"),
    ;

    companion object {
        fun fromCodeOrNull(raw: String?): ProteinType? =
            raw?.trim()?.uppercase()?.let { code -> entries.firstOrNull { it.name == code } }
    }
}

/** Modo inicial do hub unificado de registro inteligente. */
enum class SmartEntryMode {
    PLATE_PHOTO,
    TEXT_OR_VOICE,
}

/** Grau de confiança reportado pela IA para itens identificados em imagem ou frase. */
enum class DetectionConfidence(val labelPtBr: String) {
    HIGH("Alta"),
    MEDIUM("Média"),
    LOW("Baixa"),
    ;

    companion object {
        fun fromCodeOrDefault(raw: String?): DetectionConfidence {
            val normalized = raw?.trim()?.uppercase().orEmpty()
            return when (normalized) {
                "HIGH", "ALTA" -> HIGH
                "LOW", "BAIXA" -> LOW
                else -> MEDIUM
            }
        }
    }
}

/** Modo de aplicação de um cardápio diário pronto sobre os lançamentos da data. */
enum class MealPlanApplyMode {
    APPEND,
    REPLACE,
}

/** Catálogo de modelos prontos de cardápio diário embutidos nos assets. */
@Serializable
data class BuiltinMealPlansAsset(
    val plans: List<BuiltinMealPlan>,
)

/** Modelo pronto de cardápio para um dia completo (4 refeições). */
@Serializable
data class BuiltinMealPlan(
    val id: String,
    val title: String,
    val description: String,
    val primaryProteinType: String,
    val targetKcalLabel: String,
    val entries: List<BuiltinMealPlanEntry>,
)

/** Item individual de um cardápio diário embutido. */
@Serializable
data class BuiltinMealPlanEntry(
    val mealType: MealType,
    val entryType: LogEntryType,
    val referenceName: String,
    val servings: Double? = null,
    val amountInGrams: Double? = null,
    val displayUnit: String? = null,
    val displayQuantity: Double? = null,
)
