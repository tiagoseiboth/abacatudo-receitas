package com.abacatudo.receitas.domain.model

import kotlinx.serialization.Serializable

/** Papel do participante dentro de um grupo privado. */
enum class GroupRole(val rawValue: String, val labelPtBr: String) {
    OWNER("owner", "Dono"),
    ADMIN("admin", "Admin"),
    MEMBER("member", "Membro");

    val isAdminOrOwner: Boolean
        get() = this == OWNER || this == ADMIN

    companion object {
        fun fromRaw(raw: String?): GroupRole =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: MEMBER
    }
}

/** Janela de tempo selecionável para o dashboard e ranking do grupo. */
enum class RankingPeriod(val labelPtBr: String) {
    DAILY("Hoje"),
    WEEKLY("7 dias"),
    MONTHLY("30 dias"),
    ALL_TIME("Histórico"),
}

/** Critério de ordenação do ranking interno do grupo baseado em registros reais. */
enum class RankingCriterion(val labelPtBr: String) {
    BEST_RESULT("Melhor resultado"),
    ACCUMULATED("Acumulado"),
    EVOLUTION("Evolução"),
    RECORD_COUNT("Registros"),
}

/** Tipos de notificação interna social do aplicativo. */
enum class SocialNotificationType(val rawValue: String, val labelPtBr: String) {
    FRIEND_REQUEST("friend_request", "Novo convite de amizade"),
    FRIEND_ACCEPTED("friend_accepted", "Solicitação de amizade aceita"),
    GROUP_INVITE("group_invite", "Convite para grupo"),
    GROUP_MEMBER_JOINED("group_member_joined", "Novo participante no grupo"),
    FRIEND_RESULT("friend_result", "Novo resultado registrado por amigo"),
    RANKING_CHANGED("ranking_changed", "Alteração no ranking do grupo"),
    WORKOUT_CHECKIN("workout_checkin", "Novo check-in de treino no grupo"),
    WORKOUT_NUDGE("workout_nudge", "Cutucada amigável para treinar"),
    MEETUP_INVITE("meetup_invite", "Convite Chamar GymBro"),
    MEETUP_RESPONSE("meetup_response", "Confirmação em treino junto"),
    CHALLENGE_CREATED("challenge_created", "Novo desafio no grupo");

    companion object {
        fun fromRaw(raw: String?): SocialNotificationType? =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) }
    }
}

/** Estado de relacionamento retornado ao pré-visualizar um código de convite. */
enum class InviteRelationshipState(val rawValue: String) {
    NONE("NONE"),
    SELF("SELF"),
    ALREADY_FRIENDS("ALREADY_FRIENDS"),
    PENDING_OUTGOING("PENDING_OUTGOING"),
    PENDING_INCOMING("PENDING_INCOMING");

    companion object {
        fun fromRaw(raw: String?): InviteRelationshipState =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: NONE
    }
}

/** Desfecho seguro de convite por e-mail sem exposição de dados privados. */
enum class EmailInviteOutcome(val rawValue: String) {
    REQUEST_SENT("request_sent"),
    INVITE_RECORDED("invite_recorded"),
    ALREADY_CONNECTED("already_connected"),
    PENDING_EXISTS("pending_exists");

    companion object {
        fun fromRaw(raw: String?): EmailInviteOutcome =
            entries.firstOrNull { it.rawValue.equals(raw?.trim(), ignoreCase = true) } ?: INVITE_RECORDED
    }
}

/** Ícones pré-definidos disponíveis ao criar ou personalizar um grupo privado. */
enum class GroupIconOption(val key: String, val labelPtBr: String) {
    AVOCADO("avocado", "Abacate"),
    FITNESS("fitness", "Treino"),
    WATER("water", "Hidratação"),
    FIRE("fire", "Foco"),
    TROPHY("trophy", "Desafio"),
    SALAD("salad", "Nutrição"),
    RUN("run", "Corrida"),
    HEART("heart", "Saúde");

    companion object {
        fun fromKey(key: String?): GroupIconOption =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: AVOCADO
    }
}

