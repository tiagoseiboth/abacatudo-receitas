package com.abacatudo.receitas.ui.screens.amigos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.core.social.SocialSyncCoordinator
import com.abacatudo.receitas.data.local.normalizeSupabaseProjectUrl
import com.abacatudo.receitas.data.remote.RealtimeConnectionState
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.SupabaseRealtimeClient
import com.abacatudo.receitas.data.repository.SocialDashboardData
import com.abacatudo.receitas.data.repository.SocialRepository
import com.abacatudo.receitas.domain.model.BlockedUserItem
import com.abacatudo.receitas.domain.model.EmailInviteOutcome
import com.abacatudo.receitas.domain.model.EmailInviteResult
import com.abacatudo.receitas.domain.model.FriendDailyMealsItem
import com.abacatudo.receitas.domain.model.FriendSummary
import com.abacatudo.receitas.domain.model.FriendshipRequestItem
import com.abacatudo.receitas.domain.model.GroupInviteItem
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.InviteCodePreview
import com.abacatudo.receitas.domain.model.InviteRelationshipState
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SocialNotificationItem
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.domain.model.UserInviteItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Sub-abas internas da seção Amigos. */
enum class AmigosSubTab(val labelPtBr: String) {
    FRIENDS("Amigos"),
    MEALS("Refeições"),
    GROUPS("Grupos"),
    INVITES("Convites"),
    ALERTS("Alertas"),
}

/** Estado completo da tela Amigos (autenticação opcional, amizades, grupos, convites, alertas e privacidade). */
data class AmigosUiState(
    val isLoading: Boolean = true,
    val isSupabaseConfigured: Boolean = false,
    val supabaseUrlInput: String = "",
    val supabaseAnonKeyInput: String = "",
    val isFromBuildConfig: Boolean = false,
    val isSavingConfig: Boolean = false,
    val isAuthenticated: Boolean = false,
    val userEmail: String = "",
    val isAuthRegisterMode: Boolean = false,
    val authDisplayNameInput: String = "",
    val authEmailInput: String = "",
    val authPasswordInput: String = "",
    val isAuthenticating: Boolean = false,
    val authMessage: String? = null,
    val authError: String? = null,
    val selectedSubTab: AmigosSubTab = AmigosSubTab.FRIENDS,
    val myProfile: SocialProfile? = null,
    val friends: List<FriendSummary> = emptyList(),
    val mealFeedEntries: List<FriendDailyMealsItem> = emptyList(),
    val todayIso: String = LocalDate.now().toString(),
    val selectedMealsDate: String = LocalDate.now().toString(),
    val selectedMealTypeFilter: MealType? = null,
    val incomingFriendRequests: List<FriendshipRequestItem> = emptyList(),
    val outgoingFriendRequests: List<FriendshipRequestItem> = emptyList(),
    val pendingEmailInvites: List<UserInviteItem> = emptyList(),
    val blockedUsers: List<BlockedUserItem> = emptyList(),
    val groups: List<GroupSummary> = emptyList(),
    val incomingGroupInvites: List<GroupInviteItem> = emptyList(),
    val notifications: List<SocialNotificationItem> = emptyList(),
    val realtimeState: RealtimeConnectionState = RealtimeConnectionState.DISCONNECTED,
    val isSyncing: Boolean = false,
    val pendingSyncCount: Int = 0,
    val isBusyAction: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
    val avatarRevision: Int = 0,
    val friendCodeInput: String = "",
    val isLookingUpCode: Boolean = false,
    val codePreview: InviteCodePreview? = null,
    val codeLookupError: String? = null,
    val friendEmailInput: String = "",
    val isSendingEmailInvite: Boolean = false,
    val emailInviteResult: EmailInviteResult? = null,
    val emailInviteError: String? = null,
) {
    val pendingInvitesCount: Int
        get() = incomingFriendRequests.size + incomingGroupInvites.size

    val unreadAlertsCount: Int
        get() = notifications.count { !it.isRead }

    val mealsForSelectedDate: List<FriendDailyMealsItem>
        get() = mealFeedEntries.filter { item ->
            item.result.resultDate == selectedMealsDate &&
                (selectedMealTypeFilter == null || item.result.meals.any { it.mealType == selectedMealTypeFilter })
        }

    val latestMealFeedDate: String?
        get() = mealFeedEntries.maxOfOrNull { it.result.resultDate }
}

