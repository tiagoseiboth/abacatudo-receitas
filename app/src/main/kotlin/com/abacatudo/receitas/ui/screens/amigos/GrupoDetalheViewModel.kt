package com.abacatudo.receitas.ui.screens.amigos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abacatudo.receitas.core.social.SocialSyncCoordinator
import com.abacatudo.receitas.data.remote.RealtimeConnectionState
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.SupabaseRealtimeClient
import com.abacatudo.receitas.data.repository.GroupDetailData
import com.abacatudo.receitas.data.repository.GroupWorkoutData
import com.abacatudo.receitas.data.repository.SocialRepository
import com.abacatudo.receitas.data.repository.WorkoutRepository
import com.abacatudo.receitas.domain.calculator.GroupRankingCalculator
import com.abacatudo.receitas.domain.calculator.WorkoutStreakCalculator
import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.ChallengeParticipantProgress
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.GroupCollectiveStats
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.GroupWorkoutFeedItem
import com.abacatudo.receitas.domain.model.MeetupRsvpStatus
import com.abacatudo.receitas.domain.model.MemberRankingRow
import com.abacatudo.receitas.domain.model.NudgeCandidate
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutMeetup
import com.abacatudo.receitas.domain.model.WorkoutMemberRankingRow
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutRankingCriterion
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Abas internas do detalhe de Grupo Privado. */
enum class GroupDetailSubTab(val labelPtBr: String) {
    FEED("Feed"),
    CHALLENGES("Desafios"),
    RANKING("Ranking"),
    MEETUPS("Treinos Juntos"),
}

/** Alternância entre o ranking de dieta (diário) e constância nos treinos dentro do grupo. */
enum class GroupRankingMode(val labelPtBr: String) {
    DIET("Dieta"),
    WORKOUT("Treino"),
}

