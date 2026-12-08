package com.abacatudo.receitas.di

import android.content.Context
import androidx.room.withTransaction
import com.abacatudo.receitas.BuildConfig
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.core.update.AppUpdateManager
import com.abacatudo.receitas.data.local.AbacatudoDatabase
import com.abacatudo.receitas.data.local.DatabaseSeeder
import com.abacatudo.receitas.data.local.MealPlanAssetLoader
import com.abacatudo.receitas.data.local.SettingsDataStore
import com.abacatudo.receitas.data.remote.AiNutritionService
import com.abacatudo.receitas.data.remote.AppUpdateClient
import com.abacatudo.receitas.data.remote.ConnectivityObserver
import com.abacatudo.receitas.data.remote.GeminiAiNutritionService
import com.abacatudo.receitas.data.remote.OpenFoodFactsClient
import com.abacatudo.receitas.data.remote.RecipeWebScraper
import com.abacatudo.receitas.data.repository.BodyMetricsRepository
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.MealPlanRepository
import com.abacatudo.receitas.data.repository.MealTemplateRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.data.repository.WaterRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.File

/** Container manual de dependências da aplicação (offline-first e sem reflexão). */
class AppContainer(context: Context) {

    val applicationContext: Context = context.applicationContext

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    val database: AbacatudoDatabase = AbacatudoDatabase.create(applicationContext)

    val settingsDataStore: SettingsDataStore = SettingsDataStore(applicationContext)

    val databaseSeeder: DatabaseSeeder = DatabaseSeeder(
        context = applicationContext,
        database = database,
        foodDao = database.foodItemDao(),
        recipeDao = database.recipeDao(),
        json = json,
        bodyMetricDao = database.bodyMetricDao(),
        userProfileDao = database.userProfileDao(),
        settingsDataStore = settingsDataStore,
    )

    val profileRepository: ProfileRepository = ProfileRepository(
        userProfileDao = database.userProfileDao(),
        goalHistoryDao = database.goalHistoryDao(),
        runInTransaction = { block -> database.withTransaction { block() } },
    )

    val foodRepository: FoodRepository = FoodRepository(
        foodItemDao = database.foodItemDao(),
        json = json,
    )

    val recipeRepository: RecipeRepository = RecipeRepository(
        recipeDao = database.recipeDao(),
        runInTransaction = { block -> database.withTransaction { block() } },
    )

    val diaryRepository: DiaryRepository = DiaryRepository(
        mealLogDao = database.mealLogDao(),
        recipeDao = database.recipeDao(),
        foodItemDao = database.foodItemDao(),
        runInTransaction = { block -> database.withTransaction { block() } },
    )

    val waterRepository: WaterRepository = WaterRepository(
        waterLogDao = database.waterLogDao(),
    )

    val bodyMetricsRepository: BodyMetricsRepository = BodyMetricsRepository(
        bodyMetricDao = database.bodyMetricDao(),
        userProfileDao = database.userProfileDao(),
        runInTransaction = { block -> database.withTransaction { block() } },
    )

    val mealTemplateRepository: MealTemplateRepository = MealTemplateRepository(
        mealTemplateDao = database.mealTemplateDao(),
        runInTransaction = { block -> database.withTransaction { block() } },
    )

    val mealPlanAssetLoader: MealPlanAssetLoader = MealPlanAssetLoader(
        context = applicationContext,
        json = json,
    )

    val mealPlanRepository: MealPlanRepository = MealPlanRepository(
        loadPlans = { mealPlanAssetLoader.loadMealPlans() },
        recipeDao = database.recipeDao(),
        foodItemDao = database.foodItemDao(),
        diaryRepository = diaryRepository,
        runInTransaction = { block -> database.withTransaction { block() } },
    )

    val connectivityObserver: ConnectivityObserver = ConnectivityObserver(applicationContext)

    val recipeWebScraper: RecipeWebScraper = RecipeWebScraper(
        isOnline = { connectivityObserver.refresh() },
    )

    val openFoodFactsClient: OpenFoodFactsClient = OpenFoodFactsClient(
        isOnline = { connectivityObserver.refresh() },
        json = json,
    )

    val imageCompressor: ImageCompressor = ImageCompressor()

    val aiNutritionService: AiNutritionService = GeminiAiNutritionService(
        apiKeyProvider = {
            settingsDataStore.migrateLegacyApiKeyIfNeeded()
            settingsDataStore.geminiApiKeyFlow.first().ifBlank { BuildConfig.DEFAULT_GEMINI_API_KEY }
        },
        isOnline = { connectivityObserver.refresh() },
        json = json,
    )

    val appUpdateClient: AppUpdateClient = AppUpdateClient(
        isOnline = { connectivityObserver.refresh() },
        json = json,
    )

    val appUpdateManager: AppUpdateManager = AppUpdateManager(
        client = appUpdateClient,
        updatesDir = File(applicationContext.cacheDir, "apk_updates"),
        currentVersionCode = BuildConfig.VERSION_CODE,
        currentVersionName = BuildConfig.VERSION_NAME,
    )
}
