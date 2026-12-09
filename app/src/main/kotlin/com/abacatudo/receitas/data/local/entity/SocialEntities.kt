package com.abacatudo.receitas.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Cache local de perfis sociais visíveis para o usuário autenticado. */
@Entity(tableName = "social_profiles")
data class SocialProfileCacheEntity(
    @PrimaryKey val userId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val activityStatus: String = "",
    val inviteCode: String,
    val shareResultsEnabled: Boolean,
    val shareCalories: Boolean,
    val shareMacros: Boolean,
    val shareWater: Boolean,
    val shareBodyMetrics: Boolean,
    val shareActivityStatus: Boolean,
    val notificationPrefsJson: String,
    val lastActiveAtIso: String,
    val updatedAtIso: String,
    @ColumnInfo(defaultValue = "1") val shareMeals: Boolean = true,
)

/** Cache local de amizades ativas. */
@Entity(
    tableName = "friendships",
    indices = [Index(value = ["friendUserId"])],
)
data class FriendshipCacheEntity(
    @PrimaryKey val id: String,
    val friendUserId: String,
    val createdAtIso: String,
)

/** Cache local de usuários bloqueados pelo participante atual. */
@Entity(tableName = "blocked_users")
data class BlockedUserCacheEntity(
    @PrimaryKey val blockedUserId: String,
    val displayName: String,
    val createdAtIso: String,
)

/** Cache local de solicitações de amizade recebidas ou enviadas. */
@Entity(
    tableName = "friendship_requests",
    indices = [Index(value = ["status"])],
)
data class FriendshipRequestCacheEntity(
    @PrimaryKey val id: String,
    val senderId: String,
    val receiverId: String,
    val otherUserName: String,
    val otherUserAvatarUrl: String? = null,
    val source: String,
    val status: String,
    val createdAtIso: String,
)

/** Cache local de convites enviados por e-mail para contas ainda não cadastradas. */
@Entity(
    tableName = "user_invites",
    indices = [Index(value = ["status"])],
)
data class UserInviteCacheEntity(
    @PrimaryKey val id: String,
    val invitedEmailMasked: String,
    val inviteToken: String,
    val status: String,
    val createdAtIso: String,
    val expiresAtIso: String,
)

/** Cache local de grupos privados dos quais o usuário participa. */
@Entity(tableName = "groups")
data class GroupCacheEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val iconKey: String,
    val imageUrl: String? = null,
    val inviteCode: String,
    val isPrivate: Boolean,
    val createdBy: String,
    val myRole: String,
    val memberCount: Int,
    val createdAtIso: String,
    val updatedAtIso: String,
)

/** Cache local dos participantes de um grupo privado. */
@Entity(
    tableName = "group_members",
    primaryKeys = ["groupId", "userId"],
    foreignKeys = [
        ForeignKey(
            entity = GroupCacheEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["userId"]),
    ],
)
data class GroupMemberCacheEntity(
    val groupId: String,
    val userId: String,
    val role: String,
    val joinedAtIso: String,
)

/** Cache local de convites para grupos privados. */
@Entity(
    tableName = "group_invites",
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["status"]),
    ],
)
data class GroupInviteCacheEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val groupName: String,
    val groupIconKey: String,
    val inviterId: String,
    val inviterName: String,
    val inviteeId: String,
    val status: String,
    val createdAtIso: String,
)

/** Cache local de resultados diários reais compartilhados entre amigos e grupos. */
@Entity(
    tableName = "shared_results",
    primaryKeys = ["userId", "resultDate"],
    indices = [Index(value = ["resultDate"])],
)
data class SharedResultCacheEntity(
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
    val mealEntryCount: Int,
    val weightDeltaKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val adherencePercent: Double? = null,
    val goalsMetCount: Int,
    val goalsEvaluatedCount: Int,
    val updatedAtEpochMs: Long,
    @ColumnInfo(defaultValue = "'[]'") val mealsJson: String = "[]",
)

/** Cache local das notificações internas sociais do usuário. */
@Entity(
    tableName = "notifications",
    indices = [Index(value = ["isRead"])],
)
data class SocialNotificationCacheEntity(
    @PrimaryKey val id: String,
    val type: String,
    val actorId: String? = null,
    val groupId: String? = null,
    val title: String,
    val body: String,
    val isRead: Boolean,
    val createdAtEpochMs: Long,
)

/** Fila local persistente de datas aguardando sincronização com o Supabase. */
@Entity(tableName = "pending_result_sync")
data class PendingResultSyncEntity(
    @PrimaryKey val resultDate: String,
    val queuedAtEpochMs: Long,
    val attemptCount: Int,
    val lastError: String? = null,
)
