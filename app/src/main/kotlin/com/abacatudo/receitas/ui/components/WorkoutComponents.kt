package com.abacatudo.receitas.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.abacatudo.receitas.core.media.ImageCompressionResult
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.WorkoutBadge
import com.abacatudo.receitas.domain.model.WorkoutCalendarDayState
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutDaySummary
import com.abacatudo.receitas.domain.model.WorkoutDietCorrelation
import com.abacatudo.receitas.domain.model.WorkoutMemberRankingRow
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutRankingCriterion
import com.abacatudo.receitas.domain.model.WorkoutSyncStatus
import com.abacatudo.receitas.domain.model.resolveWorkoutBadges
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

fun workoutCategoryIcon(category: WorkoutCategory): ImageVector = when (category) {
    WorkoutCategory.STRENGTH -> Icons.Outlined.FitnessCenter
    WorkoutCategory.CARDIO -> Icons.Outlined.LocalFireDepartment
    WorkoutCategory.RUNNING -> Icons.AutoMirrored.Outlined.DirectionsRun
    WorkoutCategory.SPORT -> Icons.Outlined.SportsSoccer
    WorkoutCategory.MOBILITY -> Icons.Outlined.SelfImprovement
    WorkoutCategory.OTHER -> Icons.Outlined.Timer
}

/** Cria URI temporária via FileProvider (`camera_temp/`) para capturar foto de check-in com a câmera. */
fun createWorkoutCameraUri(context: Context): Uri {
    val cameraDir = File(context.cacheDir, "camera_temp").apply { mkdirs() }
    val photoFile = File(cameraDir, "checkin_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        photoFile,
    )
}

/** Selo transparente de procedência/data do check-in por foto. */
@Composable
fun WorkoutBadgePill(
    badge: WorkoutBadge,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    val (bg, fg) = when (badge) {
        WorkoutBadge.LIVE -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        WorkoutBadge.GALLERY -> macroColors.waterColor.copy(alpha = 0.16f) to macroColors.waterColor
        WorkoutBadge.RETROACTIVE -> macroColors.pitAccentColor.copy(alpha = 0.18f) to macroColors.pitAccentColor
        WorkoutBadge.EXIF_OTHER_DAY -> MaterialTheme.colorScheme.error.copy(alpha = 0.14f) to MaterialTheme.colorScheme.error
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg,
    ) {
        Text(
            text = badge.labelPtBr,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** Carrega e exibe a foto de check-in (disco local ou download autenticado via [ensureCached]). */
@Composable
fun CheckinPhotoBox(
    checkin: WorkoutCheckin,
    photoRevision: Int,
    ensureCached: suspend (WorkoutCheckin) -> File?,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    onClick: (() -> Unit)? = null,
) {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        checkin.id,
        checkin.localPhotoPath,
        checkin.remotePhotoPath,
        photoRevision,
    ) {
        value = withContext(Dispatchers.IO) {
            val file = checkin.localPhotoPath?.let(::File)?.takeIf { it.exists() }
                ?: ensureCached(checkin)
            if (file != null && file.exists()) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
            } else {
                null
            }
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "Foto do treino (${checkin.category.labelPtBr})",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = workoutCategoryIcon(checkin.category),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Visualização da foto de check-in em tela cheia com selos transparentes e legenda. */
@Composable
fun FullScreenCheckinPhotoDialog(
    checkin: WorkoutCheckin,
    authorName: String,
    photoRevision: Int,
    ensureCached: suspend (WorkoutCheckin) -> File?,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f)),
            color = Color.Black.copy(alpha = 0.92f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = authorName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = "${formatShortDateBr(checkin.workoutDate)} • ${checkin.category.labelPtBr}" +
                                (checkin.durationMin?.let { " • $it min" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Fechar", tint = Color.White)
                    }
                }

                CheckinPhotoBox(
                    checkin = checkin,
                    photoRevision = photoRevision,
                    ensureCached = ensureCached,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 12.dp),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        checkin.badges.forEach { badge -> WorkoutBadgePill(badge = badge) }
                    }
                    if (checkin.caption.isNotBlank()) {
                        Text(
                            text = checkin.caption,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                        )
                    }
                }
            }
        }
    }
}

