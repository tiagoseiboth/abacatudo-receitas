package com.abacatudo.receitas.ui.screens.geladeira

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.media.ImageCompressionResult
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.core.media.TempCameraFileHelper
import com.abacatudo.receitas.core.media.VoiceInputHelper
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

/** Tela "O que tenho na geladeira": sugere receitas via Gemini com ingredientes e/ou foto. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GeladeiraScreen(
    viewModel: GeladeiraViewModel,
    imageCompressor: ImageCompressor,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingLogIndex by remember { mutableStateOf<Int?>(null) }
    val voiceAvailable = remember(context) { VoiceInputHelper.isAvailable(context) }

    DisposableEffect(Unit) {
        onDispose {
            TempCameraFileHelper.deleteQuietly(pendingCameraFile)
            pendingCameraFile = null
        }
    }

    LaunchedEffect(state.feedbackMessage, state.errorMessage) {
        val msg = state.feedbackMessage ?: state.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    fun handlePhotoUri(uri: android.net.Uri, tempFileToDelete: File?) {
        coroutineScope.launch {
            try {
                when (val compressed = imageCompressor.compressFromUri(context, uri)) {
                    is ImageCompressionResult.Success -> {
                        previewBitmap = BitmapFactory.decodeByteArray(
                            compressed.jpegBytes,
                            0,
                            compressed.jpegBytes.size,
                        )
                        viewModel.attachPhoto(compressed.jpegBytes)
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
            handlePhotoUri(uri = uri, tempFileToDelete = file)
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            handlePhotoUri(uri = uri, tempFileToDelete = null)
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
                title = { Text("O que tenho na geladeira") },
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "ingredients_input_card") {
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
                            text = "Liste seus ingredientes ou fotografe a geladeira",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )

                        OutlinedTextField(
                            value = state.ingredientsText,
                            onValueChange = viewModel::onIngredientsTextChange,
                            placeholder = { Text("Ex: ovos, tomate, queijo minas, frango desfiado, cebola...") },
                            minLines = 3,
                            maxLines = 5,
                            trailingIcon = if (voiceAvailable) {
                                {
                                    IconButton(
                                        onClick = {
                                            try {
                                                voiceLauncher.launch(
                                                    VoiceInputHelper.buildPtBrSpeechIntent("Fale os ingredientes disponíveis"),
                                                )
                                            } catch (_: ActivityNotFoundException) {
                                                viewModel.reportMediaError("Entrada por voz indisponível.")
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Mic,
                                            contentDescription = "Falar ingredientes",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (state.hasAttachedPhoto && previewBitmap != null) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Image(
                                    bitmap = previewBitmap!!.asImageBitmap(),
                                    contentDescription = "Foto da geladeira",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(150.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                                IconButton(
                                    onClick = {
                                        previewBitmap = null
                                        viewModel.clearPhoto()
                                    },
                                    modifier = Modifier.align(Alignment.TopEnd),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Remover foto",
                                            modifier = Modifier.padding(4.dp),
                                        )
                                    }
                                }
                            }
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
                                        takePictureLauncher.launch(temp.uri)
                                    } catch (_: ActivityNotFoundException) {
                                        TempCameraFileHelper.deleteQuietly(temp.file)
                                        pendingCameraFile = null
                                        viewModel.reportMediaError("Câmera indisponível neste aparelho.")
                                    }
                                },
                                enabled = !state.isGenerating,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Foto")
                            }
                            OutlinedButton(
                                onClick = {
                                    pickImageLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                enabled = !state.isGenerating,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Galeria")
                            }
                        }

                        Button(
                            onClick = viewModel::generateRecipes,
                            enabled = !state.isGenerating,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (state.isOnline) "Gerar receitas [IA]" else "Gerar receitas (offline)")
                        }

                        if (state.isGenerating) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            itemsIndexed(
                items = state.suggestions,
                key = { index, item -> "${index}_${item.candidate.title}" },
            ) { index, item ->
                val isSaved = index in state.savedRecipeIds
                val perServing = item.breakdown.perServing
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
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = item.candidate.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = "${perServing.kcal.roundToInt()} kcal/porção",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Text(
                            text = "P ${perServing.proteinG.roundToInt()}g • C ${perServing.carbsG.roundToInt()}g • G ${perServing.fatG.roundToInt()}g (${item.candidate.servingsYield.roundToInt()} porção/ões)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (item.candidate.ingredients.isNotEmpty()) {
                            HorizontalDivider(color = macroColors.cardBorderColor.copy(alpha = 0.6f))
                            item.candidate.ingredients.forEach { ing ->
                                Text(
                                    text = "• ${ing.name} (${ing.amountInGrams.roundToInt()}g)",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }

                        if (item.candidate.prepInstructions.isNotBlank()) {
                            Text(
                                text = item.candidate.prepInstructions,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.saveRecipeToLibrary(index) },
                                enabled = !isSaved,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(
                                    imageVector = if (isSaved) Icons.Outlined.BookmarkAdded else Icons.Outlined.BookmarkAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isSaved) "Salva" else "Salvar")
                            }
                            Button(
                                onClick = { pendingLogIndex = index },
                                modifier = Modifier.weight(1.2f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Registrar hoje")
                            }
                        }
                    }
                }
            }

            item(key = "bottom_space") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    pendingLogIndex?.let { index ->
        var chosenMeal by remember { mutableStateOf(MealType.LUNCH) }
        AlertDialog(
            onDismissRequest = { pendingLogIndex = null },
            title = { Text("Registrar receita hoje") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Escolha a refeição para lançar 1 porção:",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MealType.entries.forEach { meal ->
                            FilterChip(
                                selected = chosenMeal == meal,
                                onClick = { chosenMeal = meal },
                                label = { Text(meal.labelPtBr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.logRecipeDirectly(index = index, mealType = chosenMeal)
                        pendingLogIndex = null
                    },
                ) {
                    Text("Confirmar")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingLogIndex = null }) { Text("Cancelar") }
            },
        )
    }
}
