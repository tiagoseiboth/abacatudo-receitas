package com.abacatudo.receitas.data.repository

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
import com.abacatudo.receitas.data.remote.WorkoutCheckinGroupRemoteDto
import com.abacatudo.receitas.data.remote.WorkoutMeetupRemoteDto
import com.abacatudo.receitas.data.remote.WorkoutMeetupRsvpRemoteDto
import com.abacatudo.receitas.data.remote.WorkoutNudgeRemoteDto
import com.abacatudo.receitas.data.remote.WorkoutRemoteSnapshot
import com.abacatudo.receitas.data.remote.WorkoutScheduleOverrideRemoteDto
import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.MeetupRsvpStatus
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import com.abacatudo.receitas.domain.model.WorkoutSyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class WorkoutRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `local agenda and checkins work without group or login and publish later to multiple groups`() = runTest {
        val dao = InMemoryWorkoutDao()
        val socialDao = InMemorySocialDao()
        val backend = FakeWorkoutBackend()
        val sessionFlow = MutableStateFlow<StoredSupabaseSession?>(null)
        var nextId = 1

        val repo = WorkoutRepository(
            workoutDao = dao,
            socialDao = socialDao,
            backend = backend,
            sessionFlow = sessionFlow,
            photoCacheDir = tempFolder.newFolder("photos1"),
            isOnline = { true },
            todayProvider = { LocalDate.parse("2026-12-09") },
            idGenerator = { "chk-${nextId++}" },
        )

        val schedRes = repo.saveSchedule(setOf(1, 3, 5), 3, true, "19:00", true)
        assertTrue(schedRes is RemoteResult.Success)
        repo.setDateOverride("2026-12-07", WorkoutOverrideStatus.REST)

        val localChk = repo.createCheckinWithPhoto(
            workoutDate = "2026-12-09",
            category = WorkoutCategory.STRENGTH,
            durationMin = 50,
            caption = "Costas e bíceps",
            jpegBytes = byteArrayOf(10, 20, 30),
            photoSource = WorkoutPhotoSource.CAMERA,
            exifTakenAtIso = null,
            groupIds = emptyList(),
        )
        assertTrue(localChk is RemoteResult.Success)
        val created = (localChk as RemoteResult.Success).data
        assertEquals(WorkoutSyncStatus.LOCAL_ONLY, created.syncStatus)
        assertNotNull(created.localPhotoPath)
        assertTrue(File(created.localPhotoPath!!).exists())

        val agenda = repo.observePersonalAgenda().first()
        assertEquals(1, agenda.checkins.size)
        assertEquals(WorkoutOverrideStatus.REST, agenda.overrides["2026-12-07"])

        // Agora usuário faz login e publica o check-in local em 2 grupos de uma vez
        sessionFlow.value = StoredSupabaseSession("jwt", "ref", 9_999_999_999L, "u-1", "ana@teste.com")
        val pubRes = repo.updateCheckinGroups(created.id, listOf("grp-1", "grp-2"))
        assertTrue(pubRes is RemoteResult.Success)
        assertEquals(1, backend.uploadedPhotos.size)
        assertEquals(listOf("grp-1", "grp-2"), backend.createdCheckinGroups[created.id])

        val afterSync = repo.observePersonalAgenda().first().checkins.first()
        assertEquals(WorkoutSyncStatus.SYNCED, afterSync.syncStatus)
    }

    @Test
    fun `offline checkin queues upload and succeeds idempotently when connection returns`() = runTest {
        val dao = InMemoryWorkoutDao()
        val socialDao = InMemorySocialDao()
        val backend = FakeWorkoutBackend()
        val sessionFlow = MutableStateFlow<StoredSupabaseSession?>(
            StoredSupabaseSession("jwt", "ref", 9_999_999_999L, "u-1", "ana@teste.com"),
        )
        var online = false

        val repo = WorkoutRepository(
            workoutDao = dao,
            socialDao = socialDao,
            backend = backend,
            sessionFlow = sessionFlow,
            photoCacheDir = tempFolder.newFolder("photos2"),
            isOnline = { online },
            todayProvider = { LocalDate.parse("2026-12-09") },
            idGenerator = { "chk-offline" },
        )

        val res = repo.createCheckinWithPhoto(
            workoutDate = "2026-12-09",
            category = WorkoutCategory.CARDIO,
            durationMin = 30,
            caption = "Sem internet na academia",
            jpegBytes = byteArrayOf(1, 2, 3),
            photoSource = WorkoutPhotoSource.CAMERA,
            exifTakenAtIso = null,
            groupIds = listOf("grp-1"),
        )
        assertTrue(res is RemoteResult.Success)
        assertEquals(WorkoutSyncStatus.PENDING, repo.observePersonalAgenda().first().checkins.first().syncStatus)
        assertEquals(1, repo.observePersonalAgenda().first().pendingSyncCount)

        // Volta internet -> flush envia 1 foto única e sincroniza
        online = true
        val flushRes = repo.flushPendingQueue()
        assertTrue(flushRes is RemoteResult.Success)
        assertEquals(1, backend.uploadedPhotos.size)
        assertEquals(WorkoutSyncStatus.SYNCED, repo.observePersonalAgenda().first().checkins.first().syncStatus)
        assertEquals(0, repo.observePersonalAgenda().first().pendingSyncCount)

        // Excluir apaga localmente e no servidor
        val delRes = repo.deleteCheckin("chk-offline")
        assertTrue(delRes is RemoteResult.Success)
        assertTrue(repo.observePersonalAgenda().first().checkins.isEmpty())
        assertTrue("u-1/chk-offline.jpg" in backend.deletedPhotos)
    }

    @Test
    fun `challenges, gymbro meetup rsvp and daily anti-spam nudge work cleanly`() = runTest {
        val dao = InMemoryWorkoutDao()
        val socialDao = InMemorySocialDao()
        val backend = FakeWorkoutBackend()
        val sessionFlow = MutableStateFlow<StoredSupabaseSession?>(
            StoredSupabaseSession("jwt", "ref", 9_999_999_999L, "u-1", "ana@teste.com"),
        )

        socialDao.insertProfiles(
            listOf(
                SocialProfileCacheEntity("u-1", "Ana", null, "", "ABAC-1", true, true, true, true, false, true, "{}", "", ""),
                SocialProfileCacheEntity("u-2", "Bruno", null, "", "ABAC-2", true, true, true, true, false, true, "{}", "", ""),
            ),
        )
        socialDao.insertGroupMembers(
            listOf(
                GroupMemberCacheEntity("grp-1", "u-1", "owner", ""),
                GroupMemberCacheEntity("grp-1", "u-2", "member", ""),
            ),
        )
        dao.upsertSchedule(WorkoutScheduleEntity("u-2", "1,2,3,4,5", 4, 0, "18:00", 1, ""))

        val repo = WorkoutRepository(
            workoutDao = dao,
            socialDao = socialDao,
            backend = backend,
            sessionFlow = sessionFlow,
            photoCacheDir = tempFolder.newFolder("photos3"),
            isOnline = { true },
            todayProvider = { LocalDate.parse("2026-12-09") }, // quarta (3)
        )

        val chRes = repo.createGroupChallenge("grp-1", "16 treinos em dezembro", 16, ChallengeCountMode.UNIQUE_DAYS, "2026-12-01", "2026-12-31")
        assertTrue(chRes is RemoteResult.Success)

        val meetupRes = repo.createWorkoutMeetup("grp-1", "Treino de perna", "2026-12-10", "19:00", "Smart Fit", listOf("u-2"))
        assertTrue(meetupRes is RemoteResult.Success)

        val initialGroupData = repo.observeGroupWorkoutData("grp-1").first()
        assertEquals(1, initialGroupData.challengesWithProgress.size)
        assertEquals(1, initialGroupData.meetups.size)
        assertEquals(1, initialGroupData.nudgeCandidatesToday.size)
        assertFalse(initialGroupData.nudgeCandidatesToday.first().alreadyNudgedToday)

        val firstNudge = repo.sendNudge("grp-1", "u-2")
        assertTrue(firstNudge is RemoteResult.Success)
        assertTrue(repo.observeGroupWorkoutData("grp-1").first().nudgeCandidatesToday.first().alreadyNudgedToday)

        val secondNudge = repo.sendNudge("grp-1", "u-2")
        assertTrue(secondNudge is RemoteResult.Error)
        assertTrue((secondNudge as RemoteResult.Error).messagePtBr.contains("hoje", ignoreCase = true))

        // Bruno responde RSVP -> refletido na lista
        val meetupId = initialGroupData.meetups.first().id
        sessionFlow.value = StoredSupabaseSession("jwt-b", "ref-b", 9_999_999_999L, "u-2", "bruno@teste.com")
        assertTrue(repo.respondWorkoutMeetup(meetupId, MeetupRsvpStatus.GOING) is RemoteResult.Success)
        assertEquals(
            MeetupRsvpStatus.GOING,
            repo.observeGroupWorkoutData("grp-1").first().meetups.first().myRsvpStatus,
        )
    }

    private class FakeWorkoutBackend : WorkoutBackendClient {
        val uploadedPhotos = mutableMapOf<String, ByteArray>()
        val deletedPhotos = mutableListOf<String>()
        val createdCheckinGroups = mutableMapOf<String, List<String>>()
        private val nudgesSent = mutableSetOf<String>()

        override suspend fun fetchWorkoutSnapshot() = RemoteResult.Success(
            WorkoutRemoteSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
        )
        override suspend fun upsertWorkoutSchedule(schedule: WorkoutSchedule) = RemoteResult.Success(schedule)
        override suspend fun upsertScheduleOverride(targetDate: String, status: WorkoutOverrideStatus) =
            RemoteResult.Success(WorkoutScheduleOverrideRemoteDto("u-1", targetDate, status, ""))
        override suspend fun deleteScheduleOverride(targetDate: String) = RemoteResult.Success(Unit)
        override suspend fun uploadCheckinPhoto(storagePath: String, jpegBytes: ByteArray): RemoteResult<String> {
            uploadedPhotos[storagePath] = jpegBytes
            return RemoteResult.Success(storagePath)
        }
        override suspend fun downloadCheckinPhoto(storagePath: String): RemoteResult<ByteArray> =
            uploadedPhotos[storagePath]?.let { RemoteResult.Success(it) } ?: RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "")
        override suspend fun deleteCheckinPhoto(storagePath: String): RemoteResult<Unit> {
            deletedPhotos += storagePath
            uploadedPhotos.remove(storagePath)
            return RemoteResult.Success(Unit)
        }
        override suspend fun createWorkoutCheckin(
            id: String, workoutDate: String, category: WorkoutCategory, durationMin: Int?,
            caption: String, photoPath: String, photoSource: WorkoutPhotoSource,
            exifTakenAtIso: String?, isRetroactive: Boolean, groupIds: List<String>,
        ): RemoteResult<WorkoutCheckin> {
            createdCheckinGroups[id] = groupIds
            return RemoteResult.Success(
                WorkoutCheckin(id, "u-1", workoutDate, category, durationMin, caption, null, photoPath, photoSource, exifTakenAtIso, isRetroactive, WorkoutSyncStatus.SYNCED, null, "", "", groupIds),
            )
        }
        override suspend fun updateWorkoutCheckinGroups(checkinId: String, groupIds: List<String>): RemoteResult<Unit> {
            createdCheckinGroups[checkinId] = groupIds
            return RemoteResult.Success(Unit)
        }
        override suspend fun deleteWorkoutCheckin(checkinId: String) = RemoteResult.Success(Unit)
        override suspend fun createGroupChallenge(
            groupId: String, title: String, targetCount: Int, countMode: ChallengeCountMode,
            startDate: String, endDate: String,
        ) = RemoteResult.Success(GroupChallenge("ch-1", groupId, "u-1", title, targetCount, countMode, startDate, endDate, "active", ""))
        override suspend fun deleteGroupChallenge(challengeId: String) = RemoteResult.Success(Unit)
        override suspend fun createWorkoutMeetup(
            groupId: String, title: String, scheduledDate: String, scheduledTime: String,
            locationNote: String, inviteeIds: List<String>,
        ) = RemoteResult.Success(WorkoutMeetupRemoteDto("mp-1", groupId, "u-1", title, scheduledDate, scheduledTime, locationNote, ""))
        override suspend fun respondWorkoutMeetup(meetupId: String, status: MeetupRsvpStatus) = RemoteResult.Success(Unit)
        override suspend fun deleteWorkoutMeetup(meetupId: String) = RemoteResult.Success(Unit)
        override suspend fun sendWorkoutNudge(groupId: String, targetUserId: String, nudgeDate: String): RemoteResult<Unit> {
            val k = "$groupId|$targetUserId|$nudgeDate"
            return if (!nudgesSent.add(k)) {
                RemoteResult.Error(RemoteErrorKind.PARSE_ERROR, "Você já enviou uma cutucada hoje para este amigo neste grupo.")
            } else {
                RemoteResult.Success(Unit)
            }
        }
    }

    private class InMemoryWorkoutDao : WorkoutDao {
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
        override fun observeCheckinsForUserInRange(userId: String, startDate: String, endDate: String) = checkins.map { l -> l.filter { it.userId == userId && it.workoutDate in startDate..endDate } }
        override suspend fun getCheckinsForUserOnDate(userId: String, date: String) = checkins.value.filter { it.userId == userId && it.workoutDate == date }
        override fun observeAllCheckins() = checkins
        override suspend fun getCheckinById(checkinId: String) = checkins.value.firstOrNull { it.id == checkinId }
        override fun observeAllCheckinGroups() = checkinGroups
        override suspend fun getGroupIdsForCheckin(checkinId: String) = checkinGroups.value.filter { it.checkinId == checkinId }.map { it.groupId }
        override fun observeChallengesForGroup(groupId: String) = challenges.map { l -> l.filter { it.groupId == groupId } }
        override fun observeMeetupsForGroup(groupId: String) = meetups.map { l -> l.filter { it.groupId == groupId } }
        override fun observeAllMeetupRsvps() = rsvps
        override fun observeNudgesForGroupDate(groupId: String, nudgeDate: String) = nudges.map { l -> l.filter { it.groupId == groupId && it.nudgeDate == nudgeDate } }
        override fun observeNudgesForGroup(groupId: String) = nudges.map { l -> l.filter { it.groupId == groupId } }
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
        override suspend fun reassignCheckinsUser(oldUserId: String, newUserId: String) {
            checkins.value = checkins.value.map { if (it.userId == oldUserId) it.copy(userId = newUserId) else it }
        }
        override suspend fun reassignScheduleUser(oldUserId: String, newUserId: String) {
            schedules.value = schedules.value.map { if (it.userId == oldUserId) it.copy(userId = newUserId) else it }
        }
        override suspend fun reassignOverridesUser(oldUserId: String, newUserId: String) {
            overrides.value = overrides.value.map { if (it.userId == oldUserId) it.copy(userId = newUserId) else it }
        }
        override suspend fun updateCheckinSyncState(checkinId: String, syncStatus: String, remotePhotoPath: String?, lastError: String?, updatedAtIso: String) {
            checkins.value = checkins.value.map {
                if (it.id == checkinId) it.copy(syncStatus = syncStatus, remotePhotoPath = remotePhotoPath, lastSyncError = lastError, updatedAtIso = updatedAtIso) else it
            }
        }
        override suspend fun updateCheckinLocalPhotoPath(checkinId: String, localPhotoPath: String) {
            checkins.value = checkins.value.map { if (it.id == checkinId) it.copy(localPhotoPath = localPhotoPath) else it }
        }
        override suspend fun deleteCheckinById(checkinId: String) {
            checkins.value = checkins.value.filterNot { it.id == checkinId }
            checkinGroups.value = checkinGroups.value.filterNot { it.checkinId == checkinId }
        }
        override suspend fun upsertCheckinGroups(items: List<WorkoutCheckinGroupEntity>) {
            val keys = items.map { it.checkinId to it.groupId }.toSet()
            checkinGroups.value = checkinGroups.value.filterNot { (it.checkinId to it.groupId) in keys } + items
        }
        override suspend fun deleteCheckinGroupsForCheckin(checkinId: String) {
            checkinGroups.value = checkinGroups.value.filterNot { it.checkinId == checkinId }
        }
        override suspend fun unlinkUserCheckinsFromGroup(userId: String, groupId: String) {
            val myIds = checkins.value.filter { it.userId == userId }.map { it.id }.toSet()
            checkinGroups.value = checkinGroups.value.filterNot { it.groupId == groupId && it.checkinId in myIds }
        }
        override suspend fun upsertChallenge(item: GroupChallengeEntity) {
            challenges.value = challenges.value.filterNot { it.id == item.id } + item
        }
        override suspend fun deleteChallenge(challengeId: String) {
            challenges.value = challenges.value.filterNot { it.id == challengeId }
        }
        override suspend fun upsertMeetup(item: WorkoutMeetupEntity) {
            meetups.value = meetups.value.filterNot { it.id == item.id } + item
        }
        override suspend fun deleteMeetup(meetupId: String) {
            meetups.value = meetups.value.filterNot { it.id == meetupId }
            rsvps.value = rsvps.value.filterNot { it.meetupId == meetupId }
        }
        override suspend fun upsertMeetupRsvp(item: WorkoutMeetupRsvpEntity) {
            rsvps.value = rsvps.value.filterNot { it.meetupId == item.meetupId && it.userId == item.userId } + item
        }
        override suspend fun upsertNudge(item: WorkoutNudgeEntity) {
            nudges.value = nudges.value.filterNot {
                it.senderId == item.senderId && it.targetUserId == item.targetUserId && it.groupId == item.groupId && it.nudgeDate == item.nudgeDate
            } + item
        }
        override suspend fun enqueueSyncOp(item: WorkoutSyncQueueEntity) {
            queue.value = queue.value.filterNot { it.opKey == item.opKey } + item
        }
        override suspend fun removeSyncOp(opKey: String) { queue.value = queue.value.filterNot { it.opKey == opKey } }
        override suspend fun removeSyncOpsForEntity(entityId: String) { queue.value = queue.value.filterNot { it.entityId == entityId } }
        override suspend fun markSyncOpFailed(opKey: String, error: String) {
            queue.value = queue.value.map { if (it.opKey == opKey) it.copy(attemptCount = it.attemptCount + 1, lastError = error) else it }
        }
        override suspend fun getLocalPhotoPathMapRaw() = checkins.value.map { LocalPhotoPathPair(it.id, it.localPhotoPath) }
        override suspend fun getAllCheckinIds() = checkins.value.map { it.id }
        override suspend fun clearAllSchedules() { schedules.value = emptyList() }
        override suspend fun clearAllOverrides() { overrides.value = emptyList() }
        override suspend fun clearSyncedCheckins() { checkins.value = checkins.value.filterNot { it.syncStatus == "SYNCED" } }
        override suspend fun clearSyncedCheckinGroups() {}
        override suspend fun clearAllChallenges() { challenges.value = emptyList() }
        override suspend fun clearAllMeetups() { meetups.value = emptyList() }
        override suspend fun clearAllMeetupRsvps() { rsvps.value = emptyList() }
        override suspend fun clearAllNudges() { nudges.value = emptyList() }
        override suspend fun clearSyncQueue() { queue.value = emptyList() }
        override suspend fun insertSchedules(items: List<WorkoutScheduleEntity>) { items.forEach { upsertSchedule(it) } }
        override suspend fun insertOverrides(items: List<WorkoutScheduleOverrideEntity>) { items.forEach { upsertOverride(it) } }
        override suspend fun insertCheckinsIgnore(items: List<WorkoutCheckinEntity>) {
            val existing = checkins.value.map { it.id }.toSet()
            checkins.value = checkins.value + items.filter { it.id !in existing }
        }
        override suspend fun insertChallenges(items: List<GroupChallengeEntity>) { challenges.value = items }
        override suspend fun insertMeetups(items: List<WorkoutMeetupEntity>) { meetups.value = items }
        override suspend fun insertMeetupRsvps(items: List<WorkoutMeetupRsvpEntity>) { rsvps.value = items }
        override suspend fun insertNudges(items: List<WorkoutNudgeEntity>) { nudges.value = items }
    }

    private class InMemorySocialDao : SocialDao {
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