/** Modal completo de criação de check-in por foto (≤ 300 KB) com publicação em 0..N grupos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateWorkoutCheckinDialog(
    initialDate: String,
    todayDate: String,
    availableGroups: List<GroupSummary>,
    isAuthenticated: Boolean,
    initialSelectedGroupIds: Set<String> = availableGroups.map { it.id }.toSet(),
    imageCompressor: ImageCompressor,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (
        workoutDate: String,
        category: WorkoutCategory,
        durationMin: Int?,
        caption: String,
        jpegBytes: ByteArray,
        photoSource: WorkoutPhotoSource,
        exifTakenAtIso: String?,
        groupIds: List<String>,
    ) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedDate by remember { mutableStateOf(initialDate.coerceAtMost(todayDate)) }
    var category by remember { mutableStateOf(WorkoutCategory.STRENGTH) }
    var durationInput by remember { mutableStateOf("") }
    var captionInput by remember { mutableStateOf("") }
    var selectedGroups by remember { mutableStateOf(initialSelectedGroupIds) }
    var photoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var photoSource by remember { mutableStateOf(WorkoutPhotoSource.CAMERA) }
    var exifTakenAt by remember { mutableStateOf<String?>(null) }
    var isCompressing by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val handleCompressedUri: (Uri, WorkoutPhotoSource) -> Unit = { uri, source ->
        isCompressing = true
        photoError = null
        scope.launch {
            when (val res = imageCompressor.compressCheckinFromUri(context, uri)) {
                is ImageCompressionResult.Success -> {
                    photoBytes = res.jpegBytes
                    photoSource = source
                    exifTakenAt = res.exifTakenAtIso
                }
                is ImageCompressionResult.Error -> {
                    photoError = res.messagePtBr
                }
            }
            isCompressing = false
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) {
            handleCompressedUri(uri, WorkoutPhotoSource.CAMERA)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            handleCompressedUri(uri, WorkoutPhotoSource.GALLERY)
        }
    }

    val previewBitmap = remember(photoBytes) {
        photoBytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
    }
    val previewBadges = remember(photoBytes, photoSource, selectedDate, todayDate, exifTakenAt) {
        if (photoBytes == null) emptyList()
        else resolveWorkoutBadges(photoSource, selectedDate, todayDate, exifTakenAt)
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text("Confirmar treino com foto") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val uri = createWorkoutCameraUri(context)
                            pendingCameraUri = uri
                            cameraLauncher.launch(uri)
                        },
                        enabled = !isCompressing && !isSubmitting,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Câmera")
                    }
                    OutlinedButton(
                        onClick = {
                            galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        enabled = !isCompressing && !isSubmitting,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Galeria")
                    }
                }

                if (isCompressing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Comprimindo foto para ≤ 300 KB...", style = MaterialTheme.typography.bodySmall)
                    }
                }

                previewBitmap?.let { bmp ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    ) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Prévia da foto",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        previewBadges.forEach { badge -> WorkoutBadgePill(badge) }
                        photoBytes?.let { b ->
                            Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Text(
                                    text = "${b.size / 1024} KB",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }

                photoError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                // Seletor rápido de data (hoje ou datas recentes / data vinda do calendário)
                val parsedToday = remember(todayDate) { LocalDate.parse(todayDate) }
                val dateOptions = remember(parsedToday, initialDate) {
                    val base = mutableListOf(
                        parsedToday.toString() to "Hoje",
                        parsedToday.minusDays(1).toString() to "Ontem",
                        parsedToday.minusDays(2).toString() to formatShortDateBr(parsedToday.minusDays(2).toString()),
                    )
                    if (initialDate <= todayDate && base.none { it.first == initialDate }) {
                        base.add(0, initialDate to formatShortDateBr(initialDate))
                    }
                    base
                }
                Text("Data do treino", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    dateOptions.forEach { (dateStr, label) ->
                        FilterChip(
                            selected = selectedDate == dateStr,
                            onClick = { selectedDate = dateStr },
                            label = { Text(label) },
                        )
                    }
                }

                Text("Modalidade", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WorkoutCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.labelPtBr) },
                        )
                    }
                }

                OutlinedTextField(
                    value = durationInput,
                    onValueChange = { durationInput = it.filter(Char::isDigit).take(3) },
                    label = { Text("Duração em minutos (opcional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = captionInput,
                    onValueChange = { captionInput = it.take(240) },
                    label = { Text("Observação curta (opcional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Compartilhar com grupos (1 foto → vários grupos)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!isAuthenticated || availableGroups.isEmpty()) {
                    Text(
                        text = "Sem grupos conectados no momento — o check-in será salvo na sua Agenda pessoal e poderá ser publicado em grupos depois.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    availableGroups.forEach { grp ->
                        val checked = grp.id in selectedGroups
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedGroups = if (checked) selectedGroups - grp.id else selectedGroups + grp.id
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    selectedGroups = if (on) selectedGroups + grp.id else selectedGroups - grp.id
                                },
                            )
                            Text(
                                text = grp.name,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bytes = photoBytes ?: return@Button
                    val duration = durationInput.toIntOrNull()?.takeIf { it in 1..600 }
                    onConfirm(
                        selectedDate,
                        category,
                        duration,
                        captionInput.trim(),
                        bytes,
                        photoSource,
                        exifTakenAt,
                        if (isAuthenticated) selectedGroups.toList() else emptyList(),
                    )
                },
                enabled = photoBytes != null && !isCompressing && !isSubmitting,
            ) {
                Text(if (isSubmitting) "Salvando..." else "Confirmar treino")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text("Cancelar")
            }
        },
    )
}

/** Card resumido da Agenda de Treinos exibido na aba Hoje. */
@Composable
fun HojeWorkoutCard(
    summary: WorkoutDaySummary,
    onConfirmPhotoClick: () -> Unit,
    onOpenAgendaClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    val (statusLabel, statusBg, statusFg) = when (summary.state) {
        WorkoutCalendarDayState.COMPLETED -> Triple(
            "Treino confirmado ✓",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        WorkoutCalendarDayState.PLANNED -> Triple(
            "Treino agendado",
            macroColors.pitAccentColor.copy(alpha = 0.16f),
            macroColors.pitAccentColor,
        )
        WorkoutCalendarDayState.REST -> Triple(
            "Dia de descanso",
            macroColors.waterColor.copy(alpha = 0.16f),
            macroColors.waterColor,
        )
        WorkoutCalendarDayState.MISSED -> Triple(
            "Sem foto na data",
            MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
            MaterialTheme.colorScheme.error,
        )
        WorkoutCalendarDayState.SKIPPED,
        WorkoutCalendarDayState.FREE -> Triple(
            "Dia livre",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FitnessCenter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Agenda de Treinos",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Surface(shape = RoundedCornerShape(999.dp), color = statusBg) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Semana: ${summary.weeklyCompletedDays}/${summary.weeklyGoal} treino(s)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "Sequência: ${summary.currentStreak} 🔥",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = macroColors.pitAccentColor,
                )
            }

            val weekFraction = (summary.weeklyCompletedDays.toFloat() / summary.weeklyGoal.coerceAtLeast(1).toFloat())
                .coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { weekFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            if (summary.pendingSyncCount > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${summary.pendingSyncCount} treino(s) aguardando conexão para enviar ao grupo",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onConfirmPhotoClick,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (summary.checkinsForDate.isNotEmpty()) "+ Foto" else "Confirmar foto")
                }
                OutlinedButton(
                    onClick = onOpenAgendaClick,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ver agenda")
                }
            }
        }
    }
}

