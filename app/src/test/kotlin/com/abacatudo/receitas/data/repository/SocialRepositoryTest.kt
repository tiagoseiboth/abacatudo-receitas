package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.core.social.SocialSyncCoordinator
import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import com.abacatudo.receitas.data.local.dao.BodyMetricDao
import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.GoalHistoryDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.SocialDao
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.dao.WaterLogDao
import com.abacatudo.receitas.data.local.entity.BlockedUserCacheEntity
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.FriendshipCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipRequestCacheEntity
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.GroupCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupMemberCacheEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.PendingResultSyncEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.local.entity.SharedResultCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialNotificationCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialProfileCacheEntity
import com.abacatudo.receitas.data.local.entity.UserInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.local.entity.WaterLogEntity
import com.abacatudo.receitas.data.remote.AuthResult
import com.abacatudo.receitas.data.remote.BlockedUserRemoteDto
import com.abacatudo.receitas.data.remote.FriendshipRemoteDto
import com.abacatudo.receitas.data.remote.FriendshipRequestRemoteDto
import com.abacatudo.receitas.data.remote.GroupInviteRemoteDto
import com.abacatudo.receitas.data.remote.GroupMemberRemoteDto
import com.abacatudo.receitas.data.remote.GroupRemoteDto
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.SocialBackendClient
import com.abacatudo.receitas.data.remote.SocialRemoteSnapshot
import com.abacatudo.receitas.data.remote.UserInviteRemoteDto
import com.abacatudo.receitas.domain.calculator.GroupRankingCalculator
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.EmailInviteOutcome
import com.abacatudo.receitas.domain.model.EmailInviteResult
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.InviteCodePreview
import com.abacatudo.receitas.domain.model.InviteRelationshipState
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.NutritionSummary
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialNotificationItem
import com.abacatudo.receitas.domain.model.SocialNotificationType
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.testutil.InMemoryBodyMetricDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class SocialRepositoryTest {

    private val today = LocalDate.of(2026, 12, 8)

    private class Harness(var isOnline: Boolean = true) {
        val backend = FakeStatefulSocialBackend(isOnlineProvider = { isOnline })
        val configFlow = MutableStateFlow(SupabaseRuntimeConfig("https://proj.supabase.co", "sb_publishable_ok", false))

        val sessionA = MutableStateFlow<StoredSupabaseSession?>(null)
        val daoA = InMemorySocialDao()
        val repoA = createRepo(sessionA, daoA)

        val sessionB = MutableStateFlow<StoredSupabaseSession?>(null)
        val daoB = InMemorySocialDao()
        val repoB = createRepo(sessionB, daoB)

        val sessionC = MutableStateFlow<StoredSupabaseSession?>(null)
        val daoC = InMemorySocialDao()
        val repoC = createRepo(sessionC, daoC)

        private fun createRepo(
            sessionFlow: MutableStateFlow<StoredSupabaseSession?>,
            dao: InMemorySocialDao,
        ): SocialRepository {
            val userScopedBackend = ScopedBackendProxy(backend) { sessionFlow.value?.userId }
            return SocialRepository(
                socialDao = dao,
                backend = userScopedBackend,
                sessionFlow = sessionFlow,
                configFlow = configFlow,
                saveSession = { sessionFlow.value = it },
                clearSession = { sessionFlow.value = null },
                saveConfigOverride = { _, _ -> },
                clearConfigOverride = {},
                todayProvider = { LocalDate.of(2026, 12, 8) },
            )
        }
    }

    @Test
    fun `scenario 1-2-3 add friend by code and email without leaking email, accept or decline requests, prevent duplicates`() = runTest {
        val h = Harness()
        h.repoA.signUp("ana@privado.com", "123456", "Ana")
        h.repoB.signUp("bruno@privado.com", "123456", "Bruno")

        val codeB = h.repoA.observeDashboardData().first().let {
            h.repoB.observeDashboardData().first().myProfile!!.inviteCode
        }

        // Prévia por código não expõe e-mail e detecta código válido
        val preview = h.repoA.previewInviteCode(codeB)
        assertTrue(preview is RemoteResult.Success)
        assertEquals("Bruno", (preview as RemoteResult.Success).data.displayName)
        assertEquals(InviteRelationshipState.NONE, preview.data.relationshipState)

        // Envia por código e impede duplicação
        assertTrue(h.repoA.requestFriendByCode(codeB) is RemoteResult.Success)
        val dup = h.repoA.requestFriendByCode(codeB)
        assertTrue(dup is RemoteResult.Error)

        // Bruno sincroniza e vê a solicitação e aceita
        h.repoB.refreshSnapshot()
        val brunoDash = h.repoB.observeDashboardData().first()
        assertEquals(1, brunoDash.incomingFriendRequests.size)
        assertTrue(h.repoB.respondFriendRequest(brunoDash.incomingFriendRequests.first().id, accept = true) is RemoteResult.Success)
        h.repoA.refreshSnapshot()
        assertEquals(1, h.repoA.observeDashboardData().first().friends.size)

        // Convite por e-mail para conta inexistente registra pendência mascarada sem vazar nada
        val unregRes = h.repoA.requestOrInviteByEmail("carla@novo.com")
        assertTrue(unregRes is RemoteResult.Success)
        val emailResult = (unregRes as RemoteResult.Success).data
        assertEquals(EmailInviteOutcome.INVITE_RECORDED, emailResult.outcome)
        assertEquals("c***@novo.com", emailResult.maskedEmail)
        assertNotNull(emailResult.inviteToken)

        // Quando Carla cria conta com aquele e-mail, recebe solicitação automaticamente e recusa
        h.repoC.signUp("carla@novo.com", "123456", "Carla")
        val carlaDash = h.repoC.observeDashboardData().first()
        assertEquals(1, carlaDash.incomingFriendRequests.size)
        h.repoC.respondFriendRequest(carlaDash.incomingFriendRequests.first().id, accept = false)
        assertEquals(0, h.repoC.observeDashboardData().first().friends.size)
    }

    @Test
    fun `scenario 4-5-6-11-12 create private group, join by code, invite friend, admin roles, remove and leave`() = runTest {
        val h = Harness()
        h.repoA.signUp("ana@t.com", "123456", "Ana")
        h.repoB.signUp("bruno@t.com", "123456", "Bruno")
        h.repoC.signUp("carla@t.com", "123456", "Carla")

        val codeB = h.repoB.observeDashboardData().first().myProfile!!.inviteCode
        h.repoA.requestFriendByCode(codeB)
        h.repoB.refreshSnapshot()
        h.repoB.respondFriendRequest(h.repoB.observeDashboardData().first().incomingFriendRequests.first().id, true)
        h.repoA.refreshSnapshot()

        // Ana cria grupo privado
        val grpRes = h.repoA.createGroup("Foco Total", "Desafio diário", "fire")
        assertTrue(grpRes is RemoteResult.Success)
        val group = (grpRes as RemoteResult.Success).data
        assertTrue(group.isPrivate)

        // Ana convida Bruno (amigo) e Bruno aceita
        assertTrue(h.repoA.inviteFriendToGroup(group.id, h.sessionB.value!!.userId) is RemoteResult.Success)
        h.repoB.refreshSnapshot()
        val brunoGroupInvite = h.repoB.observeDashboardData().first().incomingGroupInvites.first()
        assertTrue(h.repoB.respondGroupInvite(brunoGroupInvite.id, accept = true) is RemoteResult.Success)

        // Carla entra via código do grupo
        assertTrue(h.repoC.joinGroupByCode(group.inviteCode) is RemoteResult.Success)
        h.repoA.refreshSnapshot()
        h.repoB.refreshSnapshot()

        val detailA = h.repoA.observeGroupDetailData(group.id).first()!!
        assertEquals(3, detailA.members.size)

        // Carla (MEMBER) não pode remover Bruno (FORBIDDEN)
        val unauthRemove = h.repoC.removeGroupMember(group.id, h.sessionB.value!!.userId)
        assertTrue(unauthRemove is RemoteResult.Error)
        assertEquals(RemoteErrorKind.INVALID_API_KEY, (unauthRemove as RemoteResult.Error).kind)

        // Ana (OWNER) promove Bruno a ADMIN e Bruno remove Carla
        assertTrue(h.repoA.updateGroupMemberRole(group.id, h.sessionB.value!!.userId, GroupRole.ADMIN) is RemoteResult.Success)
        h.repoB.refreshSnapshot()
        assertTrue(h.repoB.removeGroupMember(group.id, h.sessionC.value!!.userId) is RemoteResult.Success)

        // Ana (OWNER) sai do grupo → posse é transferida para Bruno
        assertTrue(h.repoA.leaveGroup(group.id) is RemoteResult.Success)
        h.repoB.refreshSnapshot()
        val detailB = h.repoB.observeGroupDetailData(group.id).first()!!
        assertEquals(1, detailB.members.size)
        assertEquals(GroupRole.OWNER, detailB.members.first().role)
    }

    @Test
    fun `scenario 7-8-9-10-13 real diary sync, offline queue retry, ranking update and unauthorized access protection`() = runTest {
        val h = Harness(isOnline = true)
        h.repoA.signUp("ana@t.com", "123456", "Ana")
        h.repoB.signUp("bruno@t.com", "123456", "Bruno")
        h.repoC.signUp("carla@t.com", "123456", "Carla")

        val mealDaoA = InMemoryMealLogDao()
        val waterDaoA = InMemoryWaterLogDao()
        val bodyDaoA = InMemoryBodyMetricDao()
        val profileRepoA = ProfileRepository(
            userProfileDao = InMemoryUserProfileDao(
                UserProfileEntity(1, BiologicalSex.FEMALE, 29, 165, 65.0, ActivityLevel.MODERATE, GoalPace.MAINTAIN, true, 1900, 130, 200, 60, true, 2200),
            ),
            goalHistoryDao = InMemoryGoalHistoryDao(),
        )
        val syncCoordinatorA = SocialSyncCoordinator(
            socialDao = h.daoA,
            socialRepository = h.repoA,
            mealLogDao = mealDaoA,
            waterLogDao = waterDaoA,
            bodyMetricDao = bodyDaoA,
            profileRepository = profileRepoA,
            isOnline = { h.isOnline },
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            todayProvider = { today },
            debounceMs = 0L,
        )

        // Ana e Bruno entram no mesmo grupo; Carla NÃO faz parte nem é amiga
        val group = (h.repoA.createGroup("Time Real", "", "avocado") as RemoteResult.Success).data
        h.repoB.joinGroupByCode(group.inviteCode)

        // Carla tenta ler resultados ou entrar sem código/vínculo → nada retornado ou FORBIDDEN
        val unauthInvite = h.repoC.inviteFriendToGroup(group.id, h.sessionB.value!!.userId)
        assertTrue(unauthInvite is RemoteResult.Error)
        h.repoC.refreshSnapshot()
        assertNull(h.repoC.observeGroupDetailData(group.id).first())

        // Offline: registra refeição + água e fica na fila pending_result_sync
        h.isOnline = false
        mealDaoA.insert(
            MealLogEntryEntity(
                id = 1L, date = today.toString(), mealType = MealType.LUNCH, entryType = LogEntryType.FOOD,
                titleSnapshot = "Peito de Frango e Arroz", kcalConsumed = 1850.0, proteinConsumedG = 135.0,
                carbsConsumedG = 190.0, fatConsumedG = 55.0, fiberConsumedG = 25.0, loggedAt = 10_000L,
            ),
        )
        waterDaoA.insert(WaterLogEntity(id = 1L, date = today.toString(), amountMl = 2400, loggedAt = 11_000L))
        syncCoordinatorA.onLocalDateChanged(today.toString())
        testScheduler.advanceUntilIdle()
        assertEquals(1, h.repoA.observeDashboardData().first().pendingSyncCount)

        // Reconecta e sincroniza automaticamente para Bruno ver e comparar no ranking
        h.isOnline = true
        assertTrue(syncCoordinatorA.flushPendingQueue() is RemoteResult.Success)
        assertEquals(0, h.repoA.observeDashboardData().first().pendingSyncCount)

        h.repoB.refreshSnapshot()
        val detailB = h.repoB.observeGroupDetailData(group.id).first()!!
        val (ranking, _) = GroupRankingCalculator.calculateRanking(
            members = detailB.members,
            results = detailB.sharedResults,
            period = RankingPeriod.WEEKLY,
            criterion = RankingCriterion.BEST_RESULT,
            today = today,
        )
        assertEquals(h.sessionA.value!!.userId, ranking.first().member.profile.userId)
        assertEquals(1, ranking.first().rank)
        assertEquals(100.0, ranking.first().averageAdherencePercent!!, 0.1)

        // Bloqueio remove acesso mútuo de resultados
        h.repoB.blockUser(h.sessionA.value!!.userId)
        h.repoB.refreshSnapshot()
        val detailBAfterBlock = h.repoB.observeGroupDetailData(group.id).first()!!
        assertTrue(detailBAfterBlock.sharedResults.none { it.userId == h.sessionA.value!!.userId })
    }

    @Test
    fun `meal feed exposes friend meals only to friends, preserves mealsJson in cache and respects shareMeals toggle`() = runTest {
        val h = Harness(isOnline = true)
        h.repoA.signUp("ana@t.com", "123456", "Ana")
        h.repoB.signUp("bruno@t.com", "123456", "Bruno")
        h.repoC.signUp("carla@t.com", "123456", "Carla")

        val anaId = h.sessionA.value!!.userId
        val brunoId = h.sessionB.value!!.userId
        val carlaId = h.sessionC.value!!.userId

        // Ana e Bruno são amigos; Ana e Carla NÃO são amigas (apenas no mesmo grupo)
        val brunoCode = h.repoB.observeDashboardData().first().myProfile!!.inviteCode
        h.repoA.requestFriendByCode(brunoCode)
        h.repoB.refreshSnapshot()
        h.repoB.respondFriendRequest(h.repoB.observeDashboardData().first().incomingFriendRequests.first().id, true)
        h.repoA.refreshSnapshot()

        val grp = (h.repoA.createGroup("Dieta e Treino", "", "salad") as RemoteResult.Success).data
        h.repoB.joinGroupByCode(grp.inviteCode)
        h.repoC.joinGroupByCode(grp.inviteCode)

        val mealDaoB = InMemoryMealLogDao()
        val syncB = SocialSyncCoordinator(
            socialDao = h.daoB,
            socialRepository = h.repoB,
            mealLogDao = mealDaoB,
            waterLogDao = InMemoryWaterLogDao(),
            bodyMetricDao = InMemoryBodyMetricDao(),
            profileRepository = ProfileRepository(
                userProfileDao = InMemoryUserProfileDao(
                    UserProfileEntity(1, BiologicalSex.MALE, 30, 178, 80.0, ActivityLevel.MODERATE, GoalPace.MAINTAIN, true, 2200, 160, 220, 70, true, 2800),
                ),
                goalHistoryDao = InMemoryGoalHistoryDao(),
            ),
            isOnline = { h.isOnline },
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            todayProvider = { today },
            debounceMs = 0L,
        )
        mealDaoB.insert(
            MealLogEntryEntity(
                id = 10L,
                date = today.toString(),
                mealType = MealType.LUNCH,
                entryType = LogEntryType.FOOD,
                titleSnapshot = "Filé de frango grelhado",
                amountInGrams = 180.0,
                kcalConsumed = 290.0,
                proteinConsumedG = 55.0,
                carbsConsumedG = 0.0,
                fatConsumedG = 6.0,
                fiberConsumedG = 0.0,
                loggedAt = 15_000L,
            ),
        )
        syncB.onLocalDateChanged(today.toString())
        testScheduler.advanceUntilIdle()

        // Ana sincroniza: vê refeições do amigo Bruno em mealFeedEntries e em FriendSummary
        h.repoA.refreshSnapshot()
        val dashA = h.repoA.observeDashboardData().first()
        assertTrue(dashA.mealFeedEntries.any { it.profile.userId == brunoId && it.result.meals.any { m -> m.title == "Filé de frango grelhado" } })
        val brunoSummary = dashA.friends.first { it.profile.userId == brunoId }
        assertEquals(1, brunoSummary.latestResult?.meals?.size)

        // Carla (apenas colega de grupo, não amiga) NÃO vê Bruno em mealFeedEntries da aba Amigos
        h.repoC.refreshSnapshot()
        val dashC = h.repoC.observeDashboardData().first()
        assertTrue(dashC.mealFeedEntries.none { it.profile.userId == brunoId })
        assertTrue(dashC.mealFeedEntries.none { it.profile.userId == anaId || it.profile.userId == carlaId })

        // Bruno desativa compartilhamento de refeições -> desaparece imediatamente do feed de Ana após refresh
        h.repoB.updateProfileAndPrivacy(
            displayName = "Bruno",
            activityStatus = "",
            avatarUrl = null,
            consent = PrivacyConsentSettings(shareMeals = false),
            notificationPreferences = NotificationPreferences(),
        )
        syncB.flushPendingAndSyncRecent(days = 7)
        h.repoA.refreshSnapshot()
        val dashAAfterDisable = h.repoA.observeDashboardData().first()
        assertTrue(dashAAfterDisable.mealFeedEntries.none { it.profile.userId == brunoId })
        val brunoAfter = dashAAfterDisable.friends.first { it.profile.userId == brunoId }
        assertTrue(brunoAfter.latestResult?.meals.orEmpty().isEmpty())
    }

    private class ScopedBackendProxy(
        private val delegate: FakeStatefulSocialBackend,
        private val currentUserId: () -> String?,
    ) : SocialBackendClient {
        override suspend fun signUp(email: String, password: String, displayName: String) = delegate.signUp(email, password, displayName)
        override suspend fun signIn(email: String, password: String) = delegate.signIn(email, password)
        override suspend fun signOut() = delegate.signOut()
        override suspend fun ensureProfile(displayName: String?) = delegate.withUser(currentUserId()) { ensureProfile(displayName) }
        override suspend fun updateProfile(displayName: String, activityStatus: String, avatarUrl: String?, consent: PrivacyConsentSettings, notificationPreferences: NotificationPreferences) =
            delegate.withUser(currentUserId()) { updateProfile(displayName, activityStatus, avatarUrl, consent, notificationPreferences) }
        override suspend fun fetchFullSnapshot() = delegate.withUser(currentUserId()) { fetchFullSnapshot() }
        override suspend fun previewInviteCode(code: String) = delegate.withUser(currentUserId()) { previewInviteCode(code) }
        override suspend fun requestFriendByCode(code: String) = delegate.withUser(currentUserId()) { requestFriendByCode(code) }
        override suspend fun requestOrInviteByEmail(email: String) = delegate.withUser(currentUserId()) { requestOrInviteByEmail(email) }
        override suspend fun respondFriendRequest(requestId: String, accept: Boolean) = delegate.withUser(currentUserId()) { respondFriendRequest(requestId, accept) }
        override suspend fun removeFriend(friendUserId: String) = delegate.withUser(currentUserId()) { removeFriend(friendUserId) }
        override suspend fun blockUser(targetUserId: String) = delegate.withUser(currentUserId()) { blockUser(targetUserId) }
        override suspend fun unblockUser(targetUserId: String) = delegate.withUser(currentUserId()) { unblockUser(targetUserId) }
        override suspend fun cancelUserInvite(inviteId: String) = delegate.withUser(currentUserId()) { cancelUserInvite(inviteId) }
        override suspend fun createGroup(name: String, description: String, iconKey: String, imageUrl: String?) = delegate.withUser(currentUserId()) { createGroup(name, description, iconKey, imageUrl) }
        override suspend fun updateGroup(groupId: String, name: String, description: String, iconKey: String, imageUrl: String?) = delegate.withUser(currentUserId()) { updateGroup(groupId, name, description, iconKey, imageUrl) }
        override suspend fun joinGroupByCode(code: String) = delegate.withUser(currentUserId()) { joinGroupByCode(code) }
        override suspend fun inviteFriendToGroup(groupId: String, friendUserId: String) = delegate.withUser(currentUserId()) { inviteFriendToGroup(groupId, friendUserId) }
        override suspend fun respondGroupInvite(inviteId: String, accept: Boolean) = delegate.withUser(currentUserId()) { respondGroupInvite(inviteId, accept) }
        override suspend fun updateGroupMemberRole(groupId: String, targetUserId: String, role: GroupRole) = delegate.withUser(currentUserId()) { updateGroupMemberRole(groupId, targetUserId, role) }
        override suspend fun removeGroupMember(groupId: String, targetUserId: String) = delegate.withUser(currentUserId()) { removeGroupMember(groupId, targetUserId) }
        override suspend fun leaveGroup(groupId: String) = delegate.withUser(currentUserId()) { leaveGroup(groupId) }
        override suspend fun upsertSharedResult(result: SharedDailyResult) = delegate.withUser(currentUserId()) { upsertSharedResult(result) }
        override suspend fun deleteSharedResult(date: String) = delegate.withUser(currentUserId()) { deleteSharedResult(date) }
        override suspend fun markNotificationsRead(notificationIds: List<String>?) = delegate.withUser(currentUserId()) { markNotificationsRead(notificationIds) }
        override suspend fun uploadAvatar(objectPath: String, jpegBytes: ByteArray) = delegate.withUser(currentUserId()) { uploadAvatar(objectPath, jpegBytes) }
        override suspend fun downloadAvatarBytes(objectPath: String) = delegate.withUser(currentUserId()) { downloadAvatarBytes(objectPath) }
    }

    private class FakeStatefulSocialBackend(private val isOnlineProvider: () -> Boolean) {
        private var seq = 1
        private val activeUid = ThreadLocal<String>()
        private val emailToUid = mutableMapOf<String, String>()
        private val profiles = mutableMapOf<String, SocialProfile>()
        private val blocked = mutableSetOf<Pair<String, String>>()
        private val friendships = mutableListOf<FriendshipRemoteDto>()
        private val friendRequests = mutableListOf<FriendshipRequestRemoteDto>()
        private val userInvites = mutableListOf<UserInviteRemoteDto>()
        private val userInviteEmailAndInviter = mutableMapOf<String, Pair<String, String>>()
        private val groups = mutableMapOf<String, GroupRemoteDto>()
        private val groupMembers = mutableListOf<GroupMemberRemoteDto>()
        private val groupInvites = mutableListOf<GroupInviteRemoteDto>()
        private val sharedResults = mutableMapOf<Pair<String, String>, SharedDailyResult>()
        private val notifications = mutableListOf<Pair<String, SocialNotificationItem>>()

        suspend fun <T> withUser(uid: String?, block: suspend FakeStatefulSocialBackend.() -> RemoteResult<T>): RemoteResult<T> {
            if (!isOnlineProvider()) return RemoteResult.Error(RemoteErrorKind.OFFLINE, "Sem conexão.")
            if (uid.isNullOrBlank()) return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Não autenticado.")
            val prev = activeUid.get()
            activeUid.set(uid)
            return try {
                block()
            } finally {
                if (prev == null) activeUid.remove() else activeUid.set(prev)
            }
        }

        private fun uid(): String = activeUid.get()!!

        private fun isBlockedBetween(a: String, b: String) = (a to b) in blocked || (b to a) in blocked

        private fun areFriends(a: String, b: String) =
            !isBlockedBetween(a, b) && friendships.any {
                (it.userLowId == minOf(a, b) && it.userHighId == maxOf(a, b))
            }

        private fun sharesGroup(a: String, b: String) =
            !isBlockedBetween(a, b) && groupMembers.any { mA ->
                mA.userId == a && groupMembers.any { mB -> mB.groupId == mA.groupId && mB.userId == b }
            }

        fun signUp(email: String, password: String, displayName: String): RemoteResult<AuthResult> {
            if (!isOnlineProvider()) return RemoteResult.Error(RemoteErrorKind.OFFLINE, "Offline")
            val clean = email.trim().lowercase()
            val uid = emailToUid[clean] ?: "usr-${seq++}"
            emailToUid[clean] = uid
            if (uid !in profiles) {
                profiles[uid] = SocialProfile(uid, displayName.trim(), inviteCode = "ABAC-000${seq++}")
            }
            userInvites.filter { it.status == "pending" && userInviteEmailAndInviter[it.id]?.first == clean }.forEach { inv ->
                val inviter = userInviteEmailAndInviter[inv.id]!!.second
                val idx = userInvites.indexOfFirst { it.id == inv.id }
                userInvites[idx] = inv.copy(status = "claimed")
                friendRequests += FriendshipRequestRemoteDto("req-${seq++}", inviter, uid, "email", "pending", "2026-12-08T10:00:00Z")
            }
            return RemoteResult.Success(AuthResult(StoredSupabaseSession("jwt-$uid", "ref-$uid", 9_999_999_999L, uid, clean)))
        }

        fun signIn(email: String, password: String): RemoteResult<AuthResult> {
            val uid = emailToUid[email.trim().lowercase()] ?: return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Inválido")
            return RemoteResult.Success(AuthResult(StoredSupabaseSession("jwt-$uid", "ref-$uid", 9_999_999_999L, uid, email)))
        }

        fun signOut(): RemoteResult<Unit> = RemoteResult.Success(Unit)

        fun ensureProfile(displayName: String?): RemoteResult<SocialProfile> = RemoteResult.Success(profiles.getValue(uid()))

        fun updateProfile(displayName: String, activityStatus: String, avatarUrl: String?, consent: PrivacyConsentSettings, notificationPreferences: NotificationPreferences): RemoteResult<SocialProfile> {
            val upd = profiles.getValue(uid()).copy(displayName = displayName, activityStatus = activityStatus, avatarUrl = avatarUrl, consent = consent, notificationPreferences = notificationPreferences)
            profiles[uid()] = upd
            if (!consent.shareResultsEnabled || !consent.shareMeals) {
                sharedResults.keys.filter { it.first == uid() }.forEach { key ->
                    sharedResults[key] = sharedResults.getValue(key).copy(meals = emptyList())
                }
            }
            return RemoteResult.Success(upd)
        }

        fun fetchFullSnapshot(): RemoteResult<SocialRemoteSnapshot> {
            val me = uid()
            val myGroupIds = groupMembers.filter { it.userId == me }.map { it.groupId }.toSet()
            val myPendingGroupInvites = groupInvites.filter { it.inviteeId == me && it.status == "pending" }.map { it.groupId }.toSet()
            val visibleGroups = groups.values.filter { it.id in myGroupIds || it.id in myPendingGroupInvites }
            val visibleGroupMembers = groupMembers.filter { it.groupId in myGroupIds }
            val visibleResults = sharedResults.values.filter { sr ->
                sr.userId == me || (profiles[sr.userId]?.consent?.shareResultsEnabled == true && (areFriends(me, sr.userId) || sharesGroup(me, sr.userId)))
            }
            val visibleProfiles = profiles.values.filter { sp ->
                sp.userId == me || areFriends(me, sp.userId) || sharesGroup(me, sp.userId) ||
                    friendRequests.any { it.status == "pending" && (it.senderId == me || it.receiverId == me) && (it.senderId == sp.userId || it.receiverId == sp.userId) } ||
                    groupInvites.any { it.status == "pending" && it.inviteeId == me && it.inviterId == sp.userId }
            }
            return RemoteResult.Success(
                SocialRemoteSnapshot(
                    profiles = visibleProfiles,
                    friendships = friendships.filter { it.userLowId == me || it.userHighId == me },
                    blockedUsers = blocked.filter { it.first == me }.map { BlockedUserRemoteDto(it.second, "2026-12-08T10:00:00Z") },
                    friendshipRequests = friendRequests.filter { it.status == "pending" && (it.senderId == me || it.receiverId == me) },
                    userInvites = userInvites.filter { it.status == "pending" && userInviteEmailAndInviter[it.id]?.second == me },
                    groups = visibleGroups,
                    groupMembers = visibleGroupMembers,
                    groupInvites = groupInvites.filter { it.status == "pending" && (it.inviteeId == me || it.inviterId == me) },
                    sharedResults = visibleResults,
                    notifications = notifications.filter { it.first == me }.map { it.second },
                ),
            )
        }

        fun previewInviteCode(code: String): RemoteResult<InviteCodePreview> {
            val target = profiles.values.firstOrNull { it.inviteCode.equals(code, true) }
                ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")
            return RemoteResult.Success(InviteCodePreview(target.userId, target.displayName, target.avatarUrl, target.activityStatus, InviteRelationshipState.NONE))
        }

        fun requestFriendByCode(code: String): RemoteResult<String> {
            val me = uid()
            val target = profiles.values.firstOrNull { it.inviteCode.equals(code, true) }
                ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")
            if (friendRequests.any { it.status == "pending" && it.senderId == me && it.receiverId == target.userId }) {
                return RemoteResult.Error(RemoteErrorKind.PARSE_ERROR, "Já pendente")
            }
            friendRequests += FriendshipRequestRemoteDto("req-${seq++}", me, target.userId, "code", "pending", "2026-12-08T10:00:00Z")
            return RemoteResult.Success("pending")
        }

        fun requestOrInviteByEmail(email: String): RemoteResult<EmailInviteResult> {
            val me = uid()
            val clean = email.trim().lowercase()
            val masked = "${clean.first()}***@${clean.substringAfter('@')}"
            val targetUid = emailToUid[clean]
            if (targetUid != null && targetUid in profiles) {
                friendRequests += FriendshipRequestRemoteDto("req-${seq++}", me, targetUid, "email", "pending", "2026-12-08T10:00:00Z")
                return RemoteResult.Success(EmailInviteResult(EmailInviteOutcome.REQUEST_SENT, masked, null))
            }
            val id = "inv-${seq++}"
            val token = "CONV-${seq++}"
            userInvites += UserInviteRemoteDto(id, masked, token, "pending", "2026-12-08T10:00:00Z", "2027-01-08T10:00:00Z")
            userInviteEmailAndInviter[id] = clean to me
            return RemoteResult.Success(EmailInviteResult(EmailInviteOutcome.INVITE_RECORDED, masked, token))
        }

        fun respondFriendRequest(requestId: String, accept: Boolean): RemoteResult<Unit> {
            val me = uid()
            val idx = friendRequests.indexOfFirst { it.id == requestId }
            if (idx < 0) return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")
            val req = friendRequests[idx]
            if (req.receiverId != me && req.senderId != me) return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Sem permissão")
            friendRequests[idx] = req.copy(status = if (accept) "accepted" else "declined")
            if (accept) {
                friendships += FriendshipRemoteDto("fr-${seq++}", minOf(req.senderId, req.receiverId), maxOf(req.senderId, req.receiverId), "2026-12-08T10:00:00Z")
            }
            return RemoteResult.Success(Unit)
        }

        fun removeFriend(friendUserId: String): RemoteResult<Unit> {
            friendships.removeAll { it.userLowId == minOf(uid(), friendUserId) && it.userHighId == maxOf(uid(), friendUserId) }
            return RemoteResult.Success(Unit)
        }

        fun blockUser(targetUserId: String): RemoteResult<Unit> {
            blocked += uid() to targetUserId
            removeFriend(targetUserId)
            return RemoteResult.Success(Unit)
        }

        fun unblockUser(targetUserId: String): RemoteResult<Unit> {
            blocked.remove(uid() to targetUserId)
            return RemoteResult.Success(Unit)
        }

        fun cancelUserInvite(inviteId: String): RemoteResult<Unit> = RemoteResult.Success(Unit)

        fun createGroup(name: String, description: String, iconKey: String, imageUrl: String?): RemoteResult<GroupRemoteDto> {
            val id = UUID.randomUUID().toString()
            val grp = GroupRemoteDto(id, name, description, iconKey, imageUrl, "GRP-${seq++}", true, uid(), "2026-12-08T10:00:00Z", "2026-12-08T10:00:00Z")
            groups[id] = grp
            groupMembers += GroupMemberRemoteDto(id, uid(), GroupRole.OWNER, "2026-12-08T10:00:00Z")
            return RemoteResult.Success(grp)
        }

        fun updateGroup(groupId: String, name: String, description: String, iconKey: String, imageUrl: String?): RemoteResult<GroupRemoteDto> {
            val g = groups[groupId]?.copy(name = name, description = description, iconKey = iconKey, imageUrl = imageUrl)
                ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")
            groups[groupId] = g
            return RemoteResult.Success(g)
        }

        fun joinGroupByCode(code: String): RemoteResult<GroupRemoteDto> {
            val grp = groups.values.firstOrNull { it.inviteCode.equals(code, true) }
                ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")
            if (groupMembers.none { it.groupId == grp.id && it.userId == uid() }) {
                groupMembers += GroupMemberRemoteDto(grp.id, uid(), GroupRole.MEMBER, "2026-12-08T10:00:00Z")
            }
            return RemoteResult.Success(grp)
        }

        fun inviteFriendToGroup(groupId: String, friendUserId: String): RemoteResult<Unit> {
            val myRole = groupMembers.firstOrNull { it.groupId == groupId && it.userId == uid() }?.role
            if (myRole == null || !myRole.isAdminOrOwner) return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Sem permissão")
            groupInvites += GroupInviteRemoteDto("ginv-${seq++}", groupId, uid(), friendUserId, "pending", "2026-12-08T10:00:00Z")
            return RemoteResult.Success(Unit)
        }

        fun respondGroupInvite(inviteId: String, accept: Boolean): RemoteResult<Unit> {
            val idx = groupInvites.indexOfFirst { it.id == inviteId && it.inviteeId == uid() }
            if (idx < 0) return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")
            val inv = groupInvites[idx]
            groupInvites[idx] = inv.copy(status = if (accept) "accepted" else "declined")
            if (accept) groupMembers += GroupMemberRemoteDto(inv.groupId, uid(), GroupRole.MEMBER, "2026-12-08T10:00:00Z")
            return RemoteResult.Success(Unit)
        }

        fun updateGroupMemberRole(groupId: String, targetUserId: String, role: GroupRole): RemoteResult<Unit> {
            val myRole = groupMembers.firstOrNull { it.groupId == groupId && it.userId == uid() }?.role
            if (myRole != GroupRole.OWNER) return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Apenas dono")
            val idx = groupMembers.indexOfFirst { it.groupId == groupId && it.userId == targetUserId }
            if (idx >= 0) groupMembers[idx] = groupMembers[idx].copy(role = role)
            return RemoteResult.Success(Unit)
        }

        fun removeGroupMember(groupId: String, targetUserId: String): RemoteResult<Unit> {
            val myRole = groupMembers.firstOrNull { it.groupId == groupId && it.userId == uid() }?.role
                ?: return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Sem permissão")
            val targetRole = groupMembers.firstOrNull { it.groupId == groupId && it.userId == targetUserId }?.role
                ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Não encontrado")
            if (!myRole.isAdminOrOwner || targetRole == GroupRole.OWNER || (myRole == GroupRole.ADMIN && targetRole != GroupRole.MEMBER)) {
                return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Sem permissão")
            }
            groupMembers.removeAll { it.groupId == groupId && it.userId == targetUserId }
            return RemoteResult.Success(Unit)
        }

        fun leaveGroup(groupId: String): RemoteResult<Unit> {
            val myRole = groupMembers.firstOrNull { it.groupId == groupId && it.userId == uid() }?.role
            groupMembers.removeAll { it.groupId == groupId && it.userId == uid() }
            if (myRole == GroupRole.OWNER) {
                val nextIdx = groupMembers.indexOfFirst { it.groupId == groupId }
                if (nextIdx >= 0) groupMembers[nextIdx] = groupMembers[nextIdx].copy(role = GroupRole.OWNER)
                else groups.remove(groupId)
            }
            return RemoteResult.Success(Unit)
        }

        fun upsertSharedResult(result: SharedDailyResult): RemoteResult<SharedDailyResult?> {
            val consent = profiles[uid()]?.consent ?: PrivacyConsentSettings()
            if (!consent.shareResultsEnabled) {
                sharedResults.remove(uid() to result.resultDate)
                return RemoteResult.Success(null)
            }
            val scrubbedMeals = if (consent.shareMeals) result.meals else emptyList()
            val row = result.copy(userId = uid(), meals = scrubbedMeals)
            sharedResults[uid() to row.resultDate] = row
            return RemoteResult.Success(row)
        }

        fun deleteSharedResult(date: String): RemoteResult<Unit> {
            sharedResults.remove(uid() to date)
            return RemoteResult.Success(Unit)
        }

        fun markNotificationsRead(ids: List<String>?): RemoteResult<Unit> = RemoteResult.Success(Unit)
        fun uploadAvatar(objectPath: String, jpegBytes: ByteArray): RemoteResult<String> = RemoteResult.Success(objectPath)
        fun downloadAvatarBytes(objectPath: String): RemoteResult<ByteArray> = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Sem img")
    }

    private class InMemorySocialDao : SocialDao {
        private val profiles = MutableStateFlow<List<SocialProfileCacheEntity>>(emptyList())
        private val friendships = MutableStateFlow<List<FriendshipCacheEntity>>(emptyList())
        private val blocked = MutableStateFlow<List<BlockedUserCacheEntity>>(emptyList())
        private val friendReqs = MutableStateFlow<List<FriendshipRequestCacheEntity>>(emptyList())
        private val invites = MutableStateFlow<List<UserInviteCacheEntity>>(emptyList())
        private val groups = MutableStateFlow<List<GroupCacheEntity>>(emptyList())
        private val members = MutableStateFlow<List<GroupMemberCacheEntity>>(emptyList())
        private val groupInvites = MutableStateFlow<List<GroupInviteCacheEntity>>(emptyList())
        private val shared = MutableStateFlow<List<SharedResultCacheEntity>>(emptyList())
        private val notifications = MutableStateFlow<List<SocialNotificationCacheEntity>>(emptyList())
        private val pending = MutableStateFlow<List<PendingResultSyncEntity>>(emptyList())

        override fun observeAllProfiles() = profiles
        override fun observeProfile(userId: String) = profiles.map { list -> list.firstOrNull { it.userId == userId } }
        override fun observeFriendships() = friendships
        override fun observeBlockedUsers() = blocked
        override fun observeFriendshipRequests() = friendReqs
        override fun observeUserInvites() = invites
        override fun observeGroups() = groups
        override fun observeGroup(groupId: String) = groups.map { list -> list.firstOrNull { it.id == groupId } }
        override fun observeGroupMembers(groupId: String) = members.map { list -> list.filter { it.groupId == groupId } }
        override fun observeGroupInvites() = groupInvites
        override fun observeSharedResultsForUsers(userIds: List<String>) = shared.map { list -> list.filter { it.userId in userIds } }
        override fun observeAllSharedResults() = shared
        override fun observeNotifications() = notifications
        override fun observePendingSyncCount() = pending.map { it.size }

        override suspend fun insertProfiles(items: List<SocialProfileCacheEntity>) {
            profiles.value = (profiles.value.filter { old -> items.none { it.userId == old.userId } } + items)
        }
        override suspend fun insertFriendships(items: List<FriendshipCacheEntity>) { friendships.value = items }
        override suspend fun insertBlockedUsers(items: List<BlockedUserCacheEntity>) { blocked.value = items }
        override suspend fun insertFriendshipRequests(items: List<FriendshipRequestCacheEntity>) { friendReqs.value = items }
        override suspend fun insertUserInvites(items: List<UserInviteCacheEntity>) { invites.value = items }
        override suspend fun insertGroups(items: List<GroupCacheEntity>) { groups.value = items }
        override suspend fun insertGroupMembers(items: List<GroupMemberCacheEntity>) { members.value = items }
        override suspend fun insertGroupInvites(items: List<GroupInviteCacheEntity>) { groupInvites.value = items }
        override suspend fun upsertSharedResults(items: List<SharedResultCacheEntity>) {
            shared.value = (shared.value.filter { old -> items.none { it.userId == old.userId && it.resultDate == old.resultDate } } + items)
        }
        override suspend fun insertNotifications(items: List<SocialNotificationCacheEntity>) { notifications.value = items }
        override suspend fun clearProfiles() { profiles.value = emptyList() }
        override suspend fun clearFriendships() { friendships.value = emptyList() }
        override suspend fun clearBlockedUsers() { blocked.value = emptyList() }
        override suspend fun clearFriendshipRequests() { friendReqs.value = emptyList() }
        override suspend fun clearUserInvites() { invites.value = emptyList() }
        override suspend fun clearGroupMembers() { members.value = emptyList() }
        override suspend fun clearGroups() { groups.value = emptyList() }
        override suspend fun clearGroupInvites() { groupInvites.value = emptyList() }
        override suspend fun clearSharedResults() { shared.value = emptyList() }
        override suspend fun clearNotifications() { notifications.value = emptyList() }
        override suspend fun clearPendingSync() { pending.value = emptyList() }
        override suspend fun deleteSharedResult(userId: String, resultDate: String) {
            shared.value = shared.value.filterNot { it.userId == userId && it.resultDate == resultDate }
        }
        override suspend fun deleteGroupCascade(groupId: String) {
            groups.value = groups.value.filterNot { it.id == groupId }
            members.value = members.value.filterNot { it.groupId == groupId }
        }
        override suspend fun markNotificationRead(notificationId: String) {
            notifications.value = notifications.value.map { if (it.id == notificationId) it.copy(isRead = true) else it }
        }
        override suspend fun markAllNotificationsRead() {
            notifications.value = notifications.value.map { it.copy(isRead = true) }
        }
        override suspend fun enqueuePendingSync(item: PendingResultSyncEntity) {
            pending.value = pending.value.filterNot { it.resultDate == item.resultDate } + item
        }
        override suspend fun getPendingSyncItems() = pending.value
        override suspend fun updatePendingSyncFailure(date: String, error: String?) {
            pending.value = pending.value.map { if (it.resultDate == date) it.copy(attemptCount = it.attemptCount + 1, lastError = error) else it }
        }
        override suspend fun removePendingSync(date: String) {
            pending.value = pending.value.filterNot { it.resultDate == date }
        }
    }

    private class InMemoryMealLogDao : MealLogDao {
        private val items = MutableStateFlow<List<MealLogEntryEntity>>(emptyList())
        override fun observeByDate(date: String) = items.map { list -> list.filter { it.date == date } }
        override fun observeByDateRange(startDate: String, endDate: String) = items.map { list -> list.filter { it.date in startDate..endDate } }
        override suspend fun getByDate(date: String) = items.value.filter { it.date == date }
        override suspend fun getRecentForMealType(mealType: MealType, limit: Int) = items.value.take(limit)
        override suspend fun getById(id: Long) = items.value.firstOrNull { it.id == id }
        override suspend fun insert(entry: MealLogEntryEntity): Long { items.value = items.value + entry; return entry.id }
        override suspend fun update(entry: MealLogEntryEntity) {}
        override suspend fun deleteById(id: Long) { items.value = items.value.filterNot { it.id == id } }
        override suspend fun deleteByDate(date: String) { items.value = items.value.filterNot { it.date == date } }
    }

    private class InMemoryWaterLogDao : WaterLogDao {
        private val items = MutableStateFlow<List<WaterLogEntity>>(emptyList())
        override fun observeByDate(date: String) = items.map { list -> list.filter { it.date == date } }
        override fun observeByDateRange(startDate: String, endDate: String) = items.map { list -> list.filter { it.date in startDate..endDate } }
        override suspend fun getLatestForDate(date: String) = items.value.lastOrNull { it.date == date }
        override suspend fun insert(entry: WaterLogEntity): Long { items.value = items.value + entry; return entry.id }
        override suspend fun deleteById(id: Long) { items.value = items.value.filterNot { it.id == id } }
    }

    private class InMemoryUserProfileDao(initial: UserProfileEntity) : UserProfileDao {
        private val state = MutableStateFlow<UserProfileEntity?>(initial)
        override fun observeProfile(): Flow<UserProfileEntity?> = state
        override suspend fun getProfile(): UserProfileEntity? = state.value
        override suspend fun upsert(profile: UserProfileEntity) { state.value = profile }
    }

    private class InMemoryGoalHistoryDao : GoalHistoryDao {
        private val state = MutableStateFlow<List<GoalHistoryEntity>>(emptyList())
        override fun observeAll(): Flow<List<GoalHistoryEntity>> = state
        override suspend fun getAll(): List<GoalHistoryEntity> = state.value
        override suspend fun upsert(entry: GoalHistoryEntity) { state.value = state.value + entry }
    }
}
