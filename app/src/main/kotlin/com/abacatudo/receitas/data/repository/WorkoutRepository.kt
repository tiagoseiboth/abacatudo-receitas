package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.core.reminder.WorkoutReminderScheduler
import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.dao.SocialDao
import com.abacatudo.receitas.data.local.dao.WorkoutDao
import com.abacatudo.receitas.data.local.entity.GroupChallengeEntity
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
import com.abacatudo.receitas.data.remote.WorkoutRemoteSnapshot
import com.abacatudo.receitas.domain.calculator.WorkoutStreakCalculator
import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.ChallengeParticipantProgress
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.GroupWorkoutFeedItem
import com.abacatudo.receitas.domain.model.MeetupRsvpStatus
import com.abacatudo.receitas.domain.model.NudgeCandidate
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutDaySummary
import com.abacatudo.receitas.domain.model.WorkoutMeetup
import com.abacatudo.receitas.domain.model.WorkoutMeetupRsvp
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import com.abacatudo.receitas.domain.model.WorkoutSyncStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Dados completos da Agenda pessoal do usuário observados reativamente via Room. */
data class PersonalWorkoutAgendaData(
    val activeUserId: String,
    val isAuthenticated: Boolean,
    val schedule: WorkoutSchedule,
    val overrides: Map<String, WorkoutOverrideStatus>,
    val checkins: List<WorkoutCheckin>,
    val availableGroups: List<GroupSummary>,
    val pendingSyncCount: Int,
)

/** Dados de desafios, check-ins, treinos juntos e cutucadas dentro de um grupo privado. */
data class GroupWorkoutData(
    val myUserId: String,
    val feedItems: List<GroupWorkoutFeedItem>,
    val challengesWithProgress: List<Pair<GroupChallenge, List<ChallengeParticipantProgress>>>,
    val meetups: List<WorkoutMeetup>,
    val nudgeCandidatesToday: List<NudgeCandidate>,
    val allGroupCheckins: List<WorkoutCheckin>,
    val schedulesByUser: Map<String, WorkoutSchedule>,
    val overridesByUser: Map<String, Map<String, WorkoutOverrideStatus>>,
)