/** Gráfico comparativo de constância nos treinos dentro dos grupos privados. */
@Composable
fun WorkoutComparisonBarChart(
    rows: List<WorkoutMemberRankingRow>,
    criterion: WorkoutRankingCriterion,
    modifier: Modifier = Modifier,
) {
    val activeRows = remember(rows) { rows.filter { it.hasRealData }.take(8) }
    if (activeRows.isEmpty()) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        ) {
            Text(
                text = "Nenhum check-in de treino registrado neste período ainda.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp),
            )
        }
        return
    }

    val barColor = MaterialTheme.colorScheme.primary
    val topColor = LocalAbacatudoColors.current.pitAccentColor
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

    fun rawVal(r: WorkoutMemberRankingRow): Double = when (criterion) {
        WorkoutRankingCriterion.TRAINED_DAYS -> r.trainedDays.toDouble()
        WorkoutRankingCriterion.LONGEST_STREAK -> r.longestStreak.toDouble()
        WorkoutRankingCriterion.SCHEDULE_ADHERENCE -> r.scheduleAdherencePercent ?: 0.0
        WorkoutRankingCriterion.TOTAL_CHECKINS -> r.totalCheckins.toDouble()
    }

    fun formatVal(r: WorkoutMemberRankingRow): String = when (criterion) {
        WorkoutRankingCriterion.TRAINED_DAYS -> "${r.trainedDays} dia(s)"
        WorkoutRankingCriterion.LONGEST_STREAK -> "${r.longestStreak} seq."
        WorkoutRankingCriterion.SCHEDULE_ADHERENCE -> r.scheduleAdherencePercent?.let { "${it.roundToInt()}%" } ?: "-"
        WorkoutRankingCriterion.TOTAL_CHECKINS -> "${r.totalCheckins} check-in(s)"
    }

    val maxVal = remember(activeRows, criterion) {
        max(1.0, activeRows.maxOfOrNull { rawVal(it) } ?: 1.0)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        activeRows.forEachIndexed { index, row ->
            val value = rawVal(row).coerceAtLeast(0.0)
            val fraction = (value / maxVal).toFloat().coerceIn(0.05f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${row.rank ?: "-"}º ${row.member.profile.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatVal(row),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (index == 0) topColor else barColor,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(trackColor),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (index == 0) topColor else barColor),
                    )
                }
            }
        }
    }
}

