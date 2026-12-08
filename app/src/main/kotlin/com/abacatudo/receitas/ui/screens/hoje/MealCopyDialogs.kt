package com.abacatudo.receitas.ui.screens.hoje

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.data.local.dao.MealTemplateWithItems
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.time.LocalDate
import kotlin.math.roundToInt

/** Diálogo para copiar uma refeição de qualquer data anterior para a refeição atual. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CopyMealFromDateDialog(
    targetDate: String,
    targetMealType: MealType,
    todayDate: String,
    previewEntries: List<MealLogEntryEntity>,
    onLoadPreview: (sourceDate: String, sourceMealType: MealType) -> Unit,
    onConfirmCopy: (sourceDate: String, sourceMealType: MealType) -> Unit,
    onDismiss: () -> Unit,
) {
    val parsedTarget = remember(targetDate) {
        runCatching { LocalDate.parse(targetDate) }.getOrElse { LocalDate.now() }
    }
    val parsedToday = remember(todayDate) {
        runCatching { LocalDate.parse(todayDate) }.getOrElse { LocalDate.now() }
    }
    var selectedSourceDate by remember(targetDate) { mutableStateOf(parsedTarget.minusDays(1)) }
    var selectedSourceMeal by remember(targetMealType) { mutableStateOf(targetMealType) }

    LaunchedEffect(selectedSourceDate, selectedSourceMeal) {
        onLoadPreview(selectedSourceDate.toString(), selectedSourceMeal)
    }

    val isSameSlot = selectedSourceDate.toString() == targetDate && selectedSourceMeal == targetMealType

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Copiar para ${targetMealType.labelPtBr}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Data de origem:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        1L to "Ontem",
                        2L to "Anteontem",
                        3L to "-3 dias",
                        7L to "-7 dias",
                    ).forEach { (daysAgo, label) ->
                        val candidateDate = parsedTarget.minusDays(daysAgo)
                        FilterChip(
                            selected = selectedSourceDate == candidateDate,
                            onClick = { selectedSourceDate = candidateDate },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(onClick = { selectedSourceDate = selectedSourceDate.minusDays(1) }) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Dia anterior")
                        }
                        Text(
                            text = HojeViewModel.formatDateHeader(selectedSourceDate, parsedToday),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(onClick = { selectedSourceDate = selectedSourceDate.plusDays(1) }) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Próximo dia")
                        }
                    }
                }

                Text(
                    text = "Refeição de origem:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MealType.entries.forEach { meal ->
                        FilterChip(
                            selected = selectedSourceMeal == meal,
                            onClick = { selectedSourceMeal = meal },
                            label = { Text(meal.labelPtBr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                ) {
                    if (previewEntries.isEmpty()) {
                        Text(
                            text = "Nenhum item encontrado em ${selectedSourceMeal.labelPtBr} nessa data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val totalKcal = previewEntries.sumOf { it.kcalConsumed }.roundToInt()
                            Text(
                                text = "${previewEntries.size} item(ns) • $totalKcal kcal",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            previewEntries.take(5).forEach { entry ->
                                Text(
                                    text = "• ${entry.titleSnapshot} (${entry.kcalConsumed.roundToInt()} kcal)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (previewEntries.size > 5) {
                                Text(
                                    text = "... e mais ${previewEntries.size - 5}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (isSameSlot) {
                    Text(
                        text = "Escolha outra data ou refeição para copiar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmCopy(selectedSourceDate.toString(), selectedSourceMeal) },
                enabled = previewEntries.isNotEmpty() && !isSameSlot,
            ) {
                Text("Copiar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

/** Diálogo para salvar os itens de uma refeição como modelo padrão reutilizável. */
@Composable
fun SaveMealTemplateDialog(
    mealSection: MealSectionUiState,
    onConfirm: (name: String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var nameText by remember(mealSection.mealType) {
        mutableStateOf("${mealSection.mealType.labelPtBr} padrão")
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salvar como padrão") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${mealSection.entries.size} item(ns) • ${mealSection.totalKcal} kcal serão salvos como combinação reutilizável.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        errorMessage = null
                    },
                    label = { Text("Nome do padrão") },
                    placeholder = { Text("Ex: Meu café proteico") },
                    singleLine = true,
                    isError = errorMessage != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (nameText.trim().isEmpty()) {
                        errorMessage = "Informe um nome para a refeição padrão."
                    } else if (onConfirm(nameText.trim())) {
                        onDismiss()
                    }
                },
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

/** Diálogo para aplicar ou excluir refeições padrão salvas. */
@Composable
fun ApplyMealTemplateDialog(
    targetMealType: MealType,
    templates: List<MealTemplateWithItems>,
    onApply: (templateId: Long) -> Unit,
    onDelete: (templateId: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aplicar padrão em ${targetMealType.labelPtBr}") },
        text = {
            if (templates.isEmpty()) {
                Text(
                    text = "Você ainda não salvou nenhuma refeição padrão. Use \"Salvar como padrão\" no menu de uma refeição preenchida.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = templates,
                        key = { it.template.id },
                    ) { templateWithItems ->
                        val totalKcal = templateWithItems.items.sumOf { it.kcalSnapshot }.roundToInt()
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, macroColors.cardBorderColor),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = templateWithItems.template.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${templateWithItems.items.size} item(ns) • $totalKcal kcal",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onDelete(templateWithItems.template.id) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Excluir padrão",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    TextButton(
                                        onClick = {
                                            onApply(templateWithItems.template.id)
                                            onDismiss()
                                        },
                                    ) {
                                        Text("Aplicar")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        },
    )
}