/** ViewModel da aba Amigos. */
class AmigosViewModel(
    private val socialRepository: SocialRepository,
    private val syncCoordinator: SocialSyncCoordinator? = null,
    private val realtimeClient: SupabaseRealtimeClient? = null,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private val initialToday = todayProvider().toString()
    private val _uiState = MutableStateFlow(
        AmigosUiState(
            todayIso = initialToday,
            selectedMealsDate = initialToday,
        ),
    )
    val uiState: StateFlow<AmigosUiState> = _uiState.asStateFlow()

    private var hasInitializedConfigInputs = false

    init {
        observeDashboard()
    }

    private fun observeDashboard() {
        val realtimeFlow = realtimeClient?.connectionState ?: flowOf(RealtimeConnectionState.DISCONNECTED)
        val syncingFlow = syncCoordinator?.isSyncing ?: flowOf(false)
        viewModelScope.launch {
            combine(
                socialRepository.observeDashboardData(),
                realtimeFlow,
                syncingFlow,
                socialRepository.avatarVersionFlow,
            ) { data: SocialDashboardData, rtState, syncing, avRev ->
                Quad(data, rtState, syncing, avRev)
            }.collectLatest { (data, rtState, syncing, avRev) ->
                _uiState.update { state ->
                    val shouldSeedInputs = !hasInitializedConfigInputs
                    if (shouldSeedInputs) {
                        hasInitializedConfigInputs = true
                    }
                    val currentToday = todayProvider().toString()
                    state.copy(
                        isLoading = false,
                        isSupabaseConfigured = data.config.isConfigured,
                        supabaseUrlInput = if (shouldSeedInputs) data.config.url else state.supabaseUrlInput,
                        supabaseAnonKeyInput = if (shouldSeedInputs) data.config.anonKey else state.supabaseAnonKeyInput,
                        isFromBuildConfig = data.config.isFromBuildConfig,
                        isAuthenticated = data.session != null,
                        userEmail = data.session?.email.orEmpty(),
                        myProfile = data.myProfile,
                        friends = data.friends,
                        mealFeedEntries = data.mealFeedEntries,
                        todayIso = currentToday,
                        incomingFriendRequests = data.incomingFriendRequests,
                        outgoingFriendRequests = data.outgoingFriendRequests,
                        pendingEmailInvites = data.pendingEmailInvites,
                        blockedUsers = data.blockedUsers,
                        groups = data.groups,
                        incomingGroupInvites = data.incomingGroupInvites,
                        notifications = data.notifications,
                        realtimeState = rtState,
                        isSyncing = syncing,
                        pendingSyncCount = data.pendingSyncCount,
                        avatarRevision = avRev,
                    )
                }
            }
        }
    }

    fun selectSubTab(tab: AmigosSubTab) {
        _uiState.update { it.copy(selectedSubTab = tab, feedbackMessage = null, errorMessage = null) }
    }

    fun selectMealsDate(isoDate: String) {
        val parsed = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return
        val maxDate = todayProvider()
        val clamped = if (parsed.isAfter(maxDate)) maxDate else parsed
        _uiState.update { it.copy(selectedMealsDate = clamped.toString()) }
    }

    fun shiftMealsDate(deltaDays: Long) {
        val current = runCatching { LocalDate.parse(_uiState.value.selectedMealsDate) }.getOrNull() ?: todayProvider()
        val maxDate = todayProvider()
        val target = current.plusDays(deltaDays)
        val clamped = if (target.isAfter(maxDate)) maxDate else target
        _uiState.update { it.copy(selectedMealsDate = clamped.toString()) }
    }

    fun selectMealTypeFilter(mealType: MealType?) {
        _uiState.update { it.copy(selectedMealTypeFilter = mealType) }
    }

    fun onSupabaseUrlChange(value: String) {
        _uiState.update { it.copy(supabaseUrlInput = value, authError = null, errorMessage = null) }
    }

    fun onSupabaseAnonKeyChange(value: String) {
        _uiState.update { it.copy(supabaseAnonKeyInput = value, authError = null, errorMessage = null) }
    }

    fun saveSupabaseConfig() {
        val url = normalizeSupabaseProjectUrl(_uiState.value.supabaseUrlInput)
        val key = _uiState.value.supabaseAnonKeyInput.trim()
        if (!url.startsWith("https://")) {
            _uiState.update { it.copy(errorMessage = "Informe a URL do projeto Supabase começando com https://") }
            return
        }
        if (key.length < 20) {
            _uiState.update { it.copy(errorMessage = "Informe a chave pública (sb_publishable_... ou anon) válida do projeto.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingConfig = true, errorMessage = null, feedbackMessage = null) }
            socialRepository.saveRuntimeConfig(url, key)
            _uiState.update {
                it.copy(
                    isSavingConfig = false,
                    feedbackMessage = "Conexão com o Supabase salva com segurança!",
                )
            }
        }
    }

    fun toggleAuthMode(registerMode: Boolean) {
        _uiState.update {
            it.copy(isAuthRegisterMode = registerMode, authError = null, authMessage = null)
        }
    }

    fun onAuthDisplayNameChange(value: String) {
        _uiState.update { it.copy(authDisplayNameInput = value, authError = null) }
    }

    fun onAuthEmailChange(value: String) {
        _uiState.update { it.copy(authEmailInput = value, authError = null) }
    }

    fun onAuthPasswordChange(value: String) {
        _uiState.update { it.copy(authPasswordInput = value, authError = null) }
    }

    fun submitAuth() {
        val state = _uiState.value
        if (state.isAuthenticating) return
        val email = state.authEmailInput.trim()
        val password = state.authPasswordInput
        val name = state.authDisplayNameInput.trim()

        if (!email.contains("@") || !email.contains(".")) {
            _uiState.update { it.copy(authError = "Informe um e-mail válido.") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(authError = "A senha deve ter pelo menos 6 caracteres.") }
            return
        }
        if (state.isAuthRegisterMode && name.length < 2) {
            _uiState.update { it.copy(authError = "Informe seu nome de exibição (mínimo 2 caracteres).") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true, authError = null, authMessage = null) }
            val result = if (state.isAuthRegisterMode) {
                socialRepository.signUp(email, password, name)
            } else {
                socialRepository.signIn(email, password)
            }
            when (result) {
                is RemoteResult.Success -> {
                    if (result.data.requiresEmailConfirmation) {
                        _uiState.update {
                            it.copy(
                                isAuthenticating = false,
                                isAuthRegisterMode = false,
                                authPasswordInput = "",
                                authMessage = "Conta criada! Confirme o link enviado no seu e-mail e faça login.",
                            )
                        }
                    } else {
                        syncCoordinator?.flushPendingAndSyncRecent(days = 30)
                        _uiState.update {
                            it.copy(
                                isAuthenticating = false,
                                authPasswordInput = "",
                                feedbackMessage = "Conectado com sucesso!",
                            )
                        }
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update {
                        it.copy(isAuthenticating = false, authError = result.messagePtBr)
                    }
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true) }
            socialRepository.signOut()
            _uiState.update {
                it.copy(
                    isBusyAction = false,
                    feedbackMessage = "Você saiu da conta social. Seus dados locais permanecem salvos.",
                    errorMessage = null,
                )
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, feedbackMessage = null) }
            val res = syncCoordinator?.syncNow() ?: socialRepository.refreshSnapshot()
            when (res) {
                is RemoteResult.Success -> _uiState.update { it.copy(feedbackMessage = "Dados sincronizados com sucesso!") }
                is RemoteResult.Error -> _uiState.update { it.copy(errorMessage = res.messagePtBr) }
            }
        }
    }

    fun saveProfileAndPrivacy(
        displayName: String,
        activityStatus: String,
        consent: PrivacyConsentSettings,
    ) {
        val profile = _uiState.value.myProfile ?: return
        val cleanName = displayName.trim()
        if (cleanName.length < 2) {
            _uiState.update { it.copy(errorMessage = "O nome deve ter pelo menos 2 caracteres.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null, feedbackMessage = null) }
            val res = socialRepository.updateProfileAndPrivacy(
                displayName = cleanName,
                activityStatus = activityStatus.trim(),
                avatarUrl = profile.avatarUrl,
                consent = consent,
                notificationPreferences = profile.notificationPreferences,
            )
            when (res) {
                is RemoteResult.Success -> {
                    syncCoordinator?.flushPendingAndSyncRecent(days = 14)
                    _uiState.update {
                        it.copy(isBusyAction = false, feedbackMessage = "Perfil e privacidade atualizados.")
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
                }
            }
        }
    }

    fun saveNotificationPreferences(prefs: NotificationPreferences) {
        val profile = _uiState.value.myProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null, feedbackMessage = null) }
            val res = socialRepository.updateProfileAndPrivacy(
                displayName = profile.displayName,
                activityStatus = profile.activityStatus,
                avatarUrl = profile.avatarUrl,
                consent = profile.consent,
                notificationPreferences = prefs,
            )
            _uiState.update {
                when (res) {
                    is RemoteResult.Success -> it.copy(isBusyAction = false, feedbackMessage = "Preferências de notificação salvas.")
                    is RemoteResult.Error -> it.copy(isBusyAction = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun uploadMyAvatar(jpegBytes: ByteArray) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null) }
            val res = socialRepository.uploadMyAvatar(jpegBytes)
            _uiState.update {
                when (res) {
                    is RemoteResult.Success -> it.copy(isBusyAction = false, feedbackMessage = "Foto de perfil atualizada!")
                    is RemoteResult.Error -> it.copy(isBusyAction = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun onFriendCodeChange(value: String) {
        _uiState.update { it.copy(friendCodeInput = value, codePreview = null, codeLookupError = null) }
    }

    fun lookupFriendByCode() {
        val code = _uiState.value.friendCodeInput.trim()
        if (code.length < 4) {
            _uiState.update { it.copy(codeLookupError = "Digite o código completo (ex: ABAC-123456).") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLookingUpCode = true, codeLookupError = null, codePreview = null) }
            when (val res = socialRepository.previewInviteCode(code)) {
                is RemoteResult.Success -> {
                    val preview = res.data
                    val blockMsg = when (preview.relationshipState) {
                        InviteRelationshipState.SELF -> "Este é o seu próprio código de convite."
                        InviteRelationshipState.ALREADY_FRIENDS -> "${preview.displayName} já está na sua lista de amigos."
                        InviteRelationshipState.PENDING_OUTGOING -> "Você já enviou uma solicitação para ${preview.displayName}."
                        else -> null
                    }
                    _uiState.update {
                        it.copy(
                            isLookingUpCode = false,
                            codePreview = preview,
                            codeLookupError = blockMsg,
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update { it.copy(isLookingUpCode = false, codeLookupError = res.messagePtBr) }
                }
            }
        }
    }

    fun confirmAddFriendByCode(onDone: () -> Unit = {}) {
        val code = _uiState.value.friendCodeInput.trim()
        if (code.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLookingUpCode = true, codeLookupError = null) }
            when (val res = socialRepository.requestFriendByCode(code)) {
                is RemoteResult.Success -> {
                    val msg = if (res.data == "accepted") {
                        "Vocês enviaram convites mútuos e já são amigos!"
                    } else {
                        "Solicitação de amizade enviada!"
                    }
                    _uiState.update {
                        it.copy(
                            isLookingUpCode = false,
                            friendCodeInput = "",
                            codePreview = null,
                            feedbackMessage = msg,
                        )
                    }
                    onDone()
                }
                is RemoteResult.Error -> {
                    _uiState.update { it.copy(isLookingUpCode = false, codeLookupError = res.messagePtBr) }
                }
            }
        }
    }

    fun clearCodeModal() {
        _uiState.update {
            it.copy(friendCodeInput = "", isLookingUpCode = false, codePreview = null, codeLookupError = null)
        }
    }

    fun onFriendEmailChange(value: String) {
        _uiState.update { it.copy(friendEmailInput = value, emailInviteError = null, emailInviteResult = null) }
    }

    fun sendFriendInviteByEmail() {
        val email = _uiState.value.friendEmailInput.trim().lowercase()
        if (!email.contains("@") || !email.contains(".")) {
            _uiState.update { it.copy(emailInviteError = "Informe um endereço de e-mail válido.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingEmailInvite = true, emailInviteError = null, emailInviteResult = null) }
            when (val res = socialRepository.requestOrInviteByEmail(email)) {
                is RemoteResult.Success -> {
                    val outcomeMsg = when (res.data.outcome) {
                        EmailInviteOutcome.REQUEST_SENT -> "Solicitação de amizade enviada para ${res.data.maskedEmail}."
                        EmailInviteOutcome.ALREADY_CONNECTED -> "${res.data.maskedEmail} já está na sua lista de amigos."
                        EmailInviteOutcome.PENDING_EXISTS -> "Já existe um convite pendente para ${res.data.maskedEmail}."
                        EmailInviteOutcome.INVITE_RECORDED -> null
                    }
                    _uiState.update {
                        it.copy(
                            isSendingEmailInvite = false,
                            emailInviteResult = res.data,
                            feedbackMessage = outcomeMsg ?: it.feedbackMessage,
                        )
                    }
                }
                is RemoteResult.Error -> {
                    _uiState.update { it.copy(isSendingEmailInvite = false, emailInviteError = res.messagePtBr) }
                }
            }
        }
    }

    fun clearEmailModal() {
        _uiState.update {
            it.copy(friendEmailInput = "", isSendingEmailInvite = false, emailInviteResult = null, emailInviteError = null)
        }
    }

    fun cancelUserInvite(inviteId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null) }
            when (val res = socialRepository.cancelUserInvite(inviteId)) {
                is RemoteResult.Success -> _uiState.update { it.copy(isBusyAction = false, feedbackMessage = "Convite cancelado.") }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun respondFriendRequest(requestId: String, accept: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null, feedbackMessage = null) }
            when (val res = socialRepository.respondFriendRequest(requestId, accept)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(
                        isBusyAction = false,
                        feedbackMessage = if (accept) "Solicitação aceita!" else "Solicitação recusada/cancelada.",
                    )
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun removeFriend(friendUserId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null) }
            when (val res = socialRepository.removeFriend(friendUserId)) {
                is RemoteResult.Success -> _uiState.update { it.copy(isBusyAction = false, feedbackMessage = "Amizade removida.") }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun blockUser(targetUserId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null) }
            when (val res = socialRepository.blockUser(targetUserId)) {
                is RemoteResult.Success -> _uiState.update { it.copy(isBusyAction = false, feedbackMessage = "Usuário bloqueado com segurança.") }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun unblockUser(targetUserId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null) }
            when (val res = socialRepository.unblockUser(targetUserId)) {
                is RemoteResult.Success -> _uiState.update { it.copy(isBusyAction = false, feedbackMessage = "Usuário desbloqueado.") }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun createGroup(
        name: String,
        description: String,
        iconKey: String,
        imageBytes: ByteArray? = null,
        onCreated: (String) -> Unit = {},
    ) {
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            _uiState.update { it.copy(errorMessage = "O nome do grupo deve ter pelo menos 2 caracteres.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null, feedbackMessage = null) }
            when (val res = socialRepository.createGroup(cleanName, description.trim(), iconKey, imageBytes)) {
                is RemoteResult.Success -> {
                    _uiState.update {
                        it.copy(isBusyAction = false, feedbackMessage = "Grupo privado \"${res.data.name}\" criado!")
                    }
                    onCreated(res.data.id)
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun joinGroupByCode(code: String, onJoined: (String) -> Unit = {}) {
        val cleanCode = code.trim()
        if (cleanCode.length < 4) {
            _uiState.update { it.copy(errorMessage = "Informe o código válido do grupo (ex: GRP-123456).") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null) }
            when (val res = socialRepository.joinGroupByCode(cleanCode)) {
                is RemoteResult.Success -> {
                    _uiState.update { it.copy(isBusyAction = false, feedbackMessage = "Você entrou no grupo \"${res.data.name}\"!") }
                    onJoined(res.data.id)
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun respondGroupInvite(inviteId: String, accept: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true, errorMessage = null) }
            when (val res = socialRepository.respondGroupInvite(inviteId, accept)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(
                        isBusyAction = false,
                        feedbackMessage = if (accept) "Você entrou no grupo!" else "Convite recusado.",
                    )
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isBusyAction = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            socialRepository.markAllNotificationsRead()
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            socialRepository.markNotificationRead(notificationId)
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null, authError = null, authMessage = null) }
    }

    suspend fun loadAvatarBytes(objectPath: String): ByteArray? =
        socialRepository.loadAvatarBytes(objectPath)
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
