package com.abacatudo.receitas.ui.screens.criar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.ui.components.CustomFoodDialog
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.util.Locale
import kotlin.math.roundToInt

/** Tela manual para criação e edição de receitas com cálculo nutricional em tempo real. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CriarEditarReceitaScreen(
    viewModel: CriarEditarReceitaViewModel,
    onBack: () -> Unit,
    onRecipeSaved: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showFoodPickerSheet by remember { mutableStateOf(false) }
    var showCustomFoodDialog by remember { mutableStateOf(false) }
    var editingIngredient by remember { mutableStateOf<EditableIngredientUiState?>(null) }
    var pendingFoodForQuantity by remember { mutableStateOf<FoodCatalogOptionUiState?>(null) }

    LaunchedEffect(state.savedRecipeId) {
        val savedId = state.savedRecipeId ?: return@LaunchedEffect
        onRecipeSaved(savedId)
    }

    LaunchedEffect(state.newlyCreatedFood) {
        val created = state.newlyCreatedFood ?: return@LaunchedEffect
        pendingFoodForQuantity = created
        viewModel.consumeNewlyCreatedFood()
    }

    LaunchedEffect(state.feedbackMessage, state.validationError) {
        val message = state.feedbackMessage ?: state.validationError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearMessages()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(if (state.isEditMode) "Editar receita" else "Nova receita")
                },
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
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = viewModel::saveRecipe,
                        enabled = !state.isSaving && !state.isLoading,
                        modifier = Modifier.weight(1.4f),
                    ) {
                        if (state.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text(if (state.isCloningBuiltin) "Salvar cópia" else "Salvar receita")
                        }
                    }
                }
            }
        },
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Card fixo com totais nutricionais em tempo real
            RealTimeNutritionCard(
                breakdown = state.nutritionBreakdown,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.isCloningBuiltin) {
                    item(key = "builtin_notice") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Receita do catálogo: as alterações serão salvas como uma nova receita sua para preservar o catálogo original.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }

                item(key = "basic_fields") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = state.title,
                            onValueChange = viewModel::onTitleChange,
                            label = { Text("Título da receita *") },
                            placeholder = { Text("Ex.: Omelete de aveia e queijo") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = state.servingsYieldText,
                            onValueChange = viewModel::onServingsYieldChange,
                            label = { Text("Rendimento (porções) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = state.prepInstructions,
                            onValueChange = viewModel::onPrepInstructionsChange,
                            label = { Text("Modo de preparo (opcional)") },
                            placeholder = { Text("Descreva o passo a passo do preparo...") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                item(key = "ingredients_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Ingredientes (${state.ingredients.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            TextButton(onClick = { showCustomFoodDialog = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Novo Alimento")
                            }
                        }

                        Button(
                            onClick = {
                                viewModel.onFoodSearchQueryChange("")
                                showFoodPickerSheet = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Adicionar ingrediente da base TACO")
                        }
                    }
                }

                if (state.ingredients.isEmpty()) {
                    item(key = "empty_ingredients") {
                        val macroColors = LocalAbacatudoColors.current
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, macroColors.cardBorderColor),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Nenhum ingrediente adicionado ainda. Toque em \"Adicionar ingrediente da base TACO\" acima.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(
                        items = state.ingredients,
                        key = { it.localKey },
                    ) { ingredient ->
                        EditableIngredientCard(
                            ingredient = ingredient,
                            onEdit = { editingIngredient = ingredient },
                            onRemove = { viewModel.removeIngredient(ingredient.localKey) },
                        )
                    }
                }
            }
        }
    }

    if (showFoodPickerSheet) {
        FoodAutocompleteSheet(
            searchQuery = state.foodSearchQuery,
            foods = state.filteredFoods,
            onSearchQueryChange = viewModel::onFoodSearchQueryChange,
            onFoodSelected = { option ->
                viewModel.onFoodSearchQueryChange("")
                pendingFoodForQuantity = option
                showFoodPickerSheet = false
            },
            onCreateCustomFoodClick = {
                viewModel.onFoodSearchQueryChange("")
                showFoodPickerSheet = false
                showCustomFoodDialog = true
            },
            onDismiss = {
                viewModel.onFoodSearchQueryChange("")
                showFoodPickerSheet = false
            },
        )
    }

    val selectedOption = pendingFoodForQuantity
    if (selectedOption != null) {
        IngredientQuantityDialog(
            title = selectedOption.food.name,
            foodPer100g = NutritionSummary(
                kcal = selectedOption.food.kcalPer100g,
                proteinG = selectedOption.food.proteinPer100g,
                carbsG = selectedOption.food.carbsPer100g,
                fatG = selectedOption.food.fatPer100g,
                fiberG = selectedOption.food.fiberPer100g,
            ),
            availableMeasures = selectedOption.householdMeasures,
            initialQuantity = 100.0,
            initialMeasure = null,
            confirmLabel = "Adicionar",
            onDismiss = { pendingFoodForQuantity = null },
            onConfirm = { quantity, measure ->
                if (viewModel.addFoodIngredient(selectedOption.food, quantity, measure)) {
                    pendingFoodForQuantity = null
                }
            },
        )
    }

    val editing = editingIngredient
    if (editing != null) {
        val currentMeasure = editing.availableMeasures.firstOrNull {
            it.name.equals(editing.displayUnit, ignoreCase = true)
        }
        IngredientQuantityDialog(
            title = editing.displayName,
            foodPer100g = editing.foodPer100g,
            availableMeasures = editing.availableMeasures,
            initialQuantity = if (currentMeasure != null) editing.displayQuantity else editing.amountInGrams,
            initialMeasure = currentMeasure,
            confirmLabel = "Atualizar",
            onDismiss = { editingIngredient = null },
            onConfirm = { quantity, measure ->
                if (viewModel.updateIngredientAmount(editing.localKey, quantity, measure)) {
                    editingIngredient = null
                }
            },
        )
    }

    if (showCustomFoodDialog) {
        CustomFoodDialog(
            onDismiss = { showCustomFoodDialog = false },
            onConfirm = { name, kcal, prot, carbs, fat, fiber, unitName, unitGrams ->
                viewModel.createCustomFood(
                    name = name,
                    kcalPer100g = kcal,
                    proteinPer100g = prot,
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
private fun RealTimeNutritionCard(
    breakdown: RecipeNutritionBreakdown,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NutritionColumnBlock(
                    heading = "Por Porção",
                    summary = breakdown.perServing,
                    highlighted = true,
                    modifier = Modifier.weight(1f),
                )
                NutritionColumnBlock(
                    heading = "Receita Inteira",
                    summary = breakdown.total,
                    highlighted = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NutritionColumnBlock(
    heading: String,
    summary: NutritionSummary,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = heading,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${summary.kcal.roundToInt()} kcal",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "P ${summary.proteinG.roundToInt()}g · C ${summary.carbsG.roundToInt()}g · G ${summary.fatG.roundToInt()}g",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EditableIngredientCard(
    ingredient: EditableIngredientUiState,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ingredient.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${formatCompactNumber(ingredient.displayQuantity)} ${ingredient.displayUnit} (${ingredient.amountInGrams.roundToInt()} g) · ${ingredient.kcalTotal.roundToInt()} kcal",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "P ${ingredient.proteinTotalG.roundToInt()}g · C ${ingredient.carbsTotalG.roundToInt()}g · G ${ingredient.fatTotalG.roundToInt()}g",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Editar quantidade",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Remover ingrediente",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoodAutocompleteSheet(
    searchQuery: String,
    foods: List<FoodCatalogOptionUiState>,
    onSearchQueryChange: (String) -> Unit,
    onFoodSelected: (FoodCatalogOptionUiState) -> Unit,
    onCreateCustomFoodClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val macroColors = LocalAbacatudoColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Escolher ingrediente",
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Fechar")
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Buscar alimento TACO ou customizado...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpar")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onCreateCustomFoodClick,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("+ Novo Alimento")
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = foods,
                    key = { it.food.id },
                ) { option ->
                    val food: FoodItemEntity = option.food
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onFoodSelected(option) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, macroColors.cardBorderColor),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = food.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                if (food.isCustom) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                    ) {
                                        Text(
                                            text = "Customizado",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Por 100g: ${food.kcalPer100g.roundToInt()} kcal · P ${food.proteinPer100g.roundToInt()}g · C ${food.carbsPer100g.roundToInt()}g · G ${food.fatPer100g.roundToInt()}g",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngredientQuantityDialog(
    title: String,
    foodPer100g: NutritionSummary?,
    availableMeasures: List<HouseholdMeasure>,
    initialQuantity: Double,
    initialMeasure: HouseholdMeasure?,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Double, HouseholdMeasure?) -> Unit,
) {
    var selectedMeasure by remember { mutableStateOf(initialMeasure) }
    var quantityText by remember { mutableStateOf(formatCompactNumber(initialQuantity)) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val parsedQty = quantityText.trim().replace(',', '.').toDoubleOrNull()
    val previewGrams = if (parsedQty != null && parsedQty > 0.0) {
        if (selectedMeasure == null) parsedQty else parsedQty * selectedMeasure!!.grams
    } else {
        null
    }
    val previewMacros = if (previewGrams != null && foodPer100g != null) {
        RecipeNutritionCalculator.calculateIngredient(foodPer100g, previewGrams)
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Unidade de medida",
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedMeasure == null,
                        onClick = {
                            selectedMeasure = null
                            if (quantityText == "1") quantityText = "100"
                        },
                        label = { Text("Gramas / ml") },
                    )
                    availableMeasures.forEach { measure ->
                        FilterChip(
                            selected = selectedMeasure == measure,
                            onClick = {
                                selectedMeasure = measure
                                if (quantityText == "100") quantityText = "1"
                            },
                            label = { Text("${measure.name} (${measure.grams.roundToInt()}g)") },
                        )
                    }
                }

                OutlinedTextField(
                    value = quantityText,
                    onValueChange = {
                        quantityText = it
                        errorMessage = null
                    },
                    label = {
                        Text(
                            if (selectedMeasure == null) {
                                "Quantidade em gramas / ml *"
                            } else {
                                "Quantidade (${selectedMeasure!!.name}) *"
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (previewMacros != null && previewGrams != null) {
                    HorizontalDivider()
                    Text(
                        text = "Equivale a ${previewGrams.roundToInt()} g · ${previewMacros.kcal.roundToInt()} kcal (P ${previewMacros.proteinG.roundToInt()}g · C ${previewMacros.carbsG.roundToInt()}g · G ${previewMacros.fatG.roundToInt()}g)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = quantityText.trim().replace(',', '.').toDoubleOrNull()
                    if (qty == null || !qty.isFinite() || qty <= 0.0) {
                        errorMessage = "Informe uma quantidade maior que zero."
                    } else {
                        onConfirm(qty, selectedMeasure)
                    }
                },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

private fun formatCompactNumber(value: Double): String {
    val rounded = value.roundToInt()
    return if (kotlin.math.abs(value - rounded) < 0.05) {
        rounded.toString()
    } else {
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)
    }
}
