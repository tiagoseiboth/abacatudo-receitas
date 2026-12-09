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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.media.ImageCompressionResult
import com.abacatudo.receitas.core.media.ImageCompressor
import com.abacatudo.receitas.core.social.SocialShareHelper
import com.abacatudo.receitas.domain.model.EmailInviteOutcome
import com.abacatudo.receitas.domain.model.FriendDailyMealsItem
import com.abacatudo.receitas.domain.model.FriendSummary
import com.abacatudo.receitas.domain.model.GroupIconOption
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.InviteRelationshipState
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialNotificationType
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.ui.components.DailyMealsBreakdownSection
import com.abacatudo.receitas.ui.components.GroupIconBadge
import com.abacatudo.receitas.ui.components.RealtimeStatusChip
import com.abacatudo.receitas.ui.components.SocialAvatar
import com.abacatudo.receitas.ui.components.UserSharedMealsDialog
import com.abacatudo.receitas.ui.components.formatRelativeEpochPtBr
import com.abacatudo.receitas.ui.components.formatSharedDailyTotalsLine
import com.abacatudo.receitas.ui.components.formatShortDateBr
import com.abacatudo.receitas.ui.components.groupIconVector
import com.abacatudo.receitas.ui.theme.LocalAbacatudoColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Tela principal da seção Amigos: autenticação opcional, amizades, grupos privados, convites e notificações. */
@Composable
fun AmigosScreen(
    viewModel: AmigosViewModel,
    imageCompressor: ImageCompressor,
    onOpenGroup: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showAddFriendModal by remember { mutableStateOf(false) }
    var showCreateGroupModal by remember { mutableStateOf(false) }
    var showJoinGroupModal by remember { mutableStateOf(false) }
    var showEditProfileModal by remember { mutableStateOf(false) }
    var showNotifPrefsModal by remember { mutableStateOf(false) }
    var showBlockedModal by remember { mutableStateOf(false) }
    var pendingGroupPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingFriendConfirmRemove by remember { mutableStateOf<FriendSummary?>(null) }
    var pendingFriendConfirmBlock by remember { mutableStateOf<FriendSummary?>(null) }
    var selectedMealsModalTarget by remember { mutableStateOf<SelectedMealsModalTarget?>(null) }
    var clipboardMessage by remember { mutableStateOf<String?>(null) }

    val profileAvatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = imageCompressor.compressFromUri(context, uri, maxDimensionPx = 512)
                if (res is ImageCompressionResult.Success) {
                    viewModel.uploadMyAvatar(res.jpegBytes)
                }
            }
        }
    }

    val groupPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = imageCompressor.compressFromUri(context, uri, maxDimensionPx = 640)
                if (res is ImageCompressionResult.Success) {
                    pendingGroupPhotoBytes = res.jpegBytes
                }
            }
        }
    }

    if (state.isLoading) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    if (!state.isSupabaseConfigured) {
        SupabaseSetupView(
            state = state,
            onUrlChange = viewModel::onSupabaseUrlChange,
            onKeyChange = viewModel::onSupabaseAnonKeyChange,
            onSave = viewModel::saveSupabaseConfig,
            modifier = modifier,
        )
        return
    }

    if (!state.isAuthenticated) {
        SupabaseAuthView(
            state = state,
            onToggleMode = viewModel::toggleAuthMode,
            onNameChange = viewModel::onAuthDisplayNameChange,
            onEmailChange = viewModel::onAuthEmailChange,
            onPasswordChange = viewModel::onAuthPasswordChange,
            onSubmit = viewModel::submitAuth,
            onUrlChange = viewModel::onSupabaseUrlChange,
            onKeyChange = viewModel::onSupabaseAnonKeyChange,
            onSaveConfig = viewModel::saveSupabaseConfig,
            modifier = modifier,
        )
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val useTwoColumns = maxWidth >= 600.dp
        val myProfile = state.myProfile

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Cabeçalho de perfil social + código exclusivo + ações rápidas
            item {
                val border = LocalAbacatudoColors.current.cardBorderColor
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, border),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SocialAvatar(
                                displayName = myProfile?.displayName ?: "Você",
                                avatarPath = myProfile?.avatarUrl,
                                avatarRevision = state.avatarRevision,
                                loadAvatarBytes = viewModel::loadAvatarBytes,
                                size = 56.dp,
                                onClick = {
                                    profileAvatarPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = myProfile?.displayName ?: "Meu perfil social",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = myProfile?.activityStatus?.takeIf { it.isNotBlank() }
                                        ?: "Toque na foto para alterar • Privado",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                RealtimeStatusChip(
                                    state = state.realtimeState,
                                    isSyncing = state.isSyncing,
                                    pendingCount = state.pendingSyncCount,
                                    onClick = viewModel::syncNow,
                                )
                            }
                            IconButton(onClick = viewModel::syncNow) {
                                Icon(Icons.Outlined.CloudSync, contentDescription = "Sincronizar")
                            }
                        }

                        // Código exclusivo com Copiar + Compartilhar
                        val code = myProfile?.inviteCode.orEmpty()
                        if (code.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Seu código de convite",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                        Text(
                                            text = code,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                    Row {
                                        IconButton(
                                            onClick = {
                                                if (SocialShareHelper.copyToClipboard(context, "Código Abacatudo", code)) {
                                                    clipboardMessage = "Código $code copiado!"
                                                }
                                            },
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar código")
                                        }
                                        IconButton(
                                            onClick = {
                                                SocialShareHelper.shareFriendInviteCode(
                                                    context = context,
                                                    displayName = myProfile?.displayName.orEmpty(),
                                                    inviteCode = code,
                                                )
                                            },
                                        ) {
                                            Icon(Icons.Outlined.Share, contentDescription = "Compartilhar código")
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { showEditProfileModal = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Privacidade", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { showNotifPrefsModal = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Alertas", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = viewModel::signOut) {
                                Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = "Sair da conta")
                            }
                        }
                    }
                }
            }

            // Banners de feedback
            val activeFeedback = clipboardMessage ?: state.feedbackMessage
            if (activeFeedback != null) {
                item {
                    StatusBanner(
                        text = activeFeedback,
                        isError = false,
                        onDismiss = {
                            clipboardMessage = null
                            viewModel.clearMessages()
                        },
                    )
                }
            }
            if (state.errorMessage != null) {
                item {
                    StatusBanner(
                        text = state.errorMessage!!,
                        isError = true,
                        onDismiss = viewModel::clearMessages,
                    )
                }
            }

            // Seletor das 4 sub-abas
            item {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AmigosSubTab.entries.forEach { tab ->
                        val countBadge = when (tab) {
                            AmigosSubTab.FRIENDS -> state.friends.size
                            AmigosSubTab.MEALS -> state.mealFeedEntries.count { it.result.resultDate == state.todayIso }
                            AmigosSubTab.GROUPS -> state.groups.size
                            AmigosSubTab.INVITES -> state.pendingInvitesCount
                            AmigosSubTab.ALERTS -> state.unreadAlertsCount
                        }
                        val label = if (countBadge > 0) "${tab.labelPtBr} ($countBadge)" else tab.labelPtBr
                        FilterChip(
                            selected = state.selectedSubTab == tab,
                            onClick = { viewModel.selectSubTab(tab) },
                            label = { Text(label) },
                        )
                    }
                }
            }

            when (state.selectedSubTab) {
                AmigosSubTab.FRIENDS -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    viewModel.clearCodeModal()
                                    viewModel.clearEmailModal()
                                    showAddFriendModal = true
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Adicionar amigo")
                            }
                            if (state.blockedUsers.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showBlockedModal = true },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("${state.blockedUsers.size}")
                                }
                            }
                        }
                    }

                    if (state.friends.isEmpty()) {
                        item {
                            EmptySectionCard(
                                title = "Nenhum amigo adicionado ainda",
                                subtitle = "Adicione amigos usando o código exclusivo (ABAC-...) ou envie um convite por e-mail.",
                            )
                        }
                    } else if (useTwoColumns) {
                        items(state.friends.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { friend ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        FriendCard(
                                            friend = friend,
                                            avatarRevision = state.avatarRevision,
                                            loadAvatarBytes = viewModel::loadAvatarBytes,
                                            onViewMeals = {
                                                selectedMealsModalTarget = SelectedMealsModalTarget(
                                                    profile = friend.profile,
                                                    recentResults = friend.recentResults,
                                                    initialDate = friend.latestResult?.resultDate,
                                                )
                                            },
                                            onRemove = { pendingFriendConfirmRemove = friend },
                                            onBlock = { pendingFriendConfirmBlock = friend },
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(state.friends, key = { it.friendshipId }) { friend ->
                            FriendCard(
                                friend = friend,
                                avatarRevision = state.avatarRevision,
                                loadAvatarBytes = viewModel::loadAvatarBytes,
                                onViewMeals = {
                                    selectedMealsModalTarget = SelectedMealsModalTarget(
                                        profile = friend.profile,
                                        recentResults = friend.recentResults,
                                        initialDate = friend.latestResult?.resultDate,
                                    )
                                },
                                onRemove = { pendingFriendConfirmRemove = friend },
                                onBlock = { pendingFriendConfirmBlock = friend },
                            )
                        }
                    }
                }

                AmigosSubTab.MEALS -> {
                    val myShareResults = state.myProfile?.consent?.shareResultsEnabled ?: true
                    val myShareMeals = state.myProfile?.consent?.shareMeals ?: true
                    if (state.myProfile != null && (!myShareResults || !myShareMeals)) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                ),
                                border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Suas refeições não estão sendo compartilhadas",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "Ative o compartilhamento de refeições para mostrar café, almoço, jantar e lanches aos amigos.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(onClick = { showEditProfileModal = true }) {
                                        Text("Privacidade")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(onClick = { viewModel.shiftMealsDate(-1L) }) {
                                        Icon(Icons.Outlined.ChevronLeft, contentDescription = "Dia anterior")
                                    }
                                    val dateTitle = if (state.selectedMealsDate == state.todayIso) {
                                        "Hoje • ${formatShortDateBr(state.selectedMealsDate)}"
                                    } else {
                                        formatShortDateBr(state.selectedMealsDate)
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = dateTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "${state.mealsForSelectedDate.size} participante(s) com refeições",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.shiftMealsDate(1L) },
                                        enabled = state.selectedMealsDate < state.todayIso,
                                    ) {
                                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Próximo dia")
                                    }
                                }

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item {
                                        FilterChip(
                                            selected = state.selectedMealTypeFilter == null,
                                            onClick = { viewModel.selectMealTypeFilter(null) },
                                            label = { Text("Todas") },
                                        )
                                    }
                                    items(MealType.entries, key = { it.name }) { mealType ->
                                        FilterChip(
                                            selected = state.selectedMealTypeFilter == mealType,
                                            onClick = { viewModel.selectMealTypeFilter(mealType) },
                                            label = { Text(mealType.labelPtBr) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val dayEntries = state.mealsForSelectedDate
                    if (dayEntries.isEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val activeMealFilter = state.selectedMealTypeFilter
                                    val emptyTitle = if (activeMealFilter != null) {
                                        "Sem registros de ${activeMealFilter.labelPtBr.lowercase()} neste dia"
                                    } else {
                                        "Nenhuma refeição compartilhada em ${formatShortDateBr(state.selectedMealsDate)}"
                                    }
                                    val emptySubtitle = if (state.friends.isEmpty()) {
                                        "Adicione amigos ou registre suas refeições na aba Hoje com o compartilhamento ativo."
                                    } else {
                                        "Quando você ou seus amigos registrarem refeições com compartilhamento ativo e sincronizarem, os itens aparecerão aqui."
                                    }
                                    Text(emptyTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(emptySubtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                    val latestDate = state.latestMealFeedDate
                                    if (state.selectedMealTypeFilter == null && latestDate != null && latestDate != state.selectedMealsDate) {
                                        OutlinedButton(
                                            onClick = { viewModel.selectMealsDate(latestDate) },
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            Text("Ver último dia (${formatShortDateBr(latestDate)})")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(
                            dayEntries,
                            key = { "${it.profile.userId}_${it.result.resultDate}" },
                        ) { entry ->
                            FriendDailyMealsCard(
                                item = entry,
                                filterMealType = state.selectedMealTypeFilter,
                                avatarRevision = state.avatarRevision,
                                loadAvatarBytes = viewModel::loadAvatarBytes,
                                onOpenUserHistory = {
                                    val userResults = state.friends
                                        .firstOrNull { it.profile.userId == entry.profile.userId }
                                        ?.recentResults
                                        ?.takeIf { it.isNotEmpty() }
                                        ?: state.mealFeedEntries
                                            .filter { it.profile.userId == entry.profile.userId }
                                            .map { it.result }
                                    selectedMealsModalTarget = SelectedMealsModalTarget(
                                        profile = entry.profile,
                                        recentResults = userResults,
                                        initialDate = entry.result.resultDate,
                                    )
                                },
                            )
                        }
                    }
                }

                AmigosSubTab.GROUPS -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    pendingGroupPhotoBytes = null
                                    showCreateGroupModal = true
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Criar grupo")
                            }
                            OutlinedButton(
                                onClick = { showJoinGroupModal = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Entrar por código")
                            }
                        }
                    }

                    if (state.groups.isEmpty()) {
                        item {
                            EmptySectionCard(
                                title = "Você ainda não participa de grupos",
                                subtitle = "Crie um grupo privado com seus amigos ou entre utilizando um código GRP-...",
                            )
                        }
                    } else if (useTwoColumns) {
                        items(state.groups.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { group ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        GroupSummaryCard(
                                            group = group,
                                            avatarRevision = state.avatarRevision,
                                            loadAvatarBytes = viewModel::loadAvatarBytes,
                                            onClick = { onOpenGroup(group.id) },
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(state.groups, key = { it.id }) { group ->
                            GroupSummaryCard(
                                group = group,
                                avatarRevision = state.avatarRevision,
                                loadAvatarBytes = viewModel::loadAvatarBytes,
                                onClick = { onOpenGroup(group.id) },
                            )
                        }
                    }
                }

                AmigosSubTab.INVITES -> {
                    if (state.incomingGroupInvites.isNotEmpty()) {
                        item {
                            SectionSubHeader("Convites para grupos (${state.incomingGroupInvites.size})")
                        }
                        items(state.incomingGroupInvites, key = { "grp_${it.id}" }) { inv ->
                            InviteRowCard(
                                title = inv.groupName,
                                subtitle = "Convidado por ${inv.inviterName}",
                                avatarName = inv.groupName,
                                avatarPath = null,
                                avatarRevision = state.avatarRevision,
                                loadAvatarBytes = viewModel::loadAvatarBytes,
                                onAccept = { viewModel.respondGroupInvite(inv.id, accept = true) },
                                onDecline = { viewModel.respondGroupInvite(inv.id, accept = false) },
                            )
                        }
                    }

                    if (state.incomingFriendRequests.isNotEmpty()) {
                        item {
                            SectionSubHeader("Solicitações recebidas (${state.incomingFriendRequests.size})")
                        }
                        items(state.incomingFriendRequests, key = { "in_${it.id}" }) { req ->
                            InviteRowCard(
                                title = req.otherUserName,
                                subtitle = if (req.source == "email") "Convite por e-mail" else "Convite por código",
                                avatarName = req.otherUserName,
                                avatarPath = req.otherUserAvatarUrl,
                                avatarRevision = state.avatarRevision,
                                loadAvatarBytes = viewModel::loadAvatarBytes,
                                onAccept = { viewModel.respondFriendRequest(req.id, accept = true) },
                                onDecline = { viewModel.respondFriendRequest(req.id, accept = false) },
                            )
                        }
                    }

                    if (state.outgoingFriendRequests.isNotEmpty()) {
                        item {
                            SectionSubHeader("Solicitações enviadas (${state.outgoingFriendRequests.size})")
                        }
                        items(state.outgoingFriendRequests, key = { "out_${it.id}" }) { req ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    SocialAvatar(
                                        displayName = req.otherUserName,
                                        avatarPath = req.otherUserAvatarUrl,
                                        avatarRevision = state.avatarRevision,
                                        loadAvatarBytes = viewModel::loadAvatarBytes,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(req.otherUserName, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Aguardando resposta",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(onClick = { viewModel.respondFriendRequest(req.id, accept = false) }) {
                                        Text("Cancelar")
                                    }
                                }
                            }
                        }
                    }

                    if (state.pendingEmailInvites.isNotEmpty()) {
                        item {
                            SectionSubHeader("Convites pendentes por e-mail (${state.pendingEmailInvites.size})")
                        }
                        items(state.pendingEmailInvites, key = { "email_${it.id}" }) { inv ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.Outlined.Email, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(inv.invitedEmailMasked, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Será conectado automaticamente ao criar conta (${inv.inviteToken})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { viewModel.cancelUserInvite(inv.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Cancelar convite")
                                    }
                                }
                            }
                        }
                    }

                    if (state.incomingGroupInvites.isEmpty() &&
                        state.incomingFriendRequests.isEmpty() &&
                        state.outgoingFriendRequests.isEmpty() &&
                        state.pendingEmailInvites.isEmpty()
                    ) {
                        item {
                            EmptySectionCard(
                                title = "Nenhum convite pendente",
                                subtitle = "Solicitações de amizade e convites para grupos privados aparecerão aqui.",
                            )
                        }
                    }
                }

                AmigosSubTab.ALERTS -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { showNotifPrefsModal = true },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Configurar tipos")
                            }
                            if (state.unreadAlertsCount > 0) {
                                TextButton(onClick = viewModel::markAllNotificationsRead) {
                                    Text("Marcar todas como lidas")
                                }
                            }
                        }
                    }

                    if (state.notifications.isEmpty()) {
                        item {
                            EmptySectionCard(
                                title = "Sem notificações recentes",
                                subtitle = "Você será avisado sobre convites, novos resultados de amigos e mudanças no ranking.",
                            )
                        }
                    } else {
                        items(state.notifications, key = { it.id }) { item ->
                            val bgColor = if (item.isRead) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                            }
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (!item.isRead) viewModel.markNotificationRead(item.id)
                                        item.groupId?.let(onOpenGroup)
                                    },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
                                colors = CardDefaults.cardColors(containerColor = bgColor),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (item.isRead) FontWeight.Medium else FontWeight.Bold,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = formatRelativeEpochPtBr(item.createdAtEpochMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = item.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showAddFriendModal) {
        AddFriendModal(
            state = state,
            avatarRevision = state.avatarRevision,
            loadAvatarBytes = viewModel::loadAvatarBytes,
            onCodeChange = viewModel::onFriendCodeChange,
            onLookupCode = viewModel::lookupFriendByCode,
            onConfirmCode = {
                viewModel.confirmAddFriendByCode(onDone = { showAddFriendModal = false })
            },
            onEmailChange = viewModel::onFriendEmailChange,
            onSendEmailInvite = viewModel::sendFriendInviteByEmail,
            onOpenEmailClient = { email, token ->
                SocialShareHelper.openEmailSignupInvite(
                    context = context,
                    targetEmail = email,
                    inviterName = state.myProfile?.displayName.orEmpty(),
                    personalCode = state.myProfile?.inviteCode.orEmpty(),
                    inviteToken = token,
                )
            },
            onDismiss = { showAddFriendModal = false },
        )
    }

    if (showCreateGroupModal) {
        CreateGroupModal(
            hasSelectedPhoto = pendingGroupPhotoBytes != null,
            onPickPhoto = {
                groupPhotoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onCreate = { name, desc, iconKey ->
                viewModel.createGroup(
                    name = name,
                    description = desc,
                    iconKey = iconKey,
                    imageBytes = pendingGroupPhotoBytes,
                    onCreated = { groupId ->
                        showCreateGroupModal = false
                        pendingGroupPhotoBytes = null
                        onOpenGroup(groupId)
                    },
                )
            },
            onDismiss = {
                showCreateGroupModal = false
                pendingGroupPhotoBytes = null
            },
        )
    }

    if (showJoinGroupModal) {
        JoinGroupByCodeModal(
            onJoin = { code ->
                viewModel.joinGroupByCode(code) { groupId ->
                    showJoinGroupModal = false
                    onOpenGroup(groupId)
                }
            },
            onDismiss = { showJoinGroupModal = false },
        )
    }

    if (showEditProfileModal && state.myProfile != null) {
        EditProfilePrivacyModal(
            profile = state.myProfile!!,
            onSave = { name, status, consent ->
                viewModel.saveProfileAndPrivacy(name, status, consent)
                showEditProfileModal = false
            },
            onDismiss = { showEditProfileModal = false },
        )
    }

    if (showNotifPrefsModal && state.myProfile != null) {
        NotificationPrefsModal(
            prefs = state.myProfile!!.notificationPreferences,
            onSave = { prefs ->
                viewModel.saveNotificationPreferences(prefs)
                showNotifPrefsModal = false
            },
            onDismiss = { showNotifPrefsModal = false },
        )
    }

    if (showBlockedModal) {
        BlockedUsersModal(
            blocked = state.blockedUsers,
            onUnblock = viewModel::unblockUser,
            onDismiss = { showBlockedModal = false },
        )
    }

    selectedMealsModalTarget?.let { target ->
        UserSharedMealsDialog(
            displayName = target.profile.displayName,
            avatarPath = target.profile.avatarUrl,
            avatarRevision = state.avatarRevision,
            loadAvatarBytes = viewModel::loadAvatarBytes,
            sharesResultsEnabled = target.profile.consent.shareResultsEnabled,
            sharesMealsEnabled = target.profile.consent.shareMeals,
            recentResults = target.recentResults,
            initialDate = target.initialDate,
            onDismiss = { selectedMealsModalTarget = null },
        )
    }

    pendingFriendConfirmRemove?.let { friend ->
        AlertDialog(
            onDismissRequest = { pendingFriendConfirmRemove = null },
            title = { Text("Remover amigo") },
            text = {
                Text("Deseja remover ${friend.profile.displayName} da sua lista de amigos? Resultados deixarão de ser visíveis entre vocês (exceto se dividirem grupo).")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeFriend(friend.profile.userId)
                        pendingFriendConfirmRemove = null
                    },
                ) { Text("Remover") }
            },
            dismissButton = {
                TextButton(onClick = { pendingFriendConfirmRemove = null }) { Text("Cancelar") }
            },
        )
    }

    pendingFriendConfirmBlock?.let { friend ->
        AlertDialog(
            onDismissRequest = { pendingFriendConfirmBlock = null },
            title = { Text("Bloquear participante") },
            text = {
                Text("Bloquear ${friend.profile.displayName}? A amizade será removida, convites futuros bloqueados e seus resultados ocultados para este usuário.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.blockUser(friend.profile.userId)
                        pendingFriendConfirmBlock = null
                    },
                ) { Text("Bloquear") }
            },
            dismissButton = {
                TextButton(onClick = { pendingFriendConfirmBlock = null }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun SupabaseSetupView(
    state: AmigosUiState,
    onUrlChange: (String) -> Unit,
    onKeyChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Amigos e Grupos (Supabase)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "Conecte seu projeto Supabase aplicando a migration em supabase/migrations/20261208200000_friends_and_groups.sql e informando abaixo a URL e a chave pública (Publishable / Anon Key). O restante do app continua funcionando 100% offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.supabaseUrlInput,
                    onValueChange = onUrlChange,
                    label = { Text("URL do Projeto Supabase") },
                    placeholder = { Text("https://seuprojeto.supabase.co") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.supabaseAnonKeyInput,
                    onValueChange = onKeyChange,
                    label = { Text("Chave pública (sb_publishable_... ou anon)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Nunca informe a chave secreta (service_role). As chaves salvas aqui ficam cifradas via Android Keystore.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (state.errorMessage != null) {
                    Text(state.errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = onSave,
                    enabled = !state.isSavingConfig,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Salvar conexão e continuar")
                }
            }
        }
    }
}

@Composable
private fun SupabaseAuthView(
    state: AmigosUiState,
    onToggleMode: (Boolean) -> Unit,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onUrlChange: (String) -> Unit,
    onKeyChange: (String) -> Unit,
    onSaveConfig: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var passwordVisible by remember { mutableStateOf(false) }
    var showServerOverride by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Entrar em Amigos e Grupos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "Login opcional para sincronizar resultados com amigos, criar grupos privados e acompanhar rankings entre dispositivos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !state.isAuthRegisterMode,
                        onClick = { onToggleMode(false) },
                        label = { Text("Já tenho conta") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = state.isAuthRegisterMode,
                        onClick = { onToggleMode(true) },
                        label = { Text("Criar conta") },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (state.isAuthRegisterMode) {
                    OutlinedTextField(
                        value = state.authDisplayNameInput,
                        onValueChange = onNameChange,
                        label = { Text("Seu nome no app") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutlinedTextField(
                    value = state.authEmailInput,
                    onValueChange = onEmailChange,
                    label = { Text("E-mail") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = state.authPasswordInput,
                    onValueChange = onPasswordChange,
                    label = { Text("Senha (mínimo 6 caracteres)") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.authMessage != null) {
                    Text(state.authMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                if (state.authError != null) {
                    Text(state.authError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }

                Button(
                    onClick = onSubmit,
                    enabled = !state.isAuthenticating,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    if (state.isAuthenticating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(if (state.isAuthRegisterMode) "Criar conta e entrar" else "Entrar")
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Seu e-mail nunca é exibido para amigos ou membros de grupos.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                TextButton(onClick = { showServerOverride = !showServerOverride }) {
                    Text(if (showServerOverride) "Ocultar configurações do servidor" else "Alterar projeto Supabase")
                }

                if (showServerOverride) {
                    OutlinedTextField(
                        value = state.supabaseUrlInput,
                        onValueChange = onUrlChange,
                        label = { Text("URL Supabase") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.supabaseAnonKeyInput,
                        onValueChange = onKeyChange,
                        label = { Text("Chave pública (Publishable / Anon)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(onClick = onSaveConfig, modifier = Modifier.fillMaxWidth()) {
                        Text("Salvar conexão")
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendCard(
    friend: FriendSummary,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    onViewMeals: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
) {
    val latest = friend.latestResult
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onViewMeals),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SocialAvatar(
                    displayName = friend.profile.displayName,
                    avatarPath = friend.profile.avatarUrl,
                    avatarRevision = avatarRevision,
                    loadAvatarBytes = loadAvatarBytes,
                    size = 46.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = friend.profile.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (friend.profile.activityStatus.isNotBlank()) {
                        Text(
                            text = friend.profile.activityStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (latest != null) {
                        Text(
                            text = "Último registro: ${formatShortDateBr(latest.resultDate)} (${formatRelativeEpochPtBr(latest.updatedAtEpochMs)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remover amigo", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onBlock) {
                    Icon(Icons.Outlined.Block, contentDescription = "Bloquear usuário", modifier = Modifier.size(18.dp))
                }
            }

            if (latest == null) {
                Text(
                    text = "Sem resultados compartilhados recentes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MetricBadgePill(
                        label = "Aderência",
                        value = latest.adherencePercent?.let { "${it.roundToInt()}%" } ?: "-",
                        modifier = Modifier.weight(1f),
                    )
                    MetricBadgePill(
                        label = "Sequência",
                        value = "${friend.activeStreakDays}d",
                        modifier = Modifier.weight(1f),
                    )
                    MetricBadgePill(
                        label = "7 dias",
                        value = "${friend.loggedDaysLast7}d",
                        modifier = Modifier.weight(1f),
                    )
                }

                val details = buildList {
                    latest.kcalConsumed?.let { add("$it kcal") }
                    latest.proteinConsumedG?.let { add("${it.roundToInt()}g prot") }
                    latest.waterConsumedMl?.let { add("${it} ml água") }
                    latest.weightDeltaKg?.let {
                        val sign = if (it >= 0) "+" else ""
                        add(String.format("%.1f kg", it).let { s -> "$sign$s".replace("+-", "-") })
                    }
                }
                if (details.isNotEmpty()) {
                    Text(
                        text = details.joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val consent = friend.profile.consent
            val latestMeals = latest?.meals.orEmpty()
            val anyRecentMeals = friend.recentResults.any { it.meals.isNotEmpty() }
            if (!consent.shareResultsEnabled || !consent.shareMeals) {
                Text(
                    text = "Refeições ocultas pela privacidade",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                if (latestMeals.isNotEmpty()) {
                    val mealPreviewNames = latestMeals
                        .map { it.mealType }
                        .distinct()
                        .sortedBy { MealType.entries.indexOf(it) }
                        .joinToString(" • ") { it.labelPtBr }
                    Text(
                        text = mealPreviewNames,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (latestMeals.isNotEmpty() || anyRecentMeals || latest != null) {
                    val buttonLabel = when {
                        latestMeals.isNotEmpty() -> "Ver refeições (${latestMeals.size})"
                        anyRecentMeals -> "Ver refeições recentes"
                        else -> "Ver refeições"
                    }
                    OutlinedButton(
                        onClick = onViewMeals,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Restaurant,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(buttonLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendDailyMealsCard(
    item: FriendDailyMealsItem,
    filterMealType: MealType?,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    onOpenUserHistory: () -> Unit,
) {
    val result = item.result
    val displayTitle = if (item.isMe) "${item.profile.displayName} (Você)" else item.profile.displayName
    val totalsLine = formatSharedDailyTotalsLine(result)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenUserHistory)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SocialAvatar(
                    displayName = item.profile.displayName,
                    avatarPath = item.profile.avatarUrl,
                    avatarRevision = avatarRevision,
                    loadAvatarBytes = loadAvatarBytes,
                    size = 42.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        if (totalsLine.isNotBlank()) add(totalsLine)
                        add(formatRelativeEpochPtBr(result.updatedAtEpochMs))
                    }.joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "Histórico",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            DailyMealsBreakdownSection(
                meals = result.meals,
                filterMealType = filterMealType,
            )
        }
    }
}

private data class SelectedMealsModalTarget(
    val profile: SocialProfile,
    val recentResults: List<SharedDailyResult>,
    val initialDate: String?,
)

@Composable
private fun GroupSummaryCard(
    group: GroupSummary,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GroupIconBadge(
                iconKey = group.iconKey,
                imagePath = group.imageUrl,
                avatarRevision = avatarRevision,
                loadAvatarBytes = loadAvatarBytes,
                size = 50.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = group.myRole.labelPtBr,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                if (group.description.isNotBlank()) {
                    Text(
                        text = group.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${group.memberCount} participante(s) • Privado • Cód. ${group.inviteCode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun InviteRowCard(
    title: String,
    subtitle: String,
    avatarName: String,
    avatarPath: String?,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SocialAvatar(
                displayName = avatarName,
                avatarPath = avatarPath,
                avatarRevision = avatarRevision,
                loadAvatarBytes = loadAvatarBytes,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDecline) {
                Icon(Icons.Outlined.Close, contentDescription = "Recusar", tint = MaterialTheme.colorScheme.error)
            }
            IconButton(onClick = onAccept) {
                Icon(Icons.Outlined.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun AddFriendModal(
    state: AmigosUiState,
    avatarRevision: Int,
    loadAvatarBytes: suspend (String) -> ByteArray?,
    onCodeChange: (String) -> Unit,
    onLookupCode: () -> Unit,
    onConfirmCode: () -> Unit,
    onEmailChange: (String) -> Unit,
    onSendEmailInvite: () -> Unit,
    onOpenEmailClient: (String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var useEmailTab by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adicionar amigo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useEmailTab,
                        onClick = { useEmailTab = false },
                        label = { Text("Por código") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = useEmailTab,
                        onClick = { useEmailTab = true },
                        label = { Text("Por e-mail") },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (!useEmailTab) {
                    OutlinedTextField(
                        value = state.friendCodeInput,
                        onValueChange = onCodeChange,
                        label = { Text("Código exclusivo (ex: ABAC-X7K9M2)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = onLookupCode,
                        enabled = !state.isLookingUpCode,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.isLookingUpCode) "Validando..." else "Validar código")
                    }

                    state.codePreview?.let { preview ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SocialAvatar(
                                    displayName = preview.displayName,
                                    avatarPath = preview.avatarUrl,
                                    avatarRevision = avatarRevision,
                                    loadAvatarBytes = loadAvatarBytes,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(preview.displayName, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (preview.activityStatus.isNotBlank()) preview.activityStatus else "Participante confirmado",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }

                    if (state.codeLookupError != null) {
                        Text(state.codeLookupError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        text = "Se o e-mail já possuir conta, enviaremos uma solicitação de amizade sem expor dados privados. Caso contrário, registramos o convite para quando a pessoa se cadastrar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = state.friendEmailInput,
                        onValueChange = onEmailChange,
                        label = { Text("E-mail do amigo") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = onSendEmailInvite,
                        enabled = !state.isSendingEmailInvite,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.isSendingEmailInvite) "Verificando..." else "Enviar convite")
                    }

                    state.emailInviteResult?.let { res ->
                        if (res.outcome == EmailInviteOutcome.INVITE_RECORDED) {
                            Text(
                                text = "Conta ainda não cadastrada para ${res.maskedEmail}. Convite pendente registrado!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            OutlinedButton(
                                onClick = { onOpenEmailClient(state.friendEmailInput, res.inviteToken) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Enviar link por e-mail")
                            }
                        }
                    }

                    if (state.emailInviteError != null) {
                        Text(state.emailInviteError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (!useEmailTab && state.codePreview != null && state.codeLookupError == null &&
                (state.codePreview.relationshipState == InviteRelationshipState.NONE ||
                    state.codePreview.relationshipState == InviteRelationshipState.PENDING_INCOMING)
            ) {
                Button(onClick = onConfirmCode, enabled = !state.isLookingUpCode) {
                    Text("Confirmar e adicionar")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateGroupModal(
    hasSelectedPhoto: Boolean,
    onPickPhoto: () -> Unit,
    onCreate: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedIcon by remember { mutableStateOf(GroupIconOption.AVOCADO.key) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Novo grupo privado") },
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
                    label = { Text("Descrição (opcional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Ícone do grupo", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GroupIconOption.entries.forEach { opt ->
                        FilterChip(
                            selected = selectedIcon == opt.key,
                            onClick = { selectedIcon = opt.key },
                            leadingIcon = {
                                Icon(groupIconVector(opt.key), contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(opt.labelPtBr) },
                        )
                    }
                }
                OutlinedButton(onClick = onPickPhoto, modifier = Modifier.fillMaxWidth()) {
                    Text(if (hasSelectedPhoto) "Foto selecionada (trocar)" else "Escolher foto opcional")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, description, selectedIcon) },
                enabled = name.trim().length >= 2,
            ) { Text("Criar grupo") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun JoinGroupByCodeModal(
    onJoin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Entrar em grupo por código") },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("Código do grupo (ex: GRP-XXXXXX)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onJoin(code) }, enabled = code.trim().length >= 4) {
                Text("Entrar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun EditProfilePrivacyModal(
    profile: com.abacatudo.receitas.domain.model.SocialProfile,
    onSave: (String, String, PrivacyConsentSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(profile.displayName) }
    var status by remember { mutableStateOf(profile.activityStatus) }
    var shareMaster by remember { mutableStateOf(profile.consent.shareResultsEnabled) }
    var shareCalories by remember { mutableStateOf(profile.consent.shareCalories) }
    var shareMacros by remember { mutableStateOf(profile.consent.shareMacros) }
    var shareWater by remember { mutableStateOf(profile.consent.shareWater) }
    var shareBody by remember { mutableStateOf(profile.consent.shareBodyMetrics) }
    var shareStatus by remember { mutableStateOf(profile.consent.shareActivityStatus) }
    var shareMeals by remember { mutableStateOf(profile.consent.shareMeals) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Perfil e Consentimento") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome exibido") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = status,
                    onValueChange = { status = it },
                    label = { Text("Status de atividade (ex: Foco 100%)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text("O que deseja compartilhar:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                ConsentSwitchRow("Compartilhar resultados com amigos/grupos", shareMaster) { shareMaster = it }
                ConsentSwitchRow("Calorias e aderência calórica", shareCalories, enabled = shareMaster) { shareCalories = it }
                ConsentSwitchRow("Proteínas e macronutrientes", shareMacros, enabled = shareMaster) { shareMacros = it }
                ConsentSwitchRow("Consumo de água", shareWater, enabled = shareMaster) { shareWater = it }
                ConsentSwitchRow("Evolução de peso e % gordura (opcional)", shareBody, enabled = shareMaster) { shareBody = it }
                ConsentSwitchRow("Refeições ingeridas (café, almoço, jantar e lanches)", shareMeals, enabled = shareMaster) { shareMeals = it }
                ConsentSwitchRow("Exibir status de atividade", shareStatus) { shareStatus = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name,
                        status,
                        PrivacyConsentSettings(
                            shareResultsEnabled = shareMaster,
                            shareCalories = shareCalories,
                            shareMacros = shareMacros,
                            shareWater = shareWater,
                            shareBodyMetrics = shareBody,
                            shareActivityStatus = shareStatus,
                            shareMeals = shareMeals,
                        ),
                    )
                },
                enabled = name.trim().length >= 2,
            ) { Text("Salvar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun NotificationPrefsModal(
    prefs: NotificationPreferences,
    onSave: (NotificationPreferences) -> Unit,
    onDismiss: () -> Unit,
) {
    var friendReq by remember { mutableStateOf(prefs.friendRequest) }
    var friendAcc by remember { mutableStateOf(prefs.friendAccepted) }
    var groupInv by remember { mutableStateOf(prefs.groupInvite) }
    var groupJoin by remember { mutableStateOf(prefs.groupMemberJoined) }
    var friendRes by remember { mutableStateOf(prefs.friendResult) }
    var rankChg by remember { mutableStateOf(prefs.rankingChanged) }
    var workoutChk by remember { mutableStateOf(prefs.workoutCheckin) }
    var workoutNd by remember { mutableStateOf(prefs.workoutNudge) }
    var meetupInv by remember { mutableStateOf(prefs.meetupInvite) }
    var meetupResp by remember { mutableStateOf(prefs.meetupResponse) }
    var challengeCr by remember { mutableStateOf(prefs.challengeCreated) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configurar notificações") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ConsentSwitchRow(SocialNotificationType.FRIEND_REQUEST.labelPtBr, friendReq) { friendReq = it }
                ConsentSwitchRow(SocialNotificationType.FRIEND_ACCEPTED.labelPtBr, friendAcc) { friendAcc = it }
                ConsentSwitchRow(SocialNotificationType.GROUP_INVITE.labelPtBr, groupInv) { groupInv = it }
                ConsentSwitchRow(SocialNotificationType.GROUP_MEMBER_JOINED.labelPtBr, groupJoin) { groupJoin = it }
                ConsentSwitchRow(SocialNotificationType.FRIEND_RESULT.labelPtBr, friendRes) { friendRes = it }
                ConsentSwitchRow(SocialNotificationType.RANKING_CHANGED.labelPtBr, rankChg) { rankChg = it }
                ConsentSwitchRow(SocialNotificationType.WORKOUT_CHECKIN.labelPtBr, workoutChk) { workoutChk = it }
                ConsentSwitchRow(SocialNotificationType.WORKOUT_NUDGE.labelPtBr, workoutNd) { workoutNd = it }
                ConsentSwitchRow(SocialNotificationType.MEETUP_INVITE.labelPtBr, meetupInv) { meetupInv = it }
                ConsentSwitchRow(SocialNotificationType.MEETUP_RESPONSE.labelPtBr, meetupResp) { meetupResp = it }
                ConsentSwitchRow(SocialNotificationType.CHALLENGE_CREATED.labelPtBr, challengeCr) { challengeCr = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        NotificationPreferences(
                            friendRequest = friendReq,
                            friendAccepted = friendAcc,
                            groupInvite = groupInv,
                            groupMemberJoined = groupJoin,
                            friendResult = friendRes,
                            rankingChanged = rankChg,
                            workoutCheckin = workoutChk,
                            workoutNudge = workoutNd,
                            meetupInvite = meetupInv,
                            meetupResponse = meetupResp,
                            challengeCreated = challengeCr,
                        ),
                    )
                },
            ) { Text("Salvar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun BlockedUsersModal(
    blocked: List<com.abacatudo.receitas.domain.model.BlockedUserItem>,
    onUnblock: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Usuários bloqueados") },
        text = {
            if (blocked.isEmpty()) {
                Text("Nenhum usuário bloqueado.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    blocked.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(item.displayName, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onUnblock(item.blockedUserId) }) {
                                Text("Desbloquear")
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
private fun ConsentSwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun MetricBadgePill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptySectionCard(
    title: String,
    subtitle: String,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LocalAbacatudoColors.current.cardBorderColor),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionSubHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun StatusBanner(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val bg = if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.12f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    val fg = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onDismiss),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            Text(text = text, style = MaterialTheme.typography.bodySmall, color = fg, modifier = Modifier.weight(1f))
        }
    }
}
