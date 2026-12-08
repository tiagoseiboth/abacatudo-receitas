package com.abacatudo.receitas.data.local

import com.abacatudo.receitas.domain.model.BuiltinMealPlansAsset
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.parser.TextNormalizer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AssetsValidationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `taco catalog builtin recipes and meal plans satisfy v2 counts categories proteins and references`() {
        val tacoFile = resolveAssetFile(DatabaseSeeder.TACO_ASSET_FILE)
        val recipesFile = resolveAssetFile(DatabaseSeeder.BUILTIN_RECIPES_ASSET_FILE)
        val mealPlansFile = resolveAssetFile(DatabaseSeeder.MEAL_PLANS_ASSET_FILE)

        assertTrue("Missing asset: ${tacoFile.absolutePath}", tacoFile.exists())
        assertTrue("Missing asset: ${recipesFile.absolutePath}", recipesFile.exists())
        assertTrue("Missing asset: ${mealPlansFile.absolutePath}", mealPlansFile.exists())

        val catalog = json.decodeFromString<TacoCatalogAsset>(tacoFile.readText(Charsets.UTF_8))
        val builtinRecipes = json.decodeFromString<BuiltinRecipesAsset>(recipesFile.readText(Charsets.UTF_8))
        val mealPlans = json.decodeFromString<BuiltinMealPlansAsset>(mealPlansFile.readText(Charsets.UTF_8)).plans

        val foods = catalog.foods
        val recipes = builtinRecipes.recipes

        assertTrue("Expected at least 450 TACO foods, got ${foods.size}", foods.size >= 450)
        assertTrue("Expected at least 60 builtin recipes, got ${recipes.size}", recipes.size >= 60)
        assertTrue("Expected at least 8 builtin meal plans, got ${mealPlans.size}", mealPlans.size >= 8)

        val normalizedFoodNames = foods.map { TextNormalizer.normalize(it.name) }
        assertEquals(
            "Duplicate TACO food names detected",
            normalizedFoodNames.size,
            normalizedFoodNames.toSet().size,
        )

        val normalizedRecipeTitles = recipes.map { TextNormalizer.normalize(it.title) }
        assertEquals(
            "Duplicate builtin recipe titles detected",
            normalizedRecipeTitles.size,
            normalizedRecipeTitles.toSet().size,
        )

        assertEquals(
            "Duplicate meal plan IDs detected",
            mealPlans.size,
            mealPlans.map { it.id }.toSet().size,
        )

        foods.forEach { food ->
            assertTrue("Food name must not be blank", food.name.isNotBlank())
            assertTrue("Food category must not be blank for ${food.name}", food.category.isNotBlank())
            if (food.proteinType != null) {
                assertNotNull(
                    "Invalid proteinType '${food.proteinType}' on food '${food.name}'",
                    ProteinType.fromCodeOrNull(food.proteinType),
                )
            }
            assertTrue("Food kcalPer100g negative for ${food.name}", food.kcalPer100g >= 0.0)
            assertTrue("Food proteinPer100g negative for ${food.name}", food.proteinPer100g >= 0.0)
            assertTrue("Food carbsPer100g negative for ${food.name}", food.carbsPer100g >= 0.0)
            assertTrue("Food fatPer100g negative for ${food.name}", food.fatPer100g >= 0.0)
            assertTrue("Food fiberPer100g negative for ${food.name}", food.fiberPer100g >= 0.0)
            food.householdMeasures.forEach { measure ->
                assertTrue("Measure name blank in ${food.name}", measure.name.isNotBlank())
                assertTrue("Measure grams must be > 0 in ${food.name}", measure.grams > 0.0)
            }
        }

        val proteinCounts = foods.mapNotNull { ProteinType.fromCodeOrNull(it.proteinType) }.groupingBy { it }.eachCount()
        assertTrue("Expected >= 25 BOVINA foods, got ${proteinCounts[ProteinType.BOVINA]}", (proteinCounts[ProteinType.BOVINA] ?: 0) >= 25)
        assertTrue("Expected >= 15 SUINA foods, got ${proteinCounts[ProteinType.SUINA]}", (proteinCounts[ProteinType.SUINA] ?: 0) >= 15)
        assertTrue("Expected >= 18 AVES foods, got ${proteinCounts[ProteinType.AVES]}", (proteinCounts[ProteinType.AVES] ?: 0) >= 18)
        assertTrue("Expected >= 18 PEIXE foods, got ${proteinCounts[ProteinType.PEIXE]}", (proteinCounts[ProteinType.PEIXE] ?: 0) >= 18)
        assertTrue("Expected >= 8 FRUTOS_DO_MAR foods, got ${proteinCounts[ProteinType.FRUTOS_DO_MAR]}", (proteinCounts[ProteinType.FRUTOS_DO_MAR] ?: 0) >= 8)

        val tacoNames = foods.map { it.name }.toSet()
        val recipeTitles = recipes.map { it.title }.toSet()

        recipes.forEach { recipe ->
            assertTrue("Recipe title must not be blank", recipe.title.isNotBlank())
            assertTrue("Recipe category must not be blank for ${recipe.title}", recipe.category.isNotBlank())
            if (recipe.proteinType != null) {
                assertNotNull(
                    "Invalid proteinType '${recipe.proteinType}' on recipe '${recipe.title}'",
                    ProteinType.fromCodeOrNull(recipe.proteinType),
                )
            }
            assertTrue("Recipe prepInstructions must not be blank for ${recipe.title}", recipe.prepInstructions.isNotBlank())
            assertTrue("Recipe servingsYield must be >= 1.0 for ${recipe.title}", recipe.servingsYield >= 1.0)
            assertTrue("Recipe ingredients must not be empty for ${recipe.title}", recipe.ingredients.isNotEmpty())

            recipe.ingredients.forEach { ingredient ->
                assertTrue(
                    "Ingredient '${ingredient.foodName}' in '${recipe.title}' not found in TACO catalog",
                    ingredient.foodName in tacoNames,
                )
                assertTrue(
                    "Ingredient '${ingredient.foodName}' in '${recipe.title}' must have amountInGrams > 0",
                    ingredient.amountInGrams > 0.0,
                )
                assertTrue(
                    "Ingredient '${ingredient.foodName}' in '${recipe.title}' must have displayQuantity > 0",
                    ingredient.displayQuantity > 0.0,
                )
                assertTrue(
                    "Ingredient '${ingredient.foodName}' in '${recipe.title}' must have non-blank displayUnit",
                    ingredient.displayUnit.isNotBlank(),
                )
            }
        }

        mealPlans.forEach { plan ->
            assertTrue("Plan id blank", plan.id.isNotBlank())
            assertTrue("Plan title blank", plan.title.isNotBlank())
            assertTrue("Plan description blank for ${plan.title}", plan.description.isNotBlank())
            assertNotNull("Invalid primaryProteinType on plan ${plan.title}", ProteinType.fromCodeOrNull(plan.primaryProteinType))
            val mealsCovered = plan.entries.map { it.mealType }.toSet()
            assertEquals("Plan '${plan.title}' must cover all 4 meals", MealType.entries.toSet(), mealsCovered)

            plan.entries.forEach { entry ->
                when (entry.entryType) {
                    LogEntryType.RECIPE -> {
                        assertTrue("Plan '${plan.title}' references missing recipe '${entry.referenceName}'", entry.referenceName in recipeTitles)
                        assertTrue("Plan '${plan.title}' recipe servings must be > 0", (entry.servings ?: 0.0) > 0.0)
                    }
                    LogEntryType.FOOD -> {
                        assertTrue("Plan '${plan.title}' references missing food '${entry.referenceName}'", entry.referenceName in tacoNames)
                        assertTrue("Plan '${plan.title}' food amountInGrams must be > 0", (entry.amountInGrams ?: 0.0) > 0.0)
                    }
                }
            }
        }
    }

    private fun resolveAssetFile(filename: String): File {
        val candidates = listOf(
            File("src/main/assets/$filename"),
            File("app/src/main/assets/$filename"),
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.last()
    }
}
