package com.abacatudo.receitas.ui.screens.detalhe

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.ui.components.FloatingAvocadoAssistant
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Tela de detalhe da receita com alternância por porção/inteira, registro no diário e Abacate Flutuante. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetalheReceitaScreen(
    viewModel: DetalheReceitaViewModel,
    onBack: () -> Unit,
    onEditRecipe: (Long) -> Unit,
    onOpenDuplicatedRecipe: (Long) -> Unit,
    onRecipeDeleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) {
            onRecipeDeleted()
        }
    }

    LaunchedEffect(state.duplicatedRecipeId) {
        val newId = state.duplicatedRecipeId ?: return@LaunchedEffect
        viewModel.consumeDuplicatedRecipeId()
        onOpenDuplicatedRecipe(newId)
    }

    LaunchedEffect(state.feedbackMessage, state.errorMessage) {
        val message = state.feedbackMessage ?: state.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearMessages()
    }

    val recipe = state.recipe

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(end = 84.dp),
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = recipe?.title ?: "Detalhes da receita",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Voltar",
                        )
                    }
                },
                actions = {
                    if (recipe != null) {
                        if (recipe.isInLibrary) {
                            val macroColors = LocalAbacatudoColors.current
                            IconButton(onClick = viewModel::toggleFavorite) {
                                Icon(
                                    imageVector = if (recipe.isFavorite) {
                                        Icons.Filled.Star
                                    } else {
                                        Icons.Outlined.StarBorder
                                    },
                                    contentDescription = if (recipe.isFavorite) {
                                        "Remover dos favoritos"
                                    } else {
                                        "Favoritar receita"
                                    },
                                    tint = if (recipe.isFavorite) {
                                        macroColors.carbsColor
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "Mais opções",
                                )
                            }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (recipe.source == RecipeSource.BUILTIN) {
                                                "Editar (como cópia)"
                                            } else {
                                                "Editar"
                                            },
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        onEditRecipe(recipe.id)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Duplicar") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        viewModel.duplicateRecipe()
                                    },
                                )
                                if (recipe.source != RecipeSource.BUILTIN) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Excluir",
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        },
                                        onClick = {
                                            showMenu = false
                                            showDeleteDialog = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                state.isLoading || state.isDeleted -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                state.notFound || recipe == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Receita não encontrada",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "Esta receita pode ter sido removida da sua biblioteca.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            OutlinedButton(onClick = onBack) {
                                Text("Voltar")
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 104.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item(key = "header") {
                            RecipeHeaderSection(
                                recipe = recipe,
                                onSaveToLibrary = viewModel::saveToLibrary,
                            )
                        }

                        item(key = "nutrition_card") {
                            NutritionBreakdownCard(
                                servingsYield = recipe.servingsYield,
                                displayMode = state.displayMode,
                                nutrition = state.displayedNutrition,
                                onDisplayModeChange = viewModel::onDisplayModeChange,
                            )
                        }

                        item(key = "log_action") {
                            Button(
                                onClick = { showLogDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RestaurantMenu,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Registrar em uma Refeição",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        item(key = "ingredients_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Ingredientes (${state.displayIngredients.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (state.displayMode == NutritionDisplayMode.PER_SERVING) {
                                        "Valores para 1 porção"
                                    } else {
                                        "Receita inteira"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        if (state.displayIngredients.isEmpty()) {
                            item(key = "empty_ingredients") {
                                Text(
                                    text = "Nenhum ingrediente cadastrado nesta receita.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            items(
                                items = state.displayIngredients,
                                key = { it.id },
                            ) { ingredient ->
                                IngredientCard(ingredient = ingredient)
                            }
                        }

                        item(key = "prep_instructions") {
                            PrepInstructionsCard(
                                prepInstructions = recipe.prepInstructions,
                                sourceUrl = recipe.sourceUrl,
                            )
                        }
                    }

                    FloatingAvocadoAssistant(
                        state = state.assistantState,
                        isOnline = state.isOnline,
                        onToggleBubble = viewModel::toggleAssistantBubble,
                        onGenerateOrRefreshTips = viewModel::generateOrRefreshTips,
                        onDismissBubble = viewModel::dismissAssistantBubble,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp),
                    )
                }
            }
        }
    }

    if (showDeleteDialog && recipe != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Excluir receita?") },
            text = {
                Text(
                    "Tem certeza que deseja excluir \"${recipe.title}\"? Os registros já lançados no seu diário alimentar serão mantidos.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteRecipe()
                    },
                ) {
                    Text("Excluir")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancelar")
                }
            },
        )
    }

    if (showLogDialog && recipe != null) {
        LogRecipeMealDialog(
            recipeTitle = recipe.title,
            perServing = state.breakdown.perServing,
            onDismiss = { showLogDialog = false },
            onConfirm = { mealType, servings, date ->
                val ok = viewModel.logToMeal(
                    mealType = mealType,
                    servingsConsumed = servings,
                    date = date,
                )
                if (ok) {
                    showLogDialog = false
                }
            },
        )
    }
}

@Composable
private fun RecipeHeaderSection(
    recipe: RecipeEntity,
    onSaveToLibrary: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = recipe.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = formatServingsLabel(recipe.servingsYield),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            SourceBadge(source = recipe.source)
        }

        if (!recipe.isInLibrary) {
            OutlinedButton(
                onClick = onSaveToLibrary,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.BookmarkAdd,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Salvar na Biblioteca")
            }
        }
    }
}

