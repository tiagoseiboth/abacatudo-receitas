package com.abacatudo.receitas.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.abacatudo.receitas.data.local.entity.GroupChallengeEntity
import com.abacatudo.receitas.data.local.entity.WorkoutCheckinEntity
import com.abacatudo.receitas.data.local.entity.WorkoutCheckinGroupEntity
import com.abacatudo.receitas.data.local.entity.WorkoutMeetupEntity
import com.abacatudo.receitas.data.local.entity.WorkoutMeetupRsvpEntity
import com.abacatudo.receitas.data.local.entity.WorkoutNudgeEntity
import com.abacatudo.receitas.data.local.entity.WorkoutScheduleEntity
import com.abacatudo.receitas.data.local.entity.WorkoutScheduleOverrideEntity
import com.abacatudo.receitas.data.local.entity.WorkoutSyncQueueEntity
import kotlinx.coroutines.flow.Flow

/** DAO offline-first da Agenda de Treinos, Check-ins por Foto, Desafios e GymBro. */
@Dao
interface WorkoutDao {

    @Query("SELECT * FROM workout_schedules WHERE userId = :userId LIMIT 1")
    fun observeSchedule(userId: String): Flow<WorkoutScheduleEntity?>

    @Query("SELECT * FROM workout_schedules")
    fun observeAllSchedules(): Flow<List<WorkoutScheduleEntity>>

    @Query("SELECT * FROM workout_schedules WHERE userId = :userId LIMIT 1")
    suspend fun getSchedule(userId: String): WorkoutScheduleEntity?

    @Query("SELECT * FROM workout_schedule_overrides WHERE userId = :userId ORDER BY targetDate DESC")
    fun observeOverrides(userId: String): Flow<List<WorkoutScheduleOverrideEntity>>

    @Query("SELECT * FROM workout_schedule_overrides")
    fun observeAllOverrides(): Flow<List<WorkoutScheduleOverrideEntity>>

    @Query("SELECT * FROM workout_schedule_overrides WHERE userId = :userId AND targetDate = :targetDate LIMIT 1")
    suspend fun getOverride(userId: String, targetDate: String): WorkoutScheduleOverrideEntity?

    @Query("SELECT * FROM workout_checkins WHERE userId = :userId ORDER BY workoutDate DESC, createdAtIso DESC")
    fun observeCheckinsForUser(userId: String): Flow<List<WorkoutCheckinEntity>>

    @Query("SELECT * FROM workout_checkins WHERE userId = :userId AND workoutDate BETWEEN :startDate AND :endDate ORDER BY workoutDate DESC")
    fun observeCheckinsForUserInRange(
        userId: String,
        startDate: String,
        endDate: String,
    ): Flow<List<WorkoutCheckinEntity>>

    @Query("SELECT * FROM workout_checkins WHERE userId = :userId AND workoutDate = :date")
    suspend fun getCheckinsForUserOnDate(userId: String, date: String): List<WorkoutCheckinEntity>

    @Query("SELECT * FROM workout_checkins ORDER BY workoutDate DESC, createdAtIso DESC")
    fun observeAllCheckins(): Flow<List<WorkoutCheckinEntity>>

    @Query("SELECT * FROM workout_checkins WHERE id = :checkinId LIMIT 1")
    suspend fun getCheckinById(checkinId: String): WorkoutCheckinEntity?

    @Query("SELECT * FROM workout_checkin_groups")
    fun observeAllCheckinGroups(): Flow<List<WorkoutCheckinGroupEntity>>

    @Query("SELECT groupId FROM workout_checkin_groups WHERE checkinId = :checkinId")
    suspend fun getGroupIdsForCheckin(checkinId: String): List<String>

    @Query("SELECT * FROM group_challenges WHERE groupId = :groupId ORDER BY createdAtIso DESC")
    fun observeChallengesForGroup(groupId: String): Flow<List<GroupChallengeEntity>>

    @Query("SELECT * FROM workout_meetups WHERE groupId = :groupId ORDER BY scheduledDate ASC, scheduledTime ASC")
    fun observeMeetupsForGroup(groupId: String): Flow<List<WorkoutMeetupEntity>>

    @Query("SELECT * FROM workout_meetup_rsvps")
    fun observeAllMeetupRsvps(): Flow<List<WorkoutMeetupRsvpEntity>>

    @Query("SELECT * FROM workout_nudges WHERE groupId = :groupId AND nudgeDate = :nudgeDate")
    fun observeNudgesForGroupDate(groupId: String, nudgeDate: String): Flow<List<WorkoutNudgeEntity>>

