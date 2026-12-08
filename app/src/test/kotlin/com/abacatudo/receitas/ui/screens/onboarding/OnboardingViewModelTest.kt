package com.abacatudo.receitas.ui.screens.onboarding

import com.abacatudo.receitas.data.local.dao.GoalHistoryDao
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.domain.calculator.GoalCalculator
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var profileDao: InMemoryUserProfileDao
    private lateinit var goalHistoryDao: InMemoryGoalHistoryDao
    private lateinit var profileRepository: ProfileRepository
    private lateinit var viewModel: OnboardingViewModel

    @Before
    fun setup() {
        profileDao = InMemoryUserProfileDao()
        goalHistoryDao = InMemoryGoalHistoryDao()
        profileRepository = ProfileRepository(
            userProfileDao = profileDao,
            goalHistoryDao = goalHistoryDao,
        )
        viewModel = OnboardingViewModel(profileRepository)
    }

    @Test
    fun `updates live preview goal when biometrics and pace change`() {
        viewModel.onSexChange(BiologicalSex.MALE)
        viewModel.onAgeChange("32")
        viewModel.onHeightChange("180")
        viewModel.onWeightChange("82,5")
        viewModel.onActivityLevelChange(ActivityLevel.INTENSE)
        viewModel.onGoalPaceChange(GoalPace.LIGHT_250)

        val expected = GoalCalculator.calculate(
            sex = BiologicalSex.MALE,
            age = 32,
            heightCm = 180,
            weightKg = 82.5,
            activityLevel = ActivityLevel.INTENSE,
            goalPace = GoalPace.LIGHT_250,
        )
        val state = viewModel.uiState.value
        assertNull(state.validationError)
        assertEquals(expected, state.previewGoal)
    }

    @Test
    fun `marks safety floor when calculated calories drop below safe minimum`() {
        viewModel.onSexChange(BiologicalSex.FEMALE)
        viewModel.onAgeChange("55")
        viewModel.onHeightChange("155")
        viewModel.onWeightChange("52")
        viewModel.onActivityLevelChange(ActivityLevel.SEDENTARY)
        viewModel.onGoalPaceChange(GoalPace.INTENSE_750)

        val state = viewModel.uiState.value
        assertTrue(state.previewGoal.hitSafetyFloor)
        assertEquals(1200, state.previewGoal.calorieGoal)
    }

    @Test
    fun `sets validation error when biometrics are invalid`() {
        viewModel.onAgeChange("5")

        val state = viewModel.uiState.value
        assertNotNull(state.validationError)
        assertFalse(state.canSaveAutoGoal)
    }

    @Test
    fun `saveCalculatedGoal persists auto profile with onboardingCompleted true`() = runTest {
        viewModel.onSexChange(BiologicalSex.MALE)
        viewModel.onAgeChange("28")
        viewModel.onHeightChange("175")
        viewModel.onWeightChange("78")
        viewModel.onActivityLevelChange(ActivityLevel.MODERATE)
        viewModel.onGoalPaceChange(GoalPace.MODERATE_500)

        var completed = false
        viewModel.saveCalculatedGoal { completed = true }
        advanceUntilIdle()

        assertTrue(completed)
        val saved = profileDao.getProfile()
        assertNotNull(saved)
        assertTrue(saved!!.onboardingCompleted)
        assertTrue(saved.useAutoGoal)
        assertEquals(viewModel.uiState.value.previewGoal.calorieGoal, saved.calorieGoal)
        assertEquals(viewModel.uiState.value.previewGoal.proteinGoalG, saved.proteinGoalG)
        assertEquals(viewModel.uiState.value.previewGoal.carbsGoalG, saved.carbsGoalG)
        assertEquals(viewModel.uiState.value.previewGoal.fatGoalG, saved.fatGoalG)
    }

    @Test
    fun `skipOnboarding persists default 2000 kcal goal with onboardingCompleted true`() = runTest {
        var completed = false
        viewModel.skipOnboarding { completed = true }
        advanceUntilIdle()

        assertTrue(completed)
        val saved = profileDao.getProfile()
        assertNotNull(saved)
        assertTrue(saved!!.onboardingCompleted)
        assertEquals(2000, saved.calorieGoal)
        assertEquals(150, saved.proteinGoalG)
        assertEquals(200, saved.carbsGoalG)
        assertEquals(67, saved.fatGoalG)
    }

    class MainDispatcherRule : TestWatcher() {
        private val dispatcher = StandardTestDispatcher()

        override fun starting(description: Description) {
            Dispatchers.setMain(dispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private class InMemoryUserProfileDao : UserProfileDao {
        private val profile = MutableStateFlow<UserProfileEntity?>(null)
        override fun observeProfile(): Flow<UserProfileEntity?> = profile
        override suspend fun getProfile(): UserProfileEntity? = profile.value
        override suspend fun upsert(profile: UserProfileEntity) {
            this.profile.value = profile
        }
    }

    private class InMemoryGoalHistoryDao : GoalHistoryDao {
        private val entries = MutableStateFlow<List<GoalHistoryEntity>>(emptyList())
        override fun observeAll(): Flow<List<GoalHistoryEntity>> = entries
        override suspend fun getAll(): List<GoalHistoryEntity> = entries.value
        override suspend fun upsert(entry: GoalHistoryEntity) {
            entries.value = entries.value.filterNot { it.effectiveDate == entry.effectiveDate } + entry
        }
    }
}
