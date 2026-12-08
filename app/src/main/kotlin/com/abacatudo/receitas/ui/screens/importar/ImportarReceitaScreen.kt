package com.abacatudo.receitas.ui.screens.importar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.RecipeNutritionBreakdown
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.util.Locale
import kotlin.math.roundToInt

/** Tela de importação de receitas por link (URL) ou texto colado com revisão obrigatória. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportarReceitaScreen(
    viewModel: ImportarReceitaViewModel,
    onBack: () -> Unit,
    onRecipeSaved: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var ingredientToSwapFood by remember { mutableStateOf<ImportedIngredientDraftUiState?>(null) }
    var ingredientToEditGrams by remember { mutableStateOf<ImportedIngredientDraftUiState?>(null) }

    LaunchedEffect(state.savedRecipeId) {
        val savedId = state.savedRecipeId ?: return@LaunchedEffect
        onRecipeSaved(savedId)
    }

    LaunchedEffect(state.feedbackMessage, state.validationError) {
        val message = state.feedbackMessage ?: state.validationError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearMessages()
    }

    BackHandler(enabled = state.step == ImportStep.REVIEW) {
        viewModel.backToInput()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.step == ImportStep.INPUT) {
                            "Importar receita"
                        } else {
                            "Revisar antes de salvar"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.step == ImportStep.REVIEW) {
                                viewModel.backToInput()
                            } else {
                                onBack()
                            }
                        },
                    ) {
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
            if (state.step == ImportStep.REVIEW) {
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
                            onClick = viewModel::backToInput,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Voltar")
                        }
                        Button(
                            onClick = viewModel::saveImportedRecipe,
                            enabled = !state.isSaving,
                            modifier = Modifier.weight(1.4f),
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text("Salvar receita")
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        if (state.step == ImportStep.INPUT) {
            ImportInputStep(
                state = state,
                onTabSelected = viewModel::onTabSelected,
                onUrlChange = viewModel::onUrlInputChange,
                onFetchUrl = viewModel::fetchFromUrl,
                onSwitchToPasteFallback = viewModel::switchToPasteTabWithFallback,
                onPastedTextChange = viewModel::onPastedTextInputChange,
                onParsePastedText = viewModel::parsePastedText,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        } else {
            ImportReviewStep(
                state = state,
                onTitleChange = viewModel::onReviewTitleChange,
                onYieldChange = viewModel::onReviewServingsYieldChange,
                onPrepChange = viewModel::onReviewPrepInstructionsChange,
                onRefineWithGemini = viewModel::refineWithGemini,
                onSwapFoodClick = {
                    viewModel.onFoodSearchQueryChange("")
                    ingredientToSwapFood = it
                },
                onEditGramsClick = { ingredientToEditGrams = it },
                onRemoveIngredientClick = { viewModel.removeIngredient(it.localKey) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        }
    }

    val swapTarget = ingredientToSwapFood
    if (swapTarget != null) {
        CatalogFoodSwapSheet(
            ingredientRawLine = swapTarget.rawLine,
            searchQuery = state.foodSearchQuery,
            foods = state.filteredCatalogFoods,
            onSearchQueryChange = viewModel::onFoodSearchQueryChange,
            onFoodSelected = { food ->
                viewModel.replaceIngredientFood(swapTarget.localKey, food)
                viewModel.onFoodSearchQueryChange("")
                ingredientToSwapFood = null
            },
            onDismiss = {
                viewModel.onFoodSearchQueryChange("")
                ingredientToSwapFood = null
            },
        )
    }

    val gramsTarget = ingredientToEditGrams
    if (gramsTarget != null) {
        EditGramsDialog(
            ingredientName = gramsTarget.displayName,
            initialGrams = gramsTarget.amountInGrams,
            onDismiss = { ingredientToEditGrams = null },
            onConfirm = { newGrams ->
                if (viewModel.updateIngredientGrams(gramsTarget.localKey, newGrams)) {
                    ingredientToEditGrams = null
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportInputStep(
    state: ImportarReceitaUiState,
    onTabSelected: (ImportTab) -> Unit,
    onUrlChange: (String) -> Unit,
    onFetchUrl: () -> Unit,
    onSwitchToPasteFallback: () -> Unit,
    onPastedTextChange: (String) -> Unit,
    onParsePastedText: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    Column(modifier = modifier) {
        PrimaryTabRow(
            selectedTabIndex = state.activeTab.ordinal,
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            ImportTab.entries.forEach { tab ->
                Tab(
                    selected = state.activeTab == tab,
                    onClick = { onTabSelected(tab) },
                    text = { Text(tab.labelPtBr) },
                    icon = {
                        Icon(
                            imageVector = if (tab == ImportTab.LINK) {
                                Icons.Outlined.Link
                            } else {
                                Icons.Outlined.TextFields
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.activeTab == ImportTab.LINK) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Importação automática por link",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Cole a URL de um site de receitas. Se o site bloquear a leitura automática, você pode colar o texto na aba ao lado sem perder nada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!state.isOnline) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = macroColors.carbsColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, macroColors.carbsColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Você está offline. Use a aba \"Texto Colado\" para importar receitas sem internet.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = onUrlChange,
                    label = { Text("Endereço da receita (URL)") },
                    placeholder = { Text("https://exemplo.com/receita") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = onFetchUrl,
                    enabled = !state.isLoadingUrl,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (state.isLoadingUrl) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Extraindo receita...")
                    } else {
                        Text("Extrair do link")
                    }
                }

                if (state.urlErrorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = state.urlErrorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (state.suggestPasteFallback) {
                                OutlinedButton(
                                    onClick = onSwitchToPasteFallback,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Ir para Texto Colado")
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Funciona 100% offline. Cole o título, rendimento, ingredientes e modo de preparo abaixo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                OutlinedTextField(
                    value = state.pastedTextInput,
                    onValueChange = onPastedTextChange,
                    label = { Text("Texto completo da receita") },
                    placeholder = {
                        Text(
                            "Ex.:\nPanqueca de Banana\nRendimento: 2 porções\nIngredientes:\n- 1 banana prata\n- 2 ovos\n- 2 colheres de sopa de aveia",
                        )
                    },
                    minLines = 8,
                    maxLines = 16,
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = onParsePastedText,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Analisar receita")
                }
            }
        }
    }
}

@Composable
private fun ImportReviewStep(
    state: ImportarReceitaUiState,
    onTitleChange: (String) -> Unit,
    onYieldChange: (String) -> Unit,
    onPrepChange: (String) -> Unit,
    onRefineWithGemini: () -> Unit,
    onSwapFoodClick: (ImportedIngredientDraftUiState) -> Unit,
    onEditGramsClick: (ImportedIngredientDraftUiState) -> Unit,
    onRemoveIngredientClick: (ImportedIngredientDraftUiState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    val pendingAdjustmentCount = state.reviewIngredients.count {
        it.status == IngredientResolutionStatus.UNRESOLVED || it.amountInGrams <= 0.0
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "review_summary") {
            ImportNutritionSummaryCard(
                breakdown = state.nutritionBreakdown,
                pendingCount = pendingAdjustmentCount,
            )
        }

        item(key = "review_fields") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.reviewTitle,
                    onValueChange = onTitleChange,
                    label = { Text("Título da receita *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.reviewServingsYieldText,
                    onValueChange = onYieldChange,
                    label = { Text("Rendimento (porções) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.reviewPrepInstructions,
                    onValueChange = onPrepChange,
                    label = { Text("Modo de preparo (opcional)") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item(key = "gemini_refine_card") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, macroColors.cardBorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Refinamento opcional com IA",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (pendingAdjustmentCount > 0) {
                            "Há $pendingAdjustmentCount item(ns) não identificado(s) ou sem gramas definidas. Você pode ajustar manualmente ou usar o Gemini."
                        } else {
                            "Todos os ingredientes já têm alimento e peso definidos."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onRefineWithGemini,
                        enabled = !state.isRefiningWithGemini,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.isRefiningWithGemini) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Refinando com Gemini...")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (state.isOnline) {
                                    "Refinar com Gemini"
                                } else {
                                    "Refinar com Gemini (offline)"
                                },
                            )
                        }
                    }
                }
            }
        }

        item(key = "ingredients_title") {
            Text(
                text = "Revisão de ingredientes (${state.reviewIngredients.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }

        items(
            items = state.reviewIngredients,
            key = { it.localKey },
        ) { item ->
            ReviewIngredientCard(
                item = item,
                onSwapFood = { onSwapFoodClick(item) },
                onEditGrams = { onEditGramsClick(item) },
                onRemove = { onRemoveIngredientClick(item) },
            )
        }
    }
}

@Composable
private fun ImportNutritionSummaryCard(
    breakdown: RecipeNutritionBreakdown,
    pendingCount: Int,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Resumo nutricional",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (pendingCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = macroColors.fatColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = "$pendingCount pendente(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = macroColors.fatColor,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Por Porção",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${breakdown.perServing.kcal.roundToInt()} kcal",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "P ${breakdown.perServing.proteinG.roundToInt()}g · C ${breakdown.perServing.carbsG.roundToInt()}g · G ${breakdown.perServing.fatG.roundToInt()}g",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Receita Inteira",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${breakdown.total.kcal.roundToInt()} kcal",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "P ${breakdown.total.proteinG.roundToInt()}g · C ${breakdown.total.carbsG.roundToInt()}g · G ${breakdown.total.fatG.roundToInt()}g",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewIngredientCard(
    item: ImportedIngredientDraftUiState,
    onSwapFood: () -> Unit,
    onEditGrams: () -> Unit,
    onRemove: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val (badgeLabel, badgeContainer, badgeContent) = when (item.status) {
        IngredientResolutionStatus.MATCHED_TACO -> Triple(
            "Base TACO",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        IngredientResolutionStatus.CUSTOM_FOOD -> Triple(
            "Base TACO",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        IngredientResolutionStatus.GEMINI_ESTIMATED -> Triple(
            "Estimado por Gemini",
            macroColors.carbsColor.copy(alpha = 0.2f),
            MaterialTheme.colorScheme.onSurface,
        )
        IngredientResolutionStatus.UNRESOLVED -> Triple(
            "Não identificado — precisa ajuste",
            macroColors.fatColor.copy(alpha = 0.16f),
            macroColors.fatColor,
        )
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (item.status == IngredientResolutionStatus.UNRESOLVED || item.amountInGrams <= 0.0) {
                macroColors.fatColor.copy(alpha = 0.45f)
            } else {
                macroColors.cardBorderColor
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ResolutionBadge(
                    label = badgeLabel,
                    containerColor = badgeContainer,
                    contentColor = badgeContent,
                )
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remover ingrediente",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Text(
                text = item.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Linha original: ${item.rawLine}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val weightText = if (item.amountInGrams > 0.0) {
                "${item.amountInGrams.roundToInt()} g · ${item.kcalTotal.roundToInt()} kcal (P ${item.proteinTotalG.roundToInt()}g · C ${item.carbsTotalG.roundToInt()}g · G ${item.fatTotalG.roundToInt()}g)"
            } else {
                "Peso em gramas indefinido — ajuste necessário"
            }
            Text(
                text = weightText,
                style = MaterialTheme.typography.labelMedium,
                color = if (item.amountInGrams > 0.0) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    macroColors.fatColor
                },
                fontWeight = FontWeight.Medium,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onSwapFood,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SwapHoriz,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Trocar alimento")
                }
                OutlinedButton(
                    onClick = onEditGrams,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Editar gramas")
                }
            }
        }
    }
}

@Composable
private fun ResolutionBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogFoodSwapSheet(
    ingredientRawLine: String,
    searchQuery: String,
    foods: List<CatalogFoodOptionUiState>,
    onSearchQueryChange: (String) -> Unit,
    onFoodSelected: (FoodItemEntity) -> Unit,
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
                .fillMaxHeight(0.82f)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Trocar alimento no catálogo",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = ingredientRawLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Fechar")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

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
                    val food = option.food
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onFoodSelected(food) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, macroColors.cardBorderColor),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = food.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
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

@Composable
private fun EditGramsDialog(
    ingredientName: String,
    initialGrams: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
) {
    var gramsText by remember {
        mutableStateOf(
            if (initialGrams > 0.0) {
                val rounded = initialGrams.roundToInt()
                if (kotlin.math.abs(initialGrams - rounded) < 0.05) {
                    rounded.toString()
                } else {
                    String.format(Locale.forLanguageTag("pt-BR"), "%.1f", initialGrams)
                }
            } else {
                ""
            },
        )
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Editar quantidade",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = ingredientName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                OutlinedTextField(
                    value = gramsText,
                    onValueChange = {
                        gramsText = it
                        errorMessage = null
                    },
                    label = { Text("Quantidade em gramas (g) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                    val value = gramsText.trim().replace(',', '.').toDoubleOrNull()
                    if (value == null || !value.isFinite() || value <= 0.0) {
                        errorMessage = "Informe uma quantidade em gramas maior que zero."
                    } else {
                        onConfirm(value)
                    }
                },
            ) {
                Text("Aplicar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}
