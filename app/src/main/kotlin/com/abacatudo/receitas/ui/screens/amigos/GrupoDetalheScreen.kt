package com.abacatudo.receitas.ui.screens.amigos

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.media.ImageCompressionResult
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.core.social.SocialShareHelper
import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.ChallengeParticipantProgress
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.GroupIconOption
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.GroupWorkoutFeedItem
import com.abacatudo.receitas.domain.model.MeetupRsvpStatus
import com.abacatudo.receitas.domain.model.MemberRankingRow
import com.abacatudo.receitas.domain.model.NudgeCandidate
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutMeetup
import com.abacatudo.receitas.domain.model.WorkoutMemberRankingRow
import com.abacatudo.receitas.domain.model.WorkoutRankingCriterion
import com.abacatudo.receitas.ui.components.CheckinPhotoBox
import com.abacatudo.receitas.ui.components.CreateWorkoutCheckinDialog
import com.abacatudo.receitas.ui.components.DailyMealsBreakdownSection
import com.abacatudo.receitas.ui.components.FullScreenCheckinPhotoDialog
import com.abacatudo.receitas.ui.components.GroupComparisonBarChart
import com.abacatudo.receitas.ui.components.GroupIconBadge
import com.abacatudo.receitas.ui.components.MemberEvolutionLineChart
import com.abacatudo.receitas.ui.components.RealtimeStatusChip
import com.abacatudo.receitas.ui.components.SocialAvatar
import com.abacatudo.receitas.ui.components.WorkoutBadgePill
import com.abacatudo.receitas.ui.components.WorkoutComparisonBarChart
import java.time.LocalDate
import com.abacatudo.receitas.ui.components.formatCriterionValue
import com.abacatudo.receitas.ui.components.formatRelativeEpochPtBr
import com.abacatudo.receitas.ui.components.formatShortDateBr
import com.abacatudo.receitas.ui.components.groupIconVector
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Tela de acompanhamento de Grupo Privado: dashboard comparativo, ranking por período/critério e participantes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GrupoDetalheScreen(
    viewModel: GrupoDetalheViewModel,
    imageCompressor: ImageCompressor,
    onBack: () -> Unit,
    onLeftGroup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showInviteModal by remember { mutableStateOf(false) }
    var showEditModal by remember { mutableStateOf(false) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showCreateWorkoutCheckinModal by remember { mutableStateOf(false) }
    var showCreateChallengeModal by remember { mutableStateOf(false) }
    var showCreateMeetupModal by remember { mutableStateOf(false) }
    var fullScreenFeedItem by remember { mutableStateOf<GroupWorkoutFeedItem?>(null) }
    var selectedMemberForHistory by remember { mutableStateOf<MemberRankingRow?>(null) }
    var memberForPermissionMenu by remember { mutableStateOf<GroupMemberItem?>(null) }
    var localClipboardMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.leftOrDeleted) {
        if (state.leftOrDeleted) {
            onLeftGroup()
        }
    }

    val groupPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = imageCompressor.compressFromUri(context, uri, maxDimensionPx = 640)
                if (res is ImageCompressionResult.Success) {
                    viewModel.uploadGroupAvatar(res.jpegBytes)
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.group?.name ?: "Grupo Privado",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    state.group?.let { grp ->
                        IconButton(
                            onClick = { SocialShareHelper.shareGroupInviteCode(context, grp.name, grp.inviteCode) },
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "Compartilhar código do grupo")
                        }
                        if (state.myRole.isAdminOrOwner) {
                            IconButton(onClick = { showInviteModal = true }) {
                                Icon(Icons.Outlined.PersonAdd, contentDescription = "Convidar amigo")
                            }
                            IconButton(onClick = { showEditModal = true }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Editar grupo")
                            }
                        }
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = "Atualizar")
                        }
                        IconButton(onClick = { showLeaveDialog = true }) {
                            Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = "Sair do grupo")
                        }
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

        val group = state.group
        if (group == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Grupo não encontrado ou você não faz mais parte dele.")
            }
            return@Scaffold
        }

        val macroColors = LocalAbacatudoColors.current

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Cabeçalho do grupo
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            GroupIconBadge(
                                iconKey = group.iconKey,
                                imagePath = group.imageUrl,
                                avatarRevision = state.avatarRevision,
                                loadAvatarBytes = viewModel::loadAvatarBytes,
                                size = 54.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (group.description.isNotBlank()) {
                                    Text(
                                        text = group.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "Privado • Criado em ${formatShortDateBr(group.createdAtIso.take(10))} • ${state.members.size} participante(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                modifier = Modifier.clickable {
                                    if (SocialShareHelper.copyToClipboard(context, "Código do grupo", group.inviteCode)) {
                                        localClipboardMsg = "Código ${group.inviteCode} copiado!"
                                    }
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Código: ${group.inviteCode}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar", modifier = Modifier.size(14.dp))
                                }
                            }
                            RealtimeStatusChip(
                                state = state.realtimeState,
                                isSyncing = state.isSyncing,
                                pendingCount = 0,
                                onClick = viewModel::refresh,
                            )
                        }
                    }
                }
            }

            val bannerMsg = localClipboardMsg ?: state.feedbackMessage
            if (bannerMsg != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                localClipboardMsg = null
                                viewModel.clearMessages()
                            },
                    ) {
                        Text(
                            text = bannerMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
            if (state.errorMessage != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = viewModel::clearMessages),
                    ) {
                        Text(
                            text = state.errorMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            // Seletor de sub-abas internas do grupo (Feed | Desafios | Ranking | Treinos Juntos)
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GroupDetailSubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = state.selectedSubTab == tab,
                            onClick = { viewModel.selectSubTab(tab) },
                            label = { Text(tab.labelPtBr) },
                        )
                    }
                }
            }

            if (state.selectedSubTab == GroupDetailSubTab.FEED) {
                item {
                    Button(
                        onClick = { showCreateWorkoutCheckinModal = true },
                        enabled = state.hasWorkoutModule,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Confirmar treino com foto neste grupo")
                    }
                }

                if (state.nudgeCandidatesToday.isNotEmpty()) {
                    item {
                        NudgeCandidatesCard(
                            candidates = state.nudgeCandidatesToday,
                            onNudge = viewModel::sendNudge,
                        )
                    }
                }

                if (state.feedItems.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, macroColors.cardBorderColor),
                        ) {
                            Text(
                                text = "Nenhum check-in de treino postado ainda neste grupo. Seja o primeiro a confirmar com foto!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(state.feedItems, key = { "feed_${it.checkin.id}" }) { item ->
                        GroupFeedCheckinCard(
                            item = item,
                            isMine = item.checkin.userId == state.myUserId,
                            avatarRevision = state.avatarRevision,
                            photoRevision = state.workoutPhotoRevision,
                            loadAvatarBytes = viewModel::loadAvatarBytes,
                            ensureCheckinPhotoCached = viewModel::ensureCheckinPhotoCached,
                            onOpenPhoto = { fullScreenFeedItem = item },
                            onDelete = { viewModel.deleteWorkoutCheckin(item.checkin.id) },
                        )
                    }
                }
            }

            if (state.selectedSubTab == GroupDetailSubTab.CHALLENGES) {
                item {
                    Button(
                        onClick = { showCreateChallengeModal = true },
                        enabled = state.hasWorkoutModule,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Criar novo desafio no grupo")
                    }
                }

                if (state.challengesWithProgress.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, macroColors.cardBorderColor),
                        ) {
                            Text(
                                text = "Nenhum desafio criado neste grupo ainda. Lance uma meta para o time!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(state.challengesWithProgress, key = { "ch_${it.first.id}" }) { (challenge, progress) ->
                        GroupChallengeCard(
                            challenge = challenge,
                            progress = progress,
                            canDelete = challenge.createdBy == state.myUserId || state.myRole.isAdminOrOwner,
                            onDelete = { viewModel.deleteChallenge(challenge.id) },
                        )
                    }
                }
            }

            if (state.selectedSubTab == GroupDetailSubTab.MEETUPS) {
                item {
                    Button(
                        onClick = { showCreateMeetupModal = true },
                        enabled = state.hasWorkoutModule,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Chamar GymBro (agendar treino junto)")
                    }
                }

                if (state.meetups.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, macroColors.cardBorderColor),
                        ) {
                            Text(
                                text = "Nenhum treino em conjunto agendado ainda. Convide um amigo do grupo!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(state.meetups, key = { "mp_${it.id}" }) { meetup ->
                        GroupMeetupCard(
                            meetup = meetup,
                            canDelete = meetup.creatorId == state.myUserId || state.myRole.isAdminOrOwner,
                            onRespond = { status -> viewModel.respondMeetup(meetup.id, status) },
                            onDelete = { viewModel.deleteMeetup(meetup.id) },
                        )
                    }
                }
            }

            if (state.selectedSubTab == GroupDetailSubTab.RANKING) {
                // Filtros de Modo (Dieta | Treino), Período e Critério
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, macroColors.cardBorderColor),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Ranking por", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GroupRankingMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = state.selectedRankingMode == mode,
                                        onClick = { viewModel.selectRankingMode(mode) },
                                        label = { Text(mode.labelPtBr) },
                                    )
                                }
                            }
                            Text("Período de análise", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                RankingPeriod.entries.forEach { period ->
                                    FilterChip(
                                        selected = state.selectedPeriod == period,
                                        onClick = { viewModel.selectPeriod(period) },
                                        label = { Text(period.labelPtBr) },
                                    )
                                }
                            }
                            Text("Critério do ranking", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            if (state.selectedRankingMode == GroupRankingMode.DIET) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    RankingCriterion.entries.forEach { criterion ->
                                        FilterChip(
                                            selected = state.selectedCriterion == criterion,
                                            onClick = { viewModel.selectCriterion(criterion) },
                                            label = { Text(criterion.labelPtBr) },
                                        )
                                    }
                                }
                                Text(
                                    text = "Baseado em registros reais do diário (calorias 60%–105% da meta, proteína ≥ 90% e hidratação ≥ 100%).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    WorkoutRankingCriterion.entries.forEach { criterion ->
                                        FilterChip(
                                            selected = state.selectedWorkoutCriterion == criterion,
                                            onClick = { viewModel.selectWorkoutCriterion(criterion) },
                                            label = { Text(criterion.labelPtBr) },
                                        )
                                    }
                                }
                                Text(
                                    text = "Baseado exclusivamente em check-ins de treino confirmados por foto.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (state.selectedRankingMode == GroupRankingMode.DIET) {
                    // Estatísticas coletivas + Gráfico comparativo de Dieta
                    state.collectiveStats?.let { stats ->
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, macroColors.cardBorderColor),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text("Dashboard Comparativo do Grupo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CollectiveStatPill("Ativos", "${stats.activeMembersCount}/${stats.totalMembersCount}", Modifier.weight(1f))
                                        CollectiveStatPill("Dias reg.", "${stats.totalLoggedDays}", Modifier.weight(1f))
                                        CollectiveStatPill(
                                            "Média",
                                            stats.averageAdherencePercent?.let { "${it.roundToInt()}%" } ?: "-",
                                            Modifier.weight(1f),
                                        )
                                        CollectiveStatPill(
                                            "Água",
                                            String.format(Locale.forLanguageTag("pt-BR"), "%.1fL", stats.totalWaterMl / 1000.0),
                                            Modifier.weight(1f),
                                        )
                                    }
                                    GroupComparisonBarChart(
                                        rows = state.rankingRows,
                                        criterion = state.selectedCriterion,
                                    )
                                    stats.lastUpdatedAtEpochMs?.let { ts ->
                                        Text(
                                            text = "Última atualização no grupo: ${formatRelativeEpochPtBr(ts)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Ranking do grupo (Dieta)
                    item {
                        Text(
                            text = "Ranking do Grupo (toque para ver histórico)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    items(state.rankingRows, key = { "rank_${it.member.profile.userId}" }) { row ->
                        RankingMemberCard(
                            row = row,
                            criterion = state.selectedCriterion,
                            isMe = row.member.profile.userId == state.myUserId,
                            avatarRevision = state.avatarRevision,
                            loadAvatarBytes = viewModel::loadAvatarBytes,
                            onClick = { selectedMemberForHistory = row },
                        )
                    }
                } else {
                    // Gráfico e Ranking de Constância nos Treinos
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, macroColors.cardBorderColor),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("Constância de Treinos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                WorkoutComparisonBarChart(
                                    rows = state.workoutRankingRows,
                                    criterion = state.selectedWorkoutCriterion,
                                )
                            }
                        }
                    }

                    items(state.workoutRankingRows, key = { "wrank_${it.member.profile.userId}" }) { row ->
                        WorkoutRankingMemberCard(
                            row = row,
                            isMe = row.member.profile.userId == state.myUserId,
                            avatarRevision = state.avatarRevision,
                            loadAvatarBytes = viewModel::loadAvatarBytes,
                        )
                    }
                }
            }

            // Lista de participantes e controle de permissões
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Participantes e Permissões (${state.members.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            items(state.members, key = { "mem_${it.profile.userId}" }) { member ->
                val canManage = state.myRole == GroupRole.OWNER && member.profile.userId != state.myUserId ||
                    (state.myRole == GroupRole.ADMIN && member.role == GroupRole.MEMBER && member.profile.userId != state.myUserId)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, macroColors.cardBorderColor),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SocialAvatar(
                            displayName = member.profile.displayName,
                            avatarPath = member.profile.avatarUrl,
                            avatarRevision = state.avatarRevision,
                            loadAvatarBytes = viewModel::loadAvatarBytes,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (member.profile.userId == state.myUserId) "${member.profile.displayName} (Você)" else member.profile.displayName,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = member.role.labelPtBr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (canManage) {
                            IconButton(onClick = { memberForPermissionMenu = member }) {
                                Icon(Icons.Outlined.Shield, contentDescription = "Gerenciar participante")
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    selectedMemberForHistory?.let { row ->
        MemberHistoryDialog(
            row = row,
            history = viewModel.resultsForMember(row.member.profile.userId),
            onDismiss = { selectedMemberForHistory = null },
        )
    }

    if (showInviteModal) {
        InviteFriendToGroupModal(
            friends = state.friendsToInvite,
            onInvite = { friendId ->
                viewModel.inviteFriend(friendId)
                showInviteModal = false
            },
            onDismiss = { showInviteModal = false },
        )
    }

    if (showEditModal && state.group != null) {
        EditGroupModal(
            group = state.group!!,
            onChangePhoto = {
                groupPhotoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onSave = { name, desc, iconKey ->
                viewModel.updateGroupDetails(name, desc, iconKey)
                showEditModal = false
            },
            onDismiss = { showEditModal = false },
        )
    }

    memberForPermissionMenu?.let { target ->
        AlertDialog(
            onDismissRequest = { memberForPermissionMenu = null },
            title = { Text("Gerenciar ${target.profile.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.myRole == GroupRole.OWNER) {
                        if (target.role == GroupRole.MEMBER) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.updateMemberRole(target.profile.userId, GroupRole.ADMIN)
                                    memberForPermissionMenu = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Promover a Admin") }
                        } else if (target.role == GroupRole.ADMIN) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.updateMemberRole(target.profile.userId, GroupRole.MEMBER)
                                    memberForPermissionMenu = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Rebaixar para Membro") }
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.updateMemberRole(target.profile.userId, GroupRole.OWNER)
                                memberForPermissionMenu = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Transferir posse de Dono") }
                    }
                    Button(
                        onClick = {
                            viewModel.removeMember(target.profile.userId)
                            memberForPermissionMenu = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Remover do grupo") }
                }
            },
            confirmButton = {
                TextButton(onClick = { memberForPermissionMenu = null }) { Text("Fechar") }
            },
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("Sair do grupo") },
            text = {
                val extra = if (state.myRole == GroupRole.OWNER) {
                    " Como você é o dono, a posse será transferida ao administrador/membro mais antigo (ou o grupo será encerrado se estiver vazio)."
                } else {
                    ""
                }
                Text("Deseja sair de \"${state.group?.name}\"?$extra")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.leaveGroup()
                        showLeaveDialog = false
                    },
                ) { Text("Sair") }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) { Text("Cancelar") }
            },
        )
    }

    if (showCreateWorkoutCheckinModal) {
        CreateWorkoutCheckinDialog(
            initialDate = state.todayDate,
            todayDate = state.todayDate,
            availableGroups = state.availableGroupsForCheckin,
            isAuthenticated = true,
            initialSelectedGroupIds = setOf(state.groupId()),
            imageCompressor = imageCompressor,
            isSubmitting = state.isWorking,
            onDismiss = { showCreateWorkoutCheckinModal = false },
            onConfirm = { date, cat, dur, cap, bytes, src, exif, gids ->
                viewModel.createWorkoutCheckin(date, cat, dur, cap, bytes, src, exif, gids)
                showCreateWorkoutCheckinModal = false
            },
        )
    }

    fullScreenFeedItem?.let { item ->
        FullScreenCheckinPhotoDialog(
            checkin = item.checkin,
            authorName = item.author.displayName,
            photoRevision = state.workoutPhotoRevision,
            ensureCached = viewModel::ensureCheckinPhotoCached,
            onDismiss = { fullScreenFeedItem = null },
        )
    }

    if (showCreateChallengeModal) {
        CreateChallengeModal(
            todayDate = state.todayDate,
            onDismiss = { showCreateChallengeModal = false },
            onConfirm = { title, target, mode, start, end ->
                viewModel.createChallenge(title, target, mode, start, end)
                showCreateChallengeModal = false
            },
        )
    }

    if (showCreateMeetupModal) {
        CreateMeetupModal(
            todayDate = state.todayDate,
            members = state.members.filter { it.profile.userId != state.myUserId },
            onDismiss = { showCreateMeetupModal = false },
            onConfirm = { title, date, time, loc, invitees ->
                viewModel.createMeetup(title, date, time, loc, invitees)
                showCreateMeetupModal = false
            },
        )
    }
}

private fun GrupoDetalheUiState.groupId(): String = group?.id.orEmpty()

@Composable
private fun RankingMemberCard(
    row: MemberRankingRow,
    criterion: RankingCriterion,
    isMe: Boolean,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    onClick: () -> Unit,
) {
    val border = LocalAbacatudoColors.current.cardBorderColor
    val highlightContainer = if (row.rank == 1 && row.hasRealData) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = highlightContainer),
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (row.hasRealData) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = row.rank?.let { "${it}º" } ?: "-",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (row.hasRealData) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SocialAvatar(
                displayName = row.member.profile.displayName,
                avatarPath = row.member.profile.avatarUrl,
                avatarRevision = avatarRevision,
                loadAvatarBytes = loadAvatarBytes,
                size = 42.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isMe) "${row.member.profile.displayName} (Você)" else row.member.profile.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.hasRealData) {
                    val bodyNote = buildList {
                        add("${row.loggedDaysCount}d")
                        add("${row.totalGoalsMet} metas")
                        row.latestWeightDeltaKg?.let {
                            val sign = if (it >= 0) "+" else ""
                            add("${sign}${String.format("%.1f", it)} kg")
                        }
                    }.joinToString(" • ")
                    Text(
                        text = bodyNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Sem registros no período",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (row.hasRealData) {
                Text(
                    text = formatCriterionValue(row, criterion),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun MemberHistoryDialog(
    row: MemberRankingRow,
    history: List<SharedDailyResult>,
    onDismiss: () -> Unit,
) {
    val historyDesc = remember(history) { history.sortedByDescending { it.resultDate }.take(15) }
    var expandedDate by remember(row.member.profile.userId, historyDesc) {
        mutableStateOf(historyDesc.firstOrNull { it.meals.isNotEmpty() }?.resultDate)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Histórico de ${row.member.profile.displayName}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MemberEvolutionLineChart(results = history)
                HorizontalDivider()
                if (historyDesc.isEmpty()) {
                    Text(
                        text = "Este participante ainda não compartilhou resultados reais.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    historyDesc.forEach { item ->
                        val hasMeals = item.meals.isNotEmpty()
                        val isExpanded = hasMeals && expandedDate == item.resultDate
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .then(
                                    if (hasMeals) {
                                        Modifier.clickable {
                                            expandedDate = if (isExpanded) null else item.resultDate
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = formatShortDateBr(item.resultDate),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val summary = buildList {
                                        item.kcalConsumed?.let { add("$it kcal") }
                                        item.proteinConsumedG?.let { add("${it.roundToInt()}g P") }
                                        item.waterConsumedMl?.let { add("${it} ml") }
                                    }.joinToString(" • ").ifBlank { "${item.mealEntryCount} registro(s)" }
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (hasMeals) {
                                        Text(
                                            text = if (isExpanded) {
                                                "Ocultar refeições"
                                            } else {
                                                "Ver ${item.meals.size} item(ns)"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = item.adherencePercent?.let { "${it.roundToInt()}%" } ?: "-",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (hasMeals) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                            contentDescription = if (isExpanded) "Ocultar refeições" else "Ver refeições",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }

                            if (isExpanded) {
                                DailyMealsBreakdownSection(meals = item.meals)
                            }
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

@Composable
private fun InviteFriendToGroupModal(
    friends: List<SocialProfile>,
    onInvite: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Convidar amigo para o grupo") },
        text = {
            if (friends.isEmpty()) {
                Text("Todos os seus amigos já participam deste grupo ou você ainda não adicionou amigos.")
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    friends.forEach { friend ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(friend.displayName, modifier = Modifier.weight(1f))
                            Button(onClick = { onInvite(friend.userId) }) {
                                Text("Convidar")
                            }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditGroupModal(
    group: com.abacatudo.receitas.domain.model.GroupSummary,
    onChangePhoto: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(group.name) }
    var description by remember { mutableStateOf(group.description) }
    var iconKey by remember { mutableStateOf(group.iconKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar grupo") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do grupo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descrição") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GroupIconOption.entries.forEach { opt ->
                        FilterChip(
                            selected = iconKey == opt.key,
                            onClick = { iconKey = opt.key },
                            leadingIcon = { Icon(groupIconVector(opt.key), contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(opt.labelPtBr) },
                        )
                    }
                }
                OutlinedButton(onClick = onChangePhoto, modifier = Modifier.fillMaxWidth()) {
                    Text("Alterar foto do grupo")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, description, iconKey) }, enabled = name.trim().length >= 2) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun CollectiveStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NudgeCandidatesCard(
    candidates: List<NudgeCandidate>,
    onNudge: (String) -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = macroColors.pitAccentColor, modifier = Modifier.size(18.dp))
                Text("Treino previsto hoje sem check-in", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            candidates.forEach { cand ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(cand.member.profile.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { onNudge(cand.member.profile.userId) },
                        enabled = !cand.alreadyNudgedToday,
                    ) {
                        Text(if (cand.alreadyNudgedToday) "Cutucado hoje" else "Cutucar")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupFeedCheckinCard(
    item: GroupWorkoutFeedItem,
    isMine: Boolean,
    avatarRevision: Int,
    photoRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    ensureCheckinPhotoCached: suspend (WorkoutCheckin) -> java.io.File?,
    onOpenPhoto: () -> Unit,
    onDelete: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val chk = item.checkin
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SocialAvatar(
                    displayName = item.author.displayName,
                    avatarPath = item.author.avatarUrl,
                    avatarRevision = avatarRevision,
                    loadAvatarBytes = loadAvatarBytes,
                    size = 40.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isMine) "${item.author.displayName} (Você)" else item.author.displayName,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${formatShortDateBr(chk.workoutDate)} • ${chk.category.labelPtBr}" +
                            (chk.durationMin?.let { " • $it min" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isMine) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Excluir check-in", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            CheckinPhotoBox(
                checkin = chk,
                photoRevision = photoRevision,
                ensureCached = ensureCheckinPhotoCached,
                shape = RoundedCornerShape(14.dp),
                onClick = onOpenPhoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp),
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chk.badges.forEach { badge -> WorkoutBadgePill(badge) }
            }

            if (chk.caption.isNotBlank()) {
                Text(chk.caption, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun GroupChallengeCard(
    challenge: GroupChallenge,
    progress: List<ChallengeParticipantProgress>,
    canDelete: Boolean,
    onDelete: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(challenge.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Meta: ${challenge.targetCount} (${challenge.countMode.labelPtBr}) • ${formatShortDateBr(challenge.startDate)} até ${formatShortDateBr(challenge.endDate)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (canDelete) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Excluir desafio", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            progress.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(row.member.profile.displayName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text(
                            text = "${row.currentCount}/${row.targetCount}" + if (row.completed) " ✓" else "",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (row.completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (row.percent / 100.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupMeetupCard(
    meetup: WorkoutMeetup,
    canDelete: Boolean,
    onRespond: (MeetupRsvpStatus) -> Unit,
    onDelete: () -> Unit,
) {
    val macroColors = LocalAbacatudoColors.current
    val goingCount = meetup.rsvps.count { it.status == MeetupRsvpStatus.GOING }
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(meetup.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${formatShortDateBr(meetup.scheduledDate)} às ${meetup.scheduledTime} • por ${meetup.creatorName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (meetup.locationNote.isNotBlank()) {
                        Text("Local: ${meetup.locationNote}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (canDelete) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remover", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Text(
                text = "Confirmados: $goingCount participante(s)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (meetup.myRsvpStatus == MeetupRsvpStatus.GOING) {
                    Button(onClick = { onRespond(MeetupRsvpStatus.GOING) }, modifier = Modifier.weight(1f)) {
                        Text("Vou ✓")
                    }
                } else {
                    OutlinedButton(onClick = { onRespond(MeetupRsvpStatus.GOING) }, modifier = Modifier.weight(1f)) {
                        Text("Vou")
                    }
                }
                if (meetup.myRsvpStatus == MeetupRsvpStatus.DECLINED) {
                    Button(onClick = { onRespond(MeetupRsvpStatus.DECLINED) }, modifier = Modifier.weight(1f)) {
                        Text("Não posso ✓")
                    }
                } else {
                    OutlinedButton(onClick = { onRespond(MeetupRsvpStatus.DECLINED) }, modifier = Modifier.weight(1f)) {
                        Text("Não posso")
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutRankingMemberCard(
    row: WorkoutMemberRankingRow,
    isMe: Boolean,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
) {
    val macroColors = LocalAbacatudoColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isMe) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(1.dp, macroColors.cardBorderColor),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = row.rank?.let { "#$it" } ?: "-",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(32.dp),
            )
            SocialAvatar(
                displayName = row.member.profile.displayName,
                avatarPath = row.member.profile.avatarUrl,
                avatarRevision = avatarRevision,
                loadAvatarBytes = loadAvatarBytes,
                size = 40.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isMe) "${row.member.profile.displayName} (Você)" else row.member.profile.displayName,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (row.hasRealData) {
                        "${row.trainedDays} dia(s) • ${row.totalCheckins} check-in(s) • Seq. máx ${row.longestStreak}"
                    } else {
                        "Sem check-ins no período"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            row.scheduleAdherencePercent?.let { pct ->
                Text("${pct.roundToInt()}%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateChallengeModal(
    todayDate: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, targetCount: Int, mode: ChallengeCountMode, startDate: String, endDate: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var targetInput by remember { mutableStateOf("12") }
    var countMode by remember { mutableStateOf(ChallengeCountMode.UNIQUE_DAYS) }
    var durationDays by remember { mutableStateOf(30) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo desafio no grupo") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("Título (ex.: 16 treinos no mês)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = targetInput,
                    onValueChange = { targetInput = it.filter(Char::isDigit).take(3) },
                    label = { Text("Meta numérica de treinos") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Contagem", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChallengeCountMode.entries.forEach { mode ->
                        FilterChip(
                            selected = countMode == mode,
                            onClick = { countMode = mode },
                            label = { Text(mode.labelPtBr) },
                        )
                    }
                }
                Text("Duração a partir de hoje", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 14, 30, 60).forEach { days ->
                        FilterChip(
                            selected = durationDays == days,
                            onClick = { durationDays = days },
                            label = { Text("$days dias") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            val target = targetInput.toIntOrNull()?.coerceIn(1, 365) ?: 0
            Button(
                onClick = {
                    val start = LocalDate.parse(todayDate)
                    val end = start.plusDays((durationDays - 1).toLong())
                    onConfirm(title.trim(), target, countMode, start.toString(), end.toString())
                },
                enabled = title.trim().length >= 2 && target > 0,
            ) { Text("Criar desafio") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateMeetupModal(
    todayDate: String,
    members: List<GroupMemberItem>,
    onDismiss: () -> Unit,
    onConfirm: (title: String, date: String, time: String, locationNote: String, inviteeIds: List<String>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    val today = remember(todayDate) { LocalDate.parse(todayDate) }
    var date by remember { mutableStateOf(today.toString()) }
    var time by remember { mutableStateOf("19:00") }
    var location by remember { mutableStateOf("") }
    var selectedInvitees by remember { mutableStateOf(members.map { it.profile.userId }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chamar GymBro") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("Treino (ex.: Pernas na academia)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..3).forEach { offset ->
                        val d = today.plusDays(offset.toLong())
                        val lbl = when (offset) {
                            0 -> "Hoje"
                            1 -> "Amanhã"
                            else -> formatShortDateBr(d.toString())
                        }
                        FilterChip(
                            selected = date == d.toString(),
                            onClick = { date = d.toString() },
                            label = { Text(lbl) },
                        )
                    }
                }
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it.take(5) },
                    label = { Text("Horário (HH:mm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it.take(120) },
                    label = { Text("Local (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (members.isNotEmpty()) {
                    Text("Convidar amigos do grupo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    members.forEach { m ->
                        val uid = m.profile.userId
                        val checked = uid in selectedInvitees
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedInvitees = if (checked) selectedInvitees - uid else selectedInvitees + uid },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on -> selectedInvitees = if (on) selectedInvitees + uid else selectedInvitees - uid },
                            )
                            Text(m.profile.displayName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val validTime = Regex("""^\d{2}:\d{2}$""").matches(time.trim())
            Button(
                onClick = { onConfirm(title.trim(), date, time.trim(), location.trim(), selectedInvitees.toList()) },
                enabled = title.trim().length >= 2 && validTime,
            ) { Text("Enviar convite") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