/** Card de correlação real Treino × Dieta × Evolução na aba Histórico. */
@Composable
fun WorkoutCorrelationCard(
    correlation: WorkoutDietCorrelation,
    periodLabel: String,
    onOpenAgendaClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.FitnessCenter, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Treino × Dieta × Evolução",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Últimos $periodLabel • ${correlation.totalWorkoutDaysInPeriod} dia(s) com treino",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (onOpenAgendaClick != null) {
                    TextButton(onClick = onOpenAgendaClick) {
                        Text("Agenda")
                    }
                }
            }

            if (correlation.workoutDays == null && correlation.nonWorkoutDays == null) {
                Text(
                    text = "Registre refeições/água e confirme treinos com foto na agenda para comparar seus indicadores reais.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CorrelationBucketBox(
                        title = "Dias com treino",
                        stats = correlation.workoutDays,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    CorrelationBucketBox(
                        title = "Dias sem treino",
                        stats = correlation.nonWorkoutDays,
                        accent = macroColors.waterColor,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (correlation.weeklyPoints.isNotEmpty()) {
                    HorizontalDivider(color = macroColors.cardBorderColor)
                    val metCount = correlation.weeklyPoints.count { it.goalMet }
                    Text(
                        text = "Semanas com peso registrado: ${correlation.weeklyPoints.size} • Meta de treino batida em $metCount semana(s)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    correlation.avgWeightDeltaGoalMetWeeksKg?.let { delta ->
                        val sign = if (delta > 0) "+" else ""
                        Text(
                            text = String.format(
                                Locale.forLanguageTag("pt-BR"),
                                "Variação média semanal de peso (meta batida): %s%.2f kg",
                                sign,
                                delta,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CorrelationBucketBox(
    title: String,
    stats: com.abacatudo.receitas.domain.model.WorkoutDietBucketStats?,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.08f),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            if (stats == null) {
                Text(
                    text = "Sem registros",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text("${stats.daysCount} dia(s) reg.", style = MaterialTheme.typography.labelSmall)
                Text("${stats.avgKcal} kcal • ${stats.avgProteinG} g prot.", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text(
                    String.format(
                        Locale.forLanguageTag("pt-BR"),
                        "Água %.1f L • Aderência %d%%",
                        stats.avgWaterMl / 1000.0,
                        stats.calorieAdherencePercent.roundToInt(),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun WorkoutSyncStatusBadge(status: WorkoutSyncStatus) {
    val (label, icon, tint) = when (status) {
        WorkoutSyncStatus.SYNCED -> Triple("Sincronizado", Icons.Outlined.CheckCircle, MaterialTheme.colorScheme.primary)
        WorkoutSyncStatus.PENDING -> Triple("Aguardando envio", Icons.Outlined.CloudQueue, LocalAbacatudoColors.current.pitAccentColor)
        WorkoutSyncStatus.LOCAL_ONLY -> Triple("Só na agenda pessoal", Icons.Outlined.CalendarMonth, MaterialTheme.colorScheme.onSurfaceVariant)
        WorkoutSyncStatus.FAILED -> Triple("Falha no envio", Icons.Outlined.CloudOff, MaterialTheme.colorScheme.error)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}