/** Estado completo da tela de Detalhe, Feed GymRats, Desafios, Ranking e Participantes de um Grupo Privado. */
data class GrupoDetalheUiState(
    val isLoading: Boolean = true,
    val myUserId: String = "",
    val todayDate: String = LocalDate.now().toString(),
    val group: GroupSummary? = null,
    val selectedSubTab: GroupDetailSubTab = GroupDetailSubTab.FEED,
    val selectedRankingMode: GroupRankingMode = GroupRankingMode.DIET,
    val selectedPeriod: RankingPeriod = RankingPeriod.WEEKLY,
    val selectedCriterion: RankingCriterion = RankingCriterion.BEST_RESULT,
    val selectedWorkoutCriterion: WorkoutRankingCriterion = WorkoutRankingCriterion.TRAINED_DAYS,
    val rankingRows: List<MemberRankingRow> = emptyList(),
    val workoutRankingRows: List<WorkoutMemberRankingRow> = emptyList(),
    val collectiveStats: GroupCollectiveStats? = null,
    val members: List<GroupMemberItem> = emptyList(),
    val allGroupResults: List<SharedDailyResult> = emptyList(),
    val friendsToInvite: List<SocialProfile> = emptyList(),
    val availableGroupsForCheckin: List<GroupSummary> = emptyList(),
    val feedItems: List<GroupWorkoutFeedItem> = emptyList(),
    val challengesWithProgress: List<Pair<GroupChallenge, List<ChallengeParticipantProgress>>> = emptyList(),
    val meetups: List<WorkoutMeetup> = emptyList(),
    val nudgeCandidatesToday: List<NudgeCandidate> = emptyList(),
    val workoutPhotoRevision: Int = 0,
    val hasWorkoutModule: Boolean = false,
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

/** ViewModel responsável pelo dashboard comparativo, feed de treinos, desafios, ranking e GymBro. */
class GrupoDetalheViewModel(
    private val groupId: String,
    private val socialRepository: SocialRepository,
    private val syncCoordinator: SocialSyncCoordinator? = null,
    private val realtimeClient: SupabaseRealtimeClient? = null,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val workoutRepository: WorkoutRepository? = null,
) : ViewModel() {

    private val selectedSubTabFlow = MutableStateFlow(GroupDetailSubTab.FEED)
    private val selectedRankingModeFlow = MutableStateFlow(GroupRankingMode.DIET)
    private val selectedPeriodFlow = MutableStateFlow(RankingPeriod.WEEKLY)
    private val selectedCriterionFlow = MutableStateFlow(RankingCriterion.BEST_RESULT)
    private val selectedWorkoutCriterionFlow = MutableStateFlow(WorkoutRankingCriterion.TRAINED_DAYS)

    private val _uiState = MutableStateFlow(GrupoDetalheUiState())
    val uiState: StateFlow<GrupoDetalheUiState> = _uiState.asStateFlow()

    init {
        observeGroupDetail()
    }

    private fun observeGroupDetail() {
        val realtimeFlow = realtimeClient?.connectionState ?: flowOf(RealtimeConnectionState.DISCONNECTED)
        val syncingFlow = syncCoordinator?.isSyncing ?: flowOf(false)
        val workoutGroupFlow = workoutRepository?.observeGroupWorkoutData(groupId) ?: flowOf(null)
        val myGroupsFlow = workoutRepository?.observePersonalAgenda()?.map { it.availableGroups } ?: flowOf(emptyList())
        val workoutPhotoRevFlow = workoutRepository?.photoVersionFlow ?: flowOf(0)

        viewModelScope.launch {
            val selectionFlow = combine(
                selectedSubTabFlow,
                selectedRankingModeFlow,
                selectedPeriodFlow,
                selectedCriterionFlow,
                selectedWorkoutCriterionFlow,
            ) { subTab, rankMode, period, dietCrit, workoutCrit ->
                SelectionState(subTab, rankMode, period, dietCrit, workoutCrit)
            }
            val metaFlow = combine(
                realtimeFlow,
                syncingFlow,
                socialRepository.avatarVersionFlow,
                workoutPhotoRevFlow,
            ) { rtState, syncing, avRev, wPhotoRev ->
                MetaState(rtState, syncing, avRev, wPhotoRev)
            }
            combine(
                socialRepository.observeGroupDetailData(groupId),
                selectionFlow,
                metaFlow,
                workoutGroupFlow,
                myGroupsFlow,
            ) { detail: GroupDetailData?, sel, meta, wGroup: GroupWorkoutData?, myGroups ->
                DetailInputs(detail, sel, meta, wGroup, myGroups)
            }.collectLatest { (detail, sel, meta, wGroup, myGroups) ->
                val today = todayProvider()
                if (detail == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            todayDate = today.toString(),
                            group = null,
                            selectedSubTab = sel.subTab,
                            selectedRankingMode = sel.rankingMode,
                            selectedPeriod = sel.period,
                            selectedCriterion = sel.dietCriterion,
                            selectedWorkoutCriterion = sel.workoutCriterion,
                            realtimeState = meta.realtimeState,
                            isSyncing = meta.isSyncing,
                            avatarRevision = meta.avatarRevision,
                            workoutPhotoRevision = meta.workoutPhotoRevision,
                            hasWorkoutModule = workoutRepository != null,
                        )
                    }
                    return@collectLatest
                }

                val (rows, stats) = GroupRankingCalculator.calculateRanking(
                    members = detail.members,
                    results = detail.sharedResults,
                    period = sel.period,
                    criterion = sel.dietCriterion,
                    today = today,
                )

                val workoutRanking = if (wGroup != null) {
                    WorkoutStreakCalculator.computeGroupWorkoutRanking(
                        members = detail.members,
                        groupCheckins = wGroup.allGroupCheckins,
                        schedulesByUser = wGroup.schedulesByUser,
                        overridesByUser = wGroup.overridesByUser,
                        period = sel.period,
                        criterion = sel.workoutCriterion,
                        today = today,
                    )
                } else {
                    emptyList()
                }

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        myUserId = detail.myUserId,
                        todayDate = today.toString(),
                        group = detail.group,
                        selectedSubTab = sel.subTab,
                        selectedRankingMode = sel.rankingMode,
                        selectedPeriod = sel.period,
                        selectedCriterion = sel.dietCriterion,
                        selectedWorkoutCriterion = sel.workoutCriterion,
                        rankingRows = rows,
                        workoutRankingRows = workoutRanking,
                        collectiveStats = stats,
                        members = detail.members,
                        allGroupResults = detail.sharedResults,
                        friendsToInvite = detail.friendsNotInGroup,
                        availableGroupsForCheckin = myGroups.ifEmpty { listOf(detail.group) },
                        feedItems = wGroup?.feedItems.orEmpty(),
                        challengesWithProgress = wGroup?.challengesWithProgress.orEmpty(),
                        meetups = wGroup?.meetups.orEmpty(),
                        nudgeCandidatesToday = wGroup?.nudgeCandidatesToday.orEmpty(),
                        workoutPhotoRevision = meta.workoutPhotoRevision,
                        hasWorkoutModule = workoutRepository != null,
                        realtimeState = meta.realtimeState,
                        isSyncing = meta.isSyncing,
                        avatarRevision = meta.avatarRevision,
                    )
                }
            }
        }
    }

    fun selectSubTab(subTab: GroupDetailSubTab) {
        selectedSubTabFlow.value = subTab
    }

    fun selectRankingMode(mode: GroupRankingMode) {
        selectedRankingModeFlow.value = mode
    }

    fun selectWorkoutCriterion(criterion: WorkoutRankingCriterion) {
        selectedWorkoutCriterionFlow.value = criterion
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

    suspend fun ensureCheckinPhotoCached(checkin: WorkoutCheckin): File? =
        workoutRepository?.ensureCheckinPhotoCached(checkin)

    fun createWorkoutCheckin(
        workoutDate: String,
        category: WorkoutCategory,
        durationMin: Int?,
        caption: String,
        jpegBytes: ByteArray,
        photoSource: WorkoutPhotoSource,
        exifTakenAtIso: String?,
        groupIds: List<String>,
    ) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null, feedbackMessage = null) }
            when (
                val res = repo.createCheckinWithPhoto(
                    workoutDate = workoutDate,
                    category = category,
                    durationMin = durationMin,
                    caption = caption,
                    jpegBytes = jpegBytes,
                    photoSource = photoSource,
                    exifTakenAtIso = exifTakenAtIso,
                    groupIds = groupIds.ifEmpty { listOf(groupId) },
                )
            ) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Check-in publicado no grupo!")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun deleteWorkoutCheckin(checkinId: String) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = repo.deleteCheckin(checkinId)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Check-in removido.")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun createChallenge(
        title: String,
        targetCount: Int,
        countMode: ChallengeCountMode,
        startDate: String,
        endDate: String,
    ) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = repo.createGroupChallenge(groupId, title, targetCount, countMode, startDate, endDate)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Desafio criado no grupo!")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun deleteChallenge(challengeId: String) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = repo.deleteGroupChallenge(challengeId)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Desafio encerrado/removido.")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun createMeetup(
        title: String,
        scheduledDate: String,
        scheduledTime: String,
        locationNote: String,
        inviteeIds: List<String>,
    ) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = repo.createWorkoutMeetup(groupId, title, scheduledDate, scheduledTime, locationNote, inviteeIds)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Convite Chamar GymBro enviado!")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun respondMeetup(meetupId: String, status: MeetupRsvpStatus) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = repo.respondWorkoutMeetup(meetupId, status)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(
                        isWorking = false,
                        feedbackMessage = if (status == MeetupRsvpStatus.GOING) "Presença confirmada!" else "Resposta registrada.",
                    )
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun deleteMeetup(meetupId: String) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = repo.deleteWorkoutMeetup(meetupId)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Treino junto removido.")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    fun sendNudge(targetUserId: String) {
        val repo = workoutRepository ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, errorMessage = null) }
            when (val res = repo.sendNudge(groupId, targetUserId)) {
                is RemoteResult.Success -> _uiState.update {
                    it.copy(isWorking = false, feedbackMessage = "Cutucada enviada! Hora de treinar!")
                }
                is RemoteResult.Error -> _uiState.update {
                    it.copy(isWorking = false, errorMessage = res.messagePtBr)
                }
            }
        }
    }

    private data class SelectionState(
        val subTab: GroupDetailSubTab,
        val rankingMode: GroupRankingMode,
        val period: RankingPeriod,
        val dietCriterion: RankingCriterion,
        val workoutCriterion: WorkoutRankingCriterion,
    )

    private data class MetaState(
        val realtimeState: RealtimeConnectionState,
        val isSyncing: Boolean,
        val avatarRevision: Int,
        val workoutPhotoRevision: Int,
    )

    private data class DetailInputs(
        val detail: GroupDetailData?,
        val selection: SelectionState,
        val meta: MetaState,
        val workoutGroup: GroupWorkoutData?,
        val myGroups: List<GroupSummary>,
    )
}
