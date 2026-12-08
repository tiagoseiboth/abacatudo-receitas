package com.abacatudo.receitas.data.local

import android.content.Context
import androidx.room.withTransaction
import com.abacatudo.receitas.data.local.dao.BodyMetricDao
import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Serializable
data class TacoCatalogAsset(
    val foods: List<TacoFoodAsset>,
)

@Serializable
data class TacoFoodAsset(
    val name: String,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double,
    val householdMeasures: List<HouseholdMeasure> = emptyList(),
    val category: String = "",
    val proteinType: String? = null,
)

@Serializable
data class BuiltinRecipesAsset(
    val recipes: List<BuiltinRecipeAsset>,
)

@Serializable
data class BuiltinRecipeAsset(
    val title: String,
    val category: String = "",
    val proteinType: String? = null,
    val servingsYield: Double,
    val prepInstructions: String,
    val ingredients: List<BuiltinIngredientAsset>,
)

@Serializable
data class BuiltinIngredientAsset(
    val foodName: String,
    val displayName: String = foodName,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
)

/** Popula o banco local de forma idempotente e incremental entre versões do catálogo. */
class DatabaseSeeder(
    private val foodDao: FoodItemDao,
    private val recipeDao: RecipeDao,
    private val loadTacoCatalog: () -> TacoCatalogAsset,
    private val loadBuiltinRecipes: () -> BuiltinRecipesAsset,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
    private val bodyMetricDao: BodyMetricDao? = null,
    private val userProfileDao: UserProfileDao? = null,
    private val getCatalogVersion: suspend () -> Int = { 1 },
    private val saveCatalogVersion: suspend (Int) -> Unit = {},
    private val todayProvider: () -> String = { LocalDate.now().toString() },
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(
        context: Context,
        database: AbacatudoDatabase,
        foodDao: FoodItemDao,
        recipeDao: RecipeDao,
        json: Json,
        bodyMetricDao: BodyMetricDao? = null,
        userProfileDao: UserProfileDao? = null,
        settingsDataStore: SettingsDataStore? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        foodDao = foodDao,
        recipeDao = recipeDao,
        loadTacoCatalog = {
            val raw = context.assets.open(TACO_ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }
            json.decodeFromString(raw)
        },
        loadBuiltinRecipes = {
            val raw = context.assets.open(BUILTIN_RECIPES_ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() }
            json.decodeFromString(raw)
        },
        runInTransaction = { block -> database.withTransaction { block() } },
        bodyMetricDao = bodyMetricDao,
        userProfileDao = userProfileDao,
        getCatalogVersion = { settingsDataStore?.catalogVersionFlow?.first() ?: 1 },
        saveCatalogVersion = { version -> settingsDataStore?.saveCatalogVersion(version) },
        json = json,
        ioDispatcher = ioDispatcher,
    )

    private val seedMutex = Mutex()

    suspend fun seedIfNeeded() = withContext(ioDispatcher) {
        seedMutex.withLock {
            val hasFoods = foodDao.count() > 0
            val hasRecipes = recipeDao.count() > 0
            val currentVersion = getCatalogVersion()
            if (hasFoods && hasRecipes && currentVersion >= CURRENT_CATALOG_VERSION) {
                return@withLock
            }

            val tacoCatalog = loadTacoCatalog()
            val builtinRecipes = loadBuiltinRecipes()

            runInTransaction {
                val now = nowProvider()
                seedAndBackfillFoods(tacoCatalog.foods, now)
                seedAndBackfillRecipes(builtinRecipes.recipes, now)
                seedInitialBodyMetricIfNeeded(now)
            }

            saveCatalogVersion(CURRENT_CATALOG_VERSION)
        }
    }

    private suspend fun seedAndBackfillFoods(
        assets: List<TacoFoodAsset>,
        now: Long,
    ) {
        val existingByNormalized = foodDao.getAll().associateBy { it.normalizedName }
        val toInsert = mutableListOf<FoodItemEntity>()

        for (food in assets) {
            val normalized = TextNormalizer.normalize(food.name)
            val existing = existingByNormalized[normalized]
            if (existing == null) {
                toInsert += FoodItemEntity(
                    name = food.name,
                    normalizedName = normalized,
                    kcalPer100g = food.kcalPer100g,
                    proteinPer100g = food.proteinPer100g,
                    carbsPer100g = food.carbsPer100g,
                    fatPer100g = food.fatPer100g,
                    fiberPer100g = food.fiberPer100g,
                    householdMeasuresJson = json.encodeToString(food.householdMeasures),
                    isCustom = false,
                    createdAt = now,
                    category = food.category,
                    proteinType = food.proteinType,
                )
            } else if (!existing.isCustom) {
                val needsCategory = existing.category.isBlank() && food.category.isNotBlank()
                val needsProtein = existing.proteinType == null && food.proteinType != null
                val needsMeasures = existing.householdMeasuresJson == "[]" && food.householdMeasures.isNotEmpty()
                val needsNutritionSync =
                    kotlin.math.abs(existing.kcalPer100g - food.kcalPer100g) > 0.001 ||
                        kotlin.math.abs(existing.proteinPer100g - food.proteinPer100g) > 0.001 ||
                        kotlin.math.abs(existing.carbsPer100g - food.carbsPer100g) > 0.001 ||
                        kotlin.math.abs(existing.fatPer100g - food.fatPer100g) > 0.001 ||
                        kotlin.math.abs(existing.fiberPer100g - food.fiberPer100g) > 0.001

                if (needsCategory || needsProtein || needsMeasures || needsNutritionSync) {
                    foodDao.update(
                        existing.copy(
                            kcalPer100g = if (needsNutritionSync) food.kcalPer100g else existing.kcalPer100g,
                            proteinPer100g = if (needsNutritionSync) food.proteinPer100g else existing.proteinPer100g,
                            carbsPer100g = if (needsNutritionSync) food.carbsPer100g else existing.carbsPer100g,
                            fatPer100g = if (needsNutritionSync) food.fatPer100g else existing.fatPer100g,
                            fiberPer100g = if (needsNutritionSync) food.fiberPer100g else existing.fiberPer100g,
                            householdMeasuresJson = if (needsMeasures) {
                                json.encodeToString(food.householdMeasures)
                            } else {
                                existing.householdMeasuresJson
                            },
                            category = if (needsCategory) food.category else existing.category,
                            proteinType = if (needsProtein) food.proteinType else existing.proteinType,
                        ),
                    )
                }
            }
        }

        if (toInsert.isNotEmpty()) {
            foodDao.insertAll(toInsert)
        }
    }

    private suspend fun seedAndBackfillRecipes(
        assets: List<BuiltinRecipeAsset>,
        now: Long,
    ) {
        val allFoods = foodDao.getAll()
        val foodsById = allFoods.associateBy { it.id }
        val foodsByName = allFoods.associateBy { it.name }
        val foodsByNormalized = allFoods.associateBy { it.normalizedName }
        val existingBuiltinByNormalized = recipeDao.getBuiltinRecipes().associateBy { it.normalizedTitle }

        for (recipe in assets) {
            val normalizedTitle = TextNormalizer.normalize(recipe.title)
            val existingBuiltin = existingBuiltinByNormalized[normalizedTitle]
            if (existingBuiltin != null) {
                val needsCategory = existingBuiltin.category.isBlank() && recipe.category.isNotBlank()
                val needsProtein = existingBuiltin.proteinType == null && recipe.proteinType != null
                if (needsCategory || needsProtein) {
                    recipeDao.updateRecipe(
                        existingBuiltin.copy(
                            category = if (needsCategory) recipe.category else existingBuiltin.category,
                            proteinType = if (needsProtein) recipe.proteinType else existingBuiltin.proteinType,
                        ),
                    )
                }
                syncBuiltinRecipeIngredientTotals(
                    recipeId = existingBuiltin.id,
                    foodsById = foodsById,
                )
                continue
            }

            if (recipeDao.getByNormalizedTitle(normalizedTitle) != null) {
                continue
            }

            val recipeId = recipeDao.insertRecipe(
                RecipeEntity(
                    title = recipe.title,
                    normalizedTitle = normalizedTitle,
                    servingsYield = recipe.servingsYield.coerceAtLeast(1.0),
                    prepInstructions = recipe.prepInstructions,
                    source = RecipeSource.BUILTIN,
                    sourceUrl = null,
                    isInLibrary = true,
                    isFavorite = false,
                    cachedTipsJson = null,
                    cachedTipsUpdatedAt = null,
                    createdAt = now,
                    updatedAt = now,
                    category = recipe.category,
                    proteinType = recipe.proteinType,
                ),
            )

            val ingredientEntities = recipe.ingredients.map { ingredient ->
                val matchedFood = foodsByName[ingredient.foodName]
                    ?: foodsByNormalized[TextNormalizer.normalize(ingredient.foodName)]
                val nutrition = if (matchedFood != null) {
                    RecipeNutritionCalculator.calculateIngredient(
                        foodPer100g = NutritionSummary(
                            kcal = matchedFood.kcalPer100g,
                            proteinG = matchedFood.proteinPer100g,
                            carbsG = matchedFood.carbsPer100g,
                            fatG = matchedFood.fatPer100g,
                            fiberG = matchedFood.fiberPer100g,
                        ),
                        amountInGrams = ingredient.amountInGrams,
                    )
                } else {
                    NutritionSummary.ZERO
                }

                RecipeIngredientEntity(
                    recipeId = recipeId,
                    foodItemId = matchedFood?.id,
                    displayName = ingredient.displayName.ifBlank { ingredient.foodName },
                    amountInGrams = ingredient.amountInGrams,
                    displayUnit = ingredient.displayUnit,
                    displayQuantity = ingredient.displayQuantity,
                    kcalTotal = nutrition.kcal,
                    proteinTotalG = nutrition.proteinG,
                    carbsTotalG = nutrition.carbsG,
                    fatTotalG = nutrition.fatG,
                    fiberTotalG = nutrition.fiberG,
                    resolutionStatus = if (matchedFood != null) {
                        IngredientResolutionStatus.MATCHED_TACO
                    } else {
                        IngredientResolutionStatus.UNRESOLVED
                    },
                )
            }
            recipeDao.insertIngredients(ingredientEntities)
        }
    }

    private suspend fun syncBuiltinRecipeIngredientTotals(
        recipeId: Long,
        foodsById: Map<Long, FoodItemEntity>,
    ) {
        val existingIngredients = recipeDao.getIngredientsForRecipe(recipeId)
        if (existingIngredients.isEmpty()) return

        var changed = false
        val updatedIngredients = existingIngredients.map { ingredient ->
            val food = ingredient.foodItemId?.let { foodsById[it] }
            if (ingredient.resolutionStatus != IngredientResolutionStatus.MATCHED_TACO || food == null) {
                ingredient
            } else {
                val recalc = RecipeNutritionCalculator.calculateIngredient(
                    foodPer100g = NutritionSummary(
                        kcal = food.kcalPer100g,
                        proteinG = food.proteinPer100g,
                        carbsG = food.carbsPer100g,
                        fatG = food.fatPer100g,
                        fiberG = food.fiberPer100g,
                    ),
                    amountInGrams = ingredient.amountInGrams,
                )
                val differs = kotlin.math.abs(ingredient.kcalTotal - recalc.kcal) > 0.001 ||
                    kotlin.math.abs(ingredient.proteinTotalG - recalc.proteinG) > 0.001 ||
                    kotlin.math.abs(ingredient.carbsTotalG - recalc.carbsG) > 0.001 ||
                    kotlin.math.abs(ingredient.fatTotalG - recalc.fatG) > 0.001 ||
                    kotlin.math.abs(ingredient.fiberTotalG - recalc.fiberG) > 0.001
                if (differs) {
                    changed = true
                    ingredient.copy(
                        id = 0,
                        kcalTotal = recalc.kcal,
                        proteinTotalG = recalc.proteinG,
                        carbsTotalG = recalc.carbsG,
                        fatTotalG = recalc.fatG,
                        fiberTotalG = recalc.fiberG,
                    )
                } else {
                    ingredient.copy(id = 0)
                }
            }
        }

        if (changed) {
            recipeDao.deleteIngredientsForRecipe(recipeId)
            recipeDao.insertIngredients(updatedIngredients)
        }
    }

    private suspend fun seedInitialBodyMetricIfNeeded(now: Long) {
        val metricDao = bodyMetricDao ?: return
        val profileDao = userProfileDao ?: return
        if (metricDao.count() > 0) return
        val profile = profileDao.getProfile() ?: return
        if (profile.weightKg > 0.0) {
            metricDao.upsert(
                BodyMetricEntity(
                    date = todayProvider(),
                    weightKg = profile.weightKg,
                    bodyFatPercent = null,
                    updatedAt = now,
                ),
            )
        }
    }

    companion object {
        const val CURRENT_CATALOG_VERSION = 3
        const val TACO_ASSET_FILE = "taco_foods_pt_br.json"
        const val BUILTIN_RECIPES_ASSET_FILE = "builtin_recipes_pt_br.json"
        const val MEAL_PLANS_ASSET_FILE = "builtin_meal_plans_pt_br.json"
    }
}
