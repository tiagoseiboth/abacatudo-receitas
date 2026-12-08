package com.abacatudo.receitas.data.local

import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.RecipeWithIngredients
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.domain.parser.TextNormalizer
import com.abacatudo.receitas.testutil.InMemoryBodyMetricDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseSeederIncrementalTest {

    @Test
    fun `incremental v1 to v2 seed inserts only new items, backfills categories, preserves user edits and seeds initial body metric`() = runTest {
        val foodDao = FakeFoodDao()
        val recipeDao = FakeRecipeDao()
        val bodyMetricDao = InMemoryBodyMetricDao()
        val profileDao = FakeProfileDao(
            UserProfileEntity(
                sex = BiologicalSex.MALE,
                age = 32,
                heightCm = 178,
                weightKg = 74.5,
                activityLevel = ActivityLevel.MODERATE,
                goalPace = GoalPace.MODERATE_500,
                useAutoGoal = true,
                calorieGoal = 2050,
                proteinGoalG = 154,
                carbsGoalG = 205,
                fatGoalG = 68,
                onboardingCompleted = true,
            ),
        )

        // Estado v1 existente
        foodDao.insert(
            FoodItemEntity(
                id = 1L,
                name = "Arroz branco cozido",
                normalizedName = TextNormalizer.normalize("Arroz branco cozido"),
                kcalPer100g = 128.0,
                proteinPer100g = 2.5,
                carbsPer100g = 28.1,
                fatPer100g = 0.2,
                fiberPer100g = 1.6,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1000L,
                category = "",
                proteinType = null,
            ),
        )
        foodDao.insert(
            FoodItemEntity(
                id = 2L,
                name = "Meu Shake",
                normalizedName = TextNormalizer.normalize("Meu Shake"),
                kcalPer100g = 350.0,
                proteinPer100g = 50.0,
                carbsPer100g = 20.0,
                fatPer100g = 5.0,
                fiberPer100g = 2.0,
                householdMeasuresJson = "[]",
                isCustom = true,
                createdAt = 1001L,
            ),
        )
        recipeDao.insertRecipe(
            RecipeEntity(
                id = 10L,
                title = "Panqueca de Banana e Aveia",
                normalizedTitle = TextNormalizer.normalize("Panqueca de Banana e Aveia"),
                servingsYield = 1.0,
                prepInstructions = "Preparo antigo",
                source = RecipeSource.BUILTIN,
                isInLibrary = true,
                isFavorite = true,
                createdAt = 1000L,
                updatedAt = 1000L,
                category = "",
                proteinType = null,
            ),
        )
        recipeDao.insertRecipe(
            RecipeEntity(
                id = 11L,
                title = "Receita do Usuário",
                normalizedTitle = TextNormalizer.normalize("Receita do Usuário"),
                servingsYield = 2.0,
                prepInstructions = "Minha receita",
                source = RecipeSource.MANUAL,
                isInLibrary = true,
                isFavorite = true,
                createdAt = 1005L,
                updatedAt = 1005L,
            ),
        )

        var catalogVersion = 1
        var loadCalls = 0

        val seeder = DatabaseSeeder(
            foodDao = foodDao,
            recipeDao = recipeDao,
            loadTacoCatalog = {
                loadCalls++
                TacoCatalogAsset(
                    foods = listOf(
                        TacoFoodAsset("Arroz branco cozido", 128.0, 2.5, 28.1, 0.2, 1.6, category = "Cereais e Massas", proteinType = null),
                        TacoFoodAsset("Patinho bovino grelhado", 219.0, 35.9, 0.0, 7.3, 0.0, category = "Carnes Bovinas", proteinType = "BOVINA"),
                    ),
                )
            },
            loadBuiltinRecipes = {
                BuiltinRecipesAsset(
                    recipes = listOf(
                        BuiltinRecipeAsset(
                            title = "Panqueca de Banana e Aveia",
                            category = "Café da Manhã",
                            proteinType = "OVOS",
                            servingsYield = 1.0,
                            prepInstructions = "Novo texto",
                            ingredients = listOf(BuiltinIngredientAsset("Arroz branco cozido", "Arroz", 50.0, "g", 50.0)),
                        ),
                        BuiltinRecipeAsset(
                            title = "Patinho com Arroz",
                            category = "Almoço",
                            proteinType = "BOVINA",
                            servingsYield = 1.0,
                            prepInstructions = "Grelhar e servir",
                            ingredients = listOf(BuiltinIngredientAsset("Patinho bovino grelhado", "Patinho", 150.0, "g", 150.0)),
                        ),
                    ),
                )
            },
            bodyMetricDao = bodyMetricDao,
            userProfileDao = profileDao,
            getCatalogVersion = { catalogVersion },
            saveCatalogVersion = { catalogVersion = it },
            todayProvider = { "2026-12-07" },
            nowProvider = { 9999L },
            ioDispatcher = Dispatchers.Unconfined,
        )

        seeder.seedIfNeeded()

        assertEquals(DatabaseSeeder.CURRENT_CATALOG_VERSION, catalogVersion)
        assertEquals(3, foodDao.count())
        assertEquals("Cereais e Massas", foodDao.getById(1L)?.category)
        assertNotNull(foodDao.getByNormalizedName("patinho bovino grelhado"))
        assertTrue(foodDao.getById(2L)?.isCustom == true)

        assertEquals(3, recipeDao.count())
        val updatedBuiltin = recipeDao.getById(10L)!!
        assertEquals("Café da Manhã", updatedBuiltin.category)
        assertEquals("OVOS", updatedBuiltin.proteinType)
        assertTrue(updatedBuiltin.isFavorite)
        assertEquals("Preparo antigo", updatedBuiltin.prepInstructions)
        assertNotNull(recipeDao.getByNormalizedTitle("patinho com arroz"))

        val seededMetric = bodyMetricDao.getByDate("2026-12-07")
        assertNotNull(seededMetric)
        assertEquals(74.5, seededMetric!!.weightKg, 0.001)

        // Segunda execução com versão atualizada deve ser no-op
        recipeDao.deleteRecipeById(updatedBuiltin.id)
        seeder.seedIfNeeded()
        assertEquals(1, loadCalls)
    }

    @Test
    fun `v2 to v3 catalog upgrade updates non-custom TACO macros and recalculates builtin recipe ingredients without touching custom foods or manual recipes`() = runTest {
        val foodDao = FakeFoodDao()
        val recipeDao = FakeRecipeDao()

        foodDao.insert(
            FoodItemEntity(
                id = 1L,
                name = "Maminha bovina grelhada",
                normalizedName = TextNormalizer.normalize("Maminha bovina grelhada"),
                kcalPer100g = 224.0,
                proteinPer100g = 29.8,
                carbsPer100g = 0.0,
                fatPer100g = 11.2,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = false,
                createdAt = 1000L,
                category = "Carnes Bovinas",
                proteinType = "BOVINA",
            ),
        )
        foodDao.insert(
            FoodItemEntity(
                id = 2L,
                name = "Maminha bovina customizada",
                normalizedName = TextNormalizer.normalize("Maminha bovina customizada"),
                kcalPer100g = 999.0,
                proteinPer100g = 50.0,
                carbsPer100g = 10.0,
                fatPer100g = 20.0,
                fiberPer100g = 0.0,
                householdMeasuresJson = "[]",
                isCustom = true,
                createdAt = 1000L,
            ),
        )

        recipeDao.insertRecipe(
            RecipeEntity(
                id = 10L,
                title = "Maminha com Salada",
                normalizedTitle = TextNormalizer.normalize("Maminha com Salada"),
                servingsYield = 1.0,
                prepInstructions = "Grelhar",
                source = RecipeSource.BUILTIN,
                isInLibrary = true,
                isFavorite = true,
                createdAt = 1000L,
                updatedAt = 1000L,
                category = "Almoço",
                proteinType = "BOVINA",
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    id = 100L,
                    recipeId = 10L,
                    foodItemId = 1L,
                    displayName = "Maminha grelhada",
                    amountInGrams = 100.0,
                    displayUnit = "g",
                    displayQuantity = 100.0,
                    kcalTotal = 224.0,
                    proteinTotalG = 29.8,
                    carbsTotalG = 0.0,
                    fatTotalG = 11.2,
                    fiberTotalG = 0.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
            ),
        )

        recipeDao.insertRecipe(
            RecipeEntity(
                id = 20L,
                title = "Minha Receita Manual",
                normalizedTitle = TextNormalizer.normalize("Minha Receita Manual"),
                servingsYield = 1.0,
                prepInstructions = "Do usuário",
                source = RecipeSource.MANUAL,
                isInLibrary = true,
                isFavorite = false,
                createdAt = 1000L,
                updatedAt = 1000L,
            ),
        )
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    id = 200L,
                    recipeId = 20L,
                    foodItemId = 1L,
                    displayName = "Maminha grelhada",
                    amountInGrams = 100.0,
                    displayUnit = "g",
                    displayQuantity = 100.0,
                    kcalTotal = 224.0,
                    proteinTotalG = 29.8,
                    carbsTotalG = 0.0,
                    fatTotalG = 11.2,
                    fiberTotalG = 0.0,
                    resolutionStatus = IngredientResolutionStatus.MATCHED_TACO,
                ),
            ),
        )

        var catalogVersion = 2
        val seeder = DatabaseSeeder(
            foodDao = foodDao,
            recipeDao = recipeDao,
            loadTacoCatalog = {
                TacoCatalogAsset(
                    foods = listOf(
                        TacoFoodAsset("Maminha bovina grelhada", 153.1, 30.7, 0.0, 2.4, 0.0, category = "Carnes Bovinas", proteinType = "BOVINA"),
                        TacoFoodAsset("Maminha bovina customizada", 100.0, 10.0, 10.0, 1.0, 0.0, category = "Carnes Bovinas", proteinType = "BOVINA"),
                    ),
                )
            },
            loadBuiltinRecipes = {
                BuiltinRecipesAsset(
                    recipes = listOf(
                        BuiltinRecipeAsset(
                            title = "Maminha com Salada",
                            category = "Almoço",
                            proteinType = "BOVINA",
                            servingsYield = 1.0,
                            prepInstructions = "Novo preparo ignorado",
                            ingredients = listOf(BuiltinIngredientAsset("Maminha bovina grelhada", "Maminha", 100.0, "g", 100.0)),
                        ),
                    ),
                )
            },
            getCatalogVersion = { catalogVersion },
            saveCatalogVersion = { catalogVersion = it },
            ioDispatcher = Dispatchers.Unconfined,
        )

        seeder.seedIfNeeded()

        assertEquals(3, catalogVersion)
        val updatedTaco = foodDao.getById(1L)!!
        assertEquals(153.1, updatedTaco.kcalPer100g, 0.001)
        assertEquals(30.7, updatedTaco.proteinPer100g, 0.001)
        assertEquals(2.4, updatedTaco.fatPer100g, 0.001)

        // Alimento customizado nunca é sobrescrito
        val untouchedCustom = foodDao.getById(2L)!!
        assertEquals(999.0, untouchedCustom.kcalPer100g, 0.001)

        // Receita builtin recalcula ingredientes mas preserva isFavorite e prepInstructions
        val builtinRecipe = recipeDao.getById(10L)!!
        assertTrue(builtinRecipe.isFavorite)
        assertEquals("Grelhar", builtinRecipe.prepInstructions)
        val builtinIngredient = recipeDao.getIngredientsForRecipe(10L).single()
        assertEquals(153.1, builtinIngredient.kcalTotal, 0.001)
        assertEquals(30.7, builtinIngredient.proteinTotalG, 0.001)

        // Receita manual permanece intocada
        val manualIngredient = recipeDao.getIngredientsForRecipe(20L).single()
        assertEquals(224.0, manualIngredient.kcalTotal, 0.001)
    }

    private class FakeProfileDao(private val initial: UserProfileEntity?) : UserProfileDao {
        private val flow = MutableStateFlow(initial)
        override fun observeProfile(): Flow<UserProfileEntity?> = flow
        override suspend fun getProfile(): UserProfileEntity? = flow.value
        override suspend fun upsert(profile: UserProfileEntity) { flow.value = profile }
    }

    private class FakeFoodDao : FoodItemDao {
        private var nextId = 100L
        private val items = MutableStateFlow<List<FoodItemEntity>>(emptyList())
        override fun observeAll(): Flow<List<FoodItemEntity>> = items
        override fun searchByNormalizedName(query: String): Flow<List<FoodItemEntity>> = items
        override suspend fun getAll(): List<FoodItemEntity> = items.value
        override suspend fun getById(id: Long): FoodItemEntity? = items.value.firstOrNull { it.id == id }
        override suspend fun getByExactName(name: String): FoodItemEntity? = items.value.firstOrNull { it.name == name }
        override suspend fun getByNormalizedName(normalizedName: String): FoodItemEntity? = items.value.firstOrNull { it.normalizedName == normalizedName }
        override suspend fun getByBarcode(barcode: String): FoodItemEntity? = items.value.firstOrNull { it.barcode == barcode }
        override suspend fun count(): Int = items.value.size
        override suspend fun insert(food: FoodItemEntity): Long {
            val id = if (food.id == 0L) nextId++ else food.id
            items.value = items.value + food.copy(id = id)
            return id
        }
        override suspend fun insertAll(foods: List<FoodItemEntity>): List<Long> = foods.map { insert(it) }
        override suspend fun update(food: FoodItemEntity) { items.value = items.value.map { if (it.id == food.id) food else it } }
        override suspend fun deleteById(id: Long) { items.value = items.value.filterNot { it.id == id } }
    }

    private class FakeRecipeDao : RecipeDao {
        private var nextRecipeId = 100L
        private var nextIngredientId = 100L
        private val recipes = MutableStateFlow<List<RecipeEntity>>(emptyList())
        private val ingredients = MutableStateFlow<List<RecipeIngredientEntity>>(emptyList())
        override fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>> = observeAllWithIngredients()
        override fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>> = observeAllWithIngredients()
        override fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>> =
            combine(recipes, ingredients) { r, i -> r.map { rec -> RecipeWithIngredients(rec, i.filter { it.recipeId == rec.id }) } }
        override fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?> =
            observeAllWithIngredients().map { list -> list.firstOrNull { it.recipe.id == id } }
        override suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients? =
            recipes.value.firstOrNull { it.id == id }?.let { r -> RecipeWithIngredients(r, ingredients.value.filter { it.recipeId == id }) }
        override suspend fun getById(id: Long): RecipeEntity? = recipes.value.firstOrNull { it.id == id }
        override suspend fun getByNormalizedTitle(normalizedTitle: String): RecipeEntity? = recipes.value.firstOrNull { it.normalizedTitle == normalizedTitle }
        override suspend fun getBuiltinRecipes(): List<RecipeEntity> = recipes.value.filter { it.source == RecipeSource.BUILTIN }
        override suspend fun getIngredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity> = ingredients.value.filter { it.recipeId == recipeId }
        override suspend fun count(): Int = recipes.value.size
        override suspend fun insertRecipe(recipe: RecipeEntity): Long {
            val id = if (recipe.id == 0L) nextRecipeId++ else recipe.id
            recipes.value = recipes.value + recipe.copy(id = id)
            return id
        }
        override suspend fun updateRecipe(recipe: RecipeEntity) { recipes.value = recipes.value.map { if (it.id == recipe.id) recipe else it } }
        override suspend fun deleteRecipeById(id: Long) { recipes.value = recipes.value.filterNot { it.id == id } }
        override suspend fun insertIngredients(items: List<RecipeIngredientEntity>) {
            ingredients.value = ingredients.value + items.map { it.copy(id = if (it.id == 0L) nextIngredientId++ else it.id) }
        }
        override suspend fun deleteIngredientsForRecipe(recipeId: Long) { ingredients.value = ingredients.value.filterNot { it.recipeId == recipeId } }
        override suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long) {}
        override suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long) {}
        override suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long) {}
    }
}