    @Query("SELECT * FROM workout_nudges WHERE groupId = :groupId")
    fun observeNudgesForGroup(groupId: String): Flow<List<WorkoutNudgeEntity>>

    @Query("SELECT * FROM workout_sync_queue ORDER BY queuedAtEpochMs ASC")
    fun observeSyncQueue(): Flow<List<WorkoutSyncQueueEntity>>

    @Query("SELECT * FROM workout_sync_queue ORDER BY queuedAtEpochMs ASC")
    suspend fun getSyncQueueItems(): List<WorkoutSyncQueueEntity>

    @Query("SELECT COUNT(*) FROM workout_sync_queue")
    fun observePendingQueueCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSchedule(schedule: WorkoutScheduleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(item: WorkoutScheduleOverrideEntity)

    @Query("DELETE FROM workout_schedule_overrides WHERE userId = :userId AND targetDate = :targetDate")
    suspend fun deleteOverride(userId: String, targetDate: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckin(checkin: WorkoutCheckinEntity)

    @Query("UPDATE workout_checkins SET userId = :newUserId WHERE userId = :oldUserId")
    suspend fun reassignCheckinsUser(oldUserId: String, newUserId: String)

    @Query("UPDATE workout_schedules SET userId = :newUserId WHERE userId = :oldUserId")
    suspend fun reassignScheduleUser(oldUserId: String, newUserId: String)

    @Query("UPDATE workout_schedule_overrides SET userId = :newUserId WHERE userId = :oldUserId")
    suspend fun reassignOverridesUser(oldUserId: String, newUserId: String)

    @Query("UPDATE workout_checkins SET syncStatus = :syncStatus, remotePhotoPath = :remotePhotoPath, lastSyncError = :lastError, updatedAtIso = :updatedAtIso WHERE id = :checkinId")
    suspend fun updateCheckinSyncState(
        checkinId: String,
        syncStatus: String,
        remotePhotoPath: String?,
        lastError: String?,
        updatedAtIso: String,
    )

    @Query("UPDATE workout_checkins SET localPhotoPath = :localPhotoPath WHERE id = :checkinId")
    suspend fun updateCheckinLocalPhotoPath(checkinId: String, localPhotoPath: String)

    @Query("DELETE FROM workout_checkins WHERE id = :checkinId")
    suspend fun deleteCheckinById(checkinId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckinGroups(items: List<WorkoutCheckinGroupEntity>)

    @Query("DELETE FROM workout_checkin_groups WHERE checkinId = :checkinId")
    suspend fun deleteCheckinGroupsForCheckin(checkinId: String)

    @Query("DELETE FROM workout_checkin_groups WHERE groupId = :groupId AND checkinId IN (SELECT id FROM workout_checkins WHERE userId = :userId)")
    suspend fun unlinkUserCheckinsFromGroup(userId: String, groupId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChallenge(item: GroupChallengeEntity)

    @Query("DELETE FROM group_challenges WHERE id = :challengeId")
    suspend fun deleteChallenge(challengeId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeetup(item: WorkoutMeetupEntity)

    @Query("DELETE FROM workout_meetups WHERE id = :meetupId")
    suspend fun deleteMeetup(meetupId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeetupRsvp(item: WorkoutMeetupRsvpEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNudge(item: WorkoutNudgeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueSyncOp(item: WorkoutSyncQueueEntity)

    @Query("DELETE FROM workout_sync_queue WHERE opKey = :opKey")
    suspend fun removeSyncOp(opKey: String)

    @Query("DELETE FROM workout_sync_queue WHERE entityId = :entityId")
    suspend fun removeSyncOpsForEntity(entityId: String)

    @Query("UPDATE workout_sync_queue SET attemptCount = attemptCount + 1, lastError = :error WHERE opKey = :opKey")
    suspend fun markSyncOpFailed(opKey: String, error: String)

    @Query("SELECT id, localPhotoPath FROM workout_checkins WHERE localPhotoPath IS NOT NULL")
    suspend fun getLocalPhotoPathMapRaw(): List<LocalPhotoPathPair>

    @Query("SELECT id FROM workout_checkins")
    suspend fun getAllCheckinIds(): List<String>

    @Query("DELETE FROM workout_schedules")
    suspend fun clearAllSchedules()

    @Query("DELETE FROM workout_schedule_overrides")
    suspend fun clearAllOverrides()

    @Query("DELETE FROM workout_checkins WHERE syncStatus = 'SYNCED'")
    suspend fun clearSyncedCheckins()

    @Query("DELETE FROM workout_checkin_groups WHERE checkinId IN (SELECT id FROM workout_checkins WHERE syncStatus = 'SYNCED')")
    suspend fun clearSyncedCheckinGroups()

    @Query("DELETE FROM group_challenges")
    suspend fun clearAllChallenges()

    @Query("DELETE FROM workout_meetups")
    suspend fun clearAllMeetups()

    @Query("DELETE FROM workout_meetup_rsvps")
    suspend fun clearAllMeetupRsvps()

    @Query("DELETE FROM workout_nudges")
    suspend fun clearAllNudges()

    @Query("DELETE FROM workout_sync_queue")
    suspend fun clearSyncQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedules(items: List<WorkoutScheduleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverrides(items: List<WorkoutScheduleOverrideEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCheckinsIgnore(items: List<WorkoutCheckinEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChallenges(items: List<GroupChallengeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeetups(items: List<WorkoutMeetupEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeetupRsvps(items: List<WorkoutMeetupRsvpEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNudges(items: List<WorkoutNudgeEntity>)

    @Transaction
    suspend fun replaceCheckinGroups(checkinId: String, groupIds: List<String>, createdAtIso: String) {
        deleteCheckinGroupsForCheckin(checkinId)
        if (groupIds.isNotEmpty()) {
            upsertCheckinGroups(
                groupIds.distinct().map { gid ->
                    WorkoutCheckinGroupEntity(
                        checkinId = checkinId,
                        groupId = gid,
                        createdAtIso = createdAtIso,
                    )
                },
            )
        }
    }

    /**
     * Substitui o snapshot remoto preservando check-ins locais/pendentes (`LOCAL_ONLY`, `PENDING`)
     * e preservando o caminho `localPhotoPath` já cacheado no disco.
     */
    @Transaction
    suspend fun replaceRemoteSnapshot(
        myUserId: String,
        schedules: List<WorkoutScheduleEntity>,
        overrides: List<WorkoutScheduleOverrideEntity>,
        checkins: List<WorkoutCheckinEntity>,
        checkinGroups: List<WorkoutCheckinGroupEntity>,
        challenges: List<GroupChallengeEntity>,
        meetups: List<WorkoutMeetupEntity>,
        meetupRsvps: List<WorkoutMeetupRsvpEntity>,
        nudges: List<WorkoutNudgeEntity>,
    ) {
        val cachedPhotoById = getLocalPhotoPathMapRaw()
            .mapNotNull { row -> row.localPhotoPath?.let { path -> row.id to path } }
            .toMap()
        val localMySchedule = getSchedule(myUserId) ?: getSchedule("local")

        clearAllSchedules()
        clearAllOverrides()
        clearSyncedCheckinGroups()
        clearSyncedCheckins()
        clearAllChallenges()
        clearAllMeetups()
        clearAllMeetupRsvps()
        clearAllNudges()

        if (schedules.isNotEmpty()) insertSchedules(schedules)
        if (schedules.none { it.userId == myUserId } && localMySchedule != null) {
            upsertSchedule(localMySchedule.copy(userId = myUserId))
        }
        if (overrides.isNotEmpty()) insertOverrides(overrides)

        val hydratedCheckins = checkins.map { remote ->
            val cachedLocal = cachedPhotoById[remote.id]
            if (cachedLocal != null) remote.copy(localPhotoPath = cachedLocal) else remote
        }
        // `IGNORE` garante que se o check-in ainda estiver `PENDING`/`LOCAL_ONLY` localmente, o rascunho local não seja sobrescrito.
        if (hydratedCheckins.isNotEmpty()) {
            insertCheckinsIgnore(hydratedCheckins)
        }

        // Vincula grupos apenas para check-ins que existem após a mesclagem
        if (checkinGroups.isNotEmpty()) {
            val existingIds = getAllCheckinIds().toSet()
            upsertCheckinGroups(checkinGroups.filter { it.checkinId in existingIds })
        }

        if (challenges.isNotEmpty()) insertChallenges(challenges)
        if (meetups.isNotEmpty()) insertMeetups(meetups)
        if (meetupRsvps.isNotEmpty()) insertMeetupRsvps(meetupRsvps)
        if (nudges.isNotEmpty()) insertNudges(nudges)
    }

    @Transaction
    suspend fun clearRemoteSocialWorkoutDataKeepLocal(localUserId: String) {
        clearSyncQueue()
        clearAllChallenges()
        clearAllMeetups()
        clearAllMeetupRsvps()
        clearAllNudges()
        clearSyncedCheckinGroups()
        clearSyncedCheckins()
        reassignCheckinsUser(oldUserId = localUserId, newUserId = localUserId)
    }
}

/** Projeção leve para preservar o caminho de foto já cacheado em disco. */
data class LocalPhotoPathPair(
    val id: String,
    val localPhotoPath: String?,
)
