package com.abacatudo.receitas.ui.screens.treino

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.repository.PersonalWorkoutAgendaData
import com.abacatudo.receitas.data.repository.WorkoutRepository
import com.abacatudo.receitas.domain.calculator.WorkoutStreakCalculator
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.WorkoutCalendarDayState
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Célula diária do calendário visual da Agenda de Treinos. */
data class AgendaCalendarDayCell(
    val date: LocalDate,
    val isCurrentMonth: Boolean,
    val isToday: Boolean,
    val isFuture: Boolean,
    val state: WorkoutCalendarDayState,
    val checkins: List<WorkoutCheckin>,
)

/** Estado completo da tela de Agenda de Treinos e Check-in por Foto. */
data class AgendaTreinoUiState(
    val isLoading: Boolean = true,
    val isAuthenticated: Boolean = false,
    val displayedMonth: YearMonth = YearMonth.now(),
    val selectedDate: String = LocalDate.now().toString(),
    val todayDate: String = LocalDate.now().toString(),
    val schedule: WorkoutSchedule = WorkoutSchedule(userId = WorkoutRepository.LOCAL_USER_ID),
    val overrides: Map<String, WorkoutOverrideStatus> = emptyMap(),
    val calendarCells: List<AgendaCalendarDayCell> = emptyList(),
    val selectedDateState: WorkoutCalendarDayState = WorkoutCalendarDayState.FREE,
    val selectedDateCheckins: List<WorkoutCheckin> = emptyList(),
    val weeklyCompleted: Int = 0,
    val weeklyGoal: Int = 3,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val availableGroups: List<GroupSummary> = emptyList(),
    val pendingSyncCount: Int = 0,
    val photoRevision: Int = 0,
    val isWorking: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
)

