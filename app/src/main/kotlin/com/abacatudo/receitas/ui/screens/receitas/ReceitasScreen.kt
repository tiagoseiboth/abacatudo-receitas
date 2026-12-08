package com.abacatudo.receitas.ui.screens.receitas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.data.remote.AiRecipeCandidate
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.RecipeSource
import com.abacatudo.receitas.ui.components.ProteinFilterRow
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.util.Locale
import kotlin.math.roundToInt

/** Tela de biblioteca de receitas com busca local instantânea, filtros por proteína e busca via Gemini. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceitasScreen(
    viewModel: ReceitasViewModel,
    onOpenRecipeDetail: (Long) -> Unit,
    onNavigateToCreateRecipe: () -> Unit,
    onNavigateToImportRecipe: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToFridge: (() -> Unit)? = null,
    onNavigateToMealPlans: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showNewRecipeOptions by remember { mutableStateOf(false) }
    var candidateToLog by remember { mutableStateOf<Pair<Int, AiRecipeCandidate>?>(null) }
    var showCategoryMenu by remember { mutableStateOf(false) }

    LaunchedEffect(state.feedbackMessage, state.validationError) {
        val message = state.feedbackMessage ?: state.validationError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearMessages()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewRecipeOptions = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                    )
                },
                text = { Text("Nova Receita") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            ReceitasHeader(isOnline = state.isOnline)
            Spacer(modifier = Modifier.height(12.dp))

            // Barra de busca local + botão Buscar com Gemini
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    placeholder = { Text("Buscar por título ou ingrediente...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Buscar",
                        )
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Limpar busca",
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = viewModel::searchWithGemini,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (state.isOnline) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.isOnline) {
                        "Buscar com Gemini [IA]"
                    } else {
                        "Buscar com Gemini [IA] (offline)"
                    },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (onNavigateToMealPlans != null || onNavigateToFridge != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onNavigateToMealPlans != null) {
                        AssistChip(
                            onClick = onNavigateToMealPlans,
                            label = { Text("Cardápios") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.CalendarMonth,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                    if (onNavigateToFridge != null) {
                        AssistChip(
                            onClick = onNavigateToFridge,
                            label = { Text("Geladeira") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Kitchen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            // Chips de filtro + categoria
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RecipeLibraryFilter.entries.forEach { filter ->
                    val selected = state.activeFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.onFilterSelected(filter) },
                        label = { Text(filter.labelPtBr) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }

                if (state.availableCategories.isNotEmpty()) {
                    Box {
                        FilterChip(
                            selected = state.selectedCategory != null,
                            onClick = { showCategoryMenu = true },
                            label = {
                                Text(state.selectedCategory ?: "Categoria")
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.ArrowDropDown,
                                    contentDescription = "Selecionar categoria",
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                        DropdownMenu(
                            expanded = showCategoryMenu,
                            onDismissRequest = { showCategoryMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Todas as categorias") },
                                onClick = {
                                    viewModel.onCategorySelected(null)
                                    showCategoryMenu = false
                                },
                            )
                            state.availableCategories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat) },
                                    onClick = {
                                        viewModel.onCategorySelected(cat)
                                        showCategoryMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            ProteinFilterRow(
                selected = state.selectedProteinType,
                onSelect = viewModel::onProteinTypeSelected,
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (state.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (state.recipes.isEmpty()) {
                EmptyRecipesState(
                    hasQuery = state.searchQuery.isNotBlank(),
                    activeFilter = state.activeFilter,
                    onSearchGemini = viewModel::searchWithGemini,
                    onCreateManual = onNavigateToCreateRecipe,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = state.recipes,
                        key = { it.recipeWithIngredients.recipe.id },
                    ) { item ->
                        RecipeLibraryCard(
                            item = item,
                            onClick = { onOpenRecipeDetail(item.recipeWithIngredients.recipe.id) },
                            onToggleFavorite = {
                                viewModel.toggleFavorite(
                                    recipeId = item.recipeWithIngredients.recipe.id,
                                    currentIsFavorite = item.recipeWithIngredients.recipe.isFavorite,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    if (showNewRecipeOptions) {
        NewRecipeOptionsDialog(
            onDismiss = { showNewRecipeOptions = false },
            onManualSelected = {
                showNewRecipeOptions = false
                onNavigateToCreateRecipe()
            },
            onImportSelected = {
                showNewRecipeOptions = false
                onNavigateToImportRecipe()
            },
        )
    }

    if (state.showGeminiSheet) {
        GeminiSearchResultsSheet(
            state = state,
            onDismiss = viewModel::dismissGeminiSheet,
            onRetry = viewModel::searchWithGemini,
            onSaveToLibrary = { candidate, index ->
                viewModel.saveGeminiRecipeToLibrary(candidate, candidateIndex = index)
            },
            onOpenDirectLog = { index, candidate -> candidateToLog = index to candidate },
        )
    }

    val pendingTarget = candidateToLog
    if (pendingTarget != null) {
        val (candidateIndex, pendingCandidate) = pendingTarget
        val isAlreadySavedInLibrary = candidateIndex in state.savedCandidateRecipeIds
        GeminiDirectLogDialog(
            candidate = pendingCandidate,
            isAlreadySavedInLibrary = isAlreadySavedInLibrary,
            onDismiss = { candidateToLog = null },
            onConfirm = { mealType, servings, alsoSaveToLibrary ->
                val ok = viewModel.logGeminiRecipeDirectly(
                    candidate = pendingCandidate,
                    mealType = mealType,
                    servings = servings,
                    alsoSaveToLibrary = alsoSaveToLibrary,
                    candidateIndex = candidateIndex,
                )
                if (ok) {
                    candidateToLog = null
                }
            },
        )
    }
}

@Composable
private fun ReceitasHeader(isOnline: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Receitas",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Biblioteca local e busca inteligente",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!isOnline) {
            AssistChip(
                onClick = {},
                enabled = false,
                label = { Text("Offline") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    disabledLeadingIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun RecipeLibraryCard(
    item: RecipeListItemUiState,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val recipe = item.recipeWithIngredients.recipe
    val perServing = item.breakdown.perServing

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = recipe.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatServingsLabel(recipe.servingsYield),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SourceTag(source = recipe.source)
                    }
                }
                IconButton(onClick = onToggleFavorite) {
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

            Spacer(modifier = Modifier.height(10.dp))
            MacroPerServingRow(perServing = perServing)
        }
    }
}

@Composable
private fun SourceTag(source: RecipeSource) {
    val label = when (source) {
        RecipeSource.BUILTIN -> "Catálogo"
        RecipeSource.MANUAL -> "Minha"
        RecipeSource.IMPORTED_URL, RecipeSource.IMPORTED_TEXT -> "Importada"
        RecipeSource.GEMINI_SEARCH -> "IA"
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MacroPerServingRow(perServing: NutritionSummary) {
    val macroColors = LocalAbacatudoColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Text(
                text = "${perServing.kcal.roundToInt()} kcal / porção",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MacroDotStat("P", perServing.proteinG.roundToInt(), macroColors.proteinColor)
            MacroDotStat("C", perServing.carbsG.roundToInt(), macroColors.carbsColor)
            MacroDotStat("G", perServing.fatG.roundToInt(), macroColors.fatColor)
        }
    }
}

@Composable
private fun MacroDotStat(
    prefix: String,
    grams: Int,
    color: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "$prefix ${grams}g",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun EmptyRecipesState(
    hasQuery: Boolean,
    activeFilter: RecipeLibraryFilter,
    onSearchGemini: () -> Unit,
    onCreateManual: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, macroColors.cardBorderColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = if (hasQuery) {
                        "Nenhuma receita encontrada na biblioteca local"
                    } else if (activeFilter == RecipeLibraryFilter.FAVORITAS) {
                        "Você ainda não favoritou nenhuma receita"
                    } else if (activeFilter == RecipeLibraryFilter.MINHAS) {
                        "Você ainda não criou ou importou receitas"
                    } else {
                        "Sua biblioteca de receitas está vazia"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (hasQuery) {
                        "Tente buscar com o Gemini [IA] ou cadastre uma nova receita manualmente."
                    } else {
                        "Crie sua própria receita ou importe de um link/texto usando o botão + Nova Receita."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (hasQuery) {
                    Button(onClick = onSearchGemini) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Buscar com Gemini")
                    }
                } else {
                    OutlinedButton(onClick = onCreateManual) {
                        Text("Criar primeira receita")
                    }
                }
            }
        }
    }
}

@Composable
private fun NewRecipeOptionsDialog(
    onDismiss: () -> Unit,
    onManualSelected: () -> Unit,
    onImportSelected: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Nova Receita",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Escolha como deseja adicionar uma receita à sua biblioteca:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OptionCardButton(
                    icon = Icons.Outlined.Edit,
                    title = "Digitar manualmente",
                    subtitle = "Escolha ingredientes TACO, medidas caseiras e veja os macros em tempo real.",
                    onClick = onManualSelected,
                )
                OptionCardButton(
                    icon = Icons.Outlined.Download,
                    title = "Importar por link / texto",
                    subtitle = "Cole uma URL ou o texto da receita e revise os ingredientes antes de salvar.",
                    onClick = onImportSelected,
                )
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

@Composable
private fun OptionCardButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GeminiSearchResultsSheet(
    state: ReceitasUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSaveToLibrary: (AiRecipeCandidate, Int) -> Unit,
    onOpenDirectLog: (Int, AiRecipeCandidate) -> Unit,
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
                .fillMaxHeight(0.85f)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Sugestões do Gemini",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Fechar",
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = macroColors.carbsColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, macroColors.carbsColor.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Valores estimados por IA — revise antes de salvar",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            if (state.geminiSheetFeedbackMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = state.geminiSheetFeedbackMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                state.isSearchingGemini -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "Buscando receitas com o Gemini...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                state.geminiErrorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = state.geminiErrorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (state.isOnline) {
                                OutlinedButton(onClick = onRetry) {
                                    Text("Tentar novamente")
                                }
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(state.geminiResults) { index, item ->
                            val candidate = item.candidate
                            val perServing = item.breakdown.perServing
                            val isSaved = index in state.savedCandidateIndices
                            val isSaving = index in state.savingCandidateIndices
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                ),
                                border = BorderStroke(1.dp, macroColors.cardBorderColor),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = candidate.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = formatServingsLabel(candidate.servingsYield),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    MacroPerServingRow(perServing = perServing)

                                    HorizontalDivider(color = macroColors.cardBorderColor)
                                    Text(
                                        text = "Ingredientes (${candidate.ingredients.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    candidate.ingredients.forEach { ing ->
                                        Text(
                                            text = "• ${ing.name} (${formatCompact(ing.displayQuantity)} ${ing.displayUnit} / ${ing.amountInGrams.roundToInt()}g — ${ing.kcal.roundToInt()} kcal)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (candidate.prepInstructions.isNotBlank()) {
                                        Text(
                                            text = candidate.prepInstructions,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = { onSaveToLibrary(candidate, index) },
                                            enabled = !isSaved && !isSaving,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text(
                                                when {
                                                    isSaved -> "Salva na biblioteca ✓"
                                                    isSaving -> "Salvando..."
                                                    else -> "Salvar na biblioteca"
                                                },
                                            )
                                        }
                                        Button(
                                            onClick = { onOpenDirectLog(index, candidate) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("Registrar na refeição")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeminiDirectLogDialog(
    candidate: AiRecipeCandidate,
    isAlreadySavedInLibrary: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (MealType, Double, Boolean) -> Unit,
) {
    var selectedMeal by remember { mutableStateOf(MealType.LUNCH) }
    var servingsText by remember { mutableStateOf("1") }
    var alsoSaveToLibrary by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.RestaurantMenu,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Registrar na refeição",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Valores estimados por IA — revise antes de salvar",
                    style = MaterialTheme.typography.labelSmall,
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
                if (!isAlreadySavedInLibrary) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { alsoSaveToLibrary = !alsoSaveToLibrary },
                    ) {
                        Checkbox(
                            checked = alsoSaveToLibrary,
                            onCheckedChange = { alsoSaveToLibrary = it },
                        )
                        Text(
                            text = "Também salvar na biblioteca",
                            style = MaterialTheme.typography.bodyMedium,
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
                    val servings = servingsText.trim().replace(',', '.').toDoubleOrNull()
                    if (servings == null || !servings.isFinite() || servings <= 0.0) {
                        errorMessage = "Informe uma quantidade de porções maior que zero."
                    } else {
                        onConfirm(selectedMeal, servings, if (isAlreadySavedInLibrary) false else alsoSaveToLibrary)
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

private fun formatServingsLabel(servings: Double): String {
    val rounded = servings.roundToInt()
    val text = if (kotlin.math.abs(servings - rounded) < 0.05) {
        rounded.toString()
    } else {
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", servings)
    }
    return if (servings <= 1.05 && servings >= 0.95) {
        "Rende $text porção"
    } else {
        "Rende $text porções"
    }
}

private fun formatCompact(value: Double): String {
    val rounded = value.roundToInt()
    return if (kotlin.math.abs(value - rounded) < 0.05) {
        rounded.toString()
    } else {
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)
    }
}
