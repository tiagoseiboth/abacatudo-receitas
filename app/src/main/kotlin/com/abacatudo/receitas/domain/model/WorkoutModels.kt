package com.abacatudo.receitas.domain.model

import java.time.DayOfWeek
import java.time.LocalDate

/** Modalidades de treino registradas na Agenda e nos Grupos. */
enum class WorkoutCategory(val rawValue: String, val labelPtBr: String) {
    STRENGTH("strength", "Musculação"),
    CARDIO("cardio", "Cardio"),
    RUNNING("running", "Corrida"),
    SPORT("sport", "Esporte"),
    MOBILITY("mobility", "Mobilidade"),
    OTHER("other", "Outro");

    companion object {
        fun fromRaw(raw: String?): WorkoutCategory =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: STRENGTH
    }
}

/** Origem da foto escolhida para confirmar o check-in. */
enum class WorkoutPhotoSource(val rawValue: String, val labelPtBr: String) {
    CAMERA("camera", "Câmera"),
    GALLERY("gallery", "Galeria");

    companion object {
        fun fromRaw(raw: String?): WorkoutPhotoSource =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: CAMERA
    }
}

/** Marcação manual para uma data específica da agenda. */
enum class WorkoutOverrideStatus(val rawValue: String, val labelPtBr: String) {
    PLANNED("planned", "Agendado"),
    REST("rest", "Descanso"),
    SKIPPED("skipped", "Pulado");

    companion object {
        fun fromRaw(raw: String?): WorkoutOverrideStatus? =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) }
    }
}

/** Estado visual de um dia no calendário mensal da Agenda de Treinos. */
enum class WorkoutCalendarDayState(val labelPtBr: String) {
    COMPLETED("Confirmado"),
    PLANNED("Agendado"),
    REST("Descanso"),
    MISSED("Não confirmado"),
    SKIPPED("Pulado"),
    FREE("Livre"),
}

/** Regra de contagem de progresso em desafios de grupo. */
enum class ChallengeCountMode(val rawValue: String, val labelPtBr: String) {
    UNIQUE_DAYS("unique_days", "Dias únicos"),
    TOTAL_CHECKINS("total_checkins", "Total de check-ins");

    companion object {
        fun fromRaw(raw: String?): ChallengeCountMode =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: UNIQUE_DAYS
    }
}

/** Estado de presença de um amigo convidado em "Chamar GymBro". */
enum class MeetupRsvpStatus(val rawValue: String, val labelPtBr: String) {
    PENDING("pending", "Pendente"),
    GOING("going", "Vou"),
    DECLINED("declined", "Não posso");

    companion object {
        fun fromRaw(raw: String?): MeetupRsvpStatus =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: PENDING
    }
}

/** Estado de sincronização offline-first de um check-in por foto. */
enum class WorkoutSyncStatus(val rawValue: String, val labelPtBr: String) {
    LOCAL_ONLY("LOCAL_ONLY", "Somente local"),
    PENDING("PENDING", "Aguardando envio"),
    SYNCED("SYNCED", "Sincronizado"),
    FAILED("FAILED", "Erro ao enviar");

    companion object {
        fun fromRaw(raw: String?): WorkoutSyncStatus =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: LOCAL_ONLY
    }
}

/** Selos transparentes exibidos em cada check-in por foto no feed e na agenda. */
enum class WorkoutBadge(val labelPtBr: String) {
    LIVE("Ao vivo"),
    GALLERY("Galeria"),
    RETROACTIVE("Retroativo"),
    EXIF_OTHER_DAY("Foto de outra data"),
}

/** Critérios de ranking de constância em treinos dentro dos grupos privados. */
enum class WorkoutRankingCriterion(val labelPtBr: String) {
    TRAINED_DAYS("Dias treinados"),
    LONGEST_STREAK("Maior streak"),
    SCHEDULE_ADHERENCE("% da agenda"),
    TOTAL_CHECKINS("Check-ins"),
}

/** Calcula deterministicamente os selos transparentes de um check-in de treino. */
fun resolveWorkoutBadges(
    photoSource: WorkoutPhotoSource,
    workoutDate: String,
    recordedDate: String,
    exifTakenAtIso: String?,
): List<WorkoutBadge> {
    val badges = mutableListOf<WorkoutBadge>()
    if (photoSource == WorkoutPhotoSource.CAMERA && workoutDate == recordedDate) {
        badges += WorkoutBadge.LIVE
    }
    if (photoSource == WorkoutPhotoSource.GALLERY) {
        badges += WorkoutBadge.GALLERY
        val exifDate = exifTakenAtIso?.trim()?.takeIf { it.length >= 10 }?.substring(0, 10)
        if (exifDate != null && exifDate != workoutDate) {
            badges += WorkoutBadge.EXIF_OTHER_DAY
        }
    }
    if (workoutDate < recordedDate) {
        badges += WorkoutBadge.RETROACTIVE
    }
    return badges
}

/** Configuração da agenda semanal do usuário (dias ISO 1=Seg .. 7=Dom). */
data class WorkoutSchedule(
    val userId: String,
    val plannedWeekdays: Set<Int> = setOf(1, 3, 5),
    val weeklyGoal: Int = 3,
    val reminderEnabled: Boolean = false,
    val reminderTime: String = "18:00",
    val shareScheduleWithGroups: Boolean = true,
    val updatedAtIso: String = "",
) {
    fun isWeekdayPlanned(date: LocalDate): Boolean {
        val isoDow = date.dayOfWeek.value // 1 (Seg) .. 7 (Dom)
        return isoDow in plannedWeekdays
    }
}