/** ViewModel da Agenda de Treinos: calendário mensal visual, check-in por foto, descanso e lembretes. */
class AgendaTreinoViewModel(
    private val workoutRepository: WorkoutRepository,
    initialDate: String? = null,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private val parsedInitialDate = initialDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: todayProvider()
    private val displayedMonthFlow = MutableStateFlow(YearMonth.from(parsedInitialDate))
    private val selectedDateFlow = MutableStateFlow(parsedInitialDate.toString())

    private val _uiState = MutableStateFlow(
        AgendaTreinoUiState(
            displayedMonth = YearMonth.from(parsedInitialDate),
            selectedDate = parsedInitialDate.toString(),
            todayDate = todayProvider().toString(),
        ),
    )
    val uiState: StateFlow<AgendaTreinoUiState> = _uiState.asStateFlow()

    init {
        observeAgenda()
    }

    private fun observeAgenda() {
        viewModelScope.launch {
            combine(
                workoutRepository.observePersonalAgenda(),
                displayedMonthFlow,
                selectedDateFlow,
                workoutRepository.photoVersionFlow,
            ) { agenda: PersonalWorkoutAgendaData, month, selectedDate, photoRev ->
                Quad(agenda, month, selectedDate, photoRev)
            }.collectLatest { (agenda, month, selectedDate, photoRev) ->
                val today = todayProvider()
                val checkinDates = agenda.checkins.map { it.workoutDate }.toSet()
                val checkinsByDate = agenda.checkins.groupBy { it.workoutDate }
                val cells = buildMonthGridCells(
                    month = month,
                    today = today,
                    checkinDates = checkinDates,
                    checkinsByDate = checkinsByDate,
                    schedule = agenda.schedule,
                    overrides = agenda.overrides,
                )

                val parsedSelected = runCatching { LocalDate.parse(selectedDate) }.getOrNull() ?: today
                val selectedState = WorkoutStreakCalculator.resolveDayState(
                    date = parsedSelected,
                    checkinDates = checkinDates,
                    schedule = agenda.schedule,
                    overrides = agenda.overrides,
                    today = today,
                )
                val (weeklyDone, weeklyGoal) = WorkoutStreakCalculator.computeWeeklyProgress(
                    checkinDates = checkinDates,
                    weeklyGoal = agenda.schedule.weeklyGoal,
                    referenceDate = today,
                )

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        isAuthenticated = agenda.isAuthenticated,
                        displayedMonth = month,
                        selectedDate = selectedDate,
                        todayDate = today.toString(),
                        schedule = agenda.schedule,
                        overrides = agenda.overrides,
                        calendarCells = cells,
                        selectedDateState = selectedState,
                        selectedDateCheckins = checkinsByDate[selectedDate].orEmpty(),
                        weeklyCompleted = weeklyDone,
                        weeklyGoal = weeklyGoal,
                        currentStreak = WorkoutStreakCalculator.computeCurrentStreak(
                            checkinDates = checkinDates,
                            schedule = agenda.schedule,
                            overrides = agenda.overrides,
                            today = today,
                        ),
                        longestStreak = WorkoutStreakCalculator.computeLongestStreak(
                            checkinDates = checkinDates,
                            schedule = agenda.schedule,
                            overrides = agenda.overrides,
                            today = today,
                        ),
                        availableGroups = agenda.availableGroups,
                        pendingSyncCount = agenda.pendingSyncCount,
                        photoRevision = photoRev,
                    )
                }
            }
        }
    }

    fun previousMonth() {
        displayedMonthFlow.value = displayedMonthFlow.value.minusMonths(1)
    }

    fun nextMonth() {
        displayedMonthFlow.value = displayedMonthFlow.value.plusMonths(1)
    }

    fun selectDate(date: LocalDate) {
        selectedDateFlow.value = date.toString()
        if (YearMonth.from(date) != displayedMonthFlow.value) {
            displayedMonthFlow.value = YearMonth.from(date)
        }
    }

    fun saveScheduleSettings(
        plannedWeekdays: Set<Int>,
        weeklyGoal: Int,
        reminderEnabled: Boolean,
        reminderTime: String,
        shareScheduleWithGroups: Boolean,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            when (
                val res = workoutRepository.saveSchedule(
                    plannedWeekdays = plannedWeekdays,
                    weeklyGoal = weeklyGoal,
                    reminderEnabled = reminderEnabled,
                    reminderTime = reminderTime,
                    shareScheduleWithGroups = shareScheduleWithGroups,
                )
            ) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Agenda de treinos atualizada!")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun setDateOverride(date: String, status: WorkoutOverrideStatus?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            when (val res = workoutRepository.setDateOverride(date, status)) {
                is RemoteResult.Success -> {
                    val msg = when (status) {
                        WorkoutOverrideStatus.REST -> "Dia marcado como descanso (escudo de sequência ativado)."
                        WorkoutOverrideStatus.PLANNED -> "Treino extra agendado para esta data."
                        WorkoutOverrideStatus.SKIPPED -> "Data marcada como pulada."
                        null -> "Marcação manual removida."
                    }
                    _uiState.update { it.copy(isWorking = false, feedbackMessage = msg) }
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun createCheckinWithPhoto(
        workoutDate: String,
        category: WorkoutCategory,
        durationMin: Int?,
        caption: String,
        jpegBytes: ByteArray,
        photoSource: WorkoutPhotoSource,
        exifTakenAtIso: String?,
        groupIds: List<String>,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            when (
                val res = workoutRepository.createCheckinWithPhoto(
                    workoutDate = workoutDate,
                    category = category,
                    durationMin = durationMin,
                    caption = caption,
                    jpegBytes = jpegBytes,
                    photoSource = photoSource,
                    exifTakenAtIso = exifTakenAtIso,
                    groupIds = groupIds,
                )
            ) {
                is RemoteResult.Success -> _uiState.update {
                    val info = if (groupIds.isEmpty()) {
                        "Treino registrado na sua Agenda!"
                    } else {
                        "Treino registrado e compartilhado com ${groupIds.size} grupo(s)!"
                    }
                    it.copy(isWorking = false, feedbackMessage = info)
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun updateCheckinGroups(checkinId: String, groupIds: List<String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            when (val res = workoutRepository.updateCheckinGroups(checkinId, groupIds)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Grupos do check-in atualizados!")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun deleteCheckin(checkinId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            when (val res = workoutRepository.deleteCheckin(checkinId)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Check-in removido.")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun syncPendingNow() {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            val flushRes = workoutRepository.flushPendingQueue()
            val snapRes = if (flushRes is RemoteResult.Success) workoutRepository.refreshRemoteSnapshot() else flushRes
            when (snapRes) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Agenda sincronizada com sucesso!")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = snapRes.messagePtBr)
                }
            }
        }
    }

    suspend fun ensureCheckinPhotoCached(checkin: WorkoutCheckin): File? =
        workoutRepository.ensureCheckinPhotoCached(checkin)

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    private fun buildMonthGridCells(
        month: YearMonth,
        today: LocalDate,
        checkinDates: Set<String>,
        checkinsByDate: Map<String, List<WorkoutCheckin>>,
        schedule: WorkoutSchedule,
        overrides: Map<String, WorkoutOverrideStatus>,
    ): List<AgendaCalendarDayCell> {
        val firstOfMonth = month.atDay(1)
        val leadingEmpty = firstOfMonth.dayOfWeek.value - 1 // Seg=0 .. Dom=6
        val gridStart = firstOfMonth.minusDays(leadingEmpty.toLong())
        val daysInMonth = month.lengthOfMonth()
        val totalCells = if (leadingEmpty + daysInMonth > 35) 42 else 35

        return (0 until totalCells).map { idx ->
            val date = gridStart.plusDays(idx.toLong())
            val dateStr = date.toString()
            AgendaCalendarDayCell(
                date = date,
                isCurrentMonth = date.month == month.month && date.year == month.year,
                isToday = date == today,
                isFuture = date.isAfter(today),
                state = WorkoutStreakCalculator.resolveDayState(
                    date = date,
                    checkinDates = checkinDates,
                    schedule = schedule,
                    overrides = overrides,
                    today = today,
                ),
                checkins = checkinsByDate[dateStr].orEmpty(),
            )
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
