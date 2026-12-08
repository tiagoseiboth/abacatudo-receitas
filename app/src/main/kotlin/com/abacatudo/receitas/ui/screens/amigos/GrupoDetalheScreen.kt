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
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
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
import com.abacatudo.receitas.domain.model.GroupIconOption
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.MemberRankingRow
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.ui.components.GroupComparisonBarChart
import com.abacatudo.receitas.ui.components.GroupIconBadge
import com.abacatudo.receitas.ui.components.MemberEvolutionLineChart
import com.abacatudo.receitas.ui.components.RealtimeStatusChip
import com.abacatudo.receitas.ui.components.SocialAvatar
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

            // Filtros de Período e Critério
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
                    }
                }
            }

            // Estatísticas coletivas + Gráfico comparativo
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

            // Ranking do grupo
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
}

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
                if (history.isEmpty()) {
                    Text(
                        text = "Este participante ainda não compartilhou resultados reais.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    history.sortedByDescending { it.resultDate }.take(15).forEach { item ->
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
                            }
                            Text(
                                text = item.adherencePercent?.let { "${it.roundToInt()}%" } ?: "-",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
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
