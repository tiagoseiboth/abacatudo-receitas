package com.abacatudo.receitas.ui.screens.cardapios

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.data.repository.DiaryRepository
import com.abacatudo.receitas.data.repository.MealPlanPreview
import com.abacatudo.receitas.data.repository.MealPlanRepository
import com.abacatudo.receitas.domain.model.BuiltinMealPlan
import com.abacatudo.receitas.domain.model.MealPlanApplyMode
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.ui.screens.hoje.HojeViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Estado completo da tela de Cardápios Diários Prontos. */
data class CardapiosUiState(
    val isLoading: Boolean = true,
    val targetDate: String = LocalDate.now().toString(),
    val targetDateLabel: String = "",
    val selectedProteinType: ProteinType? = null,
    val allPreviews: List<MealPlanPreview> = emptyList(),
    val filteredPreviews: List<MealPlanPreview> = emptyList(),
    val expandedPlanId: String? = null,
    val pendingApplyPlan: BuiltinMealPlan? = null,
    val existingEntriesCountOnTargetDate: Int = 0,
    val isApplying: Boolean = false,
    val feedbackMessage: String? = null,
    val lastAppliedDate: String? = null,
    val errorMessage: String? = null,
)

/** ViewModel da tela Cardápios: carrega planos diários prontos, calcula prévias e aplica no diário. */
class CardapiosViewModel(
    private val mealPlanRepository: MealPlanRepository,
    private val diaryRepository: DiaryRepository,
    initialDate: String? = null,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private var selectedLocalDate: LocalDate = parseDateOrNull(initialDate) ?: todayProvider()

    private val _uiState = MutableStateFlow(
        CardapiosUiState(
            targetDate = selectedLocalDate.toString(),
            targetDateLabel = HojeViewModel.formatDateHeader(selectedLocalDate, todayProvider()),
        ),
    )
    val uiState: StateFlow<CardapiosUiState> = _uiState.asStateFlow()

    init {
        loadPlans()
    }

    private fun loadPlans() {
        viewModelScope.launch {
            runCatching {
                val plans = mealPlanRepository.getMealPlans()
                plans.map { plan -> mealPlanRepository.buildPlanPreview(plan) }
            }.onSuccess { previews ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        allPreviews = previews,
                        filteredPreviews = filterPreviews(previews, state.selectedProteinType),
                        errorMessage = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Não foi possível carregar os cardápios prontos.",
                    )
                }
            }
        }
    }

    fun onProteinFilterSelected(proteinType: ProteinType?) {
        _uiState.update { state ->
            state.copy(
                selectedProteinType = proteinType,
                filteredPreviews = filterPreviews(state.allPreviews, proteinType),
            )
        }
    }

    fun previousDay() {
        selectedLocalDate = selectedLocalDate.minusDays(1)
        updateTargetDateState()
    }

    fun nextDay() {
        selectedLocalDate = selectedLocalDate.plusDays(1)
        updateTargetDateState()
    }

    fun selectDate(dateString: String) {
        val parsed = parseDateOrNull(dateString) ?: return
        selectedLocalDate = parsed
        updateTargetDateState()
    }

    fun toggleExpanded(planId: String) {
        _uiState.update { state ->
            state.copy(expandedPlanId = if (state.expandedPlanId == planId) null else planId)
        }
    }

    fun requestApplyPlan(plan: BuiltinMealPlan) {
        if (_uiState.value.isApplying) return
        val date = selectedLocalDate.toString()
        viewModelScope.launch {
            val existingCount = diaryRepository.getEntriesForDate(date).size
            if (existingCount > 0) {
                _uiState.update {
                    it.copy(
                        pendingApplyPlan = plan,
                        existingEntriesCountOnTargetDate = existingCount,
                    )
                }
            } else {
                applyPlanInternal(plan = plan, targetDate = date, mode = MealPlanApplyMode.APPEND)
            }
        }
    }

    fun confirmApplyPlan(mode: MealPlanApplyMode) {
        val plan = _uiState.value.pendingApplyPlan ?: return
        if (_uiState.value.isApplying) return
        val date = selectedLocalDate.toString()
        viewModelScope.launch {
            applyPlanInternal(plan = plan, targetDate = date, mode = mode)
        }
    }

    fun dismissApplyDialog() {
        _uiState.update { it.copy(pendingApplyPlan = null, existingEntriesCountOnTargetDate = 0) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    private suspend fun applyPlanInternal(
        plan: BuiltinMealPlan,
        targetDate: String,
        mode: MealPlanApplyMode,
    ) {
        _uiState.update {
            it.copy(
                isApplying = true,
                pendingApplyPlan = null,
                existingEntriesCountOnTargetDate = 0,
                errorMessage = null,
            )
        }
        try {
            val appliedCount = mealPlanRepository.applyMealPlan(
                plan = plan,
                targetDate = targetDate,
                mode = mode,
            )
            _uiState.update {
                it.copy(
                    isApplying = false,
                    lastAppliedDate = targetDate,
                    feedbackMessage = "Cardápio \"${plan.title}\" aplicado ($appliedCount itens)!",
                )
            }
        } catch (err: Throwable) {
            _uiState.update {
                it.copy(
                    isApplying = false,
                    errorMessage = err.message ?: "Erro ao aplicar cardápio.",
                )
            }
        }
    }

    private fun updateTargetDateState() {
        val today = todayProvider()
        _uiState.update {
            it.copy(
                targetDate = selectedLocalDate.toString(),
                targetDateLabel = HojeViewModel.formatDateHeader(selectedLocalDate, today),
            )
        }
    }

    private fun filterPreviews(
        previews: List<MealPlanPreview>,
        proteinType: ProteinType?,
    ): List<MealPlanPreview> {
        if (proteinType == null) return previews
        return previews.filter {
            it.plan.primaryProteinType.equals(proteinType.name, ignoreCase = true)
        }
    }

    private fun parseDateOrNull(raw: String?): LocalDate? =
        raw?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}