/** Repositório offline-first do módulo Agenda de Treinos, Fotos (<= 300 KB), Desafios e GymBro. */
class WorkoutRepository(
    private val workoutDao: WorkoutDao,
    private val socialDao: SocialDao,
    private val backend: WorkoutBackendClient,
    private val sessionFlow: Flow<StoredSupabaseSession?>,
    private val photoCacheDir: File,
    private val reminderScheduler: WorkoutReminderScheduler? = null,
    private val isOnline: () -> Boolean = { true },
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val nowIsoProvider: () -> String = { Instant.now().toString() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val syncMutex = Mutex()
    private val photoDownloadMutex = Mutex()
    private val inFlightDownloads = mutableSetOf<String>()

    private val _photoVersionFlow = MutableStateFlow(0)
    val photoVersionFlow: StateFlow<Int> = _photoVersionFlow.asStateFlow()

    fun observePersonalAgenda(): Flow<PersonalWorkoutAgendaData> {
        val core = combine(
            sessionFlow,
            workoutDao.observeAllSchedules(),
            workoutDao.observeAllOverrides(),
            workoutDao.observeAllCheckins(),
            workoutDao.observeAllCheckinGroups(),
        ) { session, schedules, overrides, checkins, checkinGroups ->
            PersonalCoreBundle(session, schedules, overrides, checkins, checkinGroups)
        }
        return combine(
            core,
            socialDao.observeGroups(),
            workoutDao.observePendingQueueCount(),
        ) { bundle, groups, pendingCount ->
            val session = bundle.session
            val activeUid = session?.userId?.takeIf { it.isNotBlank() } ?: LOCAL_USER_ID
            val candidateIds = if (activeUid == LOCAL_USER_ID) setOf(LOCAL_USER_ID) else setOf(activeUid, LOCAL_USER_ID)

            val schedule = bundle.schedules.firstOrNull { it.userId == activeUid }?.toDomain()
                ?: bundle.schedules.firstOrNull { it.userId == LOCAL_USER_ID }?.toDomain()?.copy(userId = activeUid)
                ?: WorkoutSchedule(userId = activeUid)

            val overridesMap = bundle.overrides
                .filter { it.userId in candidateIds }
                .mapNotNull { row -> WorkoutOverrideStatus.fromRaw(row.status)?.let { row.targetDate to it } }
                .toMap()

            val groupsByCheckin = bundle.checkinGroups.groupBy { it.checkinId }.mapValues { (_, rows) ->
                rows.map { it.groupId }.distinct()
            }

            val myCheckins = bundle.checkins
                .filter { it.userId in candidateIds }
                .map { it.toDomain(groupsByCheckin[it.id].orEmpty()) }

            PersonalWorkoutAgendaData(
                activeUserId = activeUid,
                isAuthenticated = session != null && session.accessToken.isNotBlank(),
                schedule = schedule,
                overrides = overridesMap,
                checkins = myCheckins,
                availableGroups = groups.map {
                    GroupSummary(
                        id = it.id,
                        name = it.name,
                        description = it.description,
                        iconKey = it.iconKey,
                        imageUrl = it.imageUrl,
                        inviteCode = it.inviteCode,
                        isPrivate = it.isPrivate,
                        createdBy = it.createdBy,
                        myRole = GroupRole.fromRaw(it.myRole),
                        memberCount = it.memberCount,
                        createdAtIso = it.createdAtIso,
                        updatedAtIso = it.updatedAtIso,
                    )
                },
                pendingSyncCount = pendingCount,
            )
        }
    }

    fun observeTodaySummary(targetDateFlow: Flow<String>): Flow<WorkoutDaySummary> {
        return combine(observePersonalAgenda(), targetDateFlow) { agenda, targetDate ->
            val checkinDates = agenda.checkins.map { it.workoutDate }.toSet()
            val today = todayProvider()
            val parsedTarget = runCatching { LocalDate.parse(targetDate) }.getOrNull() ?: today
            val dayState = WorkoutStreakCalculator.resolveDayState(
                date = parsedTarget,
                checkinDates = checkinDates,
                schedule = agenda.schedule,
                overrides = agenda.overrides,
                today = today,
            )
            val (weeklyDone, weeklyGoal) = WorkoutStreakCalculator.computeWeeklyProgress(
                checkinDates = checkinDates,
                weeklyGoal = agenda.schedule.weeklyGoal,
                referenceDate = parsedTarget,
            )
            WorkoutDaySummary(
                date = targetDate,
                state = dayState,
                checkinsForDate = agenda.checkins.filter { it.workoutDate == targetDate },
                weeklyCompletedDays = weeklyDone,
                weeklyGoal = weeklyGoal,
                currentStreak = WorkoutStreakCalculator.computeCurrentStreak(
                    checkinDates = checkinDates,
                    schedule = agenda.schedule,
                    overrides = agenda.overrides,
                    today = today,
                ),
                longestStreak = WorkoutStreakCalculator.computeLongestStreak(
                    checkinDates = checkinDates,
                    schedule = agenda.schedule,
                    overrides = agenda.overrides,
                    today = today,
                ),
                pendingSyncCount = agenda.pendingSyncCount,
            )
        }
    }

    fun observeGroupWorkoutData(groupId: String): Flow<GroupWorkoutData> {
        val partA = combine(
            sessionFlow,
            socialDao.observeGroupMembers(groupId),
            socialDao.observeAllProfiles(),
            workoutDao.observeAllCheckins(),
            workoutDao.observeAllCheckinGroups(),
        ) { session, members, profiles, checkins, checkinGroups ->
            GroupBaseBundle(session, members, profiles, checkins, checkinGroups)
        }
        val partB = combine(
            workoutDao.observeChallengesForGroup(groupId),
            workoutDao.observeMeetupsForGroup(groupId),
            workoutDao.observeAllMeetupRsvps(),
            workoutDao.observeNudgesForGroup(groupId),
        ) { challenges, meetups, rsvps, nudges ->
            GroupActivitiesBundle(challenges, meetups, rsvps, nudges)
        }
        return combine(
            partA,
            partB,
            workoutDao.observeAllSchedules(),
            workoutDao.observeAllOverrides(),
        ) { base, activities, schedules, overrides ->
            val myUid = base.session?.userId.orEmpty()
            val today = todayProvider()
            val todayStr = today.toString()

            val profileMap = base.profiles.associate { prof ->
                prof.userId to SocialProfile(
                    userId = prof.userId,
                    displayName = prof.displayName,
                    avatarUrl = prof.avatarUrl,
                    activityStatus = prof.activityStatus,
                    inviteCode = prof.inviteCode,
                )
            }

            val members = base.members.map { gm ->
                GroupMemberItem(
                    groupId = groupId,
                    profile = profileMap[gm.userId] ?: SocialProfile(gm.userId, "Participante"),
                    role = GroupRole.fromRaw(gm.role),
                    joinedAtIso = gm.joinedAtIso,
                )
            }
            val memberMap = members.associateBy { it.profile.userId }

            val groupsByCheckin = base.checkinGroups.groupBy { it.checkinId }.mapValues { (_, list) ->
                list.map { it.groupId }.distinct()
            }
            val groupCheckins = base.checkins
                .filter { chk -> groupId in groupsByCheckin[chk.id].orEmpty() }
                .map { it.toDomain(groupsByCheckin[it.id].orEmpty()) }
                .sortedWith(compareByDescending<WorkoutCheckin> { it.workoutDate }.thenByDescending { it.createdAtIso })

            val feedItems = groupCheckins.mapNotNull { chk ->
                val author = profileMap[chk.userId] ?: memberMap[chk.userId]?.profile ?: return@mapNotNull null
                GroupWorkoutFeedItem(checkin = chk, author = author)
            }

            val challengesWithProgress = activities.challenges.map { ch ->
                val domain = GroupChallenge(
                    id = ch.id,
                    groupId = ch.groupId,
                    createdBy = ch.createdBy,
                    title = ch.title,
                    targetCount = ch.targetCount,
                    countMode = ChallengeCountMode.fromRaw(ch.countMode),
                    startDate = ch.startDate,
                    endDate = ch.endDate,
                    status = ch.status,
                    createdAtIso = ch.createdAtIso,
                )
                domain to WorkoutStreakCalculator.computeChallengeProgress(domain, members, groupCheckins)
            }

            val rsvpsByMeetup = activities.rsvps.groupBy { it.meetupId }
            val meetups = activities.meetups.map { m ->
                val rsvpItems = rsvpsByMeetup[m.id].orEmpty().map { r ->
                    WorkoutMeetupRsvp(
                        meetupId = r.meetupId,
                        userId = r.userId,
                        displayName = profileMap[r.userId]?.displayName ?: "Participante",
                        avatarUrl = profileMap[r.userId]?.avatarUrl,
                        status = MeetupRsvpStatus.fromRaw(r.status),
                        respondedAtIso = r.respondedAtIso,
                    )
                }
                WorkoutMeetup(
                    id = m.id,
                    groupId = m.groupId,
                    creatorId = m.creatorId,
                    creatorName = profileMap[m.creatorId]?.displayName ?: "Participante",
                    title = m.title,
                    scheduledDate = m.scheduledDate,
                    scheduledTime = m.scheduledTime,
                    locationNote = m.locationNote,
                    createdAtIso = m.createdAtIso,
                    rsvps = rsvpItems,
                    myRsvpStatus = rsvpItems.firstOrNull { it.userId == myUid }?.status,
                )
            }

            val schedulesByUser = schedules.associate { it.userId to it.toDomain() }
            val overridesByUser = overrides.groupBy { it.userId }.mapValues { (_, list) ->
                list.mapNotNull { row -> WorkoutOverrideStatus.fromRaw(row.status)?.let { row.targetDate to it } }.toMap()
            }

            val nudgedTodayTargets = activities.nudges
                .filter { it.senderId == myUid && it.nudgeDate == todayStr }
                .map { it.targetUserId }
                .toSet()

            val checkinDatesTodayByUser = groupCheckins
                .filter { it.workoutDate == todayStr }
                .map { it.userId }
                .toSet()

            val nudgeCandidates = members.mapNotNull { member ->
                val uid = member.profile.userId
                if (uid == myUid) return@mapNotNull null
                val sched = schedulesByUser[uid] ?: return@mapNotNull null
                if (!sched.shareScheduleWithGroups) return@mapNotNull null
                if (uid in checkinDatesTodayByUser) return@mapNotNull null
                val userOverrides = overridesByUser[uid].orEmpty()
                val isExpectedToday = WorkoutReminderScheduler.isDateEligibleForReminder(today, sched, userOverrides)
                if (!isExpectedToday) return@mapNotNull null
                NudgeCandidate(
                    member = member,
                    alreadyNudgedToday = uid in nudgedTodayTargets,
                )
            }

            GroupWorkoutData(
                myUserId = myUid,
                feedItems = feedItems,
                challengesWithProgress = challengesWithProgress,
                meetups = meetups,
                nudgeCandidatesToday = nudgeCandidates,
                allGroupCheckins = groupCheckins,
                schedulesByUser = schedulesByUser,
                overridesByUser = overridesByUser,
            )
        }
    }

    suspend fun saveSchedule(
        plannedWeekdays: Set<Int>,
        weeklyGoal: Int,
        reminderEnabled: Boolean,
        reminderTime: String,
        shareScheduleWithGroups: Boolean,
    ): RemoteResult<Unit> {
        val session = sessionFlow.first()
        val activeUid = session?.userId?.takeIf { it.isNotBlank() } ?: LOCAL_USER_ID
        val nowIso = nowIsoProvider()
        val cleanGoal = weeklyGoal.coerceIn(1, 7)
        val cleanWeekdays = plannedWeekdays.filter { it in 1..7 }.toSet()
        val cleanTime = reminderTime.trim().ifBlank { "18:00" }

        val entity = WorkoutScheduleEntity(
            userId = activeUid,
            plannedWeekdaysCsv = cleanWeekdays.sorted().joinToString(","),
            weeklyGoal = cleanGoal,
            reminderEnabled = if (reminderEnabled) 1 else 0,
            reminderTime = cleanTime,
            shareScheduleWithGroups = if (shareScheduleWithGroups) 1 else 0,
            updatedAtIso = nowIso,
        )
        workoutDao.upsertSchedule(entity)
        rescheduleLocalReminders(activeUid)

        if (session == null || session.accessToken.isBlank()) {
            return RemoteResult.Success(Unit)
        }

        val domain = entity.toDomain()
        val remote = backend.upsertWorkoutSchedule(domain)
        return when (remote) {
            is RemoteResult.Success -> RemoteResult.Success(Unit)
            is RemoteResult.Error -> {
                if (isRetryableSyncError(remote.kind)) {
                    enqueueOp(
                        opKey = "SCHEDULE:$activeUid",
                        opType = OP_UPSERT_SCHEDULE,
                        entityId = activeUid,
                        payloadJson = json.encodeToString(
                            ScheduleSyncPayload(
                                weekdays = cleanWeekdays.sorted(),
                                weeklyGoal = cleanGoal,
                                reminderEnabled = reminderEnabled,
                                reminderTime = cleanTime,
                                shareScheduleWithGroups = shareScheduleWithGroups,
                            ),
                        ),
                    )
                    RemoteResult.Success(Unit)
                } else {
                    remote
                }
            }
        }
    }

    suspend fun setDateOverride(
        targetDate: String,
        status: WorkoutOverrideStatus?,
    ): RemoteResult<Unit> {
        val session = sessionFlow.first()
        val activeUid = session?.userId?.takeIf { it.isNotBlank() } ?: LOCAL_USER_ID
        val nowIso = nowIsoProvider()

        if (status == null) {
            workoutDao.deleteOverride(activeUid, targetDate)
            workoutDao.deleteOverride(LOCAL_USER_ID, targetDate)
        } else {
            workoutDao.upsertOverride(
                WorkoutScheduleOverrideEntity(
                    userId = activeUid,
                    targetDate = targetDate,
                    status = status.rawValue,
                    updatedAtIso = nowIso,
                ),
            )
        }
        rescheduleLocalReminders(activeUid)

        if (session == null || session.accessToken.isBlank()) {
            return RemoteResult.Success(Unit)
        }

        val remote = if (status == null) {
            backend.deleteScheduleOverride(targetDate)
        } else {
            backend.upsertScheduleOverride(targetDate, status).let {
                when (it) {
                    is RemoteResult.Success -> RemoteResult.Success(Unit)
                    is RemoteResult.Error -> it
                }
            }
        }

        return when (remote) {
            is RemoteResult.Success -> RemoteResult.Success(Unit)
            is RemoteResult.Error -> {
                if (isRetryableSyncError(remote.kind)) {
                    enqueueOp(
                        opKey = "OVERRIDE:$targetDate",
                        opType = if (status == null) OP_DELETE_OVERRIDE else OP_UPSERT_OVERRIDE,
                        entityId = targetDate,
                        payloadJson = status?.rawValue ?: "",
                    )
                    RemoteResult.Success(Unit)
                } else {
                    remote
                }
            }
        }
    }

    suspend fun createCheckinWithPhoto(
        workoutDate: String,
        category: WorkoutCategory,
        durationMin: Int?,
        caption: String,
        jpegBytes: ByteArray,
        photoSource: WorkoutPhotoSource,
        exifTakenAtIso: String?,
        groupIds: List<String>,
    ): RemoteResult<WorkoutCheckin> {
        val today = todayProvider()
        val parsedDate = runCatching { LocalDate.parse(workoutDate) }.getOrNull()
            ?: return RemoteResult.Error(RemoteErrorKind.PARSE_ERROR, "Data do treino inválida.")
        if (parsedDate.isAfter(today)) {
            return RemoteResult.Error(
                RemoteErrorKind.PARSE_ERROR,
                "Não é possível registrar foto em uma data futura.",
            )
        }
        if (jpegBytes.isEmpty()) {
            return RemoteResult.Error(RemoteErrorKind.INVALID_IMAGE, "Foto inválida para o check-in.")
        }

        val session = sessionFlow.first()
        val isAuthenticated = session != null && session.accessToken.isNotBlank()
        val activeUid = if (isAuthenticated) session.userId else LOCAL_USER_ID
        val checkinId = idGenerator()
        val nowIso = nowIsoProvider()
        val todayStr = today.toString()
        val isRetroactive = workoutDate < todayStr
        val cleanGroups = groupIds.distinct()
        val shouldSync = cleanGroups.isNotEmpty() && isAuthenticated

        val localPhotoFile = savePhotoBytesToDisk(checkinId, jpegBytes)
        val remoteStoragePath = if (isAuthenticated) "$activeUid/$checkinId.jpg" else null
        val initialStatus = if (shouldSync) WorkoutSyncStatus.PENDING else WorkoutSyncStatus.LOCAL_ONLY

        val entity = WorkoutCheckinEntity(
            id = checkinId,
            userId = activeUid,
            workoutDate = workoutDate,
            category = category.rawValue,
            durationMin = durationMin?.takeIf { it in 1..600 },
            caption = caption.trim().take(240),
            localPhotoPath = localPhotoFile.absolutePath,
            remotePhotoPath = if (shouldSync) remoteStoragePath else null,
            photoSource = photoSource.rawValue,
            exifTakenAtIso = exifTakenAtIso,
            isRetroactive = if (isRetroactive) 1 else 0,
            syncStatus = initialStatus.rawValue,
            lastSyncError = null,
            createdAtIso = nowIso,
            updatedAtIso = nowIso,
        )
        workoutDao.upsertCheckin(entity)
        workoutDao.replaceCheckinGroups(checkinId, cleanGroups, nowIso)
        _photoVersionFlow.update { it + 1 }
        rescheduleLocalReminders(activeUid)

        if (shouldSync) {
            enqueueOp(
                opKey = "CHECKIN_UPSERT:$checkinId",
                opType = OP_UPSERT_CHECKIN,
                entityId = checkinId,
                payloadJson = "",
            )
            flushPendingQueue()
        }

        val updated = workoutDao.getCheckinById(checkinId) ?: entity
        return RemoteResult.Success(updated.toDomain(cleanGroups))
    }

    suspend fun updateCheckinGroups(checkinId: String, groupIds: List<String>): RemoteResult<Unit> {
        val entity = workoutDao.getCheckinById(checkinId)
            ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Check-in não encontrado.")
        val cleanGroups = groupIds.distinct()
        val nowIso = nowIsoProvider()
        workoutDao.replaceCheckinGroups(checkinId, cleanGroups, nowIso)

        val session = sessionFlow.first()
        if (session == null || session.accessToken.isBlank()) {
            return if (cleanGroups.isEmpty()) {
                RemoteResult.Success(Unit)
            } else {
                RemoteResult.Error(
                    RemoteErrorKind.INVALID_API_KEY,
                    "Entre na sua conta na aba Amigos para publicar este check-in no grupo.",
                )
            }
        }

        if (entity.syncStatus == WorkoutSyncStatus.SYNCED.rawValue && entity.remotePhotoPath != null) {
            val remote = backend.updateWorkoutCheckinGroups(checkinId, cleanGroups)
            return when (remote) {
                is RemoteResult.Success -> RemoteResult.Success(Unit)
                is RemoteResult.Error -> {
                    if (isRetryableSyncError(remote.kind)) {
                        enqueueOp(
                            opKey = "CHECKIN_GROUPS:$checkinId",
                            opType = OP_UPDATE_CHECKIN_GROUPS,
                            entityId = checkinId,
                            payloadJson = json.encodeToString(cleanGroups),
                        )
                        RemoteResult.Success(Unit)
                    } else {
                        remote
                    }
                }
            }
        }

        if (cleanGroups.isNotEmpty()) {
            val storagePath = "${session.userId}/$checkinId.jpg"
            workoutDao.updateCheckinSyncState(
                checkinId = checkinId,
                syncStatus = WorkoutSyncStatus.PENDING.rawValue,
                remotePhotoPath = storagePath,
                lastError = null,
                updatedAtIso = nowIso,
            )
            enqueueOp(
                opKey = "CHECKIN_UPSERT:$checkinId",
                opType = OP_UPSERT_CHECKIN,
                entityId = checkinId,
                payloadJson = "",
            )
            flushPendingQueue()
        }
        return RemoteResult.Success(Unit)
    }

    suspend fun deleteCheckin(checkinId: String): RemoteResult<Unit> {
        val entity = workoutDao.getCheckinById(checkinId)
            ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Check-in não encontrado.")

        val session = sessionFlow.first()
        val wasSyncedRemote = entity.syncStatus == WorkoutSyncStatus.SYNCED.rawValue || entity.remotePhotoPath != null

        workoutDao.removeSyncOpsForEntity(checkinId)
        entity.localPhotoPath?.let { path ->
            runCatching { File(path).delete() }
        }
        workoutDao.deleteCheckinById(checkinId)
        _photoVersionFlow.update { it + 1 }

        val activeUid = session?.userId?.takeIf { it.isNotBlank() } ?: LOCAL_USER_ID
        rescheduleLocalReminders(activeUid)

        if (wasSyncedRemote && session != null && session.accessToken.isNotBlank()) {
            val remote = backend.deleteWorkoutCheckin(checkinId)
            if (remote is RemoteResult.Error && isRetryableSyncError(remote.kind)) {
                enqueueOp(
                    opKey = "CHECKIN_DELETE:$checkinId",
                    opType = OP_DELETE_CHECKIN,
                    entityId = checkinId,
                    payloadJson = entity.remotePhotoPath.orEmpty(),
                )
            } else {
                entity.remotePhotoPath?.takeIf { it.isNotBlank() }?.let { path ->
                    backend.deleteCheckinPhoto(path)
                }
            }
        }
        return RemoteResult.Success(Unit)
    }

    suspend fun createGroupChallenge(
        groupId: String,
        title: String,
        targetCount: Int,
        countMode: ChallengeCountMode,
        startDate: String,
        endDate: String,
    ): RemoteResult<GroupChallenge> {
        val res = backend.createGroupChallenge(groupId, title, targetCount, countMode, startDate, endDate)
        if (res is RemoteResult.Success) {
            val ch = res.data
            workoutDao.upsertChallenge(
                GroupChallengeEntity(
                    id = ch.id,
                    groupId = ch.groupId,
                    createdBy = ch.createdBy,
                    title = ch.title,
                    targetCount = ch.targetCount,
                    countMode = ch.countMode.rawValue,
                    startDate = ch.startDate,
                    endDate = ch.endDate,
                    status = ch.status,
                    createdAtIso = ch.createdAtIso,
                ),
            )
        }
        return res
    }

    suspend fun deleteGroupChallenge(challengeId: String): RemoteResult<Unit> {
        val res = backend.deleteGroupChallenge(challengeId)
        if (res is RemoteResult.Success) {
            workoutDao.deleteChallenge(challengeId)
        }
        return res
    }

    suspend fun createWorkoutMeetup(
        groupId: String,
        title: String,
        scheduledDate: String,
        scheduledTime: String,
        locationNote: String,
        inviteeIds: List<String>,
    ): RemoteResult<Unit> {
        val res = backend.createWorkoutMeetup(groupId, title, scheduledDate, scheduledTime, locationNote, inviteeIds)
        if (res is RemoteResult.Success) {
            val m = res.data
            workoutDao.upsertMeetup(
                WorkoutMeetupEntity(
                    id = m.id,
                    groupId = m.groupId,
                    creatorId = m.creatorId,
                    title = m.title,
                    scheduledDate = m.scheduledDate,
                    scheduledTime = m.scheduledTime,
                    locationNote = m.locationNote,
                    createdAtIso = m.createdAtIso,
                ),
            )
            workoutDao.upsertMeetupRsvp(
                WorkoutMeetupRsvpEntity(
                    meetupId = m.id,
                    userId = m.creatorId,
                    status = MeetupRsvpStatus.GOING.rawValue,
                    respondedAtIso = nowIsoProvider(),
                ),
            )
            inviteeIds.filter { it != m.creatorId }.distinct().forEach { uid ->
                workoutDao.upsertMeetupRsvp(
                    WorkoutMeetupRsvpEntity(
                        meetupId = m.id,
                        userId = uid,
                        status = MeetupRsvpStatus.PENDING.rawValue,
                        respondedAtIso = nowIsoProvider(),
                    ),
                )
            }
        }
        return when (res) {
            is RemoteResult.Success -> RemoteResult.Success(Unit)
            is RemoteResult.Error -> res
        }
    }

    suspend fun respondWorkoutMeetup(meetupId: String, status: MeetupRsvpStatus): RemoteResult<Unit> {
        val uid = sessionFlow.first()?.userId ?: return RemoteResult.Error(
            RemoteErrorKind.INVALID_API_KEY,
            "Entre na conta para responder ao convite.",
        )
        val res = backend.respondWorkoutMeetup(meetupId, status)
        if (res is RemoteResult.Success) {
            workoutDao.upsertMeetupRsvp(
                WorkoutMeetupRsvpEntity(
                    meetupId = meetupId,
                    userId = uid,
                    status = status.rawValue,
                    respondedAtIso = nowIsoProvider(),
                ),
            )
        }
        return res
    }

    suspend fun deleteWorkoutMeetup(meetupId: String): RemoteResult<Unit> {
        val res = backend.deleteWorkoutMeetup(meetupId)
        if (res is RemoteResult.Success) {
            workoutDao.deleteMeetup(meetupId)
        }
        return res
    }

    suspend fun sendNudge(groupId: String, targetUserId: String): RemoteResult<Unit> {
        val myUid = sessionFlow.first()?.userId ?: return RemoteResult.Error(
            RemoteErrorKind.INVALID_API_KEY,
            "Entre na sua conta para cutucar amigos.",
        )
        val todayStr = todayProvider().toString()
        val res = backend.sendWorkoutNudge(groupId, targetUserId, todayStr)
        if (res is RemoteResult.Success) {
            workoutDao.upsertNudge(
                WorkoutNudgeEntity(
                    senderId = myUid,
                    targetUserId = targetUserId,
                    groupId = groupId,
                    nudgeDate = todayStr,
                    createdAtIso = nowIsoProvider(),
                ),
            )
        }
        return res
    }

    suspend fun ensureCheckinPhotoCached(checkin: WorkoutCheckin): File? {
        val existing = checkin.localPhotoPath?.let { File(it) }
        if (existing != null && existing.exists()) return existing

        val defaultFile = File(photoCacheDir, "${checkin.id}.jpg")
        if (defaultFile.exists()) {
            workoutDao.updateCheckinLocalPhotoPath(checkin.id, defaultFile.absolutePath)
            return defaultFile
        }

        val remotePath = checkin.remotePhotoPath?.takeIf { it.isNotBlank() } ?: return null
        if (!isOnline()) return null

        val shouldDownload = photoDownloadMutex.withLock {
            if (checkin.id in inFlightDownloads) false else {
                inFlightDownloads += checkin.id
                true
            }
        }
        if (!shouldDownload) return null

        return try {
            when (val res = backend.downloadCheckinPhoto(remotePath)) {
                is RemoteResult.Success -> {
                    val saved = savePhotoBytesToDisk(checkin.id, res.data)
                    workoutDao.updateCheckinLocalPhotoPath(checkin.id, saved.absolutePath)
                    _photoVersionFlow.update { it + 1 }
                    saved
                }
                is RemoteResult.Error -> null
            }
        } finally {
            photoDownloadMutex.withLock {
                inFlightDownloads -= checkin.id
            }
        }
    }

    suspend fun flushPendingQueue(): RemoteResult<Unit> = syncMutex.withLock {
        val session = sessionFlow.first()
        if (session == null || session.accessToken.isBlank()) return RemoteResult.Success(Unit)
        if (!isOnline()) {
            return RemoteResult.Error(
                RemoteErrorKind.OFFLINE,
                "Sem internet para sincronizar treinos pendentes.",
            )
        }

        migrateLocalRecordsIfNeeded(session.userId)
        val queue = workoutDao.getSyncQueueItems()
        if (queue.isEmpty()) return RemoteResult.Success(Unit)

        var firstError: RemoteResult.Error? = null
        for (item in queue) {
            val res = processQueueItemLocked(item, session.userId)
            when (res) {
                is RemoteResult.Success -> workoutDao.removeSyncOp(item.opKey)
                is RemoteResult.Error -> {
                    workoutDao.markSyncOpFailed(item.opKey, res.messagePtBr)
                    if (firstError == null) firstError = res
                    if (res.kind == RemoteErrorKind.OFFLINE || res.kind == RemoteErrorKind.INVALID_API_KEY) {
                        break
                    }
                }
            }
        }
        return firstError ?: RemoteResult.Success(Unit)
    }

    suspend fun refreshRemoteSnapshot(): RemoteResult<Unit> {
        val session = sessionFlow.first() ?: return RemoteResult.Success(Unit)
        if (session.accessToken.isBlank()) return RemoteResult.Success(Unit)

        migrateLocalRecordsIfNeeded(session.userId)
        val remote = backend.fetchWorkoutSnapshot()
        if (remote is RemoteResult.Error) return remote

        val snap = (remote as RemoteResult.Success).data
        persistRemoteSnapshot(session.userId, snap)
        rescheduleLocalReminders(session.userId)
        return RemoteResult.Success(Unit)
    }

    private suspend fun processQueueItemLocked(item: WorkoutSyncQueueEntity, userId: String): RemoteResult<Unit> {
        return when (item.opType) {
            OP_UPSERT_SCHEDULE -> {
                val payload = runCatching { json.decodeFromString<ScheduleSyncPayload>(item.payloadJson) }.getOrNull()
                    ?: return RemoteResult.Success(Unit)
                val res = backend.upsertWorkoutSchedule(
                    WorkoutSchedule(
                        userId = userId,
                        plannedWeekdays = payload.weekdays.toSet(),
                        weeklyGoal = payload.weeklyGoal,
                        reminderEnabled = payload.reminderEnabled,
                        reminderTime = payload.reminderTime,
                        shareScheduleWithGroups = payload.shareScheduleWithGroups,
                    ),
                )
                when (res) {
                    is RemoteResult.Success -> RemoteResult.Success(Unit)
                    is RemoteResult.Error -> res
                }
            }

            OP_UPSERT_OVERRIDE -> {
                val st = WorkoutOverrideStatus.fromRaw(item.payloadJson) ?: return RemoteResult.Success(Unit)
                when (val res = backend.upsertScheduleOverride(item.entityId, st)) {
                    is RemoteResult.Success -> RemoteResult.Success(Unit)
                    is RemoteResult.Error -> res
                }
            }

            OP_DELETE_OVERRIDE -> backend.deleteScheduleOverride(item.entityId)

            OP_UPSERT_CHECKIN -> {
                val chk = workoutDao.getCheckinById(item.entityId) ?: return RemoteResult.Success(Unit)
                val groupIds = workoutDao.getGroupIdsForCheckin(chk.id)
                val localFile = chk.localPhotoPath?.let { File(it) }
                if (localFile == null || !localFile.exists()) {
                    val errMsg = "Arquivo local da foto não encontrado para reenvio."
                    workoutDao.updateCheckinSyncState(
                        chk.id,
                        WorkoutSyncStatus.FAILED.rawValue,
                        chk.remotePhotoPath,
                        errMsg,
                        nowIsoProvider(),
                    )
                    return RemoteResult.Error(RemoteErrorKind.INVALID_IMAGE, errMsg)
                }

                val bytes = withContext(ioDispatcher) { localFile.readBytes() }
                val storagePath = "$userId/${chk.id}.jpg"
                val uploadRes = backend.uploadCheckinPhoto(storagePath, bytes)
                if (uploadRes is RemoteResult.Error) {
                    workoutDao.updateCheckinSyncState(
                        chk.id,
                        WorkoutSyncStatus.FAILED.rawValue,
                        storagePath,
                        uploadRes.messagePtBr,
                        nowIsoProvider(),
                    )
                    return uploadRes
                }

                val rpcRes = backend.createWorkoutCheckin(
                    id = chk.id,
                    workoutDate = chk.workoutDate,
                    category = WorkoutCategory.fromRaw(chk.category),
                    durationMin = chk.durationMin,
                    caption = chk.caption,
                    photoPath = storagePath,
                    photoSource = WorkoutPhotoSource.fromRaw(chk.photoSource),
                    exifTakenAtIso = chk.exifTakenAtIso,
                    isRetroactive = chk.isRetroactive == 1,
                    groupIds = groupIds,
                )
                when (rpcRes) {
                    is RemoteResult.Success -> {
                        workoutDao.updateCheckinSyncState(
                            chk.id,
                            WorkoutSyncStatus.SYNCED.rawValue,
                            storagePath,
                            null,
                            nowIsoProvider(),
                        )
                        RemoteResult.Success(Unit)
                    }
                    is RemoteResult.Error -> {
                        workoutDao.updateCheckinSyncState(
                            chk.id,
                            WorkoutSyncStatus.FAILED.rawValue,
                            storagePath,
                            rpcRes.messagePtBr,
                            nowIsoProvider(),
                        )
                        rpcRes
                    }
                }
            }

            OP_UPDATE_CHECKIN_GROUPS -> {
                val groupIds = runCatching { json.decodeFromString<List<String>>(item.payloadJson) }.getOrNull()
                    ?: return RemoteResult.Success(Unit)
                backend.updateWorkoutCheckinGroups(item.entityId, groupIds)
            }

            OP_DELETE_CHECKIN -> {
                val delRes = backend.deleteWorkoutCheckin(item.entityId)
                if (delRes is RemoteResult.Success && item.payloadJson.isNotBlank()) {
                    backend.deleteCheckinPhoto(item.payloadJson)
                }
                delRes
            }

            else -> RemoteResult.Success(Unit)
        }
    }

    private suspend fun migrateLocalRecordsIfNeeded(userId: String) {
        if (userId == LOCAL_USER_ID || userId.isBlank()) return
        val existingRemoteSchedule = workoutDao.getSchedule(userId)
        val localSchedule = workoutDao.getSchedule(LOCAL_USER_ID)
        if (existingRemoteSchedule == null && localSchedule != null) {
            workoutDao.reassignScheduleUser(LOCAL_USER_ID, userId)
        }
        workoutDao.reassignOverridesUser(LOCAL_USER_ID, userId)
        workoutDao.reassignCheckinsUser(LOCAL_USER_ID, userId)
    }

    private suspend fun persistRemoteSnapshot(myUserId: String, snap: WorkoutRemoteSnapshot) {
        val schedules = snap.schedules.map { s ->
            WorkoutScheduleEntity(
                userId = s.userId,
                plannedWeekdaysCsv = s.plannedWeekdays.sorted().joinToString(","),
                weeklyGoal = s.weeklyGoal.coerceIn(1, 7),
                reminderEnabled = if (s.reminderEnabled) 1 else 0,
                reminderTime = s.reminderTime,
                shareScheduleWithGroups = if (s.shareScheduleWithGroups) 1 else 0,
                updatedAtIso = s.updatedAtIso,
            )
        }
        val overrides = snap.overrides.map { o ->
            WorkoutScheduleOverrideEntity(
                userId = o.userId,
                targetDate = o.targetDate,
                status = o.status.rawValue,
                updatedAtIso = o.updatedAtIso,
            )
        }
        val checkins = snap.checkins.map { c ->
            WorkoutCheckinEntity(
                id = c.id,
                userId = c.userId,
                workoutDate = c.workoutDate,
                category = c.category.rawValue,
                durationMin = c.durationMin,
                caption = c.caption,
                localPhotoPath = c.localPhotoPath,
                remotePhotoPath = c.remotePhotoPath,
                photoSource = c.photoSource.rawValue,
                exifTakenAtIso = c.exifTakenAtIso,
                isRetroactive = if (c.isRetroactive) 1 else 0,
                syncStatus = WorkoutSyncStatus.SYNCED.rawValue,
                lastSyncError = null,
                createdAtIso = c.createdAtIso,
                updatedAtIso = c.updatedAtIso,
            )
        }
        val checkinGroups = snap.checkinGroups.map { g ->
            WorkoutCheckinGroupEntity(
                checkinId = g.checkinId,
                groupId = g.groupId,
                createdAtIso = g.createdAtIso,
            )
        }
        val challenges = snap.challenges.map { ch ->
            GroupChallengeEntity(
                id = ch.id,
                groupId = ch.groupId,
                createdBy = ch.createdBy,
                title = ch.title,
                targetCount = ch.targetCount,
                countMode = ch.countMode.rawValue,
                startDate = ch.startDate,
                endDate = ch.endDate,
                status = ch.status,
                createdAtIso = ch.createdAtIso,
            )
        }
        val meetups = snap.meetups.map { m ->
            WorkoutMeetupEntity(
                id = m.id,
                groupId = m.groupId,
                creatorId = m.creatorId,
                title = m.title,
                scheduledDate = m.scheduledDate,
                scheduledTime = m.scheduledTime,
                locationNote = m.locationNote,
                createdAtIso = m.createdAtIso,
            )
        }
        val rsvps = snap.meetupRsvps.map { r ->
            WorkoutMeetupRsvpEntity(
                meetupId = r.meetupId,
                userId = r.userId,
                status = r.status.rawValue,
                respondedAtIso = r.respondedAtIso,
            )
        }
        val nudges = snap.nudges.map { n ->
            WorkoutNudgeEntity(
                senderId = n.senderId,
                targetUserId = n.targetUserId,
                groupId = n.groupId,
                nudgeDate = n.nudgeDate,
                createdAtIso = n.createdAtIso,
            )
        }

        workoutDao.replaceRemoteSnapshot(
            myUserId = myUserId,
            schedules = schedules,
            overrides = overrides,
            checkins = checkins,
            checkinGroups = checkinGroups,
            challenges = challenges,
            meetups = meetups,
            meetupRsvps = rsvps,
            nudges = nudges,
        )
    }

    private suspend fun enqueueOp(
        opKey: String,
        opType: String,
        entityId: String,
        payloadJson: String,
    ) {
        workoutDao.enqueueSyncOp(
            WorkoutSyncQueueEntity(
                opKey = opKey,
                opType = opType,
                entityId = entityId,
                payloadJson = payloadJson,
                queuedAtEpochMs = System.currentTimeMillis(),
                attemptCount = 0,
                lastError = null,
            ),
        )
    }

    private suspend fun savePhotoBytesToDisk(checkinId: String, bytes: ByteArray): File = withContext(ioDispatcher) {
        if (!photoCacheDir.exists()) photoCacheDir.mkdirs()
        val file = File(photoCacheDir, "$checkinId.jpg")
        file.writeBytes(bytes)
        file
    }

    private suspend fun rescheduleLocalReminders(activeUid: String) {
        val scheduler = reminderScheduler ?: return
        val schedule = workoutDao.getSchedule(activeUid)?.toDomain()
            ?: workoutDao.getSchedule(LOCAL_USER_ID)?.toDomain()
            ?: return
        val overrides = workoutDao.observeOverrides(schedule.userId)
            .first()
            .mapNotNull { row -> WorkoutOverrideStatus.fromRaw(row.status)?.let { row.targetDate to it } }
            .toMap()
        val todayStr = todayProvider().toString()
        val todayDone = workoutDao.getCheckinsForUserOnDate(schedule.userId, todayStr).isNotEmpty()
        scheduler.updateSchedule(schedule, overrides, todayDone)
    }

    private fun isRetryableSyncError(kind: RemoteErrorKind): Boolean = when (kind) {
        RemoteErrorKind.OFFLINE,
        RemoteErrorKind.NETWORK_ERROR,
        RemoteErrorKind.TIMEOUT,
        RemoteErrorKind.RATE_LIMITED,
        -> true
        else -> false
    }

    private fun WorkoutScheduleEntity.toDomain() = WorkoutSchedule(
        userId = userId,
        plannedWeekdays = plannedWeekdaysCsv
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet(),
        weeklyGoal = weeklyGoal.coerceIn(1, 7),
        reminderEnabled = reminderEnabled == 1,
        reminderTime = reminderTime,
        shareScheduleWithGroups = shareScheduleWithGroups == 1,
        updatedAtIso = updatedAtIso,
    )

    private fun WorkoutCheckinEntity.toDomain(groupIds: List<String>) = WorkoutCheckin(
        id = id,
        userId = userId,
        workoutDate = workoutDate,
        category = WorkoutCategory.fromRaw(category),
        durationMin = durationMin,
        caption = caption,
        localPhotoPath = localPhotoPath,
        remotePhotoPath = remotePhotoPath,
        photoSource = WorkoutPhotoSource.fromRaw(photoSource),
        exifTakenAtIso = exifTakenAtIso,
        isRetroactive = isRetroactive == 1,
        syncStatus = WorkoutSyncStatus.fromRaw(syncStatus),
        lastSyncError = lastSyncError,
        createdAtIso = createdAtIso,
        updatedAtIso = updatedAtIso,
        groupIds = groupIds,
    )

    @Serializable
    private data class ScheduleSyncPayload(
        val weekdays: List<Int>,
        val weeklyGoal: Int,
        val reminderEnabled: Boolean,
        val reminderTime: String,
        val shareScheduleWithGroups: Boolean,
    )

    private data class PersonalCoreBundle(
        val session: StoredSupabaseSession?,
        val schedules: List<WorkoutScheduleEntity>,
        val overrides: List<WorkoutScheduleOverrideEntity>,
        val checkins: List<WorkoutCheckinEntity>,
        val checkinGroups: List<WorkoutCheckinGroupEntity>,
    )

    private data class GroupBaseBundle(
        val session: StoredSupabaseSession?,
        val members: List<com.abacatudo.receitas.data.local.entity.GroupMemberCacheEntity>,
        val profiles: List<com.abacatudo.receitas.data.local.entity.SocialProfileCacheEntity>,
        val checkins: List<WorkoutCheckinEntity>,
        val checkinGroups: List<WorkoutCheckinGroupEntity>,
    )

    private data class GroupActivitiesBundle(
        val challenges: List<GroupChallengeEntity>,
        val meetups: List<WorkoutMeetupEntity>,
        val rsvps: List<WorkoutMeetupRsvpEntity>,
        val nudges: List<WorkoutNudgeEntity>,
    )

    companion object {
        const val LOCAL_USER_ID = "local"
        private const val OP_UPSERT_SCHEDULE = "UPSERT_SCHEDULE"
        private const val OP_UPSERT_OVERRIDE = "UPSERT_OVERRIDE"
        private const val OP_DELETE_OVERRIDE = "DELETE_OVERRIDE"
        private const val OP_UPSERT_CHECKIN = "UPSERT_CHECKIN"
        private const val OP_UPDATE_CHECKIN_GROUPS = "UPDATE_CHECKIN_GROUPS"
        private const val OP_DELETE_CHECKIN = "DELETE_CHECKIN"
    }
}
