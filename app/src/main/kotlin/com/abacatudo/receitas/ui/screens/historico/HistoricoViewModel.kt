package com.abacatudo.receitas.ui.screens.historico

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.repository.BodyMetricsRepository
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.ProfileRepository
import com.abacatudo.receitas.data.repository.WaterRepository
import com.abacatudo.receitas.data.repository.WorkoutRepository
import com.abacatudo.receitas.domain.calculator.GoalHistoryResolver
import com.abacatudo.receitas.domain.calculator.WaterGoalCalculator
import com.abacatudo.receitas.domain.calculator.WeightRecalcPolicy
import com.abacatudo.receitas.domain.calculator.WorkoutCorrelationCalculator
import com.abacatudo.receitas.domain.model.DailyGoal
import com.abacatudo.receitas.domain.model.WorkoutDietCorrelation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/** Período selecionável para análise histórica no diário. */
enum class HistoryPeriod(val days: Int, val labelPtBr: String) {
    SEVEN_DAYS(7, "7 dias"),
    THIRTY_DAYS(30, "30 dias"),
    NINETY_DAYS(90, "90 dias"),
}

/** Sugestão explícita de recálculo da meta diária após alteração relevante de peso. */
data class WeightRecalcSuggestion(
    val previousWeightKg: Double,
    val newWeightKg: Double,
    val currentGoal: DailyGoal,
    val suggestedGoal: DailyGoal,
)

/** Resumo consolidado de um dia com consumo registrado e meta vigente na data. */
data class HistoricoDayUiModel(
    val date: String,
    val shortDateLabel: String,
    val displayLabel: String,
    val consumedKcal: Int,
    val consumedProteinG: Int,
    val consumedCarbsG: Int,
    val consumedFatG: Int,
    val waterConsumedMl: Int = 0,
    val goal: DailyGoal,
    val entryCount: Int,
    val hasEntries: Boolean,
    val isOverGoal: Boolean,
)

/** Estado completo da tela de Histórico. */
data class HistoricoUiState(
    val isLoading: Boolean = true,
    val selectedPeriod: HistoryPeriod = HistoryPeriod.SEVEN_DAYS,
    val loggedDaysCount: Int = 0,
    val averageKcal: Int = 0,
    val averageProteinG: Int = 0,
    val averageCarbsG: Int = 0,
    val averageFatG: Int = 0,
    val averageGoalKcal: Int = 2000,
    val waterGoalMl: Int = 2000,
    val waterLoggedDaysCount: Int = 0,
    val averageWaterMl: Int = 0,
    val waterGoalMetDaysCount: Int = 0,
    val daysForChart: List<HistoricoDayUiModel> = emptyList(),
    val daysForList: List<HistoricoDayUiModel> = emptyList(),
    val latestBodyMetric: BodyMetricEntity? = null,
    val bodyMetricsForChart: List<BodyMetricEntity> = emptyList(),
    val bodyMetricsForList: List<BodyMetricEntity> = emptyList(),
    val weightDeltaKg: Double? = null,
    val bodyFatDeltaPercent: Double? = null,
    val recalcSuggestion: WeightRecalcSuggestion? = null,
    val workoutCorrelation: WorkoutDietCorrelation? = null,
    val todayDate: String = LocalDate.now().toString(),
    val feedbackMessage: String? = null,
    val validationError: String? = null,
)

