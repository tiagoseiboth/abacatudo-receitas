package com.abacatudo.receitas.data.local

import android.content.Context
import com.abacatudo.receitas.domain.model.BuiltinMealPlan
import com.abacatudo.receitas.domain.model.BuiltinMealPlansAsset
import kotlinx.serialization.json.Json

/** Carregador de modelos prontos de cardápio diário a partir dos assets embutidos. */
class MealPlanAssetLoader(
    private val context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
) {
    fun loadMealPlans(): List<BuiltinMealPlan> {
        val raw = context.assets.open(DatabaseSeeder.MEAL_PLANS_ASSET_FILE)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return json.decodeFromString<BuiltinMealPlansAsset>(raw).plans
    }
}
