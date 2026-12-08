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
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.RankingCriterion
import com.abacatudo.receitas.domain.model.RankingPeriod
import com.abacatudo.receitas.domain.model.SharedDailyResult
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GrupoDetalheViewModelTest {

    @get:Rule
    val mainRule = MainRule()

    @Test
    fun `switching period and criterion recalculates real ranking and leaving group marks leftOrDeleted`() = runTest {
        val dao = InMemoryDao()
        val repo = SocialRepository(
            socialDao = dao,
            backend = NoopBackend(),
            sessionFlow = MutableStateFlow(StoredSupabaseSession("jwt", "ref", 9_999_999_999L, "u-1", "a@t.com")),
            configFlow = MutableStateFlow(SupabaseRuntimeConfig("https://x.supabase.co", "sb_publishable_ok", false)),
            saveSession = {},
            clearSession = {},
            saveConfigOverride = { _, _ -> },
            clearConfigOverride = {},
            todayProvider = { LocalDate.of(2026, 12, 8) },
        )
        dao.seed()

        val vm = GrupoDetalheViewModel(
            groupId = "g-1",
            socialRepository = repo,
            todayProvider = { LocalDate.of(2026, 12, 8) },
        )
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.rankingRows.size)
        assertEquals("u-2", vm.uiState.value.rankingRows.first().member.profile.userId)

        vm.selectPeriod(RankingPeriod.DAILY)
        vm.selectCriterion(RankingCriterion.RECORD_COUNT)
        advanceUntilIdle()
        assertEquals("u-1", vm.uiState.value.rankingRows.first().member.profile.userId)
        assertEquals(1, vm.resultsForMember("u-1").size)

        vm.leaveGroup()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.leftOrDeleted)
    }

    class MainRule : TestWatcher() {
        private val dispatcher = StandardTestDispatcher()
        override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
        override fun finished(description: Description) { Dispatchers.resetMain() }
    }

    private class InMemoryDao : SocialDao {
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

        fun seed() {
            profiles.value = listOf(
                SocialProfileCacheEntity("u-1", "Ana", null, "", "ABAC-1", true, true, true, true, false, true, "{}", "", ""),
                SocialProfileCacheEntity("u-2", "Bruno", null, "", "ABAC-2", true, true, true, true, false, true, "{}", "", ""),
            )
            groups.value = listOf(GroupCacheEntity("g-1", "Time Real", "", "avocado", null, "GRP-1", true, "u-1", "owner", 2, "2026-12-01", "2026-12-08"))
            members.value = listOf(
                GroupMemberCacheEntity("g-1", "u-1", "owner", "2026-12-01"),
                GroupMemberCacheEntity("g-1", "u-2", "member", "2026-12-02"),
            )
            shared.value = listOf(
                SharedResultCacheEntity("u-1", "2026-12-08", 1900, 2000, true, 140.0, 140, true, 200.0, 60.0, 25.0, 2500, 2500, true, 4, null, null, 100.0, 3, 3, 1000L),
                SharedResultCacheEntity("u-2", "2026-12-06", 1900, 2000, true, 140.0, 140, true, 200.0, 60.0, 25.0, 2500, 2500, true, 4, null, null, 100.0, 3, 3, 1000L),
                SharedResultCacheEntity("u-2", "2026-12-07", 1900, 2000, true, 140.0, 140, true, 200.0, 60.0, 25.0, 2500, 2500, true, 4, null, null, 100.0, 3, 3, 1000L),
            )
        }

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
        override suspend fun insertProfiles(items: List<SocialProfileCacheEntity>) {}
        override suspend fun insertFriendships(items: List<FriendshipCacheEntity>) {}
        override suspend fun insertBlockedUsers(items: List<BlockedUserCacheEntity>) {}
        override suspend fun insertFriendshipRequests(items: List<FriendshipRequestCacheEntity>) {}
        override suspend fun insertUserInvites(items: List<UserInviteCacheEntity>) {}
        override suspend fun insertGroups(items: List<GroupCacheEntity>) {}
        override suspend fun insertGroupMembers(items: List<GroupMemberCacheEntity>) {}
        override suspend fun insertGroupInvites(items: List<GroupInviteCacheEntity>) {}
        override suspend fun upsertSharedResults(items: List<SharedResultCacheEntity>) {}
        override suspend fun insertNotifications(items: List<SocialNotificationCacheEntity>) {}
        override suspend fun clearProfiles() {}
        override suspend fun clearFriendships() {}
        override suspend fun clearBlockedUsers() {}
        override suspend fun clearFriendshipRequests() {}
        override suspend fun clearUserInvites() {}
        override suspend fun clearGroupMembers() {}
        override suspend fun clearGroups() {}
        override suspend fun clearGroupInvites() {}
        override suspend fun clearSharedResults() {}
        override suspend fun clearNotifications() {}
        override suspend fun clearPendingSync() {}
        override suspend fun deleteSharedResult(userId: String, resultDate: String) {}
        override suspend fun deleteGroupCascade(groupId: String) { groups.value = emptyList(); members.value = emptyList() }
        override suspend fun markNotificationRead(notificationId: String) {}
        override suspend fun markAllNotificationsRead() {}
        override suspend fun enqueuePendingSync(item: PendingResultSyncEntity) {}
        override suspend fun getPendingSyncItems() = emptyList<PendingResultSyncEntity>()
        override suspend fun updatePendingSyncFailure(date: String, error: String?) {}
        override suspend fun removePendingSync(date: String) {}
    }

    private class NoopBackend : SocialBackendClient {
        override suspend fun signUp(email: String, password: String, displayName: String) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun signIn(email: String, password: String) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun signOut() = RemoteResult.Success(Unit)
        override suspend fun ensureProfile(displayName: String?) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun updateProfile(displayName: String, activityStatus: String, avatarUrl: String?, consent: PrivacyConsentSettings, notificationPreferences: NotificationPreferences) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun fetchFullSnapshot() = RemoteResult.Success(SocialRemoteSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
        override suspend fun previewInviteCode(code: String) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun requestFriendByCode(code: String) = RemoteResult.Success("pending")
        override suspend fun requestOrInviteByEmail(email: String) = RemoteResult.Success(EmailInviteResult(EmailInviteOutcome.REQUEST_SENT, "", null))
        override suspend fun respondFriendRequest(requestId: String, accept: Boolean) = RemoteResult.Success(Unit)
        override suspend fun removeFriend(friendUserId: String) = RemoteResult.Success(Unit)
        override suspend fun blockUser(targetUserId: String) = RemoteResult.Success(Unit)
        override suspend fun unblockUser(targetUserId: String) = RemoteResult.Success(Unit)
        override suspend fun cancelUserInvite(inviteId: String) = RemoteResult.Success(Unit)
        override suspend fun createGroup(name: String, description: String, iconKey: String, imageUrl: String?) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun updateGroup(groupId: String, name: String, description: String, iconKey: String, imageUrl: String?) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun joinGroupByCode(code: String) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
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
}
