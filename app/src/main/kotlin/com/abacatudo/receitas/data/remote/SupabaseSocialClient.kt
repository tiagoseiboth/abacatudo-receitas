package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import com.abacatudo.receitas.data.local.normalizeSupabaseProjectUrl
import com.abacatudo.receitas.domain.model.EmailInviteOutcome
import com.abacatudo.receitas.domain.model.EmailInviteResult
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.InviteCodePreview
import com.abacatudo.receitas.domain.model.InviteRelationshipState
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SharedMealItem
import com.abacatudo.receitas.domain.model.SocialNotificationItem
import com.abacatudo.receitas.domain.model.SocialNotificationType
import com.abacatudo.receitas.domain.model.SocialProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP puro JVM para Supabase (Auth, PostgREST, RPC, Storage).
 * Suporta chaves opacas `sb_publishable_...` e `anon` enviadas exclusivamente via header `apikey`.
 */
class SupabaseSocialClient(
    private val configProvider: suspend () -> SupabaseRuntimeConfig,
    private val sessionProvider: suspend () -> StoredSupabaseSession?,
    private val onSessionUpdated: suspend (StoredSupabaseSession) -> Unit = {},
    private val onSessionExpired: suspend () -> Unit = {},
    private val isOnline: () -> Boolean = { true },
    private val okHttpClient: OkHttpClient = defaultClient(),
    private val json: Json = defaultJson(),
    private val requireHttps: Boolean = true,
    private val nowEpochSecProvider: () -> Long = { System.currentTimeMillis() / 1000L },
) : SocialBackendClient {

    private val refreshMutex = Mutex()

    override suspend fun signUp(
        email: String,
        password: String,
        displayName: String,
    ): RemoteResult<AuthResult> {
        val cleanEmail = email.trim().lowercase()
        val cleanName = displayName.trim()
        val payload = buildJsonObject {
            put("email", cleanEmail)
            put("password", password)
            put("data", buildJsonObject { put("display_name", cleanName) })
        }.toString()

        val result = executeUnauthenticatedJson(
            path = "/auth/v1/signup",
            bodyJson = payload,
        )
        return when (result) {
            is RemoteResult.Error -> result
            is RemoteResult.Success -> parseAuthResponse(result.data, cleanEmail)
        }
    }

    override suspend fun signIn(email: String, password: String): RemoteResult<AuthResult> {
        val cleanEmail = email.trim().lowercase()
        val payload = buildJsonObject {
            put("email", cleanEmail)
            put("password", password)
        }.toString()

        val result = executeUnauthenticatedJson(
            path = "/auth/v1/token?grant_type=password",
            bodyJson = payload,
        )
        return when (result) {
            is RemoteResult.Error -> result
            is RemoteResult.Success -> parseAuthResponse(result.data, cleanEmail)
        }
    }

    override suspend fun signOut(): RemoteResult<Unit> {
        val config = validateConfig() ?: return notConfiguredError()
        val session = sessionProvider() ?: return RemoteResult.Success(Unit)
        if (!isOnline()) return RemoteResult.Success(Unit)

        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${config.url}/auth/v1/logout")
                .post(ByteArray(0).toRequestBody(null))
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer ${session.accessToken}")
                .build()
            runCatching { okHttpClient.newCall(request).execute().close() }
            RemoteResult.Success(Unit)
        }
    }

    override suspend fun ensureProfile(displayName: String?): RemoteResult<SocialProfile> {
        val body = buildJsonObject {
            if (displayName != null) {
                put("p_display_name", displayName.trim())
            } else {
                put("p_display_name", JsonNull)
            }
        }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/ensure_my_profile", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<SocialProfileRowDto>(res.data)?.let {
                RemoteResult.Success(it.toDomain())
            } ?: parseError()
        }
    }

    override suspend fun updateProfile(
        displayName: String,
        activityStatus: String,
        avatarUrl: String?,
        consent: PrivacyConsentSettings,
        notificationPreferences: NotificationPreferences,
    ): RemoteResult<SocialProfile> {
        val prefsObj = buildJsonObject {
            put("friend_request", notificationPreferences.friendRequest)
            put("friend_accepted", notificationPreferences.friendAccepted)
            put("group_invite", notificationPreferences.groupInvite)
            put("group_member_joined", notificationPreferences.groupMemberJoined)
            put("friend_result", notificationPreferences.friendResult)
            put("ranking_changed", notificationPreferences.rankingChanged)
            put("workout_checkin", notificationPreferences.workoutCheckin)
            put("workout_nudge", notificationPreferences.workoutNudge)
            put("meetup_invite", notificationPreferences.meetupInvite)
            put("meetup_response", notificationPreferences.meetupResponse)
            put("challenge_created", notificationPreferences.challengeCreated)
        }
        val legacyBody = buildJsonObject {
            put("p_display_name", displayName.trim())
            put("p_activity_status", activityStatus.trim())
            if (avatarUrl.isNullOrBlank()) put("p_avatar_url", JsonNull) else put("p_avatar_url", avatarUrl.trim())
            put("p_share_results_enabled", consent.shareResultsEnabled)
            put("p_share_calories", consent.shareCalories)
            put("p_share_macros", consent.shareMacros)
            put("p_share_water", consent.shareWater)
            put("p_share_body_metrics", consent.shareBodyMetrics)
            put("p_share_activity_status", consent.shareActivityStatus)
            put("p_notification_prefs", prefsObj)
        }.toString()
        val bodyWithMeals = buildJsonObject {
            put("p_display_name", displayName.trim())
            put("p_activity_status", activityStatus.trim())
            if (avatarUrl.isNullOrBlank()) put("p_avatar_url", JsonNull) else put("p_avatar_url", avatarUrl.trim())
            put("p_share_results_enabled", consent.shareResultsEnabled)
            put("p_share_calories", consent.shareCalories)
            put("p_share_macros", consent.shareMacros)
            put("p_share_water", consent.shareWater)
            put("p_share_body_metrics", consent.shareBodyMetrics)
            put("p_share_activity_status", consent.shareActivityStatus)
            put("p_notification_prefs", prefsObj)
            put("p_share_meals", consent.shareMeals)
        }.toString()

        val firstRaw = executeAuthenticatedPostRaw("/rest/v1/rpc/update_social_profile", bodyWithMeals)
        val res = if (isMissingRpcSignatureError(firstRaw)) {
            if (!consent.shareMeals) {
                return RemoteResult.Error(
                    kind = RemoteErrorKind.NOT_FOUND,
                    messagePtBr = "Para desativar o compartilhamento de refeições, aplique a migration 20261209180000_shared_meal_details.sql no Supabase.",
                )
            }
            executeAuthenticatedPost("/rest/v1/rpc/update_social_profile", legacyBody)
        } else {
            firstRaw.toResult()
        }
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<SocialProfileRowDto>(res.data)?.let {
                RemoteResult.Success(it.toDomain())
            } ?: parseError()
        }
    }

    override suspend fun fetchFullSnapshot(): RemoteResult<SocialRemoteSnapshot> = coroutineScope {
        val profilesDef = async {
            executeAuthenticatedGetWithColumnFallback(
                primaryPath = "/rest/v1/social_profiles?select=user_id,display_name,avatar_url,activity_status,invite_code,share_results_enabled,share_calories,share_macros,share_water,share_body_metrics,share_activity_status,notification_prefs,last_active_at,updated_at,share_meals",
                fallbackPath = "/rest/v1/social_profiles?select=user_id,display_name,avatar_url,activity_status,invite_code,share_results_enabled,share_calories,share_macros,share_water,share_body_metrics,share_activity_status,notification_prefs,last_active_at,updated_at",
                missingColumn = "share_meals",
            )
        }
        val friendshipsDef = async {
            executeAuthenticatedGet("/rest/v1/friendships?select=id,user_low_id,user_high_id,created_at")
        }
        val blockedDef = async {
            executeAuthenticatedGet("/rest/v1/blocked_users?select=blocked_id,created_at")
        }
        val requestsDef = async {
            executeAuthenticatedGet(
                "/rest/v1/friendship_requests?select=id,sender_id,receiver_id,source,status,created_at&status=eq.pending",
            )
        }
        val invitesDef = async {
            executeAuthenticatedGet(
                "/rest/v1/user_invites?select=id,invited_email_masked,invite_token,status,created_at,expires_at&status=eq.pending",
            )
        }
        val groupsDef = async {
            executeAuthenticatedGet(
                "/rest/v1/groups?select=id,name,description,icon_key,image_url,invite_code,is_private,created_by,created_at,updated_at",
            )
        }
        val membersDef = async {
            executeAuthenticatedGet("/rest/v1/group_members?select=group_id,user_id,role,joined_at")
        }
        val groupInvitesDef = async {
            executeAuthenticatedGet(
                "/rest/v1/group_invites?select=id,group_id,inviter_id,invitee_id,status,created_at&status=eq.pending",
            )
        }
        val resultsDef = async {
            executeAuthenticatedGetWithColumnFallback(
                primaryPath = "/rest/v1/shared_results?select=user_id,result_date,kcal_consumed,calorie_goal,calorie_goal_met,protein_consumed_g,protein_goal_g,protein_goal_met,carbs_consumed_g,fat_consumed_g,fiber_consumed_g,water_consumed_ml,water_goal_ml,water_goal_met,meal_entry_count,weight_delta_kg,body_fat_percent,adherence_percent,goals_met_count,goals_evaluated_count,updated_at,meals_json&order=result_date.desc&limit=500",
                fallbackPath = "/rest/v1/shared_results?select=user_id,result_date,kcal_consumed,calorie_goal,calorie_goal_met,protein_consumed_g,protein_goal_g,protein_goal_met,carbs_consumed_g,fat_consumed_g,fiber_consumed_g,water_consumed_ml,water_goal_ml,water_goal_met,meal_entry_count,weight_delta_kg,body_fat_percent,adherence_percent,goals_met_count,goals_evaluated_count,updated_at&order=result_date.desc&limit=500",
                missingColumn = "meals_json",
            )
        }
        val notificationsDef = async {
            executeAuthenticatedGet(
                "/rest/v1/notifications?select=id,type,actor_id,group_id,title,body,is_read,created_at&order=created_at.desc&limit=100",
            )
        }

        val results = listOf(
            profilesDef.await(),
            friendshipsDef.await(),
            blockedDef.await(),
            requestsDef.await(),
            invitesDef.await(),
            groupsDef.await(),
            membersDef.await(),
            groupInvitesDef.await(),
            resultsDef.await(),
            notificationsDef.await(),
        )
        val firstError = results.filterIsInstance<RemoteResult.Error>().firstOrNull()
        if (firstError != null) return@coroutineScope firstError

        val profiles = decodeDto<List<SocialProfileRowDto>>((results[0] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val friendships = decodeDto<List<FriendshipRowDto>>((results[1] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val blocked = decodeDto<List<BlockedUserRowDto>>((results[2] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val requests = decodeDto<List<FriendshipRequestRowDto>>((results[3] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val invites = decodeDto<List<UserInviteRowDto>>((results[4] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val groups = decodeDto<List<GroupRowDto>>((results[5] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val members = decodeDto<List<GroupMemberRowDto>>((results[6] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val groupInvites = decodeDto<List<GroupInviteRowDto>>((results[7] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val sharedResults = decodeDto<List<SharedResultRowDto>>((results[8] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()
        val notifications = decodeDto<List<NotificationRowDto>>((results[9] as RemoteResult.Success).data)
            ?: return@coroutineScope parseError()

        RemoteResult.Success(
            SocialRemoteSnapshot(
                profiles = profiles.map { it.toDomain() },
                friendships = friendships.map { FriendshipRemoteDto(it.id, it.userLowId, it.userHighId, it.createdAt) },
                blockedUsers = blocked.map { BlockedUserRemoteDto(it.blockedId, it.createdAt) },
                friendshipRequests = requests.map {
                    FriendshipRequestRemoteDto(it.id, it.senderId, it.receiverId, it.source, it.status, it.createdAt)
                },
                userInvites = invites.map {
                    UserInviteRemoteDto(it.id, it.invitedEmailMasked, it.inviteToken, it.status, it.createdAt, it.expiresAt)
                },
                groups = groups.map { it.toDomain() },
                groupMembers = members.map {
                    GroupMemberRemoteDto(it.groupId, it.userId, GroupRole.fromRaw(it.role), it.joinedAt)
                },
                groupInvites = groupInvites.map {
                    GroupInviteRemoteDto(it.id, it.groupId, it.inviterId, it.inviteeId, it.status, it.createdAt)
                },
                sharedResults = sharedResults.map { it.toDomain() },
                notifications = notifications.mapNotNull { it.toDomain() },
            ),
        )
    }

    override suspend fun previewInviteCode(code: String): RemoteResult<InviteCodePreview> {
        val body = buildJsonObject { put("p_code", code.trim()) }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/preview_invite_code", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<PreviewInviteCodeDto>(res.data)?.let {
                RemoteResult.Success(
                    InviteCodePreview(
                        userId = it.userId,
                        displayName = it.displayName,
                        avatarUrl = it.avatarUrl,
                        activityStatus = it.activityStatus,
                        relationshipState = InviteRelationshipState.fromRaw(it.relationshipState),
                    ),
                )
            } ?: parseError()
        }
    }

    override suspend fun requestFriendByCode(code: String): RemoteResult<String> {
        val body = buildJsonObject { put("p_code", code.trim()) }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/request_friend_by_code", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<StatusResponseDto>(res.data)?.let {
                RemoteResult.Success(it.status)
            } ?: parseError()
        }
    }

    override suspend fun requestOrInviteByEmail(email: String): RemoteResult<EmailInviteResult> {
        val body = buildJsonObject { put("p_email", email.trim().lowercase()) }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/request_or_invite_by_email", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<EmailInviteResponseDto>(res.data)?.let {
                RemoteResult.Success(
                    EmailInviteResult(
                        outcome = EmailInviteOutcome.fromRaw(it.outcome),
                        maskedEmail = it.maskedEmail,
                        inviteToken = it.inviteToken,
                    ),
                )
            } ?: parseError()
        }
    }

    override suspend fun respondFriendRequest(requestId: String, accept: Boolean): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_request_id", requestId)
            put("p_accept", accept)
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/respond_friend_request", body).mapUnit()
    }

    override suspend fun removeFriend(friendUserId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_friend_user_id", friendUserId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/remove_friend", body).mapUnit()
    }

    override suspend fun blockUser(targetUserId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_target_user_id", targetUserId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/block_user", body).mapUnit()
    }

    override suspend fun unblockUser(targetUserId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_target_user_id", targetUserId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/unblock_user", body).mapUnit()
    }

    override suspend fun cancelUserInvite(inviteId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_invite_id", inviteId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/cancel_user_invite", body).mapUnit()
    }

    override suspend fun createGroup(
        name: String,
        description: String,
        iconKey: String,
        imageUrl: String?,
    ): RemoteResult<GroupRemoteDto> {
        val body = buildJsonObject {
            put("p_name", name.trim())
            put("p_description", description.trim())
            put("p_icon_key", iconKey.trim())
            if (imageUrl.isNullOrBlank()) put("p_image_url", JsonNull) else put("p_image_url", imageUrl.trim())
        }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/create_group", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<GroupRowDto>(res.data)?.let {
                RemoteResult.Success(it.toDomain())
            } ?: parseError()
        }
    }

    override suspend fun updateGroup(
        groupId: String,
        name: String,
        description: String,
        iconKey: String,
        imageUrl: String?,
    ): RemoteResult<GroupRemoteDto> {
        val body = buildJsonObject {
            put("p_group_id", groupId)
            put("p_name", name.trim())
            put("p_description", description.trim())
            put("p_icon_key", iconKey.trim())
            if (imageUrl.isNullOrBlank()) put("p_image_url", JsonNull) else put("p_image_url", imageUrl.trim())
        }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/update_group", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<GroupRowDto>(res.data)?.let {
                RemoteResult.Success(it.toDomain())
            } ?: parseError()
        }
    }

    override suspend fun joinGroupByCode(code: String): RemoteResult<GroupRemoteDto> {
        val body = buildJsonObject { put("p_code", code.trim()) }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/join_group_by_code", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<GroupRowDto>(res.data)?.let {
                RemoteResult.Success(it.toDomain())
            } ?: parseError()
        }
    }

    override suspend fun inviteFriendToGroup(groupId: String, friendUserId: String): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_group_id", groupId)
            put("p_friend_user_id", friendUserId)
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/invite_friend_to_group", body).mapUnit()
    }

    override suspend fun respondGroupInvite(inviteId: String, accept: Boolean): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_invite_id", inviteId)
            put("p_accept", accept)
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/respond_group_invite", body).mapUnit()
    }

    override suspend fun updateGroupMemberRole(
        groupId: String,
        targetUserId: String,
        role: GroupRole,
    ): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_group_id", groupId)
            put("p_target_user_id", targetUserId)
            put("p_role", role.rawValue)
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/update_group_member_role", body).mapUnit()
    }

    override suspend fun removeGroupMember(groupId: String, targetUserId: String): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_group_id", groupId)
            put("p_target_user_id", targetUserId)
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/remove_group_member", body).mapUnit()
    }

    override suspend fun leaveGroup(groupId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_group_id", groupId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/leave_group", body).mapUnit()
    }

    override suspend fun upsertSharedResult(result: SharedDailyResult): RemoteResult<SharedDailyResult?> {
        val mealsArray = buildJsonArray {
            result.meals.take(100).forEach { meal ->
                add(
                    buildJsonObject {
                        put("meal_type", meal.mealType.name)
                        put("entry_type", meal.entryType.name)
                        put("title", meal.title)
                        put("quantity_label", meal.quantityLabel)
                        putIntOrNull("kcal", meal.kcal)
                        putDoubleOrNull("protein_g", meal.proteinG)
                        putDoubleOrNull("carbs_g", meal.carbsG)
                        putDoubleOrNull("fat_g", meal.fatG)
                        putDoubleOrNull("fiber_g", meal.fiberG)
                        put("logged_at_ms", meal.loggedAtEpochMs)
                    },
                )
            }
        }
        val legacyBody = buildJsonObject {
            put("p_result_date", result.resultDate)
            putIntOrNull("p_kcal_consumed", result.kcalConsumed)
            putIntOrNull("p_calorie_goal", result.calorieGoal)
            putDoubleOrNull("p_protein_consumed_g", result.proteinConsumedG)
            putIntOrNull("p_protein_goal_g", result.proteinGoalG)
            putDoubleOrNull("p_carbs_consumed_g", result.carbsConsumedG)
            putDoubleOrNull("p_fat_consumed_g", result.fatConsumedG)
            putDoubleOrNull("p_fiber_consumed_g", result.fiberConsumedG)
            putIntOrNull("p_water_consumed_ml", result.waterConsumedMl)
            putIntOrNull("p_water_goal_ml", result.waterGoalMl)
            put("p_meal_entry_count", result.mealEntryCount)
            putDoubleOrNull("p_weight_delta_kg", result.weightDeltaKg)
            putDoubleOrNull("p_body_fat_percent", result.bodyFatPercent)
        }.toString()
        val bodyWithMeals = buildJsonObject {
            put("p_result_date", result.resultDate)
            putIntOrNull("p_kcal_consumed", result.kcalConsumed)
            putIntOrNull("p_calorie_goal", result.calorieGoal)
            putDoubleOrNull("p_protein_consumed_g", result.proteinConsumedG)
            putIntOrNull("p_protein_goal_g", result.proteinGoalG)
            putDoubleOrNull("p_carbs_consumed_g", result.carbsConsumedG)
            putDoubleOrNull("p_fat_consumed_g", result.fatConsumedG)
            putDoubleOrNull("p_fiber_consumed_g", result.fiberConsumedG)
            putIntOrNull("p_water_consumed_ml", result.waterConsumedMl)
            putIntOrNull("p_water_goal_ml", result.waterGoalMl)
            put("p_meal_entry_count", result.mealEntryCount)
            putDoubleOrNull("p_weight_delta_kg", result.weightDeltaKg)
            putDoubleOrNull("p_body_fat_percent", result.bodyFatPercent)
            put("p_meals_json", mealsArray)
        }.toString()

        val firstRaw = executeAuthenticatedPostRaw("/rest/v1/rpc/upsert_shared_result", bodyWithMeals)
        val res = if (isMissingRpcSignatureError(firstRaw)) {
            executeAuthenticatedPost("/rest/v1/rpc/upsert_shared_result", legacyBody)
        } else {
            firstRaw.toResult()
        }
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> {
                val trimmed = res.data.trim()
                if (trimmed.isEmpty() || trimmed == "null") {
                    RemoteResult.Success(null)
                } else {
                    val row = decodeDto<SharedResultRowDto>(trimmed)
                    if (row?.userId.isNullOrBlank()) {
                        RemoteResult.Success(null)
                    } else {
                        RemoteResult.Success(row.toDomain())
                    }
                }
            }
        }
    }

    override suspend fun deleteSharedResult(date: String): RemoteResult<Unit> =
        executeAuthenticatedDelete("/rest/v1/shared_results?result_date=eq.$date")

    override suspend fun markNotificationsRead(notificationIds: List<String>?): RemoteResult<Unit> {
        val body = buildJsonObject {
            if (notificationIds == null) {
                put("p_notification_ids", JsonNull)
            } else {
                put("p_notification_ids", buildJsonArray { notificationIds.forEach { add(JsonPrimitive(it)) } })
            }
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/mark_notifications_read", body).mapUnit()
    }

    override suspend fun uploadAvatar(objectPath: String, jpegBytes: ByteArray): RemoteResult<String> {
        val cleanPath = objectPath.trimStart('/')
        if (cleanPath.isBlank()) {
            return RemoteResult.Error(RemoteErrorKind.INVALID_IMAGE, "Caminho de avatar inválido.")
        }
        val res = executeAuthenticatedBinary(
            method = "POST",
            path = "/storage/v1/object/avatars/$cleanPath",
            bytes = jpegBytes,
            contentType = "image/jpeg",
            extraHeaders = mapOf("x-upsert" to "true"),
        )
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> RemoteResult.Success(cleanPath)
        }
    }

    override suspend fun downloadAvatarBytes(objectPath: String): RemoteResult<ByteArray> {
        val cleanPath = objectPath.trimStart('/')
        if (cleanPath.isBlank()) {
            return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Avatar não informado.")
        }
        return executeAuthenticatedGetBytes("/storage/v1/object/authenticated/avatars/$cleanPath")
    }

    private suspend fun executeUnauthenticatedJson(
        path: String,
        bodyJson: String,
    ): RemoteResult<String> {
        val config = validateConfig() ?: return notConfiguredError()
        if (!isOnline()) return offlineError()

        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${config.url}$path")
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .build()
            executeCallAsText(request)
        }
    }

    private suspend fun executeAuthenticatedGet(path: String): RemoteResult<String> =
        executeAuthenticatedGetRaw(path).toResult()

    private suspend fun executeAuthenticatedGetRaw(path: String): RawHttpResponse =
        executeAuthenticatedRaw { config, token ->
            Request.Builder()
                .url("${config.url}$path")
                .get()
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
        }

    private suspend fun executeAuthenticatedGetWithColumnFallback(
        primaryPath: String,
        fallbackPath: String,
        missingColumn: String,
    ): RemoteResult<String> {
        val primary = executeAuthenticatedGetRaw(primaryPath)
        return if (isMissingColumnError(primary, missingColumn)) {
            executeAuthenticatedGet(fallbackPath)
        } else {
            primary.toResult()
        }
    }

    private suspend fun executeAuthenticatedPost(path: String, bodyJson: String): RemoteResult<String> =
        executeAuthenticatedPostRaw(path, bodyJson).toResult()

    private suspend fun executeAuthenticatedPostRaw(path: String, bodyJson: String): RawHttpResponse =
        executeAuthenticatedRaw { config, token ->
            Request.Builder()
                .url("${config.url}$path")
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .build()
        }

    private suspend fun executeAuthenticatedDelete(path: String): RemoteResult<Unit> =
        executeAuthenticatedWithRefresh { config, token ->
            Request.Builder()
                .url("${config.url}$path")
                .delete()
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
        }.mapUnit()

    private suspend fun executeAuthenticatedBinary(
        method: String,
        path: String,
        bytes: ByteArray,
        contentType: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): RemoteResult<String> =
        executeAuthenticatedWithRefresh { config, token ->
            val builder = Request.Builder()
                .url("${config.url}$path")
                .method(method, bytes.toRequestBody(contentType.toMediaType()))
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
            extraHeaders.forEach { (k, v) -> builder.header(k, v) }
            builder.build()
        }

    private suspend fun executeAuthenticatedGetBytes(path: String): RemoteResult<ByteArray> {
        val config = validateConfig() ?: return notConfiguredError()
        val session = ensureFreshSession(config) ?: return unauthenticatedError()
        if (!isOnline()) return offlineError()

        return withContext(Dispatchers.IO) {
            val firstReq = Request.Builder()
                .url("${config.url}$path")
                .get()
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer ${session.accessToken}")
                .build()
            val firstRes = executeCallAsBytes(firstReq)
            if (firstRes is HttpBytesOutcome.Unauthorized) {
                val refreshed = refreshSessionSafe(config, failedAccessToken = session.accessToken)
                if (refreshed == null) {
                    onSessionExpired()
                    return@withContext RemoteResult.Error(
                        kind = RemoteErrorKind.INVALID_API_KEY,
                        messagePtBr = "Sua sessão expirou. Entre novamente na aba Amigos.",
                    )
                }
                val retryReq = Request.Builder()
                    .url("${config.url}$path")
                    .get()
                    .header("apikey", config.anonKey)
                    .header("Authorization", "Bearer ${refreshed.accessToken}")
                    .build()
                return@withContext when (val retryRes = executeCallAsBytes(retryReq)) {
                    is HttpBytesOutcome.Success -> RemoteResult.Success(retryRes.bytes)
                    is HttpBytesOutcome.Error -> retryRes.error
                    is HttpBytesOutcome.Unauthorized -> {
                        onSessionExpired()
                        RemoteResult.Error(
                            kind = RemoteErrorKind.INVALID_API_KEY,
                            messagePtBr = "Sua sessão expirou. Entre novamente na aba Amigos.",
                        )
                    }
                }
            }
            when (firstRes) {
                is HttpBytesOutcome.Success -> RemoteResult.Success(firstRes.bytes)
                is HttpBytesOutcome.Error -> firstRes.error
                is HttpBytesOutcome.Unauthorized -> unauthenticatedError()
            }
        }
    }

    private suspend fun executeAuthenticatedWithRefresh(
        requestFactory: (SupabaseRuntimeConfig, String) -> Request,
    ): RemoteResult<String> = executeAuthenticatedRaw(requestFactory).toResult()

    private suspend fun executeAuthenticatedRaw(
        requestFactory: (SupabaseRuntimeConfig, String) -> Request,
    ): RawHttpResponse {
        val config = validateConfig() ?: return RawHttpResponse(0, "", notConfiguredError())
        val session = ensureFreshSession(config) ?: return RawHttpResponse(0, "", unauthenticatedError())
        if (!isOnline()) return RawHttpResponse(0, "", offlineError())

        return withContext(Dispatchers.IO) {
            val firstRes = executeCallRaw(requestFactory(config, session.accessToken))
            if (firstRes.httpCode == 401) {
                val refreshed = refreshSessionSafe(config, failedAccessToken = session.accessToken)
                if (refreshed == null) {
                    onSessionExpired()
                    return@withContext RawHttpResponse(
                        httpCode = 401,
                        body = firstRes.body,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.INVALID_API_KEY,
                            messagePtBr = "Sua sessão expirou. Entre novamente na aba Amigos.",
                        ),
                    )
                }
                val retryRes = executeCallRaw(requestFactory(config, refreshed.accessToken))
                if (retryRes.httpCode == 401) {
                    onSessionExpired()
                    return@withContext RawHttpResponse(
                        httpCode = 401,
                        body = retryRes.body,
                        error = RemoteResult.Error(
                            kind = RemoteErrorKind.INVALID_API_KEY,
                            messagePtBr = "Sua sessão expirou. Entre novamente na aba Amigos.",
                        ),
                    )
                }
                return@withContext retryRes
            }
            firstRes
        }
    }

    private fun isMissingColumnError(raw: RawHttpResponse, columnName: String): Boolean {
        if (raw.error != null || raw.httpCode != 400) return false
        val lower = raw.body.lowercase()
        return columnName.lowercase() in lower &&
            ("42703" in lower || "pgrst204" in lower || "does not exist" in lower)
    }

    private fun isMissingRpcSignatureError(raw: RawHttpResponse): Boolean {
        if (raw.error != null || raw.httpCode != 404) return false
        val lower = raw.body.lowercase()
        return "pgrst202" in lower || "could not find the function" in lower
    }

    private suspend fun ensureFreshSession(config: SupabaseRuntimeConfig): StoredSupabaseSession? {
        val current = sessionProvider() ?: return null
        if (current.accessToken.isBlank()) return null
        val nowSec = nowEpochSecProvider()
        if (current.expiresAtEpochSec > 0L && nowSec >= current.expiresAtEpochSec - 30L && current.refreshToken.isNotBlank()) {
            return refreshSessionSafe(config, failedAccessToken = current.accessToken) ?: current
        }
        return current
    }

    private suspend fun refreshSessionSafe(
        config: SupabaseRuntimeConfig,
        failedAccessToken: String,
    ): StoredSupabaseSession? = refreshMutex.withLock {
        val latest = sessionProvider() ?: return@withLock null
        if (latest.accessToken.isNotBlank() && latest.accessToken != failedAccessToken) {
            return@withLock latest
        }
        if (latest.refreshToken.isBlank() || !isOnline()) return@withLock null

        val body = buildJsonObject { put("refresh_token", latest.refreshToken) }.toString()
        val raw = withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${config.url}/auth/v1/token?grant_type=refresh_token")
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .build()
            executeCallAsText(request)
        }
        when (raw) {
            is RemoteResult.Success -> {
                val parsed = parseAuthResponse(raw.data, latest.email)
                if (parsed is RemoteResult.Success && !parsed.data.requiresEmailConfirmation) {
                    onSessionUpdated(parsed.data.session)
                    parsed.data.session
                } else {
                    null
                }
            }
            is RemoteResult.Error -> null
        }
    }

    private fun parseAuthResponse(rawBody: String, fallbackEmail: String): RemoteResult<AuthResult> {
        val root = runCatching { json.decodeFromString<JsonObject>(rawBody) }.getOrNull()
            ?: return parseError()

        val accessToken = (root["access_token"] as? JsonPrimitive)?.content.orEmpty()
        val refreshToken = (root["refresh_token"] as? JsonPrimitive)?.content.orEmpty()
        val expiresIn = (root["expires_in"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 3600L
        val expiresAt = (root["expires_at"] as? JsonPrimitive)?.content?.toLongOrNull()
            ?: (nowEpochSecProvider() + expiresIn)

        val userObj = (root["user"] as? JsonObject) ?: root
        val userId = (userObj["id"] as? JsonPrimitive)?.content.orEmpty()
        val userEmail = (userObj["email"] as? JsonPrimitive)?.content.orEmpty().ifBlank { fallbackEmail }

        if (accessToken.isNotBlank() && userId.isNotBlank()) {
            return RemoteResult.Success(
                AuthResult(
                    session = StoredSupabaseSession(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresAtEpochSec = expiresAt,
                        userId = userId,
                        email = userEmail,
                    ),
                    requiresEmailConfirmation = false,
                ),
            )
        }

        if (userId.isNotBlank()) {
            return RemoteResult.Success(
                AuthResult(
                    session = StoredSupabaseSession(
                        accessToken = "",
                        refreshToken = "",
                        expiresAtEpochSec = 0L,
                        userId = userId,
                        email = userEmail,
                    ),
                    requiresEmailConfirmation = true,
                ),
            )
        }

        return parseError()
    }

    private suspend fun validateConfig(): SupabaseRuntimeConfig? {
        val raw = configProvider()
        val normalizedUrl = normalizeSupabaseProjectUrl(raw.url)
        if (normalizedUrl.isBlank() || raw.anonKey.isBlank()) return null
        val parsed = normalizedUrl.toHttpUrlOrNull() ?: return null
        if (requireHttps && !parsed.isHttps) return null
        return raw.copy(url = normalizedUrl)
    }

    private fun executeCallAsText(request: Request): RemoteResult<String> = executeCallRaw(request).toResult()

    private fun executeCallRaw(request: Request): RawHttpResponse {
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                val body = response.body.string()
                RawHttpResponse(httpCode = code, body = body, error = null)
            }
        } catch (_: SocketTimeoutException) {
            RawHttpResponse(
                httpCode = 0,
                body = "",
                error = RemoteResult.Error(RemoteErrorKind.TIMEOUT, "Tempo esgotado ao conectar ao servidor."),
            )
        } catch (e: InterruptedIOException) {
            val isTimeout = e.message?.contains("timeout", ignoreCase = true) == true
            RawHttpResponse(
                httpCode = 0,
                body = "",
                error = RemoteResult.Error(
                    if (isTimeout) RemoteErrorKind.TIMEOUT else RemoteErrorKind.NETWORK_ERROR,
                    if (isTimeout) "Tempo esgotado ao conectar ao servidor." else "Falha na comunicação com o servidor.",
                ),
            )
        } catch (_: IOException) {
            RawHttpResponse(
                httpCode = 0,
                body = "",
                error = RemoteResult.Error(
                    RemoteErrorKind.NETWORK_ERROR,
                    "Não foi possível conectar ao servidor. Verifique sua internet.",
                ),
            )
        }
    }

    private fun executeCallAsBytes(request: Request): HttpBytesOutcome {
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                when {
                    code == 401 -> HttpBytesOutcome.Unauthorized
                    code in 200..299 -> HttpBytesOutcome.Success(response.body.bytes())
                    else -> HttpBytesOutcome.Error(mapHttpError(code, response.body.string()))
                }
            }
        } catch (_: SocketTimeoutException) {
            HttpBytesOutcome.Error(RemoteResult.Error(RemoteErrorKind.TIMEOUT, "Tempo esgotado ao baixar imagem."))
        } catch (_: IOException) {
            HttpBytesOutcome.Error(RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Falha de rede ao baixar imagem."))
        }
    }

    private fun mapHttpError(code: Int, rawBody: String): RemoteResult.Error {
        val combined = rawBody.lowercase()
        val friendly = when {
            "invite_not_found" in combined -> "Código de convite não encontrado."
            "cannot_add_self" in combined -> "Você não pode adicionar ou convidar a si mesmo."
            "already_friends" in combined -> "Vocês já são amigos."
            "request_already_pending" in combined -> "Já existe uma solicitação pendente para este usuário."
            "user_blocked" in combined -> "Não foi possível completar a ação devido às configurações de bloqueio."
            "invalid_email" in combined -> "Informe um endereço de e-mail válido."
            "invalid_display_name" in combined -> "Informe um nome com pelo menos 2 caracteres."
            "group_not_found" in combined -> "Código do grupo não encontrado."
            "already_in_group" in combined -> "Participante já faz parte deste grupo."
            "invite_already_pending" in combined -> "Já existe um convite pendente para este amigo neste grupo."
            "not_friends" in combined -> "Somente amigos adicionados podem ser convidados diretamente para grupos."
            "forbidden" in combined || code == 403 -> "Você não tem permissão para realizar esta ação."
            "invalid login credentials" in combined -> "E-mail ou senha incorretos."
            "user already registered" in combined -> "Este e-mail já possui cadastro. Tente entrar na sua conta."
            "email not confirmed" in combined -> "Confirme seu e-mail antes de fazer login."
            "password should be at least" in combined -> "A senha deve ter pelo menos 6 caracteres."
            "not_authenticated" in combined || code == 401 -> "Faça login na aba Amigos para acessar os recursos sociais."
            code == 404 -> "Registro ou endpoint não encontrado no servidor."
            code == 429 -> "Muitas solicitações em sequência. Aguarde alguns instantes e tente novamente."
            else -> "Erro ao comunicar com o servidor social (HTTP $code)."
        }

        val kind = when {
            code == 401 || code == 403 || "not_authenticated" in combined || "forbidden" in combined ->
                RemoteErrorKind.INVALID_API_KEY
            code == 429 -> RemoteErrorKind.RATE_LIMITED
            code == 404 || "invite_not_found" in combined || "group_not_found" in combined ->
                RemoteErrorKind.NOT_FOUND
            code in 400..499 -> RemoteErrorKind.PARSE_ERROR
            else -> RemoteErrorKind.NETWORK_ERROR
        }
        return RemoteResult.Error(kind = kind, messagePtBr = friendly)
    }

    private inline fun <reified T> decodeDto(rawJson: String): T? =
        runCatching { json.decodeFromString<T>(rawJson) }.getOrNull()

    private fun RemoteResult<String>.mapUnit(): RemoteResult<Unit> = when (this) {
        is RemoteResult.Success -> RemoteResult.Success(Unit)
        is RemoteResult.Error -> this
    }

    private fun notConfiguredError(): RemoteResult.Error = RemoteResult.Error(
        kind = RemoteErrorKind.MISSING_API_KEY,
        messagePtBr = "Conecte um projeto Supabase para usar Amigos e Grupos.",
    )

    private fun unauthenticatedError(): RemoteResult.Error = RemoteResult.Error(
        kind = RemoteErrorKind.INVALID_API_KEY,
        messagePtBr = "Faça login na aba Amigos para continuar.",
    )

    private fun offlineError(): RemoteResult.Error = RemoteResult.Error(
        kind = RemoteErrorKind.OFFLINE,
        messagePtBr = "Sem conexão com a internet. Os dados em cache continuam visíveis.",
    )

    private fun parseError(): RemoteResult.Error = RemoteResult.Error(
        kind = RemoteErrorKind.PARSE_ERROR,
        messagePtBr = "Não foi possível interpretar a resposta do servidor.",
    )

    private fun kotlinx.serialization.json.JsonObjectBuilder.putIntOrNull(key: String, value: Int?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putDoubleOrNull(key: String, value: Double?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    private inner class RawHttpResponse(
        val httpCode: Int,
        val body: String,
        val error: RemoteResult.Error?,
    ) {
        fun toResult(): RemoteResult<String> {
            if (error != null) return error
            return if (httpCode in 200..299) {
                RemoteResult.Success(body)
            } else {
                mapHttpError(httpCode, body)
            }
        }
    }

    private sealed interface HttpBytesOutcome {
        data class Success(val bytes: ByteArray) : HttpBytesOutcome
        data object Unauthorized : HttpBytesOutcome
        data class Error(val error: RemoteResult.Error) : HttpBytesOutcome
    }

    @Serializable
    private data class SocialProfileRowDto(
        @SerialName("user_id") val userId: String,
        @SerialName("display_name") val displayName: String,
        @SerialName("avatar_url") val avatarUrl: String? = null,
        @SerialName("activity_status") val activityStatus: String = "",
        @SerialName("invite_code") val inviteCode: String = "",
        @SerialName("share_results_enabled") val shareResultsEnabled: Boolean = true,
        @SerialName("share_calories") val shareCalories: Boolean = true,
        @SerialName("share_macros") val shareMacros: Boolean = true,
        @SerialName("share_water") val shareWater: Boolean = true,
        @SerialName("share_body_metrics") val shareBodyMetrics: Boolean = false,
        @SerialName("share_activity_status") val shareActivityStatus: Boolean = true,
        @SerialName("share_meals") val shareMeals: Boolean = true,
        @SerialName("notification_prefs") val notificationPrefs: NotificationPrefsDto = NotificationPrefsDto(),
        @SerialName("last_active_at") val lastActiveAt: String = "",
        @SerialName("updated_at") val updatedAt: String = "",
    ) {
        fun toDomain() = SocialProfile(
            userId = userId,
            displayName = displayName,
            avatarUrl = avatarUrl,
            activityStatus = if (shareActivityStatus) activityStatus else "",
            inviteCode = inviteCode,
            consent = PrivacyConsentSettings(
                shareResultsEnabled = shareResultsEnabled,
                shareCalories = shareCalories,
                shareMacros = shareMacros,
                shareWater = shareWater,
                shareBodyMetrics = shareBodyMetrics,
                shareActivityStatus = shareActivityStatus,
                shareMeals = shareMeals,
            ),
            notificationPreferences = notificationPrefs.toDomain(),
            lastActiveAtIso = lastActiveAt,
            updatedAtIso = updatedAt,
        )
    }

    @Serializable
    private data class NotificationPrefsDto(
        @SerialName("friend_request") val friendRequest: Boolean = true,
        @SerialName("friend_accepted") val friendAccepted: Boolean = true,
        @SerialName("group_invite") val groupInvite: Boolean = true,
        @SerialName("group_member_joined") val groupMemberJoined: Boolean = true,
        @SerialName("friend_result") val friendResult: Boolean = true,
        @SerialName("ranking_changed") val rankingChanged: Boolean = true,
        @SerialName("workout_checkin") val workoutCheckin: Boolean = true,
        @SerialName("workout_nudge") val workoutNudge: Boolean = true,
        @SerialName("meetup_invite") val meetupInvite: Boolean = true,
        @SerialName("meetup_response") val meetupResponse: Boolean = true,
        @SerialName("challenge_created") val challengeCreated: Boolean = true,
    ) {
        fun toDomain() = NotificationPreferences(
            friendRequest = friendRequest,
            friendAccepted = friendAccepted,
            groupInvite = groupInvite,
            groupMemberJoined = groupMemberJoined,
            friendResult = friendResult,
            rankingChanged = rankingChanged,
            workoutCheckin = workoutCheckin,
            workoutNudge = workoutNudge,
            meetupInvite = meetupInvite,
            meetupResponse = meetupResponse,
            challengeCreated = challengeCreated,
        )
    }

    @Serializable
    private data class FriendshipRowDto(
        val id: String,
        @SerialName("user_low_id") val userLowId: String,
        @SerialName("user_high_id") val userHighId: String,
        @SerialName("created_at") val createdAt: String = "",
    )

    @Serializable
    private data class BlockedUserRowDto(
        @SerialName("blocked_id") val blockedId: String,
        @SerialName("created_at") val createdAt: String = "",
    )

    @Serializable
    private data class FriendshipRequestRowDto(
        val id: String,
        @SerialName("sender_id") val senderId: String,
        @SerialName("receiver_id") val receiverId: String,
        val source: String = "code",
        val status: String = "pending",
        @SerialName("created_at") val createdAt: String = "",
    )

    @Serializable
    private data class UserInviteRowDto(
        val id: String,
        @SerialName("invited_email_masked") val invitedEmailMasked: String,
        @SerialName("invite_token") val inviteToken: String,
        val status: String = "pending",
        @SerialName("created_at") val createdAt: String = "",
        @SerialName("expires_at") val expiresAt: String = "",
    )

    @Serializable
    private data class GroupRowDto(
        val id: String,
        val name: String,
        val description: String = "",
        @SerialName("icon_key") val iconKey: String = "avocado",
        @SerialName("image_url") val imageUrl: String? = null,
        @SerialName("invite_code") val inviteCode: String = "",
        @SerialName("is_private") val isPrivate: Boolean = true,
        @SerialName("created_by") val createdBy: String = "",
        @SerialName("created_at") val createdAt: String = "",
        @SerialName("updated_at") val updatedAt: String = "",
    ) {
        fun toDomain() = GroupRemoteDto(
            id = id,
            name = name,
            description = description,
            iconKey = iconKey,
            imageUrl = imageUrl,
            inviteCode = inviteCode,
            isPrivate = isPrivate,
            createdBy = createdBy,
            createdAtIso = createdAt,
            updatedAtIso = updatedAt,
        )
    }

    @Serializable
    private data class GroupMemberRowDto(
        @SerialName("group_id") val groupId: String,
        @SerialName("user_id") val userId: String,
        val role: String = "member",
        @SerialName("joined_at") val joinedAt: String = "",
    )

    @Serializable
    private data class GroupInviteRowDto(
        val id: String,
        @SerialName("group_id") val groupId: String,
        @SerialName("inviter_id") val inviterId: String,
        @SerialName("invitee_id") val inviteeId: String,
        val status: String = "pending",
        @SerialName("created_at") val createdAt: String = "",
    )

    @Serializable
    private data class SharedMealItemDto(
        @SerialName("meal_type") val mealType: String = "",
        @SerialName("entry_type") val entryType: String = "FOOD",
        val title: String = "",
        @SerialName("quantity_label") val quantityLabel: String = "",
        val kcal: Int? = null,
        @SerialName("protein_g") val proteinG: Double? = null,
        @SerialName("carbs_g") val carbsG: Double? = null,
        @SerialName("fat_g") val fatG: Double? = null,
        @SerialName("fiber_g") val fiberG: Double? = null,
        @SerialName("logged_at_ms") val loggedAtMs: Long = 0L,
    ) {
        fun toDomain(): SharedMealItem? {
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) return null
            val parsedMeal = runCatching { MealType.valueOf(mealType.trim().uppercase()) }.getOrNull()
                ?: return null
            val parsedEntry = runCatching { LogEntryType.valueOf(entryType.trim().uppercase()) }
                .getOrDefault(LogEntryType.FOOD)
            return SharedMealItem(
                mealType = parsedMeal,
                entryType = parsedEntry,
                title = cleanTitle,
                quantityLabel = quantityLabel.trim(),
                kcal = kcal,
                proteinG = proteinG,
                carbsG = carbsG,
                fatG = fatG,
                fiberG = fiberG,
                loggedAtEpochMs = loggedAtMs,
            )
        }
    }

    @Serializable
    private data class SharedResultRowDto(
        @SerialName("user_id") val userId: String = "",
        @SerialName("result_date") val resultDate: String = "",
        @SerialName("kcal_consumed") val kcalConsumed: Int? = null,
        @SerialName("calorie_goal") val calorieGoal: Int? = null,
        @SerialName("calorie_goal_met") val calorieGoalMet: Boolean? = null,
        @SerialName("protein_consumed_g") val proteinConsumedG: Double? = null,
        @SerialName("protein_goal_g") val proteinGoalG: Int? = null,
        @SerialName("protein_goal_met") val proteinGoalMet: Boolean? = null,
        @SerialName("carbs_consumed_g") val carbsConsumedG: Double? = null,
        @SerialName("fat_consumed_g") val fatConsumedG: Double? = null,
        @SerialName("fiber_consumed_g") val fiberConsumedG: Double? = null,
        @SerialName("water_consumed_ml") val waterConsumedMl: Int? = null,
        @SerialName("water_goal_ml") val waterGoalMl: Int? = null,
        @SerialName("water_goal_met") val waterGoalMet: Boolean? = null,
        @SerialName("meal_entry_count") val mealEntryCount: Int = 0,
        @SerialName("weight_delta_kg") val weightDeltaKg: Double? = null,
        @SerialName("body_fat_percent") val bodyFatPercent: Double? = null,
        @SerialName("adherence_percent") val adherencePercent: Double? = null,
        @SerialName("goals_met_count") val goalsMetCount: Int = 0,
        @SerialName("goals_evaluated_count") val goalsEvaluatedCount: Int = 0,
        @SerialName("meals_json") val mealsJson: List<SharedMealItemDto>? = null,
        @SerialName("updated_at") val updatedAt: String = "",
    ) {
        fun toDomain() = SharedDailyResult(
            userId = userId,
            resultDate = resultDate,
            kcalConsumed = kcalConsumed,
            calorieGoal = calorieGoal,
            calorieGoalMet = calorieGoalMet,
            proteinConsumedG = proteinConsumedG,
            proteinGoalG = proteinGoalG,
            proteinGoalMet = proteinGoalMet,
            carbsConsumedG = carbsConsumedG,
            fatConsumedG = fatConsumedG,
            fiberConsumedG = fiberConsumedG,
            waterConsumedMl = waterConsumedMl,
            waterGoalMl = waterGoalMl,
            waterGoalMet = waterGoalMet,
            mealEntryCount = mealEntryCount,
            weightDeltaKg = weightDeltaKg,
            bodyFatPercent = bodyFatPercent,
            adherencePercent = adherencePercent,
            goalsMetCount = goalsMetCount,
            goalsEvaluatedCount = goalsEvaluatedCount,
            updatedAtEpochMs = parseIsoEpochMs(updatedAt),
            meals = mealsJson?.mapNotNull { it.toDomain() }.orEmpty(),
        )
    }

    @Serializable
    private data class NotificationRowDto(
        val id: String,
        val type: String,
        @SerialName("actor_id") val actorId: String? = null,
        @SerialName("group_id") val groupId: String? = null,
        val title: String,
        val body: String,
        @SerialName("is_read") val isRead: Boolean = false,
        @SerialName("created_at") val createdAt: String = "",
    ) {
        fun toDomain(): SocialNotificationItem? {
            val parsedType = SocialNotificationType.fromRaw(type) ?: return null
            return SocialNotificationItem(
                id = id,
                type = parsedType,
                actorId = actorId,
                groupId = groupId,
                title = title,
                body = body,
                isRead = isRead,
                createdAtEpochMs = parseIsoEpochMs(createdAt),
            )
        }
    }

    @Serializable
    private data class PreviewInviteCodeDto(
        @SerialName("user_id") val userId: String,
        @SerialName("display_name") val displayName: String,
        @SerialName("avatar_url") val avatarUrl: String? = null,
        @SerialName("activity_status") val activityStatus: String = "",
        @SerialName("relationship_state") val relationshipState: String = "NONE",
    )

    @Serializable
    private data class StatusResponseDto(
        val status: String = "",
    )

    @Serializable
    private data class EmailInviteResponseDto(
        val outcome: String,
        @SerialName("masked_email") val maskedEmail: String,
        @SerialName("invite_token") val inviteToken: String? = null,
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private fun parseIsoEpochMs(iso: String): Long =
            if (iso.isBlank()) 0L else runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
    }
}
