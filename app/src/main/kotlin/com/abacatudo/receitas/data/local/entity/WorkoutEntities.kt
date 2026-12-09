package com.abacatudo.receitas.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Agenda semanal de treinos do usuário (pessoal ou compartilhada com grupos). */
@Entity(tableName = "workout_schedules")
data class WorkoutScheduleEntity(
    @PrimaryKey val userId: String,
    val plannedWeekdaysCsv: String,
    val weeklyGoal: Int,
    val reminderEnabled: Int,
    val reminderTime: String,
    val shareScheduleWithGroups: Int,
    val updatedAtIso: String,
)

/** Exceção por data específica na agenda (planejado extra, descanso ou pulado). */
@Entity(
    tableName = "workout_schedule_overrides",
    primaryKeys = ["userId", "targetDate"],
    indices = [Index(value = ["targetDate"])],
)
data class WorkoutScheduleOverrideEntity(
    val userId: String,
    val targetDate: String,
    val status: String,
    val updatedAtIso: String,
)

/** Check-in de treino confirmado por foto (pessoal e/ou publicado em grupos). */
@Entity(
    tableName = "workout_checkins",
    indices = [
        Index(value = ["userId"]),
        Index(value = ["workoutDate"]),
    ],
)
data class WorkoutCheckinEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val workoutDate: String,
    val category: String,
    val durationMin: Int?,
    val caption: String,
    val localPhotoPath: String?,
    val remotePhotoPath: String?,
    val photoSource: String,
    val exifTakenAtIso: String?,
    val isRetroactive: Int,
    val syncStatus: String,
    val lastSyncError: String?,
    val createdAtIso: String,
    val updatedAtIso: String,
)

/** Associação N:N entre um check-in por foto e os grupos privados selecionados. */
@Entity(
    tableName = "workout_checkin_groups",
    primaryKeys = ["checkinId", "groupId"],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutCheckinEntity::class,
            parentColumns = ["id"],
            childColumns = ["checkinId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["checkinId"]),
        Index(value = ["groupId"]),
    ],
)
data class WorkoutCheckinGroupEntity(
    val checkinId: String,
    val groupId: String,
    val createdAtIso: String,
)

/** Desafio com meta numérica e prazo dentro de um grupo privado. */
@Entity(
    tableName = "group_challenges",
    indices = [Index(value = ["groupId"])],
)
data class GroupChallengeEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val createdBy: String,
    val title: String,
    val targetCount: Int,
    val countMode: String,
    val startDate: String,
    val endDate: String,
    val status: String,
    val createdAtIso: String,
)

/** Convite "Chamar GymBro" agendado dentro de um grupo privado. */
@Entity(
    tableName = "workout_meetups",
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["scheduledDate"]),
    ],
)
data class WorkoutMeetupEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val creatorId: String,
    val title: String,
    val scheduledDate: String,
    val scheduledTime: String,
    val locationNote: String,
    val createdAtIso: String,
)

/** Resposta (RSVP) de cada convidado para um treino junto. */
@Entity(
    tableName = "workout_meetup_rsvps",
    primaryKeys = ["meetupId", "userId"],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutMeetupEntity::class,
            parentColumns = ["id"],
            childColumns = ["meetupId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["meetupId"]),
        Index(value = ["userId"]),
    ],
)
data class WorkoutMeetupRsvpEntity(
    val meetupId: String,
    val userId: String,
    val status: String,
    val respondedAtIso: String,
)

/** Registro diário de cutucadas para controle anti-spam na UI. */
@Entity(
    tableName = "workout_nudges",
    primaryKeys = ["senderId", "targetUserId", "groupId", "nudgeDate"],
    indices = [Index(value = ["groupId"])],
)
data class WorkoutNudgeEntity(
    val senderId: String,
    val targetUserId: String,
    val groupId: String,
    val nudgeDate: String,
    val createdAtIso: String,
)

/** Fila persistente offline-first para envio idempotente de treinos e fotos ao Supabase. */
@Entity(
    tableName = "workout_sync_queue",
    indices = [Index(value = ["queuedAtEpochMs"])],
)
data class WorkoutSyncQueueEntity(
    @PrimaryKey val opKey: String,
    val opType: String,
    val entityId: String,
    val payloadJson: String,
    val queuedAtEpochMs: Long,
    val attemptCount: Int,
    val lastError: String?,
)
