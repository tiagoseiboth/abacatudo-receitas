package com.abacatudo.receitas.ui.screens.amigos

import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import com.abacatudo.receitas.data.local.dao.SocialDao
import com.abacatudo.receitas.data.local.entity.BlockedUserCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipRequestCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupMemberCacheEntity
import com.abacatudo.receitas.data.local.entity.PendingResultSyncEntity
import com.abacatudo.receitas.data.local.entity.SharedResultCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialNotificationCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialProfileCacheEntity
import com.abacatudo.receitas.data.local.entity.UserInviteCacheEntity
import com.abacatudo.receitas.data.remote.AuthResult
import com.abacatudo.receitas.data.remote.GroupRemoteDto
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.SocialBackendClient
import com.abacatudo.receitas.data.remote.SocialRemoteSnapshot
import com.abacatudo.receitas.data.repository.SocialRepository
import com.abacatudo.receitas.domain.model.EmailInviteOutcome
import com.abacatudo.receitas.domain.model.EmailInviteResult
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.InviteCodePreview
import com.abacatudo.receitas.domain.model.InviteRelationshipState
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SharedMealItem
import com.abacatudo.receitas.domain.model.SocialProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
class AmigosViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainRule()

    @Test
    fun `unconfigured runtime config exposes setup form and validates before saving`() = runTest {
        val configFlow = MutableStateFlow(SupabaseRuntimeConfig("", "", true))
        val sessionFlow = MutableStateFlow<StoredSupabaseSession?>(null)
        val repo = createRepo(configFlow, sessionFlow)
        val vm = AmigosViewModel(repo)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isSupabaseConfigured)
        vm.onSupabaseUrlChange("http://inseguro.com")
        vm.onSupabaseAnonKeyChange("curta")
        vm.saveSupabaseConfig()
        assertNotNull(vm.uiState.value.errorMessage)

        vm.onSupabaseUrlChange("https://abc.supabase.co")
        vm.onSupabaseAnonKeyChange("sb_publishable_12345678901234567890")
        vm.saveSupabaseConfig()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isSupabaseConfigured)
    }

    @Test
    fun `login, invite code preview and email invite update uiState cleanly`() = runTest {
        val configFlow = MutableStateFlow(SupabaseRuntimeConfig("https://abc.supabase.co", "sb_publishable_12345678901234567890", false))
        val sessionFlow = MutableStateFlow<StoredSupabaseSession?>(null)
        val repo = createRepo(configFlow, sessionFlow)
        val vm = AmigosViewModel(repo)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isAuthenticated)
        vm.onAuthEmailChange("ana@teste.com")
        vm.onAuthPasswordChange("123456")
        vm.submitAuth()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isAuthenticated)
        assertEquals("Ana", vm.uiState.value.myProfile?.displayName)

        vm.onFriendCodeChange("ABAC-BRUNO1")
        vm.lookupFriendByCode()
        advanceUntilIdle()
        assertEquals("Bruno", vm.uiState.value.codePreview?.displayName)
        assertNull(vm.uiState.value.codeLookupError)

        vm.confirmAddFriendByCode()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.feedbackMessage)

        vm.onFriendEmailChange("novo@email.com")
        vm.sendFriendInviteByEmail()
        advanceUntilIdle()
        assertEquals(EmailInviteOutcome.INVITE_RECORDED, vm.uiState.value.emailInviteResult?.outcome)
    }

    @Test
    fun `meals subtab filters by date and MealType and clamps date at todayIso`() = runTest {
        val fixedToday = LocalDate.of(2026, 12, 9)
        val configFlow = MutableStateFlow(SupabaseRuntimeConfig("https://abc.supabase.co", "sb_publishable_12345678901234567890", false))
        val sessionFlow = MutableStateFlow<StoredSupabaseSession?>(StoredSupabaseSession("jwt", "ref", 9_999_999_999L, "u-1", "ana@teste.com"))
        val fakeDao = FakeSocialDao()
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fakeDao.insertProfiles(
            listOf(
                SocialProfileCacheEntity("u-1", "Ana", null, "", "ABAC-1", true, true, true, true, false, true, "{}", "", "", shareMeals = true),
                SocialProfileCacheEntity("u-2", "Bruno", null, "", "ABAC-2", true, true, true, true, false, true, "{}", "", "", shareMeals = true),
            ),
        )
        fakeDao.insertFriendships(listOf(FriendshipCacheEntity("f-1", "u-2", "2026-12-01T10:00:00Z")))
        val yesterdayMeals = listOf(SharedMealItem(mealType = MealType.LUNCH, title = "Salmao grelhado", kcal = 420))
        val todayMeals = listOf(SharedMealItem(mealType = MealType.DINNER, title = "Sopa de legumes", kcal = 250))
        fakeDao.upsertSharedResults(
            listOf(
                SharedResultCacheEntity("u-2", "2026-12-08", 1800, 2000, true, 120.0, 140, false, 180.0, 50.0, 20.0, 2000, 2500, false, 1, null, null, 50.0, 1, 2, 1000L, json.encodeToString(yesterdayMeals)),
                SharedResultCacheEntity("u-1", "2026-12-09", 1700, 1900, true, 130.0, 130, true, 170.0, 55.0, 22.0, 2200, 2200, true, 1, null, null, 100.0, 3, 3, 2000L, json.encodeToString(todayMeals)),
            ),
        )

        val repo = SocialRepository(
            socialDao = fakeDao,
            backend = SimpleFakeBackend(),
            sessionFlow = sessionFlow,
            configFlow = configFlow,
            saveSession = { sessionFlow.value = it },
            clearSession = { sessionFlow.value = null },
            saveConfigOverride = { url, key -> configFlow.value = SupabaseRuntimeConfig(url, key, false) },
            clearConfigOverride = { configFlow.value = SupabaseRuntimeConfig("", "", true) },
            todayProvider = { fixedToday },
        )
        val vm = AmigosViewModel(repo, todayProvider = { fixedToday })
        advanceUntilIdle()

        vm.selectSubTab(AmigosSubTab.MEALS)
        assertEquals("2026-12-09", vm.uiState.value.selectedMealsDate)
        assertEquals("2026-12-09", vm.uiState.value.latestMealFeedDate)
        assertEquals(1, vm.uiState.value.mealsForSelectedDate.size)
        assertEquals("u-1", vm.uiState.value.mealsForSelectedDate.first().profile.userId)

        // Cannot advance past todayIso
        vm.shiftMealsDate(1L)
        assertEquals("2026-12-09", vm.uiState.value.selectedMealsDate)

        // Filter by LUNCH hides DINNER today, then shifting -1 shows Bruno's LUNCH yesterday
        vm.selectMealTypeFilter(MealType.LUNCH)
        assertTrue(vm.uiState.value.mealsForSelectedDate.isEmpty())
        vm.shiftMealsDate(-1L)
        assertEquals("2026-12-08", vm.uiState.value.selectedMealsDate)
        assertEquals(1, vm.uiState.value.mealsForSelectedDate.size)
        assertEquals("u-2", vm.uiState.value.mealsForSelectedDate.first().profile.userId)

        vm.selectMealsDate("2026-12-25")
        assertEquals("2026-12-09", vm.uiState.value.selectedMealsDate)
    }

    private fun createRepo(
        configFlow: MutableStateFlow<SupabaseRuntimeConfig>,
        sessionFlow: MutableStateFlow<StoredSupabaseSession?>,
    ): SocialRepository {
        return SocialRepository(
            socialDao = FakeSocialDao(),
            backend = SimpleFakeBackend(),
            sessionFlow = sessionFlow,
            configFlow = configFlow,
            saveSession = { sessionFlow.value = it },
            clearSession = { sessionFlow.value = null },
            saveConfigOverride = { url, key -> configFlow.value = SupabaseRuntimeConfig(url, key, false) },
            clearConfigOverride = { configFlow.value = SupabaseRuntimeConfig("", "", true) },
        )
    }

    class MainRule : TestWatcher() {
        private val dispatcher = StandardTestDispatcher()
        override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
        override fun finished(description: Description) { Dispatchers.resetMain() }
    }

    private class SimpleFakeBackend : SocialBackendClient {
        override suspend fun signUp(email: String, password: String, displayName: String) = signIn(email, password)
        override suspend fun signIn(email: String, password: String) =
            RemoteResult.Success(AuthResult(StoredSupabaseSession("jwt", "ref", 9_999_999_999L, "u-1", email)))
        override suspend fun signOut() = RemoteResult.Success(Unit)
        override suspend fun ensureProfile(displayName: String?) =
            RemoteResult.Success(SocialProfile("u-1", displayName ?: "Ana", inviteCode = "ABAC-ANA111"))
        override suspend fun updateProfile(displayName: String, activityStatus: String, avatarUrl: String?, consent: PrivacyConsentSettings, notificationPreferences: NotificationPreferences) =
            RemoteResult.Success(SocialProfile("u-1", displayName, avatarUrl, activityStatus, "ABAC-ANA111", consent, notificationPreferences))
        override suspend fun fetchFullSnapshot() = RemoteResult.Success(
            SocialRemoteSnapshot(
                profiles = listOf(SocialProfile("u-1", "Ana", inviteCode = "ABAC-ANA111")),
                friendships = emptyList(), blockedUsers = emptyList(), friendshipRequests = emptyList(),
                userInvites = emptyList(), groups = emptyList(), groupMembers = emptyList(),
                groupInvites = emptyList(), sharedResults = emptyList(), notifications = emptyList(),
            ),
        )
        override suspend fun previewInviteCode(code: String) =
            RemoteResult.Success(InviteCodePreview("u-2", "Bruno", null, "Em foco", InviteRelationshipState.NONE))
        override suspend fun requestFriendByCode(code: String) = RemoteResult.Success("pending")
        override suspend fun requestOrInviteByEmail(email: String) =
            RemoteResult.Success(EmailInviteResult(EmailInviteOutcome.INVITE_RECORDED, "n***@email.com", "CONV-999"))
        override suspend fun respondFriendRequest(requestId: String, accept: Boolean) = RemoteResult.Success(Unit)
        override suspend fun removeFriend(friendUserId: String) = RemoteResult.Success(Unit)
        override suspend fun blockUser(targetUserId: String) = RemoteResult.Success(Unit)
        override suspend fun unblockUser(targetUserId: String) = RemoteResult.Success(Unit)
        override suspend fun cancelUserInvite(inviteId: String) = RemoteResult.Success(Unit)
        override suspend fun createGroup(name: String, description: String, iconKey: String, imageUrl: String?) =
            RemoteResult.Success(GroupRemoteDto("g-1", name, description, iconKey, imageUrl, "GRP-1", true, "u-1", "", ""))
        override suspend fun updateGroup(groupId: String, name: String, description: String, iconKey: String, imageUrl: String?) =
            createGroup(name, description, iconKey, imageUrl)
        override suspend fun joinGroupByCode(code: String) = createGroup("Grupo", "", "avocado", null)
        override suspend fun inviteFriendToGroup(groupId: String, friendUserId: String) = RemoteResult.Success(Unit)
        override suspend fun respondGroupInvite(inviteId: String, accept: Boolean) = RemoteResult.Success(Unit)
        override suspend fun updateGroupMemberRole(groupId: String, targetUserId: String, role: GroupRole) = RemoteResult.Success(Unit)
        override suspend fun removeGroupMember(groupId: String, targetUserId: String) = RemoteResult.Success(Unit)
        override suspend fun leaveGroup(groupId: String) = RemoteResult.Success(Unit)
        override suspend fun upsertSharedResult(result: SharedDailyResult) = RemoteResult.Success(result)
        override suspend fun deleteSharedResult(date: String) = RemoteResult.Success(Unit)
        override suspend fun markNotificationsRead(notificationIds: List<String>?) = RemoteResult.Success(Unit)
        override suspend fun uploadAvatar(objectPath: String, jpegBytes: ByteArray) = RemoteResult.Success(objectPath)
        override suspend fun downloadAvatarBytes(objectPath: String) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
    }

    private class FakeSocialDao : SocialDao {
        private val profiles = MutableStateFlow<List<SocialProfileCacheEntity>>(emptyList())
        private val friendships = MutableStateFlow<List<FriendshipCacheEntity>>(emptyList())
        private val blocked = MutableStateFlow<List<BlockedUserCacheEntity>>(emptyList())
        private val reqs = MutableStateFlow<List<FriendshipRequestCacheEntity>>(emptyList())
        private val invites = MutableStateFlow<List<UserInviteCacheEntity>>(emptyList())
        private val groups = MutableStateFlow<List<GroupCacheEntity>>(emptyList())
        private val members = MutableStateFlow<List<GroupMemberCacheEntity>>(emptyList())
        private val groupInvites = MutableStateFlow<List<GroupInviteCacheEntity>>(emptyList())
        private val shared = MutableStateFlow<List<SharedResultCacheEntity>>(emptyList())
        private val notifications = MutableStateFlow<List<SocialNotificationCacheEntity>>(emptyList())
        private val pending = MutableStateFlow<List<PendingResultSyncEntity>>(emptyList())

        override fun observeAllProfiles() = profiles
        override fun observeProfile(userId: String) = profiles.map { l -> l.firstOrNull { it.userId == userId } }
        override fun observeFriendships() = friendships
        override fun observeBlockedUsers() = blocked
        override fun observeFriendshipRequests() = reqs
        override fun observeUserInvites() = invites
        override fun observeGroups() = groups
        override fun observeGroup(groupId: String) = groups.map { l -> l.firstOrNull { it.id == groupId } }
        override fun observeGroupMembers(groupId: String) = members.map { l -> l.filter { it.groupId == groupId } }
        override fun observeGroupInvites() = groupInvites
        override fun observeSharedResultsForUsers(userIds: List<String>) = shared
        override fun observeAllSharedResults() = shared
        override fun observeNotifications() = notifications
        override fun observePendingSyncCount() = pending.map { it.size }
        override suspend fun insertProfiles(items: List<SocialProfileCacheEntity>) { profiles.value = items }
        override suspend fun insertFriendships(items: List<FriendshipCacheEntity>) { friendships.value = items }
        override suspend fun insertBlockedUsers(items: List<BlockedUserCacheEntity>) { blocked.value = items }
        override suspend fun insertFriendshipRequests(items: List<FriendshipRequestCacheEntity>) { reqs.value = items }
        override suspend fun insertUserInvites(items: List<UserInviteCacheEntity>) { invites.value = items }
        override suspend fun insertGroups(items: List<GroupCacheEntity>) { groups.value = items }
        override suspend fun insertGroupMembers(items: List<GroupMemberCacheEntity>) { members.value = items }
        override suspend fun insertGroupInvites(items: List<GroupInviteCacheEntity>) { groupInvites.value = items }
        override suspend fun upsertSharedResults(items: List<SharedResultCacheEntity>) { shared.value = items }
        override suspend fun insertNotifications(items: List<SocialNotificationCacheEntity>) { notifications.value = items }
        override suspend fun clearProfiles() { profiles.value = emptyList() }
        override suspend fun clearFriendships() { friendships.value = emptyList() }
        override suspend fun clearBlockedUsers() { blocked.value = emptyList() }
        override suspend fun clearFriendshipRequests() { reqs.value = emptyList() }
        override suspend fun clearUserInvites() { invites.value = emptyList() }
        override suspend fun clearGroupMembers() { members.value = emptyList() }
        override suspend fun clearGroups() { groups.value = emptyList() }
        override suspend fun clearGroupInvites() { groupInvites.value = emptyList() }
        override suspend fun clearSharedResults() { shared.value = emptyList() }
        override suspend fun clearNotifications() { notifications.value = emptyList() }
        override suspend fun clearPendingSync() { pending.value = emptyList() }
        override suspend fun deleteSharedResult(userId: String, resultDate: String) {}
        override suspend fun deleteGroupCascade(groupId: String) {}
        override suspend fun markNotificationRead(notificationId: String) {}
        override suspend fun markAllNotificationsRead() {}
        override suspend fun enqueuePendingSync(item: PendingResultSyncEntity) {}
        override suspend fun getPendingSyncItems() = emptyList<PendingResultSyncEntity>()
        override suspend fun updatePendingSyncFailure(date: String, error: String?) {}
        override suspend fun removePendingSync(date: String) {}
    }
}
