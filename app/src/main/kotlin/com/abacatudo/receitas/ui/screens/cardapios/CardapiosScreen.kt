package com.abacatudo.receitas.ui.screens.cardapios

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.data.repository.MealPlanPreview
import com.abacatudo.receitas.domain.model.BuiltinMealPlanEntry
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealPlanApplyMode
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.ui.components.ProteinFilterRow
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlin.math.roundToInt

/** Tela de modelos prontos de cardápio diário com prévia e aplicação em 1 toque. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardapiosScreen(
    viewModel: CardapiosViewModel,
    onBack: () -> Unit,
    onOpenAppliedDate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.feedbackMessage, state.errorMessage) {
        val message = state.feedbackMessage ?: state.errorMessage ?: return@LaunchedEffect
        val appliedDate = state.lastAppliedDate
        val actionLabel = if (state.feedbackMessage != null && appliedDate != null) "Ver dia" else null
        val result = snackbarHostState.showSnackbar(
            message = message,
            actionLabel = actionLabel,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed && appliedDate != null) {
            onOpenAppliedDate(appliedDate)
        }
        viewModel.clearMessages()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Cardápios prontos") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Voltar",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TargetDateSelectorCard(
                label = state.targetDateLabel,
                onPreviousDay = viewModel::previousDay,
                onNextDay = viewModel::nextDay,
            )

            ProteinFilterRow(
                selected = state.selectedProteinType,
                onSelect = viewModel::onProteinFilterSelected,
            )

            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (state.filteredPreviews.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Nenhum cardápio encontrado para este filtro.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = state.filteredPreviews,
                        key = { it.plan.id },
                    ) { preview ->
                        MealPlanCard(
                            preview = preview,
                            isExpanded = state.expandedPlanId == preview.plan.id,
                            isApplying = state.isApplying,
                            onToggleExpand = { viewModel.toggleExpanded(preview.plan.id) },
                            onApply = { viewModel.requestApplyPlan(preview.plan) },
                        )
                    }
                }
            }
        }
    }

    state.pendingApplyPlan?.let { plan ->
        ApplyMealPlanConfirmDialog(
            planTitle = plan.title,
            targetDateLabel = state.targetDateLabel,
            existingCount = state.existingEntriesCountOnTargetDate,
            onAppend = { viewModel.confirmApplyPlan(MealPlanApplyMode.APPEND) },
            onReplace = { viewModel.confirmApplyPlan(MealPlanApplyMode.REPLACE) },
            onDismiss = viewModel::dismissApplyDialog,
        )
    }
}

@Composable
private fun TargetDateSelectorCard(
    label: String,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onPreviousDay) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "Dia anterior")
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Aplicar em: $label",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            IconButton(onClick = onNextDay) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = "Próximo dia")
            }
        }
    }
}

@Composable
private fun MealPlanCard(
    preview: MealPlanPreview,
    isExpanded: Boolean,
    isApplying: Boolean,
    onToggleExpand: () -> Unit,
    onApply: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val plan = preview.plan
    val proteinLabel = ProteinType.fromCodeOrNull(plan.primaryProteinType)?.labelPtBr
    val total = preview.totalNutrition

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = plan.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = plan.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (isExpanded) "Recolher refeições" else "Ver refeições",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (proteinLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = proteinLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Text(
                    text = "${total.kcal.roundToInt()} kcal • P ${total.proteinG.roundToInt()}g • C ${total.carbsG.roundToInt()}g • G ${total.fatG.roundToInt()}g",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isExpanded) {
                HorizontalDivider(color = macroColors.cardBorderColor.copy(alpha = 0.65f))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MealType.entries.forEach { mealType ->
                        val mealEntries = preview.entriesByMeal[mealType].orEmpty()
                        if (mealEntries.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = mealType.labelPtBr,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                mealEntries.forEach { entry ->
                                    Text(
                                        text = "• ${formatEntryLine(entry)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                ) {
                    Text(if (isExpanded) "Ocultar itens" else "Ver 4 refeições")
                }
                Button(
                    onClick = onApply,
                    enabled = !isApplying,
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Aplicar no dia")
                }
            }
        }
    }
}

@Composable
private fun ApplyMealPlanConfirmDialog(
    planTitle: String,
    targetDateLabel: String,
    existingCount: Int,
    onAppend: () -> Unit,
    onReplace: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dia já possui registros") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$targetDateLabel já tem $existingCount lançamento(s). Como deseja aplicar \"$planTitle\"?",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = onAppend,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Somar aos itens existentes")
                }
                OutlinedButton(
                    onClick = onReplace,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Substituir todos os itens do dia")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

private fun formatEntryLine(entry: BuiltinMealPlanEntry): String =
    when (entry.entryType) {
        LogEntryType.RECIPE -> {
            val servings = entry.servings ?: 1.0
            val qtyStr = if (servings % 1.0 == 0.0) servings.toInt().toString() else servings.toString()
            "${entry.referenceName} ($qtyStr porção)"
        }
        LogEntryType.FOOD -> {
            val grams = (entry.amountInGrams ?: 100.0).roundToInt()
            val unit = entry.displayUnit
            val qty = entry.displayQuantity
            if (!unit.isNullOrBlank() && qty != null && qty > 0.0) {
                val qtyStr = if (qty % 1.0 == 0.0) qty.toInt().toString() else qty.toString()
                "${entry.referenceName} ($qtyStr $unit / ${grams}g)"
            } else {
                "${entry.referenceName} (${grams}g)"
            }
        }
    }
