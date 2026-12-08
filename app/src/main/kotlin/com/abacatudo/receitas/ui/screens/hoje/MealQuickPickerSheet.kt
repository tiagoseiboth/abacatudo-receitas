package com.abacatudo.receitas.ui.screens.hoje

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.data.local.dao.MealTemplateWithItems
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.domain.calculator.RecipeNutritionCalculator
import com.abacatudo.receitas.domain.model.HouseholdMeasure
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.ProteinType
import com.abacatudo.receitas.domain.parser.TextNormalizer
import com.abacatudo.receitas.ui.components.CustomFoodDialog
import com.abacatudo.receitas.ui.components.ProteinFilterRow
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.util.Locale
import kotlin.math.roundToInt

private enum class PickerTab(val label: String) {
    RECIPES("Receitas"),
    FOODS("Alimentos"),
    TEMPLATES("Padrões"),
}

/** Bottom sheet com abas de Receitas, Alimentos e Padrões para lançamento rápido no diário. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealQuickPickerSheet(
    mealType: MealType,
    uiState: HojeUiState,
    onDismiss: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onLogRecipe: (recipeId: Long, servings: Double) -> Boolean,
    onLogFood: (foodItemId: Long, amountInGrams: Double, displayUnit: String?, displayQuantity: Double?) -> Boolean,
    onCreateCustomFood: (
        name: String,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        fatPer100g: Double,
        fiberPer100g: Double,
        unitName: String?,
        unitGrams: Double?,
    ) -> Unit,
    onNavigateToNewRecipe: () -> Unit,
    onFoodProteinFilterChange: (ProteinType?) -> Unit = {},
    onRelogRecentEntry: (MealLogEntryEntity) -> Unit = {},
    onApplyTemplate: (Long) -> Unit = {},
    onDeleteTemplate: (Long) -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedRecipe by remember { mutableStateOf<PickerRecipeItem?>(null) }
    var selectedFood by remember { mutableStateOf<PickerFoodItem?>(null) }
    var showCustomFoodDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (selectedRecipe != null || selectedFood != null) {
                    IconButton(
                        onClick = {
                            selectedRecipe = null
                            selectedFood = null
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Voltar à lista",
                        )
                    }
                }
                Text(
                    text = when {
                        selectedRecipe != null -> selectedRecipe!!.recipeWithIngredients.recipe.title
                        selectedFood != null -> selectedFood!!.food.name
                        else -> "Adicionar em ${mealType.labelPtBr}"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Fechar",
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            when {
                selectedRecipe != null -> {
                    RecipePortionSelector(
                        item = selectedRecipe!!,
                        onConfirm = { servings ->
                            if (onLogRecipe(selectedRecipe!!.recipeWithIngredients.recipe.id, servings)) {
                                onDismiss()
                            }
                        },
                        onBack = { selectedRecipe = null },
                    )
                }

                selectedFood != null -> {
                    FoodAmountSelector(
                        item = selectedFood!!,
                        onConfirm = { grams, unit, quantity ->
                            if (onLogFood(selectedFood!!.food.id, grams, unit, quantity)) {
                                onDismiss()
                            }
                        },
                        onBack = { selectedFood = null },
                    )
                }

                else -> {
                    PrimaryTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        PickerTab.entries.forEachIndexed { index, tab ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = {
                                    Text(
                                        text = tab.label,
                                        fontWeight = if (selectedTab == index) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = uiState.pickerSearchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(
                                text = when (selectedTab) {
                                    0 -> "Buscar receita na biblioteca..."
                                    1 -> "Buscar por nome, marca ou código EAN..."
                                    else -> "Buscar padrão salvo..."
                                },
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                            )
                        },
                        trailingIcon = {
                            if (uiState.pickerSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Limpar busca",
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    if (
                        selectedTab != 2 &&
                        uiState.pickerSearchQuery.isBlank() &&
                        uiState.recentEntriesForActiveMeal.isNotEmpty()
                    ) {
                        RecentMealEntriesStrip(
                            mealType = mealType,
                            entries = uiState.recentEntriesForActiveMeal,
                            onRelog = { entry ->
                                onRelogRecentEntry(entry)
                                onDismiss()
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    when (selectedTab) {
                        0 -> {
                            RecipesPickerTab(
                                uiState = uiState,
                                onSelectRecipe = { selectedRecipe = it },
                                onCreateNewRecipe = {
                                    onDismiss()
                                    onNavigateToNewRecipe()
                                },
                            )
                        }
                        1 -> {
                            FoodsPickerTab(
                                foods = uiState.filteredFoods,
                                searchQuery = uiState.pickerSearchQuery,
                                selectedProteinType = uiState.selectedFoodProteinType,
                                onSelectProteinType = onFoodProteinFilterChange,
                                onSelectFood = { selectedFood = it },
                                onOpenCustomFoodDialog = { showCustomFoodDialog = true },
                            )
                        }
                        else -> {
                            TemplatesPickerTab(
                                templates = uiState.mealTemplates,
                                searchQuery = uiState.pickerSearchQuery,
                                onApplyTemplate = { id ->
                                    onApplyTemplate(id)
                                    onDismiss()
                                },
                                onDeleteTemplate = onDeleteTemplate,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomFoodDialog) {
        CustomFoodDialog(
            onDismiss = { showCustomFoodDialog = false },
            onConfirm = { name, kcal, prot, carbs, fat, fiber, unitName, unitGrams ->
                onCreateCustomFood(name, kcal, prot, carbs, fat, fiber, unitName, unitGrams)
                showCustomFoodDialog = false
            },
        )
    }
}

@Composable
private fun RecipesPickerTab(
    uiState: HojeUiState,
    onSelectRecipe: (PickerRecipeItem) -> Unit,
    onCreateNewRecipe: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        TextButton(onClick = onCreateNewRecipe) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("Nova receita")
        }
    }

    val isSearching = uiState.pickerSearchQuery.isNotBlank()
    if (uiState.libraryRecipes.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isSearching) {
                        "Nenhuma receita encontrada para \"${uiState.pickerSearchQuery}\"."
                    } else {
                        "Sua biblioteca de receitas está vazia."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = onCreateNewRecipe) {
                    Text("Criar nova receita")
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!isSearching && uiState.favoriteRecipes.isNotEmpty()) {
            item(key = "header_favorites") {
                SectionLabel("Favoritas")
            }
            items(
                items = uiState.favoriteRecipes,
                key = { "fav_${it.recipeWithIngredients.recipe.id}" },
            ) { item ->
                RecipePickerCard(item = item, onClick = { onSelectRecipe(item) })
            }
        }

        if (!isSearching && uiState.recentRecipes.isNotEmpty()) {
            item(key = "header_recents") {
                SectionLabel("Recentes")
            }
            items(
                items = uiState.recentRecipes,
                key = { "rec_${it.recipeWithIngredients.recipe.id}" },
            ) { item ->
                RecipePickerCard(item = item, onClick = { onSelectRecipe(item) })
            }
        }

        item(key = "header_all_recipes") {
            SectionLabel(if (isSearching) "Resultados" else "Biblioteca")
        }
        items(
            items = uiState.libraryRecipes,
            key = { "lib_${it.recipeWithIngredients.recipe.id}" },
        ) { item ->
            RecipePickerCard(item = item, onClick = { onSelectRecipe(item) })
        }
    }
}

@Composable
private fun RecipePickerCard(
    item: PickerRecipeItem,
    onClick: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val recipe = item.recipeWithIngredients.recipe
    val perServing = item.breakdown.perServing

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (recipe.isFavorite) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Favorita",
                            tint = macroColors.carbsColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = recipe.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "1 porção • Prot ${perServing.proteinG.roundToInt()}g • Carb ${perServing.carbsG.roundToInt()}g • Gord ${perServing.fatG.roundToInt()}g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${perServing.kcal.roundToInt()} kcal",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun RecentMealEntriesStrip(
    mealType: MealType,
    entries: List<MealLogEntryEntity>,
    onRelog: (MealLogEntryEntity) -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Recentes em ${mealType.labelPtBr} (1 toque)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(
                items = entries,
                key = { "recent_entry_${it.id}" },
            ) { entry ->
                Surface(
                    modifier = Modifier.clickable { onRelog(entry) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.titleSnapshot,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${entry.kcalConsumed.roundToInt()} kcal",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplatesPickerTab(
    templates: List<MealTemplateWithItems>,
    searchQuery: String,
    onApplyTemplate: (Long) -> Unit,
    onDeleteTemplate: (Long) -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val tokens = TextNormalizer.tokenize(searchQuery)
    val filtered = if (tokens.isEmpty()) {
        templates
    } else {
        templates.filter { t ->
            val norm = TextNormalizer.normalize(t.template.name)
            tokens.all { it in norm }
        }
    }

    if (filtered.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Bookmarks,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = if (searchQuery.isNotBlank()) {
                        "Nenhum padrão encontrado para \"$searchQuery\"."
                    } else {
                        "Nenhum padrão salvo ainda. Salve uma refeição pelo menu ⋮ na aba Hoje."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = filtered,
            key = { "tpl_${it.template.id}" },
        ) { templateWithItems ->
            val totalKcal = templateWithItems.items.sumOf { it.kcalSnapshot }.roundToInt()
            val totalProt = templateWithItems.items.sumOf { it.proteinSnapshotG }.roundToInt()
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onApplyTemplate(templateWithItems.template.id) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                            text = templateWithItems.template.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${templateWithItems.items.size} item(ns) • $totalKcal kcal • P ${totalProt}g",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onDeleteTemplate(templateWithItems.template.id) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Excluir padrão",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        TextButton(onClick = { onApplyTemplate(templateWithItems.template.id) }) {
                            Text("Aplicar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodsPickerTab(
    foods: List<PickerFoodItem>,
    searchQuery: String,
    selectedProteinType: ProteinType?,
    onSelectProteinType: (ProteinType?) -> Unit,
    onSelectFood: (PickerFoodItem) -> Unit,
    onOpenCustomFoodDialog: () -> Unit,
) {
    ProteinFilterRow(
        selected = selectedProteinType,
        onSelect = onSelectProteinType,
    )

    Spacer(modifier = Modifier.height(6.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        OutlinedButton(onClick = onOpenCustomFoodDialog) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("Novo Alimento")
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    if (foods.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Outlined.Restaurant,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (searchQuery.isNotBlank()) {
                        "Nenhum alimento encontrado para \"$searchQuery\"."
                    } else {
                        "Nenhum alimento disponível."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = foods,
            key = { "food_${it.food.id}" },
        ) { item ->
            FoodPickerCard(item = item, onClick = { onSelectFood(item) })
        }
    }
}

@Composable
private fun FoodPickerCard(
    item: PickerFoodItem,
    onClick: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val food = item.food
    val measureNote = item.householdMeasures.firstOrNull()?.let {
        " • ${it.name} (${formatCompactDecimal(it.grams)}g)"
    }.orEmpty()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = food.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (food.isCustom) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "Próprio",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                val brandPrefix = food.brand?.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
                Text(
                    text = "${brandPrefix}100g • P ${formatCompactDecimal(food.proteinPer100g)}g • C ${formatCompactDecimal(food.carbsPer100g)}g • G ${formatCompactDecimal(food.fatPer100g)}g$measureNote",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${food.kcalPer100g.roundToInt()} kcal",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipePortionSelector(
    item: PickerRecipeItem,
    onConfirm: (servings: Double) -> Unit,
    onBack: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    var servingsText by remember { mutableStateOf("1") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val parsedServings = parsePositiveDecimal(servingsText)
    val preview = RecipeNutritionCalculator.scaleByServings(
        perServing = item.breakdown.perServing,
        servingsConsumed = parsedServings ?: 0.0,
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Escolha quantas porções deseja registrar:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(0.5, 1.0, 1.5, 2.0).forEach { preset ->
                val label = formatCompactDecimal(preset)
                val selected = parsedServings == preset
                FilterChip(
                    selected = selected,
                    onClick = {
                        servingsText = label
                        errorMessage = null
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
                errorMessage = null
            },
            label = { Text("Porções (maior que 0)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            isError = errorMessage != null,
            modifier = Modifier.fillMaxWidth(),
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, macroColors.cardBorderColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Prévia nutricional",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${formatCompactDecimal(preview.kcal)} kcal • P ${formatCompactDecimal(preview.proteinG)}g • C ${formatCompactDecimal(preview.carbsG)}g • G ${formatCompactDecimal(preview.fatG)}g • F ${formatCompactDecimal(preview.fiberG)}g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        HorizontalDivider(color = macroColors.cardBorderColor)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.weight(1f),
            ) {
                Text("Voltar")
            }
            Button(
                onClick = {
                    val value = parsePositiveDecimal(servingsText)
                    if (value == null) {
                        errorMessage = "Informe uma quantidade de porções maior que zero."
                    } else {
                        onConfirm(value)
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("Adicionar")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodAmountSelector(
    item: PickerFoodItem,
    onConfirm: (amountInGrams: Double, displayUnit: String?, displayQuantity: Double?) -> Unit,
    onBack: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val food = item.food
    val measures = item.householdMeasures
    var selectedMeasure by remember { mutableStateOf<HouseholdMeasure?>(null) }
    var quantityText by remember { mutableStateOf("100") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val parsedQty = parsePositiveDecimal(quantityText)
    val totalGrams = if (parsedQty == null) {
        0.0
    } else {
        selectedMeasure?.let { parsedQty * it.grams } ?: parsedQty
    }
    val preview = RecipeNutritionCalculator.calculateIngredient(
        foodPer100g = NutritionSummary(
            kcal = food.kcalPer100g,
            proteinG = food.proteinPer100g,
            carbsG = food.carbsPer100g,
            fatG = food.fatPer100g,
            fiberG = food.fiberPer100g,
        ),
        amountInGrams = totalGrams,
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Unidade de medida:",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedMeasure == null,
                onClick = {
                    if (selectedMeasure != null) {
                        selectedMeasure = null
                        quantityText = "100"
                        errorMessage = null
                    }
                },
                label = { Text("Gramas / ml") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
            measures.forEach { measure ->
                val isSelected = selectedMeasure == measure
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (!isSelected) {
                            selectedMeasure = measure
                            quantityText = "1"
                            errorMessage = null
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

        val presets = if (selectedMeasure == null) {
            listOf(50.0, 100.0, 150.0, 200.0)
        } else {
            listOf(0.5, 1.0, 2.0, 3.0)
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { preset ->
                val label = formatCompactDecimal(preset)
                FilterChip(
                    selected = parsedQty == preset,
                    onClick = {
                        quantityText = label
                        errorMessage = null
                    },
                    label = {
                        Text(if (selectedMeasure == null) "${label}g" else label)
                    },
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
                    text = if (selectedMeasure == null) {
                        "Quantidade em gramas/ml (maior que 0)"
                    } else {
                        "Quantidade (${selectedMeasure!!.name}, maior que 0)"
                    },
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            isError = errorMessage != null,
            modifier = Modifier.fillMaxWidth(),
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, macroColors.cardBorderColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Equivale a ${formatCompactDecimal(totalGrams)} g",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${formatCompactDecimal(preview.kcal)} kcal • P ${formatCompactDecimal(preview.proteinG)}g • C ${formatCompactDecimal(preview.carbsG)}g • G ${formatCompactDecimal(preview.fatG)}g • F ${formatCompactDecimal(preview.fiberG)}g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        HorizontalDivider(color = macroColors.cardBorderColor)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.weight(1f),
            ) {
                Text("Voltar")
            }
            Button(
                onClick = {
                    val qty = parsePositiveDecimal(quantityText)
                    val measure = selectedMeasure
                    val grams = if (qty != null) measure?.let { qty * it.grams } ?: qty else null
                    if (qty == null || grams == null || !grams.isFinite() || grams <= 0.0) {
                        errorMessage = "Informe uma quantidade maior que zero."
                    } else {
                        onConfirm(
                            grams,
                            measure?.name ?: "g",
                            qty,
                        )
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("Adicionar")
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
    )
}

internal fun parsePositiveDecimal(raw: String): Double? {
    val normalized = raw.trim().replace(',', '.')
    if (normalized.isEmpty()) return null
    val parsed = normalized.toDoubleOrNull() ?: return null
    return parsed.takeIf { it.isFinite() && it > 0.0 }
}

internal fun formatCompactDecimal(value: Double): String {
    val rounded = kotlin.math.round(value * 10.0) / 10.0
    val roundedInt = rounded.roundToInt()
    return if (kotlin.math.abs(rounded - roundedInt) < 0.001) {
        roundedInt.toString()
    } else {
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", rounded)
    }
}