/** ViewModel da tela Histórico: médias por período, hidratação, peso e comparação com meta histórica. */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoricoViewModel(
    private val diaryRepository: DiaryRepository,
    private val profileRepository: ProfileRepository,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val waterRepository: WaterRepository? = null,
    private val bodyMetricsRepository: BodyMetricsRepository? = null,
    private val workoutRepository: WorkoutRepository? = null,
) : ViewModel() {

    private val _selectedPeriod = MutableStateFlow(HistoryPeriod.SEVEN_DAYS)
    private val _uiState = MutableStateFlow(HistoricoUiState())
    val uiState: StateFlow<HistoricoUiState> = _uiState.asStateFlow()

    init {
        observeHistory()
    }

    private fun observeHistory() {
        val entriesFlow = _selectedPeriod.flatMapLatest { period ->
            val today = todayProvider()
            val start = today.minusDays((period.days - 1).toLong())
            diaryRepository.observeEntriesForDateRange(
                startDate = start.toString(),
                endDate = today.toString(),
            )
        }
        val waterRangeFlow = _selectedPeriod.flatMapLatest { period ->
            if (waterRepository == null) {
                flowOf(emptyMap())
            } else {
                val today = todayProvider()
                val start = today.minusDays((period.days - 1).toLong())
                waterRepository.observeDailyTotalsForRange(
                    startDate = start.toString(),
                    endDate = today.toString(),
                )
            }
        }
        val bodyRangeFlow = _selectedPeriod.flatMapLatest { period ->
            if (bodyMetricsRepository == null) {
                flowOf(emptyList())
            } else {
                val today = todayProvider()
                val start = today.minusDays((period.days - 1).toLong())
                bodyMetricsRepository.observeRange(
                    startDate = start.toString(),
                    endDate = today.toString(),
                )
            }
        }
        val allBodyFlow = bodyMetricsRepository?.observeAllDesc() ?: flowOf(emptyList())

        val diaryAndWaterFlow = combine(
            _selectedPeriod,
            entriesFlow,
            waterRangeFlow,
        ) { period, entries, waterByDate ->
            Triple(period, entries, waterByDate)
        }

        val profileAndBodyFlow = combine(
            profileRepository.observeProfile(),
            profileRepository.observeGoalHistory(),
            bodyRangeFlow,
            allBodyFlow,
        ) { profile, goalHistory, bodyRange, allBody ->
            ProfileAndBodySnapshot(profile, goalHistory, bodyRange, allBody)
        }
        val workoutAgendaFlow = workoutRepository?.observePersonalAgenda() ?: flowOf(null)

        viewModelScope.launch {
            combine(diaryAndWaterFlow, profileAndBodyFlow, workoutAgendaFlow) { (period, entries, waterByDate), pb, workoutAgenda ->
                val profile = pb.profile
                val goalHistory = pb.goalHistory
                val today = todayProvider()
                val start = today.minusDays((period.days - 1).toLong())
                val entriesByDate = entries.groupBy { it.date }
                val fallbackGoal = profile?.let {
                    DailyGoal(
                        calorieGoal = it.calorieGoal,
                        proteinGoalG = it.proteinGoalG,
                        carbsGoalG = it.carbsGoalG,
                        fatGoalG = it.fatGoalG,
                    )
                } ?: DEFAULT_GOAL
                val waterGoalMl = profile?.let {
                    it.waterGoalMl ?: WaterGoalCalculator.calculateDailyGoalMl(it.weightKg)
                } ?: 2000

                val chronologicalDays = (0 until period.days).map { offset ->
                    val date = start.plusDays(offset.toLong())
                    val dateStr = date.toString()
                    val dayEntries = entriesByDate[dateStr].orEmpty()
                    val dayGoal = GoalHistoryResolver.resolveGoalForDate(
                        date = dateStr,
                        history = goalHistory,
                        fallbackCurrent = fallbackGoal,
                    )
                    val consumedKcal = dayEntries.sumOf { it.kcalConsumed }.roundToInt()
                    val shortDate = "%02d/%02d".format(date.dayOfMonth, date.monthValue)
                    val suffix = when (date) {
                        today -> "Hoje"
                        today.minusDays(1) -> "Ontem"
                        else -> DAY_ABBR[date.dayOfWeek.value - 1]
                    }

                    HistoricoDayUiModel(
                        date = dateStr,
                        shortDateLabel = shortDate,
                        displayLabel = "$shortDate ($suffix)",
                        consumedKcal = consumedKcal,
                        consumedProteinG = dayEntries.sumOf { it.proteinConsumedG }.roundToInt(),
                        consumedCarbsG = dayEntries.sumOf { it.carbsConsumedG }.roundToInt(),
                        consumedFatG = dayEntries.sumOf { it.fatConsumedG }.roundToInt(),
                        waterConsumedMl = waterByDate[dateStr] ?: 0,
                        goal = dayGoal,
                        entryCount = dayEntries.size,
                        hasEntries = dayEntries.isNotEmpty(),
                        isOverGoal = dayGoal.calorieGoal > 0 && consumedKcal > dayGoal.calorieGoal,
                    )
                }

                val activeDays = chronologicalDays.filter { it.hasEntries }
                val activeCount = activeDays.size
                val avgKcal: Int
                val avgProt: Int
                val avgCarbs: Int
                val avgFat: Int
                if (activeCount > 0) {
                    val activeDateSet = activeDays.map { it.date }.toSet()
                    val activeEntries = entries.filter { it.date in activeDateSet }
                    avgKcal = (activeEntries.sumOf { it.kcalConsumed } / activeCount).roundToInt()
                    avgProt = (activeEntries.sumOf { it.proteinConsumedG } / activeCount).roundToInt()
                    avgCarbs = (activeEntries.sumOf { it.carbsConsumedG } / activeCount).roundToInt()
                    avgFat = (activeEntries.sumOf { it.fatConsumedG } / activeCount).roundToInt()
                } else {
                    avgKcal = 0
                    avgProt = 0
                    avgCarbs = 0
                    avgFat = 0
                }
                val avgGoalKcal = chronologicalDays
                    .map { it.goal.calorieGoal }
                    .average()
                    .roundToInt()

                val waterDays = chronologicalDays.filter { it.waterConsumedMl > 0 }
                val avgWaterMl = if (waterDays.isNotEmpty()) {
                    (waterDays.sumOf { it.waterConsumedMl }.toDouble() / waterDays.size).roundToInt()
                } else {
                    0
                }
                val waterMetDays = chronologicalDays.count { it.waterConsumedMl >= waterGoalMl }

                val chartBody = pb.bodyRange.sortedBy { it.date }
                val listBody = chartBody.asReversed()
                val weightDelta = if (chartBody.size >= 2) {
                    chartBody.last().weightKg - chartBody.first().weightKg
                } else {
                    null
                }
                val fatMetrics = chartBody.mapNotNull { it.bodyFatPercent }
                val fatDelta = if (fatMetrics.size >= 2) {
                    fatMetrics.last() - fatMetrics.first()
                } else {
                    null
                }
                val workoutCorrelation = workoutAgenda?.let { agenda ->
                    val goalSnapshots = goalHistory.map {
                        com.abacatudo.receitas.data.local.entity.GoalHistoryEntity(
                            effectiveDate = it.effectiveDate,
                            calorieGoal = it.goal.calorieGoal,
                            proteinGoalG = it.goal.proteinGoalG,
                            carbsGoalG = it.goal.carbsGoalG,
                            fatGoalG = it.goal.fatGoalG,
                        )
                    }
                    WorkoutCorrelationCalculator.calculate(
                        startDate = start,
                        endDate = today,
                        mealEntries = entries,
                        waterTotalsByDate = waterByDate,
                        goalHistory = goalSnapshots,
                        fallbackGoal = fallbackGoal,
                        checkinDates = agenda.checkins.map { it.workoutDate }.toSet(),
                        weeklyGoal = agenda.schedule.weeklyGoal,
                        bodyMetrics = pb.allBody,
                    )
                }

                HistoricoUiState(
                    isLoading = false,
                    selectedPeriod = period,
                    loggedDaysCount = activeCount,
                    averageKcal = avgKcal,
                    averageProteinG = avgProt,
                    averageCarbsG = avgCarbs,
                    averageFatG = avgFat,
                    averageGoalKcal = avgGoalKcal,
                    waterGoalMl = waterGoalMl,
                    waterLoggedDaysCount = waterDays.size,
                    averageWaterMl = avgWaterMl,
                    waterGoalMetDaysCount = waterMetDays,
                    daysForChart = chronologicalDays,
                    daysForList = chronologicalDays.asReversed(),
                    latestBodyMetric = pb.allBody.firstOrNull(),
                    bodyMetricsForChart = chartBody,
                    bodyMetricsForList = listBody,
                    weightDeltaKg = weightDelta,
                    bodyFatDeltaPercent = fatDelta,
                    workoutCorrelation = workoutCorrelation,
                    todayDate = today.toString(),
                )
            }.collectLatest { nextState ->
                _uiState.update { prev ->
                    nextState.copy(
                        recalcSuggestion = prev.recalcSuggestion,
                        feedbackMessage = prev.feedbackMessage,
                        validationError = prev.validationError,
                    )
                }
            }
        }
    }

    fun selectPeriod(period: HistoryPeriod) {
        _selectedPeriod.update { period }
    }

    fun recordBodyMetric(
        date: String,
        weightKg: Double,
        bodyFatPercent: Double? = null,
    ): Boolean {
        val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()
        if (parsedDate == null) {
            _uiState.update { it.copy(validationError = "Data inválida para medição.") }
            return false
        }
        if (!weightKg.isFinite() || weightKg !in 20.0..400.0) {
            _uiState.update { it.copy(validationError = "Informe um peso válido entre 20 e 400 kg.") }
            return false
        }
        if (bodyFatPercent != null && (!bodyFatPercent.isFinite() || bodyFatPercent !in 1.0..75.0)) {
            _uiState.update { it.copy(validationError = "Informe uma taxa de gordura entre 1% e 75%.") }
            return false
        }
        val repo = bodyMetricsRepository ?: return false
        _uiState.update { it.copy(validationError = null) }

        viewModelScope.launch {
            val result = repo.recordMetric(
                date = parsedDate.toString(),
                weightKg = weightKg,
                bodyFatPercent = bodyFatPercent,
            )
            val profile = profileRepository.getProfile()
            val suggestion = if (
                result.updatedProfileWeight &&
                profile != null &&
                WeightRecalcPolicy.shouldSuggestRecalculation(
                    previousWeightKg = result.previousProfileWeightKg,
                    newWeightKg = weightKg,
                    useAutoGoal = profile.useAutoGoal,
                )
            ) {
                val suggestedGoal = profileRepository.calculateAutoGoal(
                    sex = profile.sex,
                    age = profile.age,
                    heightCm = profile.heightCm,
                    weightKg = weightKg,
                    activityLevel = profile.activityLevel,
                    goalPace = profile.goalPace,
                )
                WeightRecalcSuggestion(
                    previousWeightKg = result.previousProfileWeightKg!!,
                    newWeightKg = weightKg,
                    currentGoal = DailyGoal(
                        calorieGoal = profile.calorieGoal,
                        proteinGoalG = profile.proteinGoalG,
                        carbsGoalG = profile.carbsGoalG,
                        fatGoalG = profile.fatGoalG,
                    ),
                    suggestedGoal = suggestedGoal,
                )
            } else {
                null
            }
            _uiState.update { prev ->
                prev.copy(
                    recalcSuggestion = suggestion ?: prev.recalcSuggestion,
                    feedbackMessage = "Medição registrada.",
                )
            }
        }
        return true
    }

    fun confirmGoalRecalculation() {
        val suggestion = _uiState.value.recalcSuggestion ?: return
        viewModelScope.launch {
            val profile = profileRepository.getProfile() ?: return@launch
            profileRepository.saveProfile(
                profile = profile.copy(
                    weightKg = suggestion.newWeightKg,
                    calorieGoal = suggestion.suggestedGoal.calorieGoal,
                    proteinGoalG = suggestion.suggestedGoal.proteinGoalG,
                    carbsGoalG = suggestion.suggestedGoal.carbsGoalG,
                    fatGoalG = suggestion.suggestedGoal.fatGoalG,
                ),
                effectiveDate = todayProvider().toString(),
            )
            _uiState.update {
                it.copy(
                    recalcSuggestion = null,
                    feedbackMessage = "Meta atualizada para ${suggestion.suggestedGoal.calorieGoal} kcal a partir de hoje.",
                )
            }
        }
    }

    fun dismissGoalRecalculation() {
        _uiState.update { it.copy(recalcSuggestion = null) }
    }

    fun deleteBodyMetric(date: String) {
        val repo = bodyMetricsRepository ?: return
        viewModelScope.launch {
            repo.deleteMetric(date)
            _uiState.update { it.copy(feedbackMessage = "Medição removida.") }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, validationError = null) }
    }

    private data class ProfileAndBodySnapshot(
        val profile: com.abacatudo.receitas.data.local.entity.UserProfileEntity?,
        val goalHistory: List<com.abacatudo.receitas.domain.calculator.GoalHistorySnapshot>,
        val bodyRange: List<BodyMetricEntity>,
        val allBody: List<BodyMetricEntity>,
    )

    private companion object {
        val DEFAULT_GOAL = DailyGoal(2000, 150, 200, 67)
        val DAY_ABBR = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
    }
}
