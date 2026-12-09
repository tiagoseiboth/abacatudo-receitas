package com.abacatudo.receitas.ui.screens.hoje

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DinnerDining
import androidx.compose.material.icons.outlined.FreeBreakfast
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.SmartEntryMode
import com.abacatudo.receitas.ui.components.CalorieRingCard
import com.abacatudo.receitas.ui.components.HojeWorkoutCard
import com.abacatudo.receitas.ui.components.WaterTrackerCard
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.text.NumberFormat
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/** Tela principal do diário alimentar (Hoje): seletor de data, anel calórico, hidratação e refeições. */
@Composable
fun HojeScreen(
    viewModel: HojeViewModel,
    onOpenRecipeDetail: (Long) -> Unit,
    onCreateNewRecipe: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSmartEntry: ((date: String, mealType: MealType, mode: SmartEntryMode) -> Unit)? = null,
    onOpenBarcodeScanner: ((date: String, mealType: MealType) -> Unit)? = null,
    onOpenRemainingSuggestions: ((date: String, mealType: MealType) -> Unit)? = null,
    onOpenMealPlans: ((date: String) -> Unit)? = null,
    onOpenWorkoutAgenda: ((date: String, openCheckinOnStart: Boolean) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var activePickerMealType by remember { mutableStateOf<MealType?>(null) }
    var editingEntry by remember { mutableStateOf<MealLogEntryEntity?>(null) }
    var copyDialogMealType by remember { mutableStateOf<MealType?>(null) }
    var saveTemplateMealSection by remember { mutableStateOf<MealSectionUiState?>(null) }
    var applyTemplateMealType by remember { mutableStateOf<MealType?>(null) }

    LaunchedEffect(state.feedbackMessage, state.validationError) {
        val message = state.feedbackMessage ?: state.validationError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearMessages()
    }

    LaunchedEffect(activePickerMealType) {
        activePickerMealType?.let { viewModel.loadRecentEntriesForMeal(it) }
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") {
                HojeHeader(
                    dateHeaderLabel = state.dateHeaderLabel,
                    isToday = state.isToday,
                    isOnline = state.isOnline,
                    onPreviousDay = viewModel::previousDay,
                    onNextDay = viewModel::nextDay,
                    onGoToToday = viewModel::goToToday,
                )
            }

            item(key = "calorie_ring") {
                CalorieRingCard(
                    consumedKcal = state.consumedKcal,
                    goalKcal = state.goal.calorieGoal,
                    proteinG = state.consumedProteinG,
                    proteinGoalG = state.goal.proteinGoalG,
                    carbsG = state.consumedCarbsG,
                    carbsGoalG = state.goal.carbsGoalG,
                    fatG = state.consumedFatG,
                    fatGoalG = state.goal.fatGoalG,
                )
            }

            item(key = "water_tracker") {
                WaterTrackerCard(
                    consumedMl = state.waterConsumedMl,
                    goalMl = state.waterGoalMl,
                    isAutoGoal = state.isWaterGoalAuto,
                    canUndo = state.canUndoWater,
                    onAddWater = { amountMl -> viewModel.addWater(amountMl) },
                    onUndo = viewModel::undoLastWater,
                )
            }

            state.workoutSummary?.let { workoutSummary ->
                if (onOpenWorkoutAgenda != null) {
                    item(key = "workout_agenda_card") {
                        HojeWorkoutCard(
                            summary = workoutSummary,
                            onConfirmPhotoClick = { onOpenWorkoutAgenda(state.selectedDate, true) },
                            onOpenAgendaClick = { onOpenWorkoutAgenda(state.selectedDate, false) },
                        )
                    }
                }
            }

            if (
                onOpenSmartEntry != null ||
                onOpenBarcodeScanner != null ||
                onOpenRemainingSuggestions != null ||
                onOpenMealPlans != null
            ) {
                item(key = "quick_actions") {
                    QuickEntryActionsBar(
                        selectedDate = state.selectedDate,
                        onOpenSmartEntry = onOpenSmartEntry,
                        onOpenBarcodeScanner = onOpenBarcodeScanner,
                        onOpenRemainingSuggestions = onOpenRemainingSuggestions,
                        onOpenMealPlans = onOpenMealPlans,
                    )
                }
            }

            items(
                items = state.mealSections,
                key = { it.mealType.name },
            ) { section ->
                MealSectionCard(
                    section = section,
                    onAddClick = {
                        viewModel.onPickerSearchQueryChange("")
                        viewModel.onFoodProteinFilterChange(null)
                        activePickerMealType = section.mealType
                    },
                    onEntryClick = { entry -> editingEntry = entry },
                    onCopyFromYesterday = { viewModel.copyMealFromYesterday(section.mealType) },
                    onCopyFromDate = { copyDialogMealType = section.mealType },
                    onSaveAsTemplate = { saveTemplateMealSection = section },
                    onApplyTemplate = { applyTemplateMealType = section.mealType },
                )
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    activePickerMealType?.let { mealType ->
        MealQuickPickerSheet(
            mealType = mealType,
            uiState = state,
            onDismiss = {
                activePickerMealType = null
                viewModel.onPickerSearchQueryChange("")
                viewModel.onFoodProteinFilterChange(null)
            },
            onSearchQueryChange = viewModel::onPickerSearchQueryChange,
            onLogRecipe = { recipeId, servings ->
                viewModel.logRecipe(mealType = mealType, recipeId = recipeId, servingsConsumed = servings)
            },
            onLogFood = { foodId, grams, unit, qty ->
                viewModel.logFood(
                    mealType = mealType,
                    foodItemId = foodId,
                    amountInGrams = grams,
                    displayUnit = unit,
                    displayQuantity = qty,
                )
            },
            onCreateCustomFood = viewModel::createCustomFood,
            onNavigateToNewRecipe = onCreateNewRecipe,
            onFoodProteinFilterChange = viewModel::onFoodProteinFilterChange,
            onRelogRecentEntry = { entry ->
                viewModel.relogRecentEntry(entry = entry, targetMealType = mealType)
            },
            onApplyTemplate = { templateId ->
                viewModel.applyMealTemplate(templateId = templateId, targetMealType = mealType)
            },
            onDeleteTemplate = viewModel::deleteMealTemplate,
        )
    }

    copyDialogMealType?.let { mealType ->
        CopyMealFromDateDialog(
            targetDate = state.selectedDate,
            targetMealType = mealType,
            todayDate = state.todayDate,
            previewEntries = state.copyPreviewEntries,
            onLoadPreview = viewModel::loadCopyPreview,
            onConfirmCopy = { sourceDate, sourceMeal ->
                viewModel.copyMealFromDate(
                    sourceDate = sourceDate,
                    sourceMealType = sourceMeal,
                    targetMealType = mealType,
                )
                copyDialogMealType = null
            },
            onDismiss = { copyDialogMealType = null },
        )
    }

    saveTemplateMealSection?.let { section ->
        SaveMealTemplateDialog(
            mealSection = section,
            onConfirm = { name ->
                viewModel.saveMealAsTemplate(name = name, mealType = section.mealType)
            },
            onDismiss = { saveTemplateMealSection = null },
        )
    }

    applyTemplateMealType?.let { mealType ->
        ApplyMealTemplateDialog(
            targetMealType = mealType,
            templates = state.mealTemplates,
            onApply = { templateId ->
                viewModel.applyMealTemplate(templateId = templateId, targetMealType = mealType)
            },
            onDelete = viewModel::deleteMealTemplate,
            onDismiss = { applyTemplateMealType = null },
        )
    }

    editingEntry?.let { entry ->
        EditLoggedEntryDialog(
            entry = entry,
            loadFoodMeasures = { foodId -> viewModel.getMeasuresForFood(foodId) },
            onDismiss = { editingEntry = null },
            onSaveRecipeServings = { newServings ->
                if (viewModel.updateRecipeEntryServings(entry.id, newServings)) {
                    editingEntry = null
                }
            },
            onSaveFoodAmount = { grams, unit, qty ->
                if (viewModel.updateFoodEntryAmount(entry.id, grams, unit, qty)) {
                    editingEntry = null
                }
            },
            onOpenRecipe = { recipeId ->
                editingEntry = null
                onOpenRecipeDetail(recipeId)
            },
            onDelete = {
                viewModel.deleteEntry(entry.id)
                editingEntry = null
            },
        )
    }
}

@Composable
private fun HojeHeader(
    dateHeaderLabel: String,
    isToday: Boolean,
    isOnline: Boolean,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onGoToToday: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Abacatudo",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
            )

            ConnectivityChip(isOnline = isOnline)
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onPreviousDay) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronLeft,
                        contentDescription = "Dia anterior",
                    )
                }

                Text(
                    text = dateHeaderLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )

                IconButton(onClick = onNextDay) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "Próximo dia",
                    )
                }
            }
        }

        if (!isToday) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                AssistChip(
                    onClick = onGoToToday,
                    label = { Text("Voltar para hoje") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Today,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ConnectivityChip(isOnline: Boolean) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isOnline) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isOnline) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                Text(
                    text = "Online • Gemini",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "Offline",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickEntryActionsBar(
    selectedDate: String,
    onOpenSmartEntry: ((String, MealType, SmartEntryMode) -> Unit)?,
    onOpenBarcodeScanner: ((String, MealType) -> Unit)?,
    onOpenRemainingSuggestions: ((String, MealType) -> Unit)?,
    onOpenMealPlans: ((String) -> Unit)?,
) {
    val defaultMeal = remember { defaultMealTypeForCurrentHour() }
    val macroColors = LocalAbacatudoColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (onOpenSmartEntry != null) {
                AssistChip(
                    onClick = { onOpenSmartEntry(selectedDate, defaultMeal, SmartEntryMode.PLATE_PHOTO) },
                    label = { Text("Foto do prato") },
                    leadingIcon = {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                )
                AssistChip(
                    onClick = { onOpenSmartEntry(selectedDate, defaultMeal, SmartEntryMode.TEXT_OR_VOICE) },
                    label = { Text("Voz / Texto") },
                    leadingIcon = {
                        Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                )
            }
            if (onOpenBarcodeScanner != null) {
                AssistChip(
                    onClick = { onOpenBarcodeScanner(selectedDate, defaultMeal) },
                    label = { Text("EAN") },
                    leadingIcon = {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                )
            }
            if (onOpenMealPlans != null) {
                AssistChip(
                    onClick = { onOpenMealPlans(selectedDate) },
                    label = { Text("Cardápios") },
                    leadingIcon = {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                )
            }
        }

        if (onOpenRemainingSuggestions != null) {
            OutlinedButton(
                onClick = { onOpenRemainingSuggestions(selectedDate, defaultMeal) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, macroColors.cardBorderColor),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("O que posso comer com o saldo de hoje?")
            }
        }
    }
}

private fun defaultMealTypeForCurrentHour(): MealType {
    val hour = LocalTime.now().hour
    return when {
        hour < 10 -> MealType.BREAKFAST
        hour < 15 -> MealType.LUNCH
        hour < 18 -> MealType.SNACKS
        else -> MealType.DINNER
    }
}

@Composable
private fun MealSectionCard(
    section: MealSectionUiState,
    onAddClick: () -> Unit,
    onEntryClick: (MealLogEntryEntity) -> Unit,
    onCopyFromYesterday: () -> Unit,
    onCopyFromDate: () -> Unit,
    onSaveAsTemplate: () -> Unit,
    onApplyTemplate: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    var showMenu by remember { mutableStateOf(false) }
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = mealIconFor(section.mealType),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column {
                        Text(
                            text = section.mealType.labelPtBr,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (section.entries.isNotEmpty()) {
                            Text(
                                text = "P ${section.totalProteinG}g • C ${section.totalCarbsG}g • G ${section.totalFatG}g",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "${formatIntegerPtBr(section.totalKcal)} kcal",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Opções de ${section.mealType.labelPtBr}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Copiar de ontem") },
                                onClick = {
                                    showMenu = false
                                    onCopyFromYesterday()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Copiar de outra data...") },
                                onClick = {
                                    showMenu = false
                                    onCopyFromDate()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Salvar como padrão...") },
                                enabled = section.entries.isNotEmpty(),
                                onClick = {
                                    showMenu = false
                                    onSaveAsTemplate()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Aplicar padrão...") },
                                onClick = {
                                    showMenu = false
                                    onApplyTemplate()
                                },
                            )
                        }
                    }
                    FilledTonalIconButton(
                        onClick = onAddClick,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Adicionar em ${section.mealType.labelPtBr}",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (section.entries.isEmpty()) {
                Text(
                    text = "Toque em + para lançar receita ou alimento.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                HorizontalDivider(color = macroColors.cardBorderColor.copy(alpha = 0.7f))
                section.entries.forEachIndexed { index, entry ->
                    LoggedEntryRow(
                        entry = entry,
                        onClick = { onEntryClick(entry) },
                    )
                    if (index < section.entries.lastIndex) {
                        HorizontalDivider(color = macroColors.cardBorderColor.copy(alpha = 0.45f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LoggedEntryRow(
    entry: MealLogEntryEntity,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = entry.titleSnapshot,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = if (entry.entryType == LogEntryType.RECIPE) "Receita" else "Alimento",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = formatEntrySubtitle(entry),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "${formatIntegerPtBr(entry.kcalConsumed.roundToInt())} kcal",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditLoggedEntryDialog(
    entry: MealLogEntryEntity,
    loadFoodMeasures: suspend (Long) -> List<HouseholdMeasure>,
    onDismiss: () -> Unit,
    onSaveRecipeServings: (Double) -> Unit,
    onSaveFoodAmount: (amountInGrams: Double, displayUnit: String?, displayQuantity: Double?) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onDelete: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    var loadedMeasures by remember(entry.id) { mutableStateOf<List<HouseholdMeasure>>(emptyList()) }

    LaunchedEffect(entry.id) {
        if (entry.entryType == LogEntryType.FOOD && entry.foodItemId != null) {
            loadedMeasures = loadFoodMeasures(entry.foodItemId)
        }
    }

    if (entry.entryType == LogEntryType.RECIPE) {
        val baseServings = (entry.servingsConsumed ?: 1.0).takeIf { it > 0.0 } ?: 1.0
        var servingsText by remember(entry.id) { mutableStateOf(formatCompactDecimal(baseServings)) }
        var errorText by remember { mutableStateOf<String?>(null) }
        val parsedServings = parsePositiveDecimal(servingsText)
        val ratio = if (parsedServings != null) parsedServings / baseServings else 0.0

        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = entry.titleSnapshot,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Ajustar porções consumidas",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0.5, 1.0, 1.5, 2.0).forEach { preset ->
                            val label = formatCompactDecimal(preset)
                            FilterChip(
                                selected = parsedServings == preset,
                                onClick = {
                                    servingsText = label
                                    errorText = null
                                },
                                label = { Text("$label porção") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = servingsText,
                        onValueChange = {
                            servingsText = it
                            errorText = null
                        },
                        label = { Text("Porções (maior que 0)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = errorText != null,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (errorText != null) {
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    ScaledEntryPreviewCard(
                        kcal = entry.kcalConsumed * ratio,
                        proteinG = entry.proteinConsumedG * ratio,
                        carbsG = entry.carbsConsumedG * ratio,
                        fatG = entry.fatConsumedG * ratio,
                    )

                    if (entry.recipeId != null) {
                        OutlinedButton(
                            onClick = { onOpenRecipe(entry.recipeId) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Abrir receita")
                        }
                    }

                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = macroColors.fatColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Remover lançamento",
                            color = macroColors.fatColor,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val valid = parsePositiveDecimal(servingsText)
                        if (valid == null) {
                            errorText = "Informe uma quantidade de porções maior que zero."
                        } else {
                            onSaveRecipeServings(valid)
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
    } else {
        val baseGrams = (entry.amountInGrams ?: 100.0).takeIf { it > 0.0 } ?: 100.0
        val availableMeasures = remember(loadedMeasures, entry) {
            val fromEntry = if (
                !entry.displayUnit.isNullOrBlank() &&
                entry.displayUnit != "g" &&
                entry.displayUnit != "ml" &&
                entry.displayQuantity != null &&
                entry.displayQuantity > 0.0
            ) {
                HouseholdMeasure(
                    name = entry.displayUnit,
                    grams = baseGrams / entry.displayQuantity,
                )
            } else {
                null
            }
            val merged = loadedMeasures.toMutableList()
            if (fromEntry != null && merged.none { it.name.equals(fromEntry.name, ignoreCase = true) }) {
                merged.add(0, fromEntry)
            }
            merged
        }

        val initialMeasure = remember(availableMeasures, entry) {
            availableMeasures.firstOrNull {
                !entry.displayUnit.isNullOrBlank() && it.name.equals(entry.displayUnit, ignoreCase = true)
            }
        }

        var selectedMeasure by remember(entry.id) { mutableStateOf<HouseholdMeasure?>(initialMeasure) }
        var quantityText by remember(entry.id) {
            val initialQty = if (initialMeasure != null && entry.displayQuantity != null && entry.displayQuantity > 0.0) {
                entry.displayQuantity
            } else {
                baseGrams
            }
            mutableStateOf(formatCompactDecimal(initialQty))
        }
        var errorText by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(initialMeasure) {
            if (selectedMeasure == null && initialMeasure != null && entry.displayQuantity != null && entry.displayQuantity > 0.0) {
                selectedMeasure = initialMeasure
                quantityText = formatCompactDecimal(entry.displayQuantity)
            }
        }

        val parsedQty = parsePositiveDecimal(quantityText)
        val totalGrams = if (parsedQty == null) 0.0 else selectedMeasure?.let { parsedQty * it.grams } ?: parsedQty
        val ratio = totalGrams / baseGrams

        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = entry.titleSnapshot,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Ajustar quantidade consumida",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedMeasure == null,
                            onClick = {
                                if (selectedMeasure != null) {
                                    val currentGrams = parsePositiveDecimal(quantityText)?.times(selectedMeasure!!.grams)
                                        ?: baseGrams
                                    selectedMeasure = null
                                    quantityText = formatCompactDecimal(currentGrams)
                                    errorText = null
                                }
                            },
                            label = { Text("Gramas / ml") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                        availableMeasures.forEach { measure ->
                            val isSelected = selectedMeasure == measure
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (!isSelected) {
                                        val currentGrams = parsePositiveDecimal(quantityText)?.let { qty ->
                                            selectedMeasure?.let { qty * it.grams } ?: qty
                                        } ?: baseGrams
                                        selectedMeasure = measure
                                        quantityText = formatCompactDecimal((currentGrams / measure.grams).coerceAtLeast(0.5))
                                        errorText = null
                                    }
                                },
                                label = { Text("${measure.name} (${formatCompactDecimal(measure.grams)}g)") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = {
                            quantityText = it
                            errorText = null
                        },
                        label = {
                            Text(
                                if (selectedMeasure == null) {
                                    "Quantidade em gramas/ml (maior que 0)"
                                } else {
                                    "Quantidade (${selectedMeasure!!.name}, maior que 0)"
                                },
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = errorText != null,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (errorText != null) {
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    ScaledEntryPreviewCard(
                        kcal = entry.kcalConsumed * ratio,
                        proteinG = entry.proteinConsumedG * ratio,
                        carbsG = entry.carbsConsumedG * ratio,
                        fatG = entry.fatConsumedG * ratio,
                        extraNote = "Equivale a ${formatCompactDecimal(totalGrams)} g",
                    )

                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = macroColors.fatColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Remover lançamento",
                            color = macroColors.fatColor,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val qty = parsePositiveDecimal(quantityText)
                        val measure = selectedMeasure
                        val grams = if (qty != null) measure?.let { qty * it.grams } ?: qty else null
                        if (qty == null || grams == null || !grams.isFinite() || grams <= 0.0) {
                            errorText = "Informe uma quantidade maior que zero."
                        } else {
                            onSaveFoodAmount(grams, measure?.name ?: "g", qty)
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
}

@Composable
private fun ScaledEntryPreviewCard(
    kcal: Double,
    proteinG: Double,
    carbsG: Double,
    fatG: Double,
    extraNote: String? = null,
) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (extraNote != null) {
                Text(
                    text = extraNote,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "${kcal.roundToInt()} kcal • P ${proteinG.roundToInt()}g • C ${carbsG.roundToInt()}g • G ${fatG.roundToInt()}g",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun mealIconFor(mealType: MealType): ImageVector = when (mealType) {
    MealType.BREAKFAST -> Icons.Outlined.FreeBreakfast
    MealType.LUNCH -> Icons.Outlined.LunchDining
    MealType.DINNER -> Icons.Outlined.DinnerDining
    MealType.SNACKS -> Icons.Outlined.Restaurant
}

private fun formatEntrySubtitle(entry: MealLogEntryEntity): String {
    val qtyPart = when (entry.entryType) {
        LogEntryType.RECIPE -> {
            val servings = entry.servingsConsumed ?: 1.0
            val unitWord = if (kotlin.math.abs(servings - 1.0) < 0.001) "porção" else "porções"
            "${formatCompactDecimal(servings)} $unitWord"
        }
        LogEntryType.FOOD -> {
            val grams = entry.amountInGrams ?: 0.0
            val unit = entry.displayUnit
            val qty = entry.displayQuantity
            if (!unit.isNullOrBlank() && unit != "g" && qty != null && qty > 0.0) {
                "${formatCompactDecimal(qty)} $unit (${formatCompactDecimal(grams)}g)"
            } else {
                "${formatCompactDecimal(grams)} g"
            }
        }
    }
    return "$qtyPart • P ${entry.proteinConsumedG.roundToInt()}g • C ${entry.carbsConsumedG.roundToInt()}g • G ${entry.fatConsumedG.roundToInt()}g"
}

private fun formatIntegerPtBr(value: Int): String =
    NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR")).format(value)