/** Check-in de treino confirmado por foto. */
data class WorkoutCheckin(
    val id: String,
    val userId: String,
    val workoutDate: String,
    val category: WorkoutCategory,
    val durationMin: Int? = null,
    val caption: String = "",
    val localPhotoPath: String? = null,
    val remotePhotoPath: String? = null,
    val photoSource: WorkoutPhotoSource = WorkoutPhotoSource.CAMERA,
    val exifTakenAtIso: String? = null,
    val isRetroactive: Boolean = false,
    val syncStatus: WorkoutSyncStatus = WorkoutSyncStatus.LOCAL_ONLY,
    val lastSyncError: String? = null,
    val createdAtIso: String = "",
    val updatedAtIso: String = "",
    val groupIds: List<String> = emptyList(),
) {
    val recordedDate: String
        get() = createdAtIso.takeIf { it.length >= 10 }?.substring(0, 10) ?: workoutDate

    val badges: List<WorkoutBadge>
        get() {
            val base = resolveWorkoutBadges(photoSource, workoutDate, recordedDate, exifTakenAtIso).toMutableList()
            if (isRetroactive && WorkoutBadge.RETROACTIVE !in base) {
                base += WorkoutBadge.RETROACTIVE
            }
            return base
        }
}

/** Item enriquecido do feed de check-ins de um grupo privado. */
data class GroupWorkoutFeedItem(
    val checkin: WorkoutCheckin,
    val author: SocialProfile,
)

/** Desafio ativo ou encerrado de um grupo privado. */
data class GroupChallenge(
    val id: String,
    val groupId: String,
    val createdBy: String,
    val title: String,
    val targetCount: Int,
    val countMode: ChallengeCountMode = ChallengeCountMode.UNIQUE_DAYS,
    val startDate: String,
    val endDate: String,
    val status: String = "active",
    val createdAtIso: String = "",
)

/** Progresso individual de um participante em um desafio do grupo. */
data class ChallengeParticipantProgress(
    val member: GroupMemberItem,
    val currentCount: Int,
    val targetCount: Int,
    val percent: Double,
    val completed: Boolean,
)

/** Evento agendado via "Chamar GymBro" dentro de um grupo. */
data class WorkoutMeetup(
    val id: String,
    val groupId: String,
    val creatorId: String,
    val creatorName: String,
    val title: String,
    val scheduledDate: String,
    val scheduledTime: String,
    val locationNote: String = "",
    val createdAtIso: String = "",
    val rsvps: List<WorkoutMeetupRsvp> = emptyList(),
    val myRsvpStatus: MeetupRsvpStatus? = null,
)

/** Resposta individual a um convite de treino junto. */
data class WorkoutMeetupRsvp(
    val meetupId: String,
    val userId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val status: MeetupRsvpStatus,
    val respondedAtIso: String = "",
)

/** Amigo elegível para receber cobrança amigável ("Cutucar") hoje no grupo. */
data class NudgeCandidate(
    val member: GroupMemberItem,
    val alreadyNudgedToday: Boolean,
)

/** Linha do ranking de constância de treino dentro de um grupo privado. */
data class WorkoutMemberRankingRow(
    val rank: Int?,
    val member: GroupMemberItem,
    val trainedDays: Int,
    val totalCheckins: Int,
    val longestStreak: Int,
    val scheduleAdherencePercent: Double?,
    val hasRealData: Boolean,
)

/** Resumo do dia de treino exibido no card da aba Hoje e na Agenda. */
data class WorkoutDaySummary(
    val date: String,
    val state: WorkoutCalendarDayState,
    val checkinsForDate: List<WorkoutCheckin>,
    val weeklyCompletedDays: Int,
    val weeklyGoal: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val pendingSyncCount: Int,
)

/** Médias reais de nutrição e hidratação para um grupo de dias (com treino ou sem treino). */
data class WorkoutDietBucketStats(
    val daysCount: Int,
    val avgKcal: Int,
    val avgProteinG: Int,
    val avgWaterMl: Int,
    val calorieAdherencePercent: Double,
)

/** Ponto semanal real para comparação entre cumprimento da meta de treino e peso corporal. */
data class WeeklyWorkoutWeightPoint(
    val weekStartDate: String,
    val trainedDays: Int,
    val weeklyGoal: Int,
    val goalMet: Boolean,
    val weightKg: Double,
)

/** Resultado da correlação real Treino × Dieta × Evolução exibido no Histórico. */
data class WorkoutDietCorrelation(
    val workoutDays: WorkoutDietBucketStats?,
    val nonWorkoutDays: WorkoutDietBucketStats?,
    val totalWorkoutDaysInPeriod: Int,
    val weeklyPoints: List<WeeklyWorkoutWeightPoint>,
    val avgWeightDeltaGoalMetWeeksKg: Double?,
    val avgWeightDeltaOtherWeeksKg: Double?,
)

fun isoWeekdayShortPtBr(isoWeekday: Int): String = when (isoWeekday) {
    DayOfWeek.MONDAY.value -> "Seg"
    DayOfWeek.TUESDAY.value -> "Ter"
    DayOfWeek.WEDNESDAY.value -> "Qua"
    DayOfWeek.THURSDAY.value -> "Qui"
    DayOfWeek.FRIDAY.value -> "Sex"
    DayOfWeek.SATURDAY.value -> "Sáb"
    DayOfWeek.SUNDAY.value -> "Dom"
    else -> ""
}
