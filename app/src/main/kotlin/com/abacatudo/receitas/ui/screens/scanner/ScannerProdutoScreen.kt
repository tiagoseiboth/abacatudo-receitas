package com.abacatudo.receitas.ui.screens.scanner

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.media.BarcodeScanOutcome
import com.abacatudo.receitas.core.media.BarcodeScannerLauncher
import com.abacatudo.receitas.core.media.ImageCompressionResult
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.core.media.TempCameraFileHelper
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlinx.coroutines.launch
import java.io.File

/** Tela de consulta por código de barras (EAN), Open Food Facts e leitura de rótulo por IA. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerProdutoScreen(
    viewModel: ScannerProdutoViewModel,
    imageCompressor: ImageCompressor,
    onBack: () -> Unit,
    onProductSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            TempCameraFileHelper.deleteQuietly(pendingCameraFile)
            pendingCameraFile = null
        }
    }

    LaunchedEffect(state.savedAndLogged) {
        if (state.savedAndLogged) {
            onProductSaved()
        }
    }

    LaunchedEffect(state.feedbackMessage, state.validationError, state.lookupError) {
        val msg = state.feedbackMessage ?: state.validationError ?: state.lookupError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    fun handleLabelImageUri(uri: android.net.Uri, tempFileToDelete: File?) {
        coroutineScope.launch {
            try {
                when (val compressed = imageCompressor.compressFromUri(context, uri)) {
                    is ImageCompressionResult.Success -> {
                        viewModel.analyzeNutritionLabel(compressed.jpegBytes)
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

    val takeLabelPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        if (!success || file == null) {
            TempCameraFileHelper.deleteQuietly(file)
            pendingCameraFile = null
        } else {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            handleLabelImageUri(uri = uri, tempFileToDelete = file)
        }
    }

    val pickLabelImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            handleLabelImageUri(uri = uri, tempFileToDelete = null)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Produto por código / rótulo") },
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
    ) { innerPadding ->
        val macroColors = LocalAbacatudoColors.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Código de barras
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
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                when (val outcome = BarcodeScannerLauncher.scanBarcode(context)) {
                                    is BarcodeScanOutcome.Success -> viewModel.lookupBarcode(outcome.rawValue)
                                    is BarcodeScanOutcome.Unavailable -> viewModel.reportMediaError(outcome.messagePtBr)
                                    BarcodeScanOutcome.Cancelled -> Unit
                                }
                            }
                        },
                        enabled = !state.isLookingUp,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Escanear código de barras")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = state.barcodeInput,
                            onValueChange = viewModel::onBarcodeInputChange,
                            label = { Text("Código EAN / UPC") },
                            placeholder = { Text("Ex: 7891000100103") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { viewModel.lookupBarcode() },
                            enabled = !state.isLookingUp,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Buscar")
                        }
                    }

                    if (state.isLookingUp) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // 2. Foto do rótulo (destacado no fallback ou sempre acessível)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (state.showLabelFallbackCta) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.showLabelFallbackCta) MaterialTheme.colorScheme.primary else macroColors.cardBorderColor,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (state.showLabelFallbackCta) {
                                "Não achou pelo código? Fotografe o rótulo"
                            } else {
                                "Ou leia a tabela nutricional do rótulo [IA]"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val temp = TempCameraFileHelper.createTempImageUri(context)
                                pendingCameraFile = temp.file
                                try {
                                    takeLabelPhotoLauncher.launch(temp.uri)
                                } catch (_: ActivityNotFoundException) {
                                    TempCameraFileHelper.deleteQuietly(temp.file)
                                    pendingCameraFile = null
                                    viewModel.reportMediaError("Câmera indisponível neste aparelho.")
                                }
                            },
                            enabled = !state.isLookingUp,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fotografar rótulo")
                        }
                        OutlinedButton(
                            onClick = {
                                pickLabelImageLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !state.isLookingUp,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Galeria")
                        }
                    }
                }
            }

            // 3. Formulário por 100 g/ml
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (state.inputBasis == NutritionInputBasis.PER_100) {
                                "Dados nutricionais (por 100 ${state.unitLabel})"
                            } else {
                                "Dados nutricionais (por porção)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = state.lookupSource.labelPtBr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (state.lookupSource == ProductLookupSource.OPEN_FOOD_FACTS) {
                        val isWarning = state.dataQualityWarning != null
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isWarning) {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (isWarning) Icons.Outlined.WarningAmber else Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = if (isWarning) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = state.dataQualityWarning
                                        ?: "Base colaborativa (Open Food Facts) — confira com a tabela da embalagem. Se divergir, ajuste abaixo ou fotografe o rótulo com IA.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isWarning) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NutritionInputBasis.entries.forEach { basis ->
                            val selected = state.inputBasis == basis
                            val chipLabel = if (basis == NutritionInputBasis.PER_100) {
                                "Por 100 ${state.unitLabel}"
                            } else {
                                basis.labelPtBr
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.onInputBasisChange(basis) },
                                label = { Text(chipLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.servingSizeGramsText,
                        onValueChange = viewModel::onServingSizeGramsChange,
                        label = {
                            Text(
                                if (state.inputBasis == NutritionInputBasis.PER_SERVING) {
                                    "Tamanho da porção (${state.unitLabel}) *"
                                } else {
                                    "Tamanho da porção (${state.unitLabel}, opcional)"
                                },
                            )
                        },
                        placeholder = { Text("Ex: 30") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (state.servingNote.isNotBlank()) {
                        Text(
                            text = "Referência do rótulo: ${state.servingNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    OutlinedTextField(
                        value = state.nameText,
                        onValueChange = viewModel::onNameChange,
                        label = { Text("Nome do produto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = state.brandText,
                        onValueChange = viewModel::onBrandChange,
                        label = { Text("Marca (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.kcalPer100gText,
                            onValueChange = viewModel::onKcalChange,
                            label = { Text("Kcal") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.proteinPer100gText,
                            onValueChange = viewModel::onProteinChange,
                            label = { Text("Prot (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.carbsPer100gText,
                            onValueChange = viewModel::onCarbsChange,
                            label = { Text("Carb (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.fatPer100gText,
                            onValueChange = viewModel::onFatChange,
                            label = { Text("Gord (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.fiberPer100gText,
                            onValueChange = viewModel::onFiberChange,
                            label = { Text("Fibra (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    val servingGrams = parseScannerDecimal(state.servingSizeGramsText)?.takeIf { it > 0.0 }
                    val rawKcal = parseScannerDecimal(state.kcalPer100gText)
                    val rawProt = parseScannerDecimal(state.proteinPer100gText) ?: 0.0
                    val rawCarb = parseScannerDecimal(state.carbsPer100gText) ?: 0.0
                    val rawFat = parseScannerDecimal(state.fatPer100gText) ?: 0.0
                    val rawFib = parseScannerDecimal(state.fiberPer100gText) ?: 0.0
                    if (servingGrams != null && rawKcal != null) {
                        val previewFactor = if (state.inputBasis == NutritionInputBasis.PER_100) {
                            servingGrams / 100.0
                        } else {
                            100.0 / servingGrams
                        }
                        val previewHeader = if (state.inputBasis == NutritionInputBasis.PER_100) {
                            "Na porção de ${formatScannerDecimal(servingGrams)} ${state.unitLabel}"
                        } else {
                            "Salvo por 100 ${state.unitLabel}"
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "$previewHeader: ${formatScannerDecimal(rawKcal * previewFactor)} kcal • P ${formatScannerDecimal(rawProt * previewFactor)}g • C ${formatScannerDecimal(rawCarb * previewFactor)}g • G ${formatScannerDecimal(rawFat * previewFactor)}g • F ${formatScannerDecimal(rawFib * previewFactor)}g",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    if (state.returnToDate != null && state.returnToMealType != null) {
                        OutlinedTextField(
                            value = state.consumedGramsText,
                            onValueChange = viewModel::onConsumedGramsChange,
                            label = { Text("Quantidade consumida (g/ml)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Button(
                            onClick = { viewModel.saveProduct(alsoLogToDiary = true) },
                            enabled = !state.isSaving,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text("Salvar e registrar em ${state.returnToMealType!!.labelPtBr}")
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.saveProduct(alsoLogToDiary = false) },
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Salvar apenas em Alimentos")
                    }

                    if (state.savedSuccessfully && !state.savedAndLogged) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Salvo na lista de Alimentos! Encontre em Hoje → + → Alimentos (com selo Próprio) ou em Perfil → Customizados.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun parseScannerDecimal(raw: String): Double? =
    raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }

private fun formatScannerDecimal(value: Double): String {
    val rounded = kotlin.math.round(value * 10.0) / 10.0
    val asInt = rounded.toInt()
    return if (kotlin.math.abs(rounded - asInt) < 0.001) {
        asInt.toString()
    } else {
        String.format(java.util.Locale.forLanguageTag("pt-BR"), "%.1f", rounded)
    }
}
