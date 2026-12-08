package com.abacatudo.receitas.ui.screens.inteligente

import android.app.Activity
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.media.ImageCompressionResult
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.core.media.TempCameraFileHelper
import com.abacatudo.receitas.core.media.VoiceInputHelper
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.domain.model.DetectionConfidence
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.SmartEntryMode
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

/** Hub unificado de registro inteligente: foto do prato ou frase natural / voz com revisão em lote. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegistroInteligenteScreen(
    viewModel: RegistroInteligenteViewModel,
    imageCompressor: ImageCompressor,
    onBack: () -> Unit,
    onLoggedSuccessfully: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var editingGramsItem by remember { mutableStateOf<SmartReviewItem?>(null) }
    var swappingItem by remember { mutableStateOf<SmartReviewItem?>(null) }

    val voiceAvailable = remember(context) { VoiceInputHelper.isAvailable(context) }

    DisposableEffect(Unit) {
        onDispose {
            TempCameraFileHelper.deleteQuietly(pendingCameraFile)
            pendingCameraFile = null
        }
    }

    LaunchedEffect(state.didLogSuccessfully) {
        if (state.didLogSuccessfully) {
            onLoggedSuccessfully()
        }
    }

    LaunchedEffect(state.errorMessage, state.feedbackMessage) {
        val msg = state.errorMessage ?: state.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    fun handleSelectedImageUri(uri: android.net.Uri, tempFileToDelete: File?) {
        coroutineScope.launch {
            try {
                when (val compressed = imageCompressor.compressFromUri(context, uri)) {
                    is ImageCompressionResult.Success -> {
                        previewBitmap = BitmapFactory.decodeByteArray(
                            compressed.jpegBytes,
                            0,
                            compressed.jpegBytes.size,
                        )
                        viewModel.analyzePlatePhoto(compressed.jpegBytes)
                    }
                    is ImageCompressionResult.Error -> {
                        viewModel.reportMediaError(compressed.messagePtBr)
                    }
                }
            } finally {
                TempCameraFileHelper.deleteQuietly(tempFileToDelete)
                if (tempFileToDelete != null) {
                    pendingCameraFile = null
                }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val capturedFile = pendingCameraFile
        if (!success || capturedFile == null) {
            TempCameraFileHelper.deleteQuietly(capturedFile)
            pendingCameraFile = null
        } else {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                capturedFile,
            )
            handleSelectedImageUri(uri = uri, tempFileToDelete = capturedFile)
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            handleSelectedImageUri(uri = uri, tempFileToDelete = null)
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val transcript = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (transcript.isNotEmpty()) {
                viewModel.appendVoiceTranscript(transcript)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Registro inteligente")
                        Text(
                            text = state.dateLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Voltar")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state.reviewItems.isNotEmpty()) {
                val total = state.selectedTotalNutrition
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${state.selectedCount} item(ns) selecionado(s)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${total.kcal.roundToInt()} kcal • P ${total.proteinG.roundToInt()}g • C ${total.carbsG.roundToInt()}g • G ${total.fatG.roundToInt()}g",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Button(
                            onClick = viewModel::confirmAndLogAll,
                            enabled = state.selectedCount > 0 && !state.isLogging,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            if (state.isLogging) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Registrar em ${state.selectedMealType.labelPtBr}")
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "mode_selector") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmartModeChip(
                        label = "Foto do prato",
                        icon = Icons.Outlined.CameraAlt,
                        selected = state.activeMode == SmartEntryMode.PLATE_PHOTO,
                        onClick = { viewModel.setMode(SmartEntryMode.PLATE_PHOTO) },
                        modifier = Modifier.weight(1f),
                    )
                    SmartModeChip(
                        label = "Texto / Voz",
                        icon = Icons.Outlined.Mic,
                        selected = state.activeMode == SmartEntryMode.TEXT_OR_VOICE,
                        onClick = { viewModel.setMode(SmartEntryMode.TEXT_OR_VOICE) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item(key = "meal_selector") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MealType.entries, key = { it.name }) { meal ->
                        FilterChip(
                            selected = state.selectedMealType == meal,
                            onClick = { viewModel.setMealType(meal) },
                            label = { Text(meal.labelPtBr) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }

            item(key = "input_section") {
                if (state.activeMode == SmartEntryMode.PLATE_PHOTO) {
                    PlatePhotoInputCard(
                        isOnline = state.isOnline,
                        isAnalyzing = state.isAnalyzing,
                        hint = state.photoHint,
                        previewBitmap = previewBitmap,
                        onHintChange = viewModel::onPhotoHintChange,
                        onTakePhoto = {
                            val temp = TempCameraFileHelper.createTempImageUri(context)
                            pendingCameraFile = temp.file
                            try {
                                takePictureLauncher.launch(temp.uri)
                            } catch (_: ActivityNotFoundException) {
                                TempCameraFileHelper.deleteQuietly(temp.file)
                                pendingCameraFile = null
                                viewModel.reportMediaError("Nenhum aplicativo de câmera encontrado neste aparelho.")
                            }
                        },
                        onPickFromGallery = {
                            pickImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    )
                } else {
                    TextOrVoiceInputCard(
                        text = state.naturalText,
                        isOnline = state.isOnline,
                        isAnalyzing = state.isAnalyzing,
                        voiceAvailable = voiceAvailable,
                        onTextChange = viewModel::onNaturalTextChange,
                        onSpeakClick = {
                            try {
                                voiceLauncher.launch(VoiceInputHelper.buildPtBrSpeechIntent())
                            } catch (_: ActivityNotFoundException) {
                                viewModel.reportMediaError("Entrada por voz indisponível. Digite o que comeu.")
                            }
                        },
                        onAnalyzeOffline = viewModel::analyzeTextOffline,
                        onRefineWithGemini = viewModel::refineTextWithGemini,
                    )
                }
            }

            if (state.isAnalyzing) {
                item(key = "analyzing_progress") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (state.mealSummary.isNotBlank()) {
                item(key = "meal_summary") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.mealSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (state.reviewItems.isNotEmpty()) {
                item(key = "review_header") {
                    Text(
                        text = "Revise os itens antes de registrar",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                items(
                    items = state.reviewItems,
                    key = { it.id },
                ) { item ->
                    SmartReviewItemCard(
                        item = item,
                        onToggleSelected = { viewModel.toggleItemSelected(item.id) },
                        onEditGrams = { editingGramsItem = item },
                        onSwapFood = {
                            viewModel.onSwapSearchQueryChange("")
                            swappingItem = item
                        },
                        onRemove = { viewModel.removeItem(item.id) },
                    )
                }
            }

            item(key = "bottom_space") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    editingGramsItem?.let { item ->
        EditReviewItemGramsDialog(
            item = item,
            onDismiss = { editingGramsItem = null },
            onConfirm = { newGrams ->
                if (viewModel.updateItemGrams(item.id, newGrams)) {
                    editingGramsItem = null
                }
            },
        )
    }

    swappingItem?.let { item ->
        SwapTacoFoodDialog(
            itemTitle = item.name,
            searchQuery = state.swapSearchQuery,
            foods = state.swapFoodResults,
            onSearchChange = viewModel::onSwapSearchQueryChange,
            onSelectFood = { food ->
                viewModel.swapItemWithFood(item.id, food)
                swappingItem = null
            },
            onDismiss = { swappingItem = null },
        )
    }
}

@Composable
private fun SmartModeChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun PlatePhotoInputCard(
    isOnline: Boolean,
    isAnalyzing: Boolean,
    hint: String,
    previewBitmap: Bitmap?,
    onHintChange: (String) -> Unit,
    onTakePhoto: () -> Unit,
    onPickFromGallery: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Analisar foto do prato [IA]",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "A foto é comprimida no aparelho antes do envio e usada apenas para estimar porções e nutrientes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OutlinedTextField(
                value = hint,
                onValueChange = onHintChange,
                label = { Text("Dica opcional (ex: arroz, feijão, tilápia)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "Prévia da foto enviada",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onTakePhoto,
                    enabled = !isAnalyzing,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Tirar foto")
                }
                OutlinedButton(
                    onClick = onPickFromGallery,
                    enabled = !isAnalyzing,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Galeria")
                }
            }

            if (!isOnline) {
                Text(
                    text = "Sem internet no momento: troque para \"Texto / Voz\" para analisar offline pela tabela TACO.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun TextOrVoiceInputCard(
    text: String,
    isOnline: Boolean,
    isAnalyzing: Boolean,
    voiceAvailable: Boolean,
    onTextChange: (String) -> Unit,
    onSpeakClick: () -> Unit,
    onAnalyzeOffline: () -> Unit,
    onRefineWithGemini: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Descreva sua refeição",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = { Text("Ex: 2 ovos mexidos, 1 pão francês e 200 ml de café com leite") },
                minLines = 3,
                maxLines = 5,
                trailingIcon = if (voiceAvailable) {
                    {
                        IconButton(onClick = onSpeakClick) {
                            Icon(
                                imageVector = Icons.Outlined.Mic,
                                contentDescription = "Falar refeição",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onAnalyzeOffline,
                    enabled = !isAnalyzing,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Analisar TACO")
                }
                OutlinedButton(
                    onClick = onRefineWithGemini,
                    enabled = !isAnalyzing,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isOnline) "Refinar IA" else "IA (offline)")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartReviewItemCard(
    item: SmartReviewItem,
    onToggleSelected: () -> Unit,
    onEditGrams: () -> Unit,
    onSwapFood: () -> Unit,
    onRemove: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val originBg = when (item.origin) {
        SmartItemOrigin.TACO_LOCAL -> MaterialTheme.colorScheme.primaryContainer
        SmartItemOrigin.AI_ESTIMATED -> MaterialTheme.colorScheme.secondaryContainer
        SmartItemOrigin.UNRESOLVED -> macroColors.fatColor.copy(alpha = 0.14f)
    }
    val originText = when (item.origin) {
        SmartItemOrigin.TACO_LOCAL -> MaterialTheme.colorScheme.onPrimaryContainer
        SmartItemOrigin.AI_ESTIMATED -> MaterialTheme.colorScheme.onSecondaryContainer
        SmartItemOrigin.UNRESOLVED -> macroColors.fatColor
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = item.isSelected,
                    onCheckedChange = { onToggleSelected() },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${item.amountInGrams.roundToInt()} g • ${item.nutrition.kcal.roundToInt()} kcal • P ${item.nutrition.proteinG.roundToInt()}g • C ${item.nutrition.carbsG.roundToInt()}g • G ${item.nutrition.fatG.roundToInt()}g",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remover item",
                        tint = macroColors.fatColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(shape = RoundedCornerShape(8.dp), color = originBg) {
                    Text(
                        text = item.origin.labelPtBr,
                        style = MaterialTheme.typography.labelSmall,
                        color = originText,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                item.confidence?.let { conf ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = "Confiança: ${conf.labelPtBr}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                TextButton(
                    onClick = onEditGrams,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("${item.amountInGrams.roundToInt()} g")
                }
                TextButton(
                    onClick = onSwapFood,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Trocar TACO")
                }
            }
        }
    }
}

@Composable
private fun EditReviewItemGramsDialog(
    item: SmartReviewItem,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
) {
    var gramsText by remember(item.id) { mutableStateOf(item.amountInGrams.roundToInt().toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustar quantidade") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = gramsText,
                    onValueChange = {
                        gramsText = it
                        error = null
                    },
                    label = { Text("Quantidade em gramas (g)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = gramsText.trim().replace(',', '.').toDoubleOrNull()
                    if (value == null || !value.isFinite() || value <= 0.0) {
                        error = "Informe um valor maior que zero."
                    } else {
                        onConfirm(value)
                    }
                },
            ) {
                Text("Aplicar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun SwapTacoFoodDialog(
    itemTitle: String,
    searchQuery: String,
    foods: List<FoodItemEntity>,
    onSearchChange: (String) -> Unit,
    onSelectFood: (FoodItemEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Substituir \"$itemTitle\"") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Buscar alimento TACO...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (foods.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Nenhum alimento encontrado.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(foods, key = { it.id }) { food ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectFood(food) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                            ) {
                                Text(
                                    text = food.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "100g: ${food.kcalPer100g.roundToInt()} kcal • P ${food.proteinPer100g.roundToInt()}g",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}
