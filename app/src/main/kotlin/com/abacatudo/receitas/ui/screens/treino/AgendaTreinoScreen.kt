package com.abacatudo.receitas.ui.screens.treino

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.WorkoutCalendarDayState
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import com.abacatudo.receitas.domain.model.isoWeekdayShortPtBr
import com.abacatudo.receitas.ui.components.CheckinPhotoBox
import com.abacatudo.receitas.ui.components.CreateWorkoutCheckinDialog
import com.abacatudo.receitas.ui.components.FullScreenCheckinPhotoDialog
import com.abacatudo.receitas.ui.components.WorkoutBadgePill
import com.abacatudo.receitas.ui.components.WorkoutSyncStatusBadge
import com.abacatudo.receitas.ui.components.formatShortDateBr
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Tela completa da Agenda de Treinos: calendário visual, registro por foto, descanso e lembretes locais. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaTreinoScreen(
    viewModel: AgendaTreinoViewModel,
    imageCompressor: ImageCompressor,
    openCheckinOnStart: Boolean = false,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val macroColors = LocalAbacatudoColors.current

    var showCreateCheckinModal by remember { mutableStateOf(openCheckinOnStart) }
    var showScheduleSettingsModal by remember { mutableStateOf(false) }
    var fullScreenCheckin by remember { mutableStateOf<WorkoutCheckin?>(null) }
    var editGroupsCheckin by remember { mutableStateOf<WorkoutCheckin?>(null) }

    LaunchedEffect(state.feedbackMessage, state.errorMessage) {
        val msg = state.feedbackMessage ?: state.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Agenda de Treinos") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    if (state.isAuthenticated) {
                        IconButton(onClick = viewModel::syncPendingNow) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = "Sincronizar")
                        }
                    }
                    IconButton(onClick = { showScheduleSettingsModal = true }) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Configurar agenda e lembrete")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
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

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Card de progresso semanal + Streak
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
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
                            Column {
                                Text(
                                    text = "Semana: ${state.weeklyCompleted}/${state.weeklyGoal} treino(s)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Maior sequência: ${state.longestStreak} treino(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = macroColors.pitAccentColor.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = "Sequência ${state.currentStreak} 🔥",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = macroColors.pitAccentColor,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = {
                                (state.weeklyCompleted.toFloat() / state.weeklyGoal.coerceAtLeast(1).toFloat())
                                    .coerceIn(0f, 1f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val daysSummary = if (state.schedule.plannedWeekdays.isEmpty()) {
                                "Meta livre semanal"
                            } else {
                                state.schedule.plannedWeekdays.sorted().joinToString(" • ") { isoWeekdayShortPtBr(it) }
                            }
                            Text(
                                text = "Agenda: $daysSummary",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = if (state.schedule.reminderEnabled) "Lembrete ${state.schedule.reminderTime}" else "Lembrete desligado",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Calendário mensal visual com miniaturas
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MonthHeaderBar(
                            month = state.displayedMonth,
                            onPrev = viewModel::previousMonth,
                            onNext = viewModel::nextMonth,
                        )

                        Row(modifier = Modifier.fillMaxWidth()) {
                            listOf("S", "T", "Q", "Q", "S", "S", "D").forEach { d ->
                                Text(
                                    text = d,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        val weeks = state.calendarCells.chunked(7)
                        weeks.forEach { week ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                week.forEach { cell ->
                                    CalendarDayCellView(
                                        cell = cell,
                                        selected = cell.date.toString() == state.selectedDate,
                                        photoRevision = state.photoRevision,
                                        ensureCached = viewModel::ensureCheckinPhotoCached,
                                        onClick = { viewModel.selectDate(cell.date) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Painel do dia selecionado
            item {
                val isFutureSelected = state.selectedDate > state.todayDate
                val hasManualOverride = state.selectedDate in state.overrides
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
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
                            Column {
                                Text(
                                    text = "Dia ${formatShortDateBr(state.selectedDate)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Status: ${state.selectedDateState.labelPtBr}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!isFutureSelected) {
                                Button(onClick = { showCreateCheckinModal = true }) {
                                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (state.selectedDateCheckins.isEmpty()) "Confirmar foto" else "+ Foto")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.selectedDateState != WorkoutCalendarDayState.REST && state.selectedDateCheckins.isEmpty()) {
                                OutlinedButton(
                                    onClick = { viewModel.setDateOverride(state.selectedDate, WorkoutOverrideStatus.REST) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Outlined.Bedtime, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Marcar descanso")
                                }
                            }
                            if (state.selectedDateState == WorkoutCalendarDayState.FREE) {
                                OutlinedButton(
                                    onClick = { viewModel.setDateOverride(state.selectedDate, WorkoutOverrideStatus.PLANNED) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Outlined.EditCalendar, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Agendar treino")
                                }
                            }
                            if (hasManualOverride) {
                                TextButton(
                                    onClick = { viewModel.setDateOverride(state.selectedDate, null) },
                                ) {
                                    Text("Limpar marcação")
                                }
                            }
                        }
                    }
                }
            }

            if (state.selectedDateCheckins.isEmpty()) {
                item {
                    Text(
                        text = if (state.selectedDate > state.todayDate) {
                            "Data futura — o check-in por foto fica disponível no próprio dia ou retroativamente."
                        } else {
                            "Nenhum check-in registrado neste dia ainda."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            } else {
                items(state.selectedDateCheckins, key = { it.id }) { chk ->
                    SelectedDayCheckinCard(
                        checkin = chk,
                        availableGroups = state.availableGroups,
                        isAuthenticated = state.isAuthenticated,
                        photoRevision = state.photoRevision,
                        ensureCached = viewModel::ensureCheckinPhotoCached,
                        onOpenPhoto = { fullScreenCheckin = chk },
                        onPublishGroups = { editGroupsCheckin = chk },
                        onDelete = { viewModel.deleteCheckin(chk.id) },
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCreateCheckinModal) {
        CreateWorkoutCheckinDialog(
            initialDate = if (state.selectedDate <= state.todayDate) state.selectedDate else state.todayDate,
            todayDate = state.todayDate,
            availableGroups = state.availableGroups,
            isAuthenticated = state.isAuthenticated,
            imageCompressor = imageCompressor,
            isSubmitting = state.isWorking,
            onDismiss = { showCreateCheckinModal = false },
            onConfirm = { date, cat, dur, cap, bytes, src, exif, gids ->
                viewModel.createCheckinWithPhoto(date, cat, dur, cap, bytes, src, exif, gids)
                showCreateCheckinModal = false
            },
        )
    }

    if (showScheduleSettingsModal) {
        ScheduleSettingsDialog(
            current = state.schedule,
            onDismiss = { showScheduleSettingsModal = false },
            onSave = { weekdays, goal, remEnabled, remTime, shareGroups ->
                viewModel.saveScheduleSettings(weekdays, goal, remEnabled, remTime, shareGroups)
                showScheduleSettingsModal = false
            },
        )
    }

    fullScreenCheckin?.let { chk ->
        FullScreenCheckinPhotoDialog(
            checkin = chk,
            authorName = "Meu treino",
            photoRevision = state.photoRevision,
            ensureCached = viewModel::ensureCheckinPhotoCached,
            onDismiss = { fullScreenCheckin = null },
        )
    }

    editGroupsCheckin?.let { chk ->
        PublishToGroupsDialog(
            checkin = chk,
            availableGroups = state.availableGroups,
            isAuthenticated = state.isAuthenticated,
            onDismiss = { editGroupsCheckin = null },
            onConfirm = { gids ->
                viewModel.updateCheckinGroups(chk.id, gids)
                editGroupsCheckin = null
            },
        )
    }
}

@Composable
private fun MonthHeaderBar(
    month: YearMonth,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val ptBr = Locale.forLanguageTag("pt-BR")
    val monthName = month.month.getDisplayName(TextStyle.FULL, ptBr).replaceFirstChar { it.titlecase(ptBr) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrev) {
            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Mês anterior")
        }
        Text(
            text = "$monthName de ${month.year}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        IconButton(onClick = onNext) {
            Icon(Icons.Outlined.ChevronRight, contentDescription = "Próximo mês")
        }
    }
}

@Composable
private fun CalendarDayCellView(
    cell: AgendaCalendarDayCell,
    selected: Boolean,
    photoRevision: Int,
    ensureCached: suspend (WorkoutCheckin) -> java.io.File?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val macroColors = LocalAbacatudoColors.current
    val firstCheckin = cell.checkins.firstOrNull()
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        cell.isToday -> macroColors.pitAccentColor
        cell.state == WorkoutCalendarDayState.PLANNED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        cell.state == WorkoutCalendarDayState.MISSED -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        else -> Color.Transparent
    }
    val bgColor = when (cell.state) {
        WorkoutCalendarDayState.COMPLETED -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        WorkoutCalendarDayState.REST -> macroColors.waterColor.copy(alpha = 0.14f)
        WorkoutCalendarDayState.PLANNED -> macroColors.pitAccentColor.copy(alpha = 0.10f)
        WorkoutCalendarDayState.MISSED -> MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
        WorkoutCalendarDayState.SKIPPED,
        WorkoutCalendarDayState.FREE -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
    }

    Box(
        modifier = modifier
            .aspectRatio(0.95f)
            .alpha(if (cell.isCurrentMonth) 1f else 0.42f)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(
                width = if (selected || cell.isToday) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(3.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (firstCheckin != null) {
            CheckinPhotoBox(
                checkin = firstCheckin,
                photoRevision = photoRevision,
                ensureCached = ensureCached,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(2.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cell.date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = cell.date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected || cell.isToday) FontWeight.Bold else FontWeight.Medium,
                )
                if (cell.state == WorkoutCalendarDayState.REST) {
                    Text("💤", style = MaterialTheme.typography.labelSmall)
                } else if (cell.state == WorkoutCalendarDayState.PLANNED) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedDayCheckinCard(
    checkin: WorkoutCheckin,
    availableGroups: List<GroupSummary>,
    isAuthenticated: Boolean,
    photoRevision: Int,
    ensureCached: suspend (WorkoutCheckin) -> java.io.File?,
    onOpenPhoto: () -> Unit,
    onPublishGroups: () -> Unit,
    onDelete: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val groupNames = remember(checkin.groupIds, availableGroups) {
        val map = availableGroups.associateBy { it.id }
        checkin.groupIds.mapNotNull { map[it]?.name }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CheckinPhotoBox(
                    checkin = checkin,
                    photoRevision = photoRevision,
                    ensureCached = ensureCached,
                    shape = RoundedCornerShape(12.dp),
                    onClick = onOpenPhoto,
                    modifier = Modifier.size(80.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = checkin.category.labelPtBr + (checkin.durationMin?.let { " • $it min" } ?: ""),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (checkin.caption.isNotBlank()) {
                        Text(checkin.caption, style = MaterialTheme.typography.bodySmall)
                    }
                    WorkoutSyncStatusBadge(checkin.syncStatus)
                    if (groupNames.isNotEmpty()) {
                        Text(
                            text = "Grupos: ${groupNames.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                checkin.badges.forEach { badge -> WorkoutBadgePill(badge) }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isAuthenticated && availableGroups.isNotEmpty()) {
                    TextButton(onClick = onPublishGroups) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (checkin.groupIds.isEmpty()) "Publicar em grupos" else "Editar grupos")
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Excluir check-in",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleSettingsDialog(
    current: WorkoutSchedule,
    onDismiss: () -> Unit,
    onSave: (
        plannedWeekdays: Set<Int>,
        weeklyGoal: Int,
        reminderEnabled: Boolean,
        reminderTime: String,
        shareScheduleWithGroups: Boolean,
    ) -> Unit,
) {
    val context = LocalContext.current
    var weekdays by remember { mutableStateOf(current.plannedWeekdays) }
    var weeklyGoal by remember { mutableIntStateOf(current.weeklyGoal) }
    var reminderEnabled by remember { mutableStateOf(current.reminderEnabled) }
    var reminderTime by remember { mutableStateOf(current.reminderTime) }
    var shareGroups by remember { mutableStateOf(current.shareScheduleWithGroups) }
    var permissionHint by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            permissionHint = "Permissão de notificação negada. Você ainda pode usar a agenda normalmente e ativar notificações nas configurações do Android."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configurar Agenda de Treinos") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Dias planejados na semana", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { dow ->
                        val selected = dow in weekdays
                        FilterChip(
                            selected = selected,
                            onClick = {
                                weekdays = if (selected) weekdays - dow else weekdays + dow
                            },
                            label = { Text(isoWeekdayShortPtBr(dow)) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            },
                        )
                    }
                }

                Text("Meta semanal: $weeklyGoal treino(s)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { goal ->
                        FilterChip(
                            selected = weeklyGoal == goal,
                            onClick = { weeklyGoal = goal },
                            label = { Text("${goal}x") },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Lembrete local nos dias agendados", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { enabled ->
                            reminderEnabled = enabled
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!granted) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        },
                    )
                }

                if (reminderEnabled) {
                    OutlinedTextField(
                        value = reminderTime,
                        onValueChange = { reminderTime = it.take(5) },
                        label = { Text("Horário do lembrete (HH:mm)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                permissionHint?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Compartilhar dias agendados com grupos (permite cutucadas)",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Switch(checked = shareGroups, onCheckedChange = { shareGroups = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sanitizedTime = if (Regex("""^\d{2}:\d{2}$""").matches(reminderTime.trim())) {
                        reminderTime.trim()
                    } else {
                        "18:00"
                    }
                    onSave(weekdays, weeklyGoal, reminderEnabled, sanitizedTime, shareGroups)
                },
            ) { Text("Salvar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun PublishToGroupsDialog(
    checkin: WorkoutCheckin,
    availableGroups: List<GroupSummary>,
    isAuthenticated: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var selected by remember { mutableStateOf(checkin.groupIds.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Publicar em grupos privados") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isAuthenticated || availableGroups.isEmpty()) {
                    Text("Entre na conta e participe de um grupo na aba Amigos para publicar este check-in.")
                } else {
                    availableGroups.forEach { grp ->
                        val checked = grp.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selected = if (checked) selected - grp.id else selected + grp.id },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on -> selected = if (on) selected + grp.id else selected - grp.id },
                            )
                            Text(grp.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selected.toList()) }, enabled = isAuthenticated && availableGroups.isNotEmpty()) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