/** Preferências individuais de alertas internos sociais. */
@Serializable
data class NotificationPreferences(
    val friendRequest: Boolean = true,
    val friendAccepted: Boolean = true,
    val groupInvite: Boolean = true,
    val groupMemberJoined: Boolean = true,
    val friendResult: Boolean = true,
    val rankingChanged: Boolean = true,
    val workoutCheckin: Boolean = true,
    val workoutNudge: Boolean = true,
    val meetupInvite: Boolean = true,
    val meetupResponse: Boolean = true,
    val challengeCreated: Boolean = true,
) {
    fun isEnabled(type: SocialNotificationType): Boolean = when (type) {
        SocialNotificationType.FRIEND_REQUEST -> friendRequest
        SocialNotificationType.FRIEND_ACCEPTED -> friendAccepted
        SocialNotificationType.GROUP_INVITE -> groupInvite
        SocialNotificationType.GROUP_MEMBER_JOINED -> groupMemberJoined
        SocialNotificationType.FRIEND_RESULT -> friendResult
        SocialNotificationType.RANKING_CHANGED -> rankingChanged
        SocialNotificationType.WORKOUT_CHECKIN -> workoutCheckin
        SocialNotificationType.WORKOUT_NUDGE -> workoutNudge
        SocialNotificationType.MEETUP_INVITE -> meetupInvite
        SocialNotificationType.MEETUP_RESPONSE -> meetupResponse
        SocialNotificationType.CHALLENGE_CREATED -> challengeCreated
    }
}

/** Controles explícitos de consentimento sobre quais dados reais são compartilhados. */
data class PrivacyConsentSettings(
    val shareResultsEnabled: Boolean = true,
    val shareCalories: Boolean = true,
    val shareMacros: Boolean = true,
    val shareWater: Boolean = true,
    val shareBodyMetrics: Boolean = false,
    val shareActivityStatus: Boolean = true,
    val shareMeals: Boolean = true,
)

/** Perfil social do usuário autenticado ou de um participante autorizado. */
data class SocialProfile(
    val userId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val activityStatus: String = "",
    val inviteCode: String = "",
    val consent: PrivacyConsentSettings = PrivacyConsentSettings(),
    val notificationPreferences: NotificationPreferences = NotificationPreferences(),
    val lastActiveAtIso: String = "",
    val updatedAtIso: String = "",
)

/** Prévia segura (sem e-mail) ao validar o código de convite de outro usuário. */
data class InviteCodePreview(
    val userId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val activityStatus: String = "",
    val relationshipState: InviteRelationshipState,
)

/** Resultado do envio de convite ou solicitação de amizade por e-mail. */
data class EmailInviteResult(
    val outcome: EmailInviteOutcome,
    val maskedEmail: String,
    val inviteToken: String? = null,
)

/** Resumo de amigo para listagem na aba Amigos com o último resultado real disponível. */
data class FriendSummary(
    val friendshipId: String,
    val profile: SocialProfile,
    val latestResult: SharedDailyResult? = null,
    val activeStreakDays: Int = 0,
    val loggedDaysLast7: Int = 0,
    val recentResults: List<SharedDailyResult> = emptyList(),
)

/** Solicitação de amizade pendente (recebida ou enviada). */
data class FriendshipRequestItem(
    val id: String,
    val senderId: String,
    val receiverId: String,
    val otherUserName: String,
    val otherUserAvatarUrl: String? = null,
    val source: String,
    val isIncoming: Boolean,
    val createdAtIso: String,
)

/** Convite pendente enviado por e-mail para pessoa que ainda não criou conta. */
data class UserInviteItem(
    val id: String,
    val invitedEmailMasked: String,
    val inviteToken: String,
    val status: String,
    val createdAtIso: String,
    val expiresAtIso: String,
)

/** Usuário bloqueado pelo participante atual. */
data class BlockedUserItem(
    val blockedUserId: String,
    val displayName: String,
    val createdAtIso: String,
)

