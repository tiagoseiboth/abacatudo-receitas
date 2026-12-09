package com.abacatudo.receitas.ui.screens.historico

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.ui.components.BodyMetricsSection
import com.abacatudo.receitas.ui.components.WorkoutCorrelationCard
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.text.NumberFormat
import java.util.Locale

/** Tela de Histórico: médias calóricas e hídricas, peso/% gordura e lista de dias. */
@Composable
fun HistoricoScreen(
    viewModel: HistoricoViewModel,
    onDayClick: (String) -> Unit,
    onOpenWorkoutAgenda: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.feedbackMessage, state.validationError) {
        val msg = state.feedbackMessage ?: state.validationError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "title_and_toggle") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Histórico",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HistoryPeriod.entries.forEach { period ->
                            PeriodToggleChip(
                                label = period.labelPtBr,
                                selected = state.selectedPeriod == period,
                                onClick = { viewModel.selectPeriod(period) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            state.recalcSuggestion?.let { suggestion ->
                item(key = "recalc_banner") {
                    WeightRecalcSuggestionCard(
                        suggestion = suggestion,
                        onConfirm = viewModel::confirmGoalRecalculation,
                        onDismiss = viewModel::dismissGoalRecalculation,
                    )
                }
            }

            item(key = "averages_card") {
                DailyAveragesCard(state = state)
            }

            item(key = "bar_chart_card") {
                HistoryBarChartCard(
                    days = state.daysForChart,
                    period = state.selectedPeriod,
                )
            }

            item(key = "body_metrics_section") {
                BodyMetricsSection(
                    periodLabel = state.selectedPeriod.labelPtBr,
                    latestMetric = state.latestBodyMetric,
                    chartMetrics = state.bodyMetricsForChart,
                    listMetrics = state.bodyMetricsForList,
                    weightDeltaKg = state.weightDeltaKg,
                    bodyFatDeltaPercent = state.bodyFatDeltaPercent,
                    defaultDate = state.todayDate,
                    onRecordMetric = { date, weight, fat ->
                        viewModel.recordBodyMetric(date, weight, fat)
                    },
                    onDeleteMetric = viewModel::deleteBodyMetric,
                )
            }

            state.workoutCorrelation?.let { correlation ->
                item(key = "workout_correlation_card") {
                    WorkoutCorrelationCard(
                        correlation = correlation,
                        periodLabel = state.selectedPeriod.labelPtBr,
                        onOpenAgendaClick = onOpenWorkoutAgenda,
                    )
                }
            }

            item(key = "days_header") {
                Text(
                    text = "Dias do período",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            items(
                items = state.daysForList,
                key = { it.date },
            ) { day ->
                HistoryDayRowCard(
                    day = day,
                    onClick = { onDayClick(day.date) },
                )
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun PeriodToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else macroColors.cardBorderColor,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
        )
    }
}

@Composable
private fun DailyAveragesCard(state: HistoricoUiState) {
    val macroColors = LocalAbacatudoColors.current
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Médias diárias (${state.selectedPeriod.labelPtBr})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Text(
                text = if (state.loggedDaysCount > 0) {
                    "Baseado em ${state.loggedDaysCount} de ${state.selectedPeriod.days} dias com registros"
                } else {
                    "Nenhum lançamento encontrado nos últimos ${state.selectedPeriod.days} dias."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "${formatPtBrInt(state.averageKcal)} kcal",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "média por dia registrado",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = "Meta média: ${formatPtBrInt(state.averageGoalKcal)} kcal",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AverageMacroBadge(
                    label = "Prot",
                    grams = state.averageProteinG,
                    accentColor = macroColors.proteinColor,
                    modifier = Modifier.weight(1f),
                )
                AverageMacroBadge(
                    label = "Carb",
                    grams = state.averageCarbsG,
                    accentColor = macroColors.carbsColor,
                    modifier = Modifier.weight(1f),
                )
                AverageMacroBadge(
                    label = "Gord",
                    grams = state.averageFatG,
                    accentColor = macroColors.fatColor,
                    modifier = Modifier.weight(1f),
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = macroColors.waterColor.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, macroColors.waterColor.copy(alpha = 0.28f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WaterDrop,
                            contentDescription = null,
                            tint = macroColors.waterColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = "Hidratação média",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${state.waterGoalMetDaysCount} de ${state.selectedPeriod.days} dias na meta (${formatPtBrInt(state.waterGoalMl)} ml)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = "${formatPtBrInt(state.averageWaterMl)} ml",
                        style = MaterialTheme.typography.titleMedium,
                        color = macroColors.waterColor,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeightRecalcSuggestionCard(
    suggestion: WeightRecalcSuggestion,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Recalcular meta diária?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold,
                )
            }
            val prevFormatted = String.format(Locale.forLanguageTag("pt-BR"), "%.1f", suggestion.previousWeightKg)
            val newFormatted = String.format(Locale.forLanguageTag("pt-BR"), "%.1f", suggestion.newWeightKg)
            Text(
                text = "Seu peso passou de $prevFormatted kg para $newFormatted kg. Deseja atualizar sua meta de ${formatPtBrInt(suggestion.currentGoal.calorieGoal)} kcal para ${formatPtBrInt(suggestion.suggestedGoal.calorieGoal)} kcal (P ${suggestion.suggestedGoal.proteinGoalG}g • C ${suggestion.suggestedGoal.carbsGoalG}g • G ${suggestion.suggestedGoal.fatGoalG}g)? As metas de dias anteriores serão preservadas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                ) {
                    Text("Agora não")
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1.3f),
                ) {
                    Text("Recalcular hoje")
                }
            }
        }
    }
}

@Composable
private fun AverageMacroBadge(
    label: String,
    grams: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accentColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${grams}g",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun HistoryBarChartCard(
    days: List<HistoricoDayUiModel>,
    period: HistoryPeriod,
) {
    val macroColors = LocalAbacatudoColors.current
    val withinGoalColor = MaterialTheme.colorScheme.primary
    val overGoalColor = macroColors.fatColor
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val goalLineColor = macroColors.pitAccentColor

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Consumo vs meta do dia",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )

            if (days.isNotEmpty()) {
                val maxValue = days.maxOf { maxOf(it.consumedKcal, it.goal.calorieGoal) }
                    .coerceAtLeast(500) * 1.12f

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp),
                ) {
                    val count = days.size
                    val totalWidth = size.width
                    val chartHeight = size.height
                    val slotWidth = totalWidth / count.toFloat()
                    val barWidth = when {
                        count <= 7 -> (slotWidth * 0.56f).coerceIn(8.dp.toPx(), 28.dp.toPx())
                        count <= 31 -> (slotWidth * 0.66f).coerceIn(4.dp.toPx(), 16.dp.toPx())
                        else -> (slotWidth * 0.72f).coerceIn(2.dp.toPx(), 6.dp.toPx())
                    }
                    val corner = CornerRadius(
                        if (count > 45) 2.dp.toPx() else 5.dp.toPx(),
                        if (count > 45) 2.dp.toPx() else 5.dp.toPx(),
                    )

                    val goalPoints = ArrayList<Offset>(count)

                    days.forEachIndexed { index, day ->
                        val centerX = slotWidth * index + slotWidth / 2f
                        val barLeft = centerX - barWidth / 2f

                        val goalFraction = (day.goal.calorieGoal / maxValue).coerceIn(0f, 1f)
                        val goalY = chartHeight * (1f - goalFraction)
                        goalPoints.add(Offset(centerX, goalY))

                        // Subtle background track up to the day's goal height
                        drawRoundRect(
                            color = trackColor.copy(alpha = 0.65f),
                            topLeft = Offset(barLeft, goalY),
                            size = Size(barWidth, (chartHeight - goalY).coerceAtLeast(2f)),
                            cornerRadius = corner,
                        )

                        if (day.consumedKcal > 0) {
                            val consumedFraction = (day.consumedKcal / maxValue).coerceIn(0f, 1f)
                            val barHeight = (chartHeight * consumedFraction).coerceAtLeast(4.dp.toPx())
                            val barTop = chartHeight - barHeight
                            drawRoundRect(
                                color = if (day.isOverGoal) overGoalColor else withinGoalColor,
                                topLeft = Offset(barLeft, barTop),
                                size = Size(barWidth, barHeight),
                                cornerRadius = corner,
                            )
                        }

                        // Historical goal tick per bar
                        val tickHalf = (barWidth / 2f + 2.dp.toPx()).coerceAtMost(slotWidth / 2f)
                        drawLine(
                            color = goalLineColor,
                            start = Offset(centerX - tickHalf, goalY),
                            end = Offset(centerX + tickHalf, goalY),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    if (goalPoints.size > 1) {
                        val goalPath = Path().apply {
                            moveTo(goalPoints.first().x, goalPoints.first().y)
                            for (i in 1 until goalPoints.size) {
                                lineTo(goalPoints[i].x, goalPoints[i].y)
                            }
                        }
                        drawPath(
                            path = goalPath,
                            color = goalLineColor.copy(alpha = 0.7f),
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }

                // X-axis date labels
                val labelIndices = when (period) {
                    HistoryPeriod.SEVEN_DAYS -> days.indices.toList()
                    HistoryPeriod.THIRTY_DAYS -> listOf(0, 6, 12, 18, 24, days.lastIndex)
                        .filter { it in days.indices }
                        .distinct()
                    HistoryPeriod.NINETY_DAYS -> listOf(0, 22, 44, 67, days.lastIndex)
                        .filter { it in days.indices }
                        .distinct()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    labelIndices.forEach { idx ->
                        Text(
                            text = days[idx].shortDateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = if (period == HistoryPeriod.SEVEN_DAYS) {
                                Modifier.weight(1f)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChartLegendItem(color = withinGoalColor, label = "Dentro da meta")
                ChartLegendItem(color = overGoalColor, label = "Acima da meta")
                ChartLegendItem(color = goalLineColor, label = "Meta do dia", isLine = true)
            }
        }
    }
}

@Composable
private fun ChartLegendItem(
    color: Color,
    label: String,
    isLine: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (isLine) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryDayRowCard(
    day: HistoricoDayUiModel,
    onClick: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${day.displayLabel} • ${formatPtBrInt(day.consumedKcal)} / ${formatPtBrInt(day.goal.calorieGoal)} kcal",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = if (day.hasEntries) {
                        "Prot ${day.consumedProteinG}g • Carb ${day.consumedCarbsG}g • Gord ${day.consumedFatG}g"
                    } else {
                        "Sem registros • toque para lançar"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val badgeBg = when {
                    !day.hasEntries -> MaterialTheme.colorScheme.surfaceVariant
                    day.isOverGoal -> macroColors.fatColor.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.primaryContainer
                }
                val badgeText = when {
                    !day.hasEntries -> "Vazio"
                    day.isOverGoal -> "Acima"
                    else -> "Na meta"
                }
                val badgeTextColor = when {
                    !day.hasEntries -> MaterialTheme.colorScheme.onSurfaceVariant
                    day.isOverGoal -> macroColors.fatColor
                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeBg,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeTextColor,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Abrir dia ${day.displayLabel}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private fun formatPtBrInt(value: Int): String =
    NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR")).format(value)
