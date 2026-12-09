package com.abacatudo.receitas.di

import android.content.Context
import androidx.room.withTransaction
import com.abacatudo.receitas.BuildConfig
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.core.reminder.WorkoutReminderScheduler
import com.abacatudo.receitas.core.social.SocialSyncCoordinator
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
import com.abacatudo.receitas.data.remote.SupabaseRealtimeClient
import com.abacatudo.receitas.data.remote.SupabaseSocialClient
import com.abacatudo.receitas.data.remote.SupabaseWorkoutClient
import com.abacatudo.receitas.data.repository.BodyMetricsRepository
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.data.repository.MealPlanRepository
import com.abacatudo.receitas.data.repository.MealTemplateRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.RecipeRepository
import com.abacatudo.receitas.data.repository.SocialRepository
import com.abacatudo.receitas.data.repository.WaterRepository
import com.abacatudo.receitas.data.repository.WorkoutRepository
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
        onDateDataChanged = { date -> socialSyncCoordinator.onLocalDateChanged(date) },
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
        onDateDataChanged = { date -> socialSyncCoordinator.onLocalDateChanged(date) },
    )

    val waterRepository: WaterRepository = WaterRepository(
        waterLogDao = database.waterLogDao(),
        onDateDataChanged = { date -> socialSyncCoordinator.onLocalDateChanged(date) },
    )

    val bodyMetricsRepository: BodyMetricsRepository = BodyMetricsRepository(
        bodyMetricDao = database.bodyMetricDao(),
        userProfileDao = database.userProfileDao(),
        runInTransaction = { block -> database.withTransaction { block() } },
        onDateDataChanged = { date -> socialSyncCoordinator.onLocalDateChanged(date) },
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

    val supabaseRealtimeClient: SupabaseRealtimeClient = SupabaseRealtimeClient(
        json = json,
    )

    val supabaseSocialClient: SupabaseSocialClient = SupabaseSocialClient(
        configProvider = { settingsDataStore.supabaseConfigFlow.first() },
        sessionProvider = { settingsDataStore.supabaseSessionFlow.first() },
        onSessionUpdated = { updated ->
            settingsDataStore.saveSupabaseSession(updated)
            supabaseRealtimeClient.updateAccessToken(updated.accessToken)
        },
        onSessionExpired = {
            supabaseRealtimeClient.disconnect()
            settingsDataStore.clearSupabaseSession()
        },
        isOnline = { connectivityObserver.refresh() },
        json = json,
    )

    val socialRepository: SocialRepository = SocialRepository(
        socialDao = database.socialDao(),
        backend = supabaseSocialClient,
        settingsDataStore = settingsDataStore,
        avatarCacheDir = File(applicationContext.cacheDir, "avatar_cache"),
        realtimeClient = supabaseRealtimeClient,
        json = json,
    )

    val workoutReminderScheduler: WorkoutReminderScheduler = WorkoutReminderScheduler(applicationContext)

    val supabaseWorkoutClient: SupabaseWorkoutClient = SupabaseWorkoutClient(
        configProvider = { settingsDataStore.supabaseConfigFlow.first() },
        sessionProvider = { settingsDataStore.supabaseSessionFlow.first() },
        onSessionUpdated = { updated ->
            settingsDataStore.saveSupabaseSession(updated)
            supabaseRealtimeClient.updateAccessToken(updated.accessToken)
        },
        onSessionExpired = {
            supabaseRealtimeClient.disconnect()
            settingsDataStore.clearSupabaseSession()
        },
        isOnline = { connectivityObserver.refresh() },
        json = json,
    )

    val workoutRepository: WorkoutRepository = WorkoutRepository(
        workoutDao = database.workoutDao(),
        socialDao = database.socialDao(),
        backend = supabaseWorkoutClient,
        sessionFlow = settingsDataStore.supabaseSessionFlow,
        photoCacheDir = File(applicationContext.filesDir, "checkin_photos"),
        reminderScheduler = workoutReminderScheduler,
        isOnline = { connectivityObserver.refresh() },
        json = json,
    )

    val socialSyncCoordinator: SocialSyncCoordinator by lazy {
        SocialSyncCoordinator(
            socialDao = database.socialDao(),
            socialRepository = socialRepository,
            mealLogDao = database.mealLogDao(),
            waterLogDao = database.waterLogDao(),
            bodyMetricDao = database.bodyMetricDao(),
            profileRepository = profileRepository,
            realtimeClient = supabaseRealtimeClient,
            isOnline = { connectivityObserver.refresh() },
            onWorkoutForegroundSync = {
                workoutRepository.flushPendingQueue()
                workoutRepository.refreshRemoteSnapshot()
            },
            onWorkoutRealtimeEvent = {
                workoutRepository.refreshRemoteSnapshot()
            },
        )
    }
}