/** Resumo de grupo privado na lista da aba Amigos. */
data class GroupSummary(
    val id: String,
    val name: String,
    val description: String,
    val iconKey: String,
    val imageUrl: String? = null,
    val inviteCode: String,
    val isPrivate: Boolean,
    val createdBy: String,
    val myRole: GroupRole,
    val memberCount: Int,
    val createdAtIso: String,
    val updatedAtIso: String,
)

/** Participante de um grupo privado com seu papel e perfil visível. */
data class GroupMemberItem(
    val groupId: String,
    val profile: SocialProfile,
    val role: GroupRole,
    val joinedAtIso: String,
)

/** Convite pendente recebido para entrar em um grupo privado. */
data class GroupInviteItem(
    val id: String,
    val groupId: String,
    val groupName: String,
    val groupIconKey: String,
    val inviterId: String,
    val inviterName: String,
    val createdAtIso: String,
)

/** Item individual de refeição diária compartilhada com amigos/grupos. */
@Serializable
data class SharedMealItem(
    val mealType: MealType,
    val entryType: LogEntryType = LogEntryType.FOOD,
    val title: String,
    val quantityLabel: String = "",
    val kcal: Int? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
    val fiberG: Double? = null,
    val loggedAtEpochMs: Long = 0L,
)

/** Resultado diário real compartilhado por um participante (sem valores fictícios). */
data class SharedDailyResult(
    val userId: String,
    val resultDate: String,
    val kcalConsumed: Int? = null,
    val calorieGoal: Int? = null,
    val calorieGoalMet: Boolean? = null,
    val proteinConsumedG: Double? = null,
    val proteinGoalG: Int? = null,
    val proteinGoalMet: Boolean? = null,
    val carbsConsumedG: Double? = null,
    val fatConsumedG: Double? = null,
    val fiberConsumedG: Double? = null,
    val waterConsumedMl: Int? = null,
    val waterGoalMl: Int? = null,
    val waterGoalMet: Boolean? = null,
    val mealEntryCount: Int = 0,
    val weightDeltaKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val adherencePercent: Double? = null,
    val goalsMetCount: Int = 0,
    val goalsEvaluatedCount: Int = 0,
    val updatedAtEpochMs: Long = 0L,
    val meals: List<SharedMealItem> = emptyList(),
)

/** Resumo diário com refeições compartilhadas de um participante (você ou amigo) para a aba Amigos. */
data class FriendDailyMealsItem(
    val profile: SocialProfile,
    val isMe: Boolean,
    val result: SharedDailyResult,
)

/** Linha consolidada de participante no dashboard comparativo e ranking do grupo. */
data class MemberRankingRow(
    val rank: Int?,
    val hasRealData: Boolean,
    val member: GroupMemberItem,
    val loggedDaysCount: Int,
    val totalMealEntries: Int,
    val totalGoalsMet: Int,
    val totalGoalsEvaluated: Int,
    val averageAdherencePercent: Double?,
    val bestDayAdherencePercent: Double?,
    val bestStreakDays: Int,
    val totalWaterMl: Int,
    val latestWeightDeltaKg: Double?,
    val latestBodyFatPercent: Double?,
    val latestResult: SharedDailyResult?,
    val evolutionDeltaPercent: Double?,
    val lastUpdatedAtEpochMs: Long?,
)

/** Estatísticas coletivas reais de um grupo na janela selecionada. */
data class GroupCollectiveStats(
    val activeMembersCount: Int,
    val totalMembersCount: Int,
    val totalLoggedDays: Int,
    val totalGoalsMet: Int,
    val averageAdherencePercent: Double?,
    val totalWaterMl: Int,
    val lastUpdatedAtEpochMs: Long?,
)

/** Notificação social interna do aplicativo. */
data class SocialNotificationItem(
    val id: String,
    val type: SocialNotificationType,
    val actorId: String? = null,
    val groupId: String? = null,
    val title: String,
    val body: String,
    val isRead: Boolean,
    val createdAtEpochMs: Long,
)
