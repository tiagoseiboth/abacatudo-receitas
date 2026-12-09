package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.MeetupRsvpStatus
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutSchedule

/** Vínculo remoto entre um check-in de treino e um grupo privado. */
data class WorkoutCheckinGroupRemoteDto(
    val checkinId: String,
    val groupId: String,
    val createdAtIso: String,
)

/** Override remoto de uma data específica na agenda de treino. */
data class WorkoutScheduleOverrideRemoteDto(
    val userId: String,
    val targetDate: String,
    val status: WorkoutOverrideStatus,
    val updatedAtIso: String,
)

/** Convite "Chamar GymBro" remoto. */
data class WorkoutMeetupRemoteDto(
    val id: String,
    val groupId: String,
    val creatorId: String,
    val title: String,
    val scheduledDate: String,
    val scheduledTime: String,
    val locationNote: String,
    val createdAtIso: String,
)

/** Resposta de participação em um treino junto. */
data class WorkoutMeetupRsvpRemoteDto(
    val meetupId: String,
    val userId: String,
    val status: MeetupRsvpStatus,
    val respondedAtIso: String,
)

/** Registro de cutucada enviado/recebido em um grupo. */
data class WorkoutNudgeRemoteDto(
    val senderId: String,
    val targetUserId: String,
    val groupId: String,
    val nudgeDate: String,
    val createdAtIso: String,
)

/** Snapshot consolidado do módulo de Treino & Desafios GymBro no Supabase. */
data class WorkoutRemoteSnapshot(
    val schedules: List<WorkoutSchedule>,
    val overrides: List<WorkoutScheduleOverrideRemoteDto>,
    val checkins: List<WorkoutCheckin>,
    val checkinGroups: List<WorkoutCheckinGroupRemoteDto>,
    val challenges: List<GroupChallenge>,
    val meetups: List<WorkoutMeetupRemoteDto>,
    val meetupRsvps: List<WorkoutMeetupRsvpRemoteDto>,
    val nudges: List<WorkoutNudgeRemoteDto>,
)

/** Contrato de acesso remoto para agenda de treinos, check-ins por foto, desafios, GymBro e cutucadas. */
interface WorkoutBackendClient {
    suspend fun fetchWorkoutSnapshot(): RemoteResult<WorkoutRemoteSnapshot>

    suspend fun upsertWorkoutSchedule(schedule: WorkoutSchedule): RemoteResult<WorkoutSchedule>

    suspend fun upsertScheduleOverride(
        targetDate: String,
        status: WorkoutOverrideStatus,
    ): RemoteResult<WorkoutScheduleOverrideRemoteDto>

    suspend fun deleteScheduleOverride(targetDate: String): RemoteResult<Unit>

    suspend fun uploadCheckinPhoto(
        storagePath: String,
        jpegBytes: ByteArray,
    ): RemoteResult<String>

    suspend fun downloadCheckinPhoto(storagePath: String): RemoteResult<ByteArray>

    suspend fun deleteCheckinPhoto(storagePath: String): RemoteResult<Unit>

    suspend fun createWorkoutCheckin(
        id: String,
        workoutDate: String,
        category: WorkoutCategory,
        durationMin: Int?,
        caption: String,
        photoPath: String,
        photoSource: WorkoutPhotoSource,
        exifTakenAtIso: String?,
        isRetroactive: Boolean,
        groupIds: List<String>,
    ): RemoteResult<WorkoutCheckin>

    suspend fun updateWorkoutCheckinGroups(
        checkinId: String,
        groupIds: List<String>,
    ): RemoteResult<Unit>

    suspend fun deleteWorkoutCheckin(checkinId: String): RemoteResult<Unit>

    suspend fun createGroupChallenge(
        groupId: String,
        title: String,
        targetCount: Int,
        countMode: ChallengeCountMode,
        startDate: String,
        endDate: String,
    ): RemoteResult<GroupChallenge>

    suspend fun deleteGroupChallenge(challengeId: String): RemoteResult<Unit>

    suspend fun createWorkoutMeetup(
        groupId: String,
        title: String,
        scheduledDate: String,
        scheduledTime: String,
        locationNote: String,
        inviteeIds: List<String>,
    ): RemoteResult<WorkoutMeetupRemoteDto>

    suspend fun respondWorkoutMeetup(
        meetupId: String,
        status: MeetupRsvpStatus,
    ): RemoteResult<Unit>

    suspend fun deleteWorkoutMeetup(meetupId: String): RemoteResult<Unit>

    suspend fun sendWorkoutNudge(
        groupId: String,
        targetUserId: String,
        nudgeDate: String,
    ): RemoteResult<Unit>
}
