package com.abacatudo.receitas.ui.screens.perfil

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.update.AppUpdateStatus
import com.abacatudo.receitas.core.update.AppUpdateUiState
import com.abacatudo.receitas.data.local.ThemePreference
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.repository.FoodRepository
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.ui.components.CustomFoodDialog
import com.abacatudo.receitas.ui.components.MacroPillsRow
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.util.Locale
import kotlin.math.roundToInt

/** Tela de Perfil: metas nutricionais, tema visual, assistente Gemini e dados locais. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerfilScreen(
    viewModel: PerfilViewModel,
    modifier: Modifier = Modifier,
    updateUiState: AppUpdateUiState? = null,
    onCheckUpdates: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showCustomFoodDialog by remember { mutableStateOf(false) }
    var showCustomFoodsListDialog by remember { mutableStateOf(false) }
    var editingCustomFood by remember { mutableStateOf<FoodItemEntity?>(null) }
    var apiKeyVisible by remember { mutableStateOf(false) }

    if (state.isLoading) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Perfil e Ajustes",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        // 1. Metas Nutricionais
        SectionCard(
            title = "Metas diárias",
            icon = Icons.Outlined.Tune,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ModeToggleChip(
                    label = "Calcular automaticamente",
                    selected = state.useAutoGoal,
                    onClick = { viewModel.onUseAutoGoalChange(true) },
                    modifier = Modifier.weight(1f),
                )
                ModeToggleChip(
                    label = "Editar metas manualmente",
                    selected = !state.useAutoGoal,
                    onClick = { viewModel.onUseAutoGoalChange(false) },
                    modifier = Modifier.weight(1f),
                )
            }

            if (state.useAutoGoal) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ModeToggleChip(
                        label = "Feminino",
                        selected = state.sex == BiologicalSex.FEMALE,
                        onClick = { viewModel.onSexChange(BiologicalSex.FEMALE) },
                        modifier = Modifier.weight(1f),
                    )
                    ModeToggleChip(
                        label = "Masculino",
                        selected = state.sex == BiologicalSex.MALE,
                        onClick = { viewModel.onSexChange(BiologicalSex.MALE) },
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.ageText,
                        onValueChange = viewModel::onAgeChange,
                        label = { Text("Idade") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.heightText,
                        onValueChange = viewModel::onHeightChange,
                        label = { Text("Altura (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.weightText,
                        onValueChange = viewModel::onWeightChange,
                        label = { Text("Peso (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = state.bodyFatPercentText,
                    onValueChange = viewModel::onBodyFatPercentChange,
                    label = { Text("% de gordura corporal (opcional)") },
                    placeholder = { Text("Ex: 21,5") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Atividade física",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ActivityLevel.entries.forEach { level ->
                        FilterChip(
                            selected = state.activityLevel == level,
                            onClick = { viewModel.onActivityLevelChange(level) },
                            label = { Text(level.labelPtBr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Text(
                    text = "Ritmo de objetivo",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GoalPace.entries.forEach { pace ->
                        FilterChip(
                            selected = state.goalPace == pace,
                            onClick = { viewModel.onGoalPaceChange(pace) },
                            label = { Text(pace.labelPtBr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Prévia calculada",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${state.autoPreviewGoal.calorieGoal} kcal/dia",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        MacroPillsRow(
                            proteinG = 0,
                            proteinGoalG = state.autoPreviewGoal.proteinGoalG,
                            carbsG = 0,
                            carbsGoalG = state.autoPreviewGoal.carbsGoalG,
                            fatG = 0,
                            fatGoalG = state.autoPreviewGoal.fatGoalG,
                        )
                        if (state.autoPreviewGoal.hitSafetyFloor) {
                            val floorKcal = if (state.sex == BiologicalSex.FEMALE) "1.200" else "1.500"
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Piso seguro de $floorKcal kcal aplicado automaticamente.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = state.manualKcalText,
                    onValueChange = viewModel::onManualKcalChange,
                    label = { Text("Meta diária de calorias (kcal)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.manualProteinText,
                        onValueChange = viewModel::onManualProteinChange,
                        label = { Text("Proteína (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.manualCarbsText,
                        onValueChange = viewModel::onManualCarbsChange,
                        label = { Text("Carbo (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.manualFatText,
                        onValueChange = viewModel::onManualFatChange,
                        label = { Text("Gordura (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            OutlinedTextField(
                value = state.waterGoalText,
                onValueChange = viewModel::onWaterGoalChange,
                label = { Text("Meta diária de água (ml, opcional)") },
                placeholder = { Text("${state.autoWaterGoalMl}") },
                supportingText = {
                    Text("Em branco usa cálculo automático: ${state.autoWaterGoalMl} ml (35 ml/kg).")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.goalValidationError != null) {
                Text(
                    text = state.goalValidationError!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (state.goalSaveMessage != null) {
                FeedbackBanner(
                    text = state.goalSaveMessage!!,
                    isError = false,
                )
            }

            Button(
                onClick = viewModel::saveGoals,
                enabled = !state.isSavingGoal,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Salvar metas")
            }
        }

        // 2. Tema Visual
        SectionCard(
            title = "Aparência",
            icon = Icons.Outlined.Palette,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemePreference.entries.forEach { pref ->
                    val label = when (pref) {
                        ThemePreference.SYSTEM -> "Sistema"
                        ThemePreference.LIGHT -> "Claro"
                        ThemePreference.DARK -> "Escuro"
                    }
                    ModeToggleChip(
                        label = label,
                        selected = state.themePreference == pref,
                        onClick = { viewModel.onThemePreferenceChange(pref) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 3. Assistente Gemini (Online)
        SectionCard(
            title = "Assistente Gemini (Online)",
            icon = Icons.Outlined.AutoAwesome,
        ) {
            Text(
                text = "Opcional: informe sua chave da API do Google Gemini para buscar receitas, fotos de pratos, rótulos e sugestões com seu saldo. O app alterna automaticamente entre modelos Gemini para evitar falhas por alta demanda.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (state.hasStoredApiKey) {
                            "Chave salva com criptografia Android Keystore (fora do backup em nuvem)."
                        } else {
                            "Armazenamento local cifrado com Android Keystore e excluído do backup automático."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            OutlinedTextField(
                value = state.geminiApiKeyInput,
                onValueChange = viewModel::onGeminiApiKeyChange,
                label = { Text("Chave da API do Gemini") },
                placeholder = { Text("AIza...") },
                singleLine = true,
                visualTransformation = if (apiKeyVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                        Icon(
                            imageVector = if (apiKeyVisible) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = if (apiKeyVisible) "Ocultar chave" else "Mostrar chave",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = viewModel::saveGeminiApiKey,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Salvar Chave")
                }
                OutlinedButton(
                    onClick = viewModel::testGeminiConnection,
                    enabled = state.connectionTestState !is ConnectionTestState.Testing,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (state.connectionTestState is ConnectionTestState.Testing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text("Testar Conexão")
                    }
                }
            }

            if (state.apiKeySaveMessage != null) {
                FeedbackBanner(text = state.apiKeySaveMessage!!, isError = false)
            }

            when (val testState = state.connectionTestState) {
                ConnectionTestState.Idle -> Unit
                ConnectionTestState.Testing -> {
                    Text(
                        text = "Testando conexão com o Gemini...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                is ConnectionTestState.Success -> {
                    FeedbackBanner(text = testState.message, isError = false)
                }
                is ConnectionTestState.Error -> {
                    FeedbackBanner(text = testState.message, isError = true)
                }
            }
        }

        // 4. Dados Locais
        SectionCard(
            title = "Dados Locais",
            icon = Icons.Outlined.RestaurantMenu,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LocalStatPill(
                    value = state.tacoFoodCount.toString(),
                    label = "Alimentos TACO",
                    modifier = Modifier.weight(1f),
                )
                LocalStatPill(
                    value = state.customFoodCount.toString(),
                    label = "Customizados",
                    modifier = Modifier.weight(1f),
                    onClick = { showCustomFoodsListDialog = true },
                )
                LocalStatPill(
                    value = state.recipeCount.toString(),
                    label = "Receitas salvas",
                    modifier = Modifier.weight(1f),
                )
            }

            if (state.customFoodMessage != null) {
                FeedbackBanner(text = state.customFoodMessage!!, isError = false)
            }

            if (state.customFoodCount > 0) {
                TextButton(
                    onClick = { showCustomFoodsListDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Ver meus alimentos (${state.customFoodCount})")
                }
            }

            OutlinedButton(
                onClick = { showCustomFoodDialog = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("+ Cadastrar Alimento Customizado")
            }
        }

        // 5. Atualizações do app
        if (updateUiState != null) {
            val updateStatus = updateUiState.status
            val availableManifest = updateUiState.lastAvailableManifest
            SectionCard(
                title = "Atualizações do app",
                icon = Icons.Outlined.SystemUpdate,
            ) {
                Text(
                    text = "Versão instalada: v${updateUiState.currentVersionName} (build ${updateUiState.currentVersionCode})",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Verificação automática ao abrir o app via GitHub.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (availableManifest != null) {
                    FeedbackBanner(
                        text = "Nova versão v${availableManifest.versionName} disponível no GitHub.",
                        isError = false,
                    )
                    Button(
                        onClick = onOpenUpdateDialog,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Atualizar para v${availableManifest.versionName}")
                    }
                } else {
                    when (updateStatus) {
                        is AppUpdateStatus.UpToDate -> if (updateStatus.showFeedback) {
                            FeedbackBanner(
                                text = "Você já está na versão mais recente (v${updateStatus.latestVersionName}).",
                                isError = false,
                            )
                        }
                        is AppUpdateStatus.Error -> if (!updateStatus.showDialog) {
                            FeedbackBanner(
                                text = updateStatus.messagePtBr,
                                isError = true,
                            )
                        }
                        is AppUpdateStatus.Checking -> if (updateStatus.isManual) {
                            Text(
                                text = "Verificando atualizações no GitHub...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        else -> Unit
                    }
                }

                OutlinedButton(
                    onClick = onCheckUpdates,
                    enabled = updateStatus !is AppUpdateStatus.Checking &&
                        updateStatus !is AppUpdateStatus.Downloading,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (updateStatus is AppUpdateStatus.Checking && updateStatus.isManual) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text("Verificar atualizações")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showCustomFoodsListDialog) {
        CustomFoodsListDialog(
            foods = state.customFoods,
            onEditFood = { editingCustomFood = it },
            onDeleteFood = viewModel::deleteCustomFood,
            onDismiss = { showCustomFoodsListDialog = false },
        )
    }

    editingCustomFood?.let { foodToEdit ->
        val firstMeasure = remember(foodToEdit.id, foodToEdit.householdMeasuresJson) {
            viewModel.decodeCustomFoodMeasures(foodToEdit).firstOrNull()
        }
        CustomFoodDialog(
            initialFood = foodToEdit,
            initialMeasure = firstMeasure,
            onDismiss = { editingCustomFood = null },
            onConfirm = { name, kcal, protein, carbs, fat, fiber, unitName, unitGrams ->
                viewModel.updateCustomFood(
                    foodId = foodToEdit.id,
                    name = name,
                    kcalPer100g = kcal,
                    proteinPer100g = protein,
                    carbsPer100g = carbs,
                    fatPer100g = fat,
                    fiberPer100g = fiber,
                    unitName = unitName,
                    unitGrams = unitGrams,
                )
                editingCustomFood = null
            },
        )
    }

    if (showCustomFoodDialog) {
        CustomFoodDialog(
            onDismiss = { showCustomFoodDialog = false },
            onConfirm = { name, kcal, protein, carbs, fat, fiber, unitName, unitGrams ->
                viewModel.createCustomFood(
                    name = name,
                    kcalPer100g = kcal,
                    proteinPer100g = protein,
                    carbsPer100g = carbs,
                    fatPer100g = fat,
                    fiberPer100g = fiber,
                    unitName = unitName,
                    unitGrams = unitGrams,
                )
                showCustomFoodDialog = false
            },
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun ModeToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                LocalAbacatudoColors.current.cardBorderColor
            },
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun LocalStatPill(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = if (onClick != null) {
            modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
        } else {
            modifier
        },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FeedbackBanner(
    text: String,
    isError: Boolean,
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun CustomFoodsListDialog(
    foods: List<FoodItemEntity>,
    onEditFood: (FoodItemEntity) -> Unit,
    onDeleteFood: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(foods, searchQuery) {
        foods.filter { FoodRepository.matchesSearchQuery(it, searchQuery) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Meus alimentos e produtos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar por nome, marca ou EAN...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Text(
                        text = if (foods.isEmpty()) {
                            "Nenhum alimento próprio ou escaneado salvo ainda."
                        } else {
                            "Nenhum produto encontrado para \"$searchQuery\"."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filtered, key = { it.id }) { food ->
                            val details = buildList {
                                food.brand?.takeIf { it.isNotBlank() }?.let { add(it) }
                                food.barcode?.takeIf { it.isNotBlank() }?.let { add("EAN $it") }
                                add("${formatCompactPerfilDecimal(food.kcalPer100g)} kcal/100g")
                                add("P ${formatCompactPerfilDecimal(food.proteinPer100g)}g")
                                add("C ${formatCompactPerfilDecimal(food.carbsPer100g)}g")
                                add("G ${formatCompactPerfilDecimal(food.fatPer100g)}g")
                            }.joinToString(" • ")

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = food.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onEditFood(food) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Editar ${food.name}",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteFood(food.id) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Excluir ${food.name}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            HorizontalDivider()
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

private fun formatCompactPerfilDecimal(value: Double): String {
    val rounded = kotlin.math.round(value * 10.0) / 10.0
    val asInt = rounded.roundToInt()
    return if (kotlin.math.abs(rounded - asInt) < 0.001) {
        asInt.toString()
    } else {
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", rounded)
    }
}