@Composable
private fun SourceBadge(source: RecipeSource) {
    val label = when (source) {
        RecipeSource.BUILTIN -> "Catálogo inicial"
        RecipeSource.MANUAL -> "Criada por você"
        RecipeSource.IMPORTED_URL -> "Importada de link"
        RecipeSource.IMPORTED_TEXT -> "Importada de texto"
        RecipeSource.GEMINI_SEARCH -> "Sugerida pelo Gemini"
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NutritionBreakdownCard(
    servingsYield: Double,
    displayMode: NutritionDisplayMode,
    nutrition: NutritionSummary,
    onDisplayModeChange: (NutritionDisplayMode) -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                NutritionDisplayMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = displayMode == mode,
                        onClick = { onDisplayModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = NutritionDisplayMode.entries.size,
                        ),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(mode.labelPtBr)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Text(
                        text = "${nutrition.kcal.roundToInt()} kcal",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (displayMode == NutritionDisplayMode.PER_SERVING) {
                            "Valor energético por porção"
                        } else {
                            "Valor energético total (${formatServingsCount(servingsYield)})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MacroMetricChip(
                    label = "Proteína",
                    valueText = "${formatOneDecimal(nutrition.proteinG)}g",
                    accentColor = macroColors.proteinColor,
                    modifier = Modifier.weight(1f),
                )
                MacroMetricChip(
                    label = "Carboidrato",
                    valueText = "${formatOneDecimal(nutrition.carbsG)}g",
                    accentColor = macroColors.carbsColor,
                    modifier = Modifier.weight(1f),
                )
                MacroMetricChip(
                    label = "Gordura",
                    valueText = "${formatOneDecimal(nutrition.fatG)}g",
                    accentColor = macroColors.fatColor,
                    modifier = Modifier.weight(1f),
                )
                MacroMetricChip(
                    label = "Fibra",
                    valueText = "${formatOneDecimal(nutrition.fiberG)}g",
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MacroMetricChip(
    label: String,
    valueText: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accentColor.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun IngredientCard(ingredient: ScaledIngredientUiState) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ingredient.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${ingredient.kcal.roundToInt()} kcal",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val quantityPart = "${formatOneDecimal(ingredient.displayQuantity)} ${ingredient.displayUnit}"
                val gramsPart = if (ingredient.displayUnit.equals("g", ignoreCase = true)) {
                    quantityPart
                } else {
                    "$quantityPart (${ingredient.amountInGrams.roundToInt()}g)"
                }
                Text(
                    text = gramsPart,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text(
                    text = "P ${formatOneDecimal(ingredient.proteinG)}g • C ${formatOneDecimal(ingredient.carbsG)}g • G ${formatOneDecimal(ingredient.fatG)}g",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (ingredient.resolutionStatus == IngredientResolutionStatus.GEMINI_ESTIMATED ||
                ingredient.resolutionStatus == IngredientResolutionStatus.UNRESOLVED
            ) {
                Text(
                    text = if (ingredient.resolutionStatus == IngredientResolutionStatus.GEMINI_ESTIMATED) {
                        "Estimado por IA"
                    } else {
                        "Sem correspondência exata na TACO"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = macroColors.carbsColor,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun PrepInstructionsCard(
    prepInstructions: String,
    sourceUrl: String?,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Modo de preparo",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            HorizontalDivider(color = macroColors.cardBorderColor)
            Text(
                text = prepInstructions.ifBlank { "Nenhum modo de preparo informado." },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!sourceUrl.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Origem: $sourceUrl",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogRecipeMealDialog(
    recipeTitle: String,
    perServing: NutritionSummary,
    onDismiss: () -> Unit,
    onConfirm: (MealType, Double, LocalDate) -> Unit,
) {
    var selectedMeal by remember { mutableStateOf(MealType.LUNCH) }
    var servingsText by remember { mutableStateOf("1") }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val quickPortions = remember { listOf(0.5, 1.0, 1.5, 2.0) }
    val parsedServings = servingsText.trim().replace(',', '.').toDoubleOrNull()
        ?.takeIf { it.isFinite() && it > 0.0 }
    val today = remember { LocalDate.now() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Registrar em uma Refeição",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = recipeTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )

                Text(
                    text = "Refeição",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MealType.entries.forEach { meal ->
                        FilterChip(
                            selected = selectedMeal == meal,
                            onClick = { selectedMeal = meal },
                            label = { Text(meal.labelPtBr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Text(
                    text = "Quantidade de porções",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    quickPortions.forEach { preset ->
                        val isPresetSelected = parsedServings != null &&
                            kotlin.math.abs(parsedServings - preset) < 0.01
                        FilterChip(
                            selected = isPresetSelected,
                            onClick = {
                                servingsText = formatOneDecimal(preset)
                                errorMessage = null
                            },
                            label = { Text("${formatOneDecimal(preset)}x") },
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
                        errorMessage = null
                    },
                    label = { Text("Porções consumidas *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (parsedServings != null) {
                    Text(
                        text = "Total estimado: ${(perServing.kcal * parsedServings).roundToInt()} kcal",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Text(
                    text = "Data do registro",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = { selectedDate = selectedDate.minusDays(1) }) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronLeft,
                            contentDescription = "Dia anterior",
                        )
                    }
                    Text(
                        text = when (selectedDate) {
                            today -> "Hoje (${selectedDate.format(DATE_BR_FORMATTER)})"
                            today.minusDays(1) -> "Ontem (${selectedDate.format(DATE_BR_FORMATTER)})"
                            else -> selectedDate.format(DATE_BR_FORMATTER)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = { selectedDate = selectedDate.plusDays(1) }) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = "Próximo dia",
                        )
                    }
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
                    val value = servingsText.trim().replace(',', '.').toDoubleOrNull()
                    if (value == null || !value.isFinite() || value <= 0.0) {
                        errorMessage = "Informe uma quantidade de porções maior que zero."
                    } else {
                        onConfirm(selectedMeal, value, selectedDate)
                    }
                },
            ) {
                Text("Registrar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

private val DATE_BR_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("pt-BR"))

private fun formatServingsLabel(servings: Double): String {
    val countText = formatOneDecimal(servings)
    return if (servings in 0.95..1.05) {
        "Rende $countText porção"
    } else {
        "Rende $countText porções"
    }
}

private fun formatServingsCount(servings: Double): String {
    val countText = formatOneDecimal(servings)
    return if (servings in 0.95..1.05) {
        "$countText porção"
    } else {
        "$countText porções"
    }
}

private fun formatOneDecimal(value: Double): String {
    val roundedInt = value.roundToInt()
    return if (kotlin.math.abs(value - roundedInt) < 0.05) {
        roundedInt.toString()
    } else {
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)
    }
}
