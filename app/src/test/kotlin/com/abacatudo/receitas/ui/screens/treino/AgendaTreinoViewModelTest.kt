package com.abacatudo.receitas.ui.screens.treino

import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.dao.LocalPhotoPathPair
import com.abacatudo.receitas.data.local.dao.SocialDao
import com.abacatudo.receitas.data.local.dao.WorkoutDao
import com.abacatudo.receitas.data.local.entity.BlockedUserCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipRequestCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupChallengeEntity
import com.abacatudo.receitas.data.local.entity.GroupInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupMemberCacheEntity
import com.abacatudo.receitas.data.local.entity.PendingResultSyncEntity
import com.abacatudo.receitas.data.local.entity.SharedResultCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialNotificationCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialProfileCacheEntity
import com.abacatudo.receitas.data.local.entity.UserInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.WorkoutCheckinEntity
import com.abacatudo.receitas.data.local.entity.WorkoutCheckinGroupEntity
import com.abacatudo.receitas.data.local.entity.WorkoutMeetupEntity
import com.abacatudo.receitas.data.local.entity.WorkoutMeetupRsvpEntity
import com.abacatudo.receitas.data.local.entity.WorkoutNudgeEntity
import com.abacatudo.receitas.data.local.entity.WorkoutScheduleEntity
import com.abacatudo.receitas.data.local.entity.WorkoutScheduleOverrideEntity
import com.abacatudo.receitas.data.local.entity.WorkoutSyncQueueEntity
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.WorkoutBackendClient
import com.abacatudo.receitas.data.remote.WorkoutMeetupRemoteDto
import com.abacatudo.receitas.data.remote.WorkoutRemoteSnapshot
import com.abacatudo.receitas.data.remote.WorkoutScheduleOverrideRemoteDto
import com.abacatudo.receitas.data.repository.WorkoutRepository
import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.MeetupRsvpStatus
import com.abacatudo.receitas.domain.model.WorkoutBadge
import com.abacatudo.receitas.domain.model.WorkoutCalendarDayState
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import com.abacatudo.receitas.domain.model.WorkoutSyncStatus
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class AgendaTreinoViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `calendar reflects REST override, settings save reminder and photo checkin exposes transparent badges`() = runTest(mainDispatcherRule.dispatcher) {
        val today = LocalDate.parse("2026-12-09")
        val workoutDao = FakeWorkoutDao()
        val socialDao = FakeSocialDao()
        val repo = WorkoutRepository(
            workoutDao = workoutDao,
            socialDao = socialDao,
            backend = StubWorkoutBackend(),
            sessionFlow = MutableStateFlow<StoredSupabaseSession?>(null),
            photoCacheDir = tempFolder.newFolder("vm_photos"),
            todayProvider = { today },
            nowIsoProvider = { "2026-12-09T18:30:00Z" },
            ioDispatcher = mainDispatcherRule.dispatcher,
        )
        val vm = AgendaTreinoViewModel(
            workoutRepository = repo,
            todayProvider = { today },
        )
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.calendarCells.size in listOf(35, 42))

        vm.saveScheduleSettings(
            plannedWeekdays = setOf(1, 3, 5),
            weeklyGoal = 3,
            reminderEnabled = true,
            reminderTime = "19:30",
            shareScheduleWithGroups = false,
        )
        advanceUntilIdle()
        assertTrue(vm.uiState.value.schedule.reminderEnabled)
        assertEquals("19:30", vm.uiState.value.schedule.reminderTime)
        assertFalse(vm.uiState.value.schedule.shareScheduleWithGroups)

        vm.selectDate(LocalDate.parse("2026-12-07"))
        advanceUntilIdle()
        vm.setDateOverride("2026-12-07", WorkoutOverrideStatus.REST)
        advanceUntilIdle()
        assertEquals(WorkoutCalendarDayState.REST, vm.uiState.value.selectedDateState)

        // Check-in retroativo com foto da galeria de outro dia -> deve exibir todos os selos transparentes
        vm.createCheckinWithPhoto(
            workoutDate = "2026-12-08",
            category = WorkoutCategory.RUNNING,
            durationMin = 40,
            caption = "Corrida no parque",
            jpegBytes = byteArrayOf(1, 2, 3, 4),
            photoSource = WorkoutPhotoSource.GALLERY,
            exifTakenAtIso = "2026-12-06T08:00:00",
            groupIds = emptyList(),
        )
        advanceUntilIdle()
        vm.selectDate(LocalDate.parse("2026-12-08"))
        advanceUntilIdle()

        assertEquals(WorkoutCalendarDayState.COMPLETED, vm.uiState.value.selectedDateState)
        assertEquals(1, vm.uiState.value.selectedDateCheckins.size)
        val badges = vm.uiState.value.selectedDateCheckins.first().badges
        assertTrue(WorkoutBadge.GALLERY in badges)
        assertTrue(WorkoutBadge.RETROACTIVE in badges)
        assertTrue(WorkoutBadge.EXIF_OTHER_DAY in badges)
        assertEquals(1, vm.uiState.value.weeklyCompleted)
    }

    class MainRule : TestWatcher() {
        val dispatcher = StandardTestDispatcher()
        override fun starting(description: Description) { Dispatchers.setMain(dispatcher) }
        override fun finished(description: Description) { Dispatchers.resetMain() }
    }

    private class StubWorkoutBackend : WorkoutBackendClient {
        override suspend fun fetchWorkoutSnapshot() = RemoteResult.Success(
            WorkoutRemoteSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
        )
        override suspend fun upsertWorkoutSchedule(schedule: WorkoutSchedule) = RemoteResult.Success(schedule)
        override suspend fun upsertScheduleOverride(targetDate: String, status: WorkoutOverrideStatus) =
            RemoteResult.Success(WorkoutScheduleOverrideRemoteDto("u", targetDate, status, ""))
        override suspend fun deleteScheduleOverride(targetDate: String) = RemoteResult.Success(Unit)
        override suspend fun uploadCheckinPhoto(storagePath: String, jpegBytes: ByteArray) = RemoteResult.Success(storagePath)
        override suspend fun downloadCheckinPhoto(storagePath: String) = RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun deleteCheckinPhoto(storagePath: String) = RemoteResult.Success(Unit)
        override suspend fun createWorkoutCheckin(
            id: String, workoutDate: String, category: WorkoutCategory, durationMin: Int?,
            caption: String, photoPath: String, photoSource: WorkoutPhotoSource,
            exifTakenAtIso: String?, isRetroactive: Boolean, groupIds: List<String>,
        ) = RemoteResult.Success(
            WorkoutCheckin(id, "u", workoutDate, category, durationMin, caption, null, photoPath, photoSource, exifTakenAtIso, isRetroactive, WorkoutSyncStatus.SYNCED, null, "", "", groupIds),
        )
        override suspend fun updateWorkoutCheckinGroups(checkinId: String, groupIds: List<String>) = RemoteResult.Success(Unit)
        override suspend fun deleteWorkoutCheckin(checkinId: String) = RemoteResult.Success(Unit)
        override suspend fun createGroupChallenge(
            groupId: String, title: String, targetCount: Int, countMode: ChallengeCountMode, startDate: String, endDate: String,
        ) = RemoteResult.Success(GroupChallenge("ch", groupId, "u", title, targetCount, countMode, startDate, endDate, "active", ""))
        override suspend fun deleteGroupChallenge(challengeId: String) = RemoteResult.Success(Unit)
        override suspend fun createWorkoutMeetup(
            groupId: String, title: String, scheduledDate: String, scheduledTime: String, locationNote: String, inviteeIds: List<String>,
        ) = RemoteResult.Success(WorkoutMeetupRemoteDto("mp", groupId, "u", title, scheduledDate, scheduledTime, locationNote, ""))
        override suspend fun respondWorkoutMeetup(meetupId: String, status: MeetupRsvpStatus) = RemoteResult.Success(Unit)
        override suspend fun deleteWorkoutMeetup(meetupId: String) = RemoteResult.Success(Unit)
        override suspend fun sendWorkoutNudge(groupId: String, targetUserId: String, nudgeDate: String) = RemoteResult.Success(Unit)
    }

    private class FakeWorkoutDao : WorkoutDao {
        private val schedules = MutableStateFlow<List<WorkoutScheduleEntity>>(emptyList())
        private val overrides = MutableStateFlow<List<WorkoutScheduleOverrideEntity>>(emptyList())
        private val checkins = MutableStateFlow<List<WorkoutCheckinEntity>>(emptyList())
        private val checkinGroups = MutableStateFlow<List<WorkoutCheckinGroupEntity>>(emptyList())
        private val challenges = MutableStateFlow<List<GroupChallengeEntity>>(emptyList())
        private val meetups = MutableStateFlow<List<WorkoutMeetupEntity>>(emptyList())
        private val rsvps = MutableStateFlow<List<WorkoutMeetupRsvpEntity>>(emptyList())
        private val nudges = MutableStateFlow<List<WorkoutNudgeEntity>>(emptyList())
        private val queue = MutableStateFlow<List<WorkoutSyncQueueEntity>>(emptyList())

        override fun observeSchedule(userId: String) = schedules.map { l -> l.firstOrNull { it.userId == userId } }
        override fun observeAllSchedules() = schedules
        override suspend fun getSchedule(userId: String) = schedules.value.firstOrNull { it.userId == userId }
        override fun observeOverrides(userId: String) = overrides.map { l -> l.filter { it.userId == userId } }
        override fun observeAllOverrides() = overrides
        override suspend fun getOverride(userId: String, targetDate: String) = overrides.value.firstOrNull { it.userId == userId && it.targetDate == targetDate }
        override fun observeCheckinsForUser(userId: String) = checkins.map { l -> l.filter { it.userId == userId } }
        override fun observeCheckinsForUserInRange(userId: String, startDate: String, endDate: String) = checkins
        override suspend fun getCheckinsForUserOnDate(userId: String, date: String) = checkins.value.filter { it.userId == userId && it.workoutDate == date }
        override fun observeAllCheckins() = checkins
        override suspend fun getCheckinById(checkinId: String) = checkins.value.firstOrNull { it.id == checkinId }
        override fun observeAllCheckinGroups() = checkinGroups
        override suspend fun getGroupIdsForCheckin(checkinId: String) = checkinGroups.value.filter { it.checkinId == checkinId }.map { it.groupId }
        override fun observeChallengesForGroup(groupId: String) = challenges
        override fun observeMeetupsForGroup(groupId: String) = meetups
        override fun observeAllMeetupRsvps() = rsvps
        override fun observeNudgesForGroupDate(groupId: String, nudgeDate: String) = nudges
        override fun observeNudgesForGroup(groupId: String) = nudges
        override fun observeSyncQueue() = queue
        override suspend fun getSyncQueueItems() = queue.value
        override fun observePendingQueueCount() = queue.map { it.size }
        override suspend fun upsertSchedule(schedule: WorkoutScheduleEntity) {
            schedules.value = schedules.value.filterNot { it.userId == schedule.userId } + schedule
        }
        override suspend fun upsertOverride(item: WorkoutScheduleOverrideEntity) {
            overrides.value = overrides.value.filterNot { it.userId == item.userId && it.targetDate == item.targetDate } + item
        }
        override suspend fun deleteOverride(userId: String, targetDate: String) {
            overrides.value = overrides.value.filterNot { it.userId == userId && it.targetDate == targetDate }
        }
        override suspend fun upsertCheckin(checkin: WorkoutCheckinEntity) {
            checkins.value = checkins.value.filterNot { it.id == checkin.id } + checkin
        }
        override suspend fun reassignCheckinsUser(oldUserId: String, newUserId: String) {}
        override suspend fun reassignScheduleUser(oldUserId: String, newUserId: String) {}
        override suspend fun reassignOverridesUser(oldUserId: String, newUserId: String) {}
        override suspend fun updateCheckinSyncState(checkinId: String, syncStatus: String, remotePhotoPath: String?, lastError: String?, updatedAtIso: String) {}
        override suspend fun updateCheckinLocalPhotoPath(checkinId: String, localPhotoPath: String) {}
        override suspend fun deleteCheckinById(checkinId: String) {
            checkins.value = checkins.value.filterNot { it.id == checkinId }
        }
        override suspend fun upsertCheckinGroups(items: List<WorkoutCheckinGroupEntity>) { checkinGroups.value = items }
        override suspend fun deleteCheckinGroupsForCheckin(checkinId: String) {
            checkinGroups.value = checkinGroups.value.filterNot { it.checkinId == checkinId }
        }
        override suspend fun unlinkUserCheckinsFromGroup(userId: String, groupId: String) {}
        override suspend fun upsertChallenge(item: GroupChallengeEntity) {}
        override suspend fun deleteChallenge(challengeId: String) {}
        override suspend fun upsertMeetup(item: WorkoutMeetupEntity) {}
        override suspend fun deleteMeetup(meetupId: String) {}
        override suspend fun upsertMeetupRsvp(item: WorkoutMeetupRsvpEntity) {}
        override suspend fun upsertNudge(item: WorkoutNudgeEntity) {}
        override suspend fun enqueueSyncOp(item: WorkoutSyncQueueEntity) {}
        override suspend fun removeSyncOp(opKey: String) {}
        override suspend fun removeSyncOpsForEntity(entityId: String) {}
        override suspend fun markSyncOpFailed(opKey: String, error: String) {}
        override suspend fun getLocalPhotoPathMapRaw(): List<LocalPhotoPathPair> = emptyList()
        override suspend fun getAllCheckinIds(): List<String> = emptyList()
        override suspend fun clearAllSchedules() {}
        override suspend fun clearAllOverrides() {}
        override suspend fun clearSyncedCheckins() {}
        override suspend fun clearSyncedCheckinGroups() {}
        override suspend fun clearAllChallenges() {}
        override suspend fun clearAllMeetups() {}
        override suspend fun clearAllMeetupRsvps() {}
        override suspend fun clearAllNudges() {}
        override suspend fun clearSyncQueue() {}
        override suspend fun insertSchedules(items: List<WorkoutScheduleEntity>) {}
        override suspend fun insertOverrides(items: List<WorkoutScheduleOverrideEntity>) {}
        override suspend fun insertCheckinsIgnore(items: List<WorkoutCheckinEntity>) {}
        override suspend fun insertChallenges(items: List<GroupChallengeEntity>) {}
        override suspend fun insertMeetups(items: List<WorkoutMeetupEntity>) {}
        override suspend fun insertMeetupRsvps(items: List<WorkoutMeetupRsvpEntity>) {}
        override suspend fun insertNudges(items: List<WorkoutNudgeEntity>) {}
    }

    private class FakeSocialDao : SocialDao {
        private val emptyProfiles = MutableStateFlow<List<SocialProfileCacheEntity>>(emptyList())
        private val emptyGroups = MutableStateFlow<List<GroupCacheEntity>>(emptyList())
        override fun observeAllProfiles() = emptyProfiles
        override fun observeProfile(userId: String) = MutableStateFlow<SocialProfileCacheEntity?>(null)
        override fun observeFriendships() = MutableStateFlow<List<FriendshipCacheEntity>>(emptyList())
        override fun observeBlockedUsers() = MutableStateFlow<List<BlockedUserCacheEntity>>(emptyList())
        override fun observeFriendshipRequests() = MutableStateFlow<List<FriendshipRequestCacheEntity>>(emptyList())
        override fun observeUserInvites() = MutableStateFlow<List<UserInviteCacheEntity>>(emptyList())
        override fun observeGroups() = emptyGroups
        override fun observeGroup(groupId: String) = MutableStateFlow<GroupCacheEntity?>(null)
        override fun observeGroupMembers(groupId: String) = MutableStateFlow<List<GroupMemberCacheEntity>>(emptyList())
        override fun observeGroupInvites() = MutableStateFlow<List<GroupInviteCacheEntity>>(emptyList())
        override fun observeSharedResultsForUsers(userIds: List<String>) = MutableStateFlow<List<SharedResultCacheEntity>>(emptyList())
        override fun observeAllSharedResults() = MutableStateFlow<List<SharedResultCacheEntity>>(emptyList())
        override fun observeNotifications() = MutableStateFlow<List<SocialNotificationCacheEntity>>(emptyList())
        override fun observePendingSyncCount() = MutableStateFlow(0)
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
        override suspend fun deleteGroupCascade(groupId: String) {}
        override suspend fun markNotificationRead(notificationId: String) {}
        override suspend fun markAllNotificationsRead() {}
        override suspend fun enqueuePendingSync(item: PendingResultSyncEntity) {}
        override suspend fun getPendingSyncItems() = emptyList<PendingResultSyncEntity>()
        override suspend fun updatePendingSyncFailure(date: String, error: String?) {}
        override suspend fun removePendingSync(date: String) {}
    }
}
