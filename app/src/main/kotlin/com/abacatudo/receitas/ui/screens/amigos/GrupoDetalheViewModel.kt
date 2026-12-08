package com.abacatudo.receitas.ui.screens.amigos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.core.social.SocialSyncCoordinator
import com.abacatudo.receitas.data.remote.RealtimeConnectionState
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.SupabaseRealtimeClient
import com.abacatudo.receitas.data.repository.GroupDetailData
import com.abacatudo.receitas.data.repository.SocialRepository
import com.abacatudo.receitas.domain.calculator.GroupRankingCalculator
import com.abacatudo.receitas.domain.model.GroupCollectiveStats
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.MemberRankingRow
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Estado completo da tela de Detalhe, Dashboard Comparativo e Ranking de um Grupo Privado. */
data class GrupoDetalheUiState(
    val isLoading: Boolean = true,
    val myUserId: String = "",
    val group: GroupSummary? = null,
    val selectedPeriod: RankingPeriod = RankingPeriod.WEEKLY,
    val selectedCriterion: RankingCriterion = RankingCriterion.BEST_RESULT,
    val rankingRows: List<MemberRankingRow> = emptyList(),
    val collectiveStats: GroupCollectiveStats? = null,
    val members: List<GroupMemberItem> = emptyList(),
    val allGroupResults: List<SharedDailyResult> = emptyList(),
    val friendsToInvite: List<SocialProfile> = emptyList(),
    val realtimeState: RealtimeConnectionState = RealtimeConnectionState.DISCONNECTED,
    val isSyncing: Boolean = false,
    val isWorking: Boolean = false,
    val feedbackMessage: String? = null,
    val errorMessage: String? = null,
    val leftOrDeleted: Boolean = false,
    val avatarRevision: Int = 0,
) {
    val myRole: GroupRole
        get() = group?.myRole ?: GroupRole.MEMBER
}

/** ViewModel responsável pelo dashboard comparativo, ranking e administração de um grupo privado. */
class GrupoDetalheViewModel(
    private val groupId: String,
    private val socialRepository: SocialRepository,
    private val syncCoordinator: SocialSyncCoordinator? = null,
    private val realtimeClient: SupabaseRealtimeClient? = null,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private val selectedPeriodFlow = MutableStateFlow(RankingPeriod.WEEKLY)
    private val selectedCriterionFlow = MutableStateFlow(RankingCriterion.BEST_RESULT)

    private val _uiState = MutableStateFlow(GrupoDetalheUiState())
    val uiState: StateFlow<GrupoDetalheUiState> = _uiState.asStateFlow()

    init {
        observeGroupDetail()
    }

    private fun observeGroupDetail() {
        val realtimeFlow = realtimeClient?.connectionState ?: flowOf(RealtimeConnectionState.DISCONNECTED)
        val syncingFlow = syncCoordinator?.isSyncing ?: flowOf(false)
        viewModelScope.launch {
            val selectionFlow = combine(selectedPeriodFlow, selectedCriterionFlow) { p, c -> p to c }
            combine(
                socialRepository.observeGroupDetailData(groupId),
                selectionFlow,
                realtimeFlow,
                syncingFlow,
                socialRepository.avatarVersionFlow,
            ) { detail: GroupDetailData?, (period, criterion), rtState, syncing, avRev ->
                DetailInputs(detail, period, criterion, rtState, syncing, avRev)
            }.collectLatest { (detail, period, criterion, rtState, syncing, avRev) ->
                if (detail == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            group = null,
                            selectedPeriod = period,
                            selectedCriterion = criterion,
                            realtimeState = rtState,
                            isSyncing = syncing,
                            avatarRevision = avRev,
                        )
                    }
                    return@collectLatest
                }

                val (rows, stats) = GroupRankingCalculator.calculateRanking(
                    members = detail.members,
                    results = detail.sharedResults,
                    period = period,
                    criterion = criterion,
                    today = todayProvider(),
                )

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        myUserId = detail.myUserId,
                        group = detail.group,
                        selectedPeriod = period,
                        selectedCriterion = criterion,
                        rankingRows = rows,
                        collectiveStats = stats,
                        members = detail.members,
                        allGroupResults = detail.sharedResults,
                        friendsToInvite = detail.friendsNotInGroup,
                        realtimeState = rtState,
                        isSyncing = syncing,
                        avatarRevision = avRev,
                    )
                }
            }
        }
    }

    fun selectPeriod(period: RankingPeriod) {
        selectedPeriodFlow.value = period
    }

    fun selectCriterion(criterion: RankingCriterion) {
        selectedCriterionFlow.value = criterion
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, feedbackMessage = null) }
            val res = syncCoordinator?.syncNow() ?: socialRepository.refreshSnapshot()
            if (res is RemoteResult.Error) {
                _uiState.update { it.copy(errorMessage = res.messagePtBr) }
            }
        }
    }

    fun inviteFriend(friendUserId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            when (val res = socialRepository.inviteFriendToGroup(groupId, friendUserId)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Convite para o grupo enviado!")
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isWorking = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun updateGroupDetails(name: String, description: String, iconKey: String) {
        val current = _uiState.value.group ?: return
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            _uiState.update { it.copy(errorMessage = "Nome do grupo inválido (mínimo 2 caracteres).") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = socialRepository.updateGroup(groupId, cleanName, description.trim(), iconKey, current.imageUrl)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Dados do grupo atualizados.")
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isWorking = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun uploadGroupAvatar(jpegBytes: ByteArray) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = socialRepository.uploadGroupAvatar(groupId, jpegBytes)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Imagem do grupo atualizada!")
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isWorking = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun updateMemberRole(targetUserId: String, role: GroupRole) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = socialRepository.updateGroupMemberRole(groupId, targetUserId, role)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Permissão de participante atualizada.")
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isWorking = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun removeMember(targetUserId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = socialRepository.removeGroupMember(groupId, targetUserId)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Participante removido do grupo.")
                }
                is RemoteResult.Error -> _uiState.update { it.copy(isWorking = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun leaveGroup() {
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = socialRepository.leaveGroup(groupId)) {
                is RemoteResult.Success -> _uiState.update { it.copy(isWorking = false, leftOrDeleted = true) }
                is RemoteResult.Error -> _uiState.update { it.copy(isWorking = false, errorMessage = res.messagePtBr) }
            }
        }
    }

    fun resultsForMember(userId: String): List<SharedDailyResult> =
        _uiState.value.allGroupResults
            .filter { it.userId == userId }
            .sortedBy { it.resultDate }

    fun clearMessages() {
        _uiState.update { it.copy(feedbackMessage = null, errorMessage = null) }
    }

    suspend fun loadAvatarBytes(objectPath: String): ByteArray? =
        socialRepository.loadAvatarBytes(objectPath)

    private data class DetailInputs(
        val detail: GroupDetailData?,
        val period: RankingPeriod,
        val criterion: RankingCriterion,
        val realtimeState: RealtimeConnectionState,
        val isSyncing: Boolean,
        val avatarRevision: Int,
    )
}
