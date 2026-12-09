package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import com.abacatudo.receitas.data.local.normalizeSupabaseProjectUrl
import com.abacatudo.receitas.domain.model.ChallengeCountMode
import com.abacatudo.receitas.domain.model.GroupChallenge
import com.abacatudo.receitas.domain.model.MeetupRsvpStatus
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutCheckin
import com.abacatudo.receitas.domain.model.WorkoutOverrideStatus
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import com.abacatudo.receitas.domain.model.WorkoutSchedule
import com.abacatudo.receitas.domain.model.WorkoutSyncStatus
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
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP puro JVM para os recursos de Agenda de Treinos, Check-in por Foto e Desafios GymBro
 * no Supabase (PostgREST, RPC `SECURITY DEFINER` e Storage privado `checkin-photos`).
 */
class SupabaseWorkoutClient(
    private val configProvider: suspend () -> SupabaseRuntimeConfig,
    private val sessionProvider: suspend () -> StoredSupabaseSession?,
    private val onSessionUpdated: suspend (StoredSupabaseSession) -> Unit = {},
    private val onSessionExpired: suspend () -> Unit = {},
    private val isOnline: () -> Boolean = { true },
    private val okHttpClient: OkHttpClient = SupabaseSocialClient.defaultClient(),
    private val json: Json = SupabaseSocialClient.defaultJson(),
    private val requireHttps: Boolean = true,
    private val nowEpochSecProvider: () -> Long = { System.currentTimeMillis() / 1000L },
) : WorkoutBackendClient {

    private val refreshMutex = Mutex()

    override suspend fun fetchWorkoutSnapshot(): RemoteResult<WorkoutRemoteSnapshot> = coroutineScope {
        val schedulesDef = async { executeAuthenticatedGet("/rest/v1/workout_schedules?select=*") }
        val overridesDef = async { executeAuthenticatedGet("/rest/v1/workout_schedule_overrides?select=*") }
        val checkinsDef = async {
            executeAuthenticatedGet("/rest/v1/workout_checkins?select=*&order=workout_date.desc,created_at.desc&limit=500")
        }
        val checkinGroupsDef = async { executeAuthenticatedGet("/rest/v1/workout_checkin_groups?select=*") }
        val challengesDef = async {
            executeAuthenticatedGet("/rest/v1/group_challenges?select=*&order=created_at.desc")
        }
        val meetupsDef = async {
            executeAuthenticatedGet("/rest/v1/workout_meetups?select=*&order=scheduled_date.asc,scheduled_time.asc")
        }
        val rsvpsDef = async { executeAuthenticatedGet("/rest/v1/workout_meetup_rsvps?select=*") }
        val nudgesDef = async {
            executeAuthenticatedGet("/rest/v1/workout_nudges?select=*&order=nudge_date.desc&limit=200")
        }

        val schedulesRes = schedulesDef.await()
        if (schedulesRes is RemoteResult.Error) return@coroutineScope schedulesRes
        val overridesRes = overridesDef.await()
        if (overridesRes is RemoteResult.Error) return@coroutineScope overridesRes
        val checkinsRes = checkinsDef.await()
        if (checkinsRes is RemoteResult.Error) return@coroutineScope checkinsRes
        val checkinGroupsRes = checkinGroupsDef.await()
        if (checkinGroupsRes is RemoteResult.Error) return@coroutineScope checkinGroupsRes
        val challengesRes = challengesDef.await()
        if (challengesRes is RemoteResult.Error) return@coroutineScope challengesRes
        val meetupsRes = meetupsDef.await()
        if (meetupsRes is RemoteResult.Error) return@coroutineScope meetupsRes
        val rsvpsRes = rsvpsDef.await()
        if (rsvpsRes is RemoteResult.Error) return@coroutineScope rsvpsRes
        val nudgesRes = nudgesDef.await()
        if (nudgesRes is RemoteResult.Error) return@coroutineScope nudgesRes

        val schedules = decodeDto<List<WorkoutScheduleRowDto>>((schedulesRes as RemoteResult.Success).data)
            ?.map { it.toDomain() } ?: return@coroutineScope parseError()
        val overrides = decodeDto<List<WorkoutScheduleOverrideRowDto>>((overridesRes as RemoteResult.Success).data)
            ?.mapNotNull { it.toDomain() } ?: return@coroutineScope parseError()
        val checkinGroups = decodeDto<List<WorkoutCheckinGroupRowDto>>((checkinGroupsRes as RemoteResult.Success).data)
            ?.map { WorkoutCheckinGroupRemoteDto(it.checkinId, it.groupId, it.createdAt) }
            ?: return@coroutineScope parseError()
        val groupsByCheckin = checkinGroups.groupBy { it.checkinId }.mapValues { (_, list) -> list.map { it.groupId } }
        val checkins = decodeDto<List<WorkoutCheckinRowDto>>((checkinsRes as RemoteResult.Success).data)
            ?.map { it.toDomain(groupsByCheckin[it.id].orEmpty()) } ?: return@coroutineScope parseError()
        val challenges = decodeDto<List<GroupChallengeRowDto>>((challengesRes as RemoteResult.Success).data)
            ?.map { it.toDomain() } ?: return@coroutineScope parseError()
        val meetups = decodeDto<List<WorkoutMeetupRowDto>>((meetupsRes as RemoteResult.Success).data)
            ?.map { it.toDomain() } ?: return@coroutineScope parseError()
        val rsvps = decodeDto<List<WorkoutMeetupRsvpRowDto>>((rsvpsRes as RemoteResult.Success).data)
            ?.map { it.toDomain() } ?: return@coroutineScope parseError()
        val nudges = decodeDto<List<WorkoutNudgeRowDto>>((nudgesRes as RemoteResult.Success).data)
            ?.map { it.toDomain() } ?: return@coroutineScope parseError()

        RemoteResult.Success(
            WorkoutRemoteSnapshot(
                schedules = schedules,
                overrides = overrides,
                checkins = checkins,
                checkinGroups = checkinGroups,
                challenges = challenges,
                meetups = meetups,
                meetupRsvps = rsvps,
                nudges = nudges,
            ),
        )
    }

    override suspend fun upsertWorkoutSchedule(schedule: WorkoutSchedule): RemoteResult<WorkoutSchedule> {
        val body = buildJsonObject {
            put(
                "p_planned_weekdays",
                buildJsonArray {
                    schedule.plannedWeekdays.sorted().forEach { add(JsonPrimitive(it)) }
                },
            )
            put("p_weekly_goal", schedule.weeklyGoal.coerceIn(1, 7))
            put("p_reminder_enabled", schedule.reminderEnabled)
            put("p_reminder_time", schedule.reminderTime)
            put("p_share_schedule_with_groups", schedule.shareScheduleWithGroups)
        }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/upsert_workout_schedule", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<WorkoutScheduleRowDto>(res.data)
                ?.let { RemoteResult.Success(it.toDomain()) }
                ?: parseError()
        }
    }

    override suspend fun upsertScheduleOverride(
        targetDate: String,
        status: WorkoutOverrideStatus,
    ): RemoteResult<WorkoutScheduleOverrideRemoteDto> {
        val body = buildJsonObject {
            put("p_target_date", targetDate)
            put("p_status", status.rawValue)
        }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/upsert_workout_schedule_override", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<WorkoutScheduleOverrideRowDto>(res.data)
                ?.toDomain()
                ?.let { RemoteResult.Success(it) }
                ?: parseError()
        }
    }

    override suspend fun deleteScheduleOverride(targetDate: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_target_date", targetDate) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/delete_workout_schedule_override", body).mapUnit()
    }

    override suspend fun uploadCheckinPhoto(storagePath: String, jpegBytes: ByteArray): RemoteResult<String> {
        val cleanPath = storagePath.trimStart('/')
        val res = executeAuthenticatedBinary(
            method = "POST",
            path = "/storage/v1/object/checkin-photos/$cleanPath",
            bytes = jpegBytes,
            contentType = "image/jpeg",
            extraHeaders = mapOf("x-upsert" to "true"),
        )
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> RemoteResult.Success(cleanPath)
        }
    }

    override suspend fun downloadCheckinPhoto(storagePath: String): RemoteResult<ByteArray> {
        val cleanPath = storagePath.trimStart('/')
        return executeAuthenticatedGetBytes("/storage/v1/object/checkin-photos/$cleanPath")
    }

    override suspend fun deleteCheckinPhoto(storagePath: String): RemoteResult<Unit> {
        val cleanPath = storagePath.trimStart('/')
        return executeAuthenticatedWithRefresh { config, token ->
            Request.Builder()
                .url("${config.url}/storage/v1/object/checkin-photos/$cleanPath")
                .delete()
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .build()
        }.mapUnit()
    }

    override suspend fun createWorkoutCheckin(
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
    ): RemoteResult<WorkoutCheckin> {
        val body = buildJsonObject {
            put("p_id", id)
            put("p_workout_date", workoutDate)
            put("p_category", category.rawValue)
            if (durationMin == null) put("p_duration_min", JsonNull) else put("p_duration_min", durationMin)
            put("p_caption", caption.trim().take(240))
            put("p_photo_path", photoPath.trimStart('/'))
            put("p_photo_source", photoSource.rawValue)
            if (exifTakenAtIso.isNullOrBlank()) put("p_exif_taken_at", JsonNull) else put("p_exif_taken_at", exifTakenAtIso.trim())
            put("p_is_retroactive", isRetroactive)
            put(
                "p_group_ids",
                buildJsonArray {
                    groupIds.distinct().forEach { add(JsonPrimitive(it)) }
                },
            )
        }.toString()

        val res = executeAuthenticatedPost("/rest/v1/rpc/create_workout_checkin", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<WorkoutCheckinRowDto>(res.data)
                ?.let { RemoteResult.Success(it.toDomain(groupIds.distinct())) }
                ?: parseError()
        }
    }

    override suspend fun updateWorkoutCheckinGroups(checkinId: String, groupIds: List<String>): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_checkin_id", checkinId)
            put(
                "p_group_ids",
                buildJsonArray {
                    groupIds.distinct().forEach { add(JsonPrimitive(it)) }
                },
            )
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/update_workout_checkin_groups", body).mapUnit()
    }

    override suspend fun deleteWorkoutCheckin(checkinId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_checkin_id", checkinId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/delete_workout_checkin", body).mapUnit()
    }

    override suspend fun createGroupChallenge(
        groupId: String,
        title: String,
        targetCount: Int,
        countMode: ChallengeCountMode,
        startDate: String,
        endDate: String,
    ): RemoteResult<GroupChallenge> {
        val body = buildJsonObject {
            put("p_group_id", groupId)
            put("p_title", title.trim())
            put("p_target_count", targetCount)
            put("p_count_mode", countMode.rawValue)
            put("p_start_date", startDate)
            put("p_end_date", endDate)
        }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/create_group_challenge", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<GroupChallengeRowDto>(res.data)
                ?.let { RemoteResult.Success(it.toDomain()) }
                ?: parseError()
        }
    }

    override suspend fun deleteGroupChallenge(challengeId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_challenge_id", challengeId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/delete_group_challenge", body).mapUnit()
    }

    override suspend fun createWorkoutMeetup(
        groupId: String,
        title: String,
        scheduledDate: String,
        scheduledTime: String,
        locationNote: String,
        inviteeIds: List<String>,
    ): RemoteResult<WorkoutMeetupRemoteDto> {
        val body = buildJsonObject {
            put("p_group_id", groupId)
            put("p_title", title.trim())
            put("p_scheduled_date", scheduledDate)
            put("p_scheduled_time", scheduledTime.trim())
            put("p_location_note", locationNote.trim().take(120))
            put(
                "p_invitee_ids",
                buildJsonArray {
                    inviteeIds.distinct().forEach { add(JsonPrimitive(it)) }
                },
            )
        }.toString()
        val res = executeAuthenticatedPost("/rest/v1/rpc/create_workout_meetup", body)
        return when (res) {
            is RemoteResult.Error -> res
            is RemoteResult.Success -> decodeDto<WorkoutMeetupRowDto>(res.data)
                ?.let { RemoteResult.Success(it.toDomain()) }
                ?: parseError()
        }
    }

    override suspend fun respondWorkoutMeetup(meetupId: String, status: MeetupRsvpStatus): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_meetup_id", meetupId)
            put("p_status", status.rawValue)
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/respond_workout_meetup", body).mapUnit()
    }

    override suspend fun deleteWorkoutMeetup(meetupId: String): RemoteResult<Unit> {
        val body = buildJsonObject { put("p_meetup_id", meetupId) }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/delete_workout_meetup", body).mapUnit()
    }

    override suspend fun sendWorkoutNudge(
        groupId: String,
        targetUserId: String,
        nudgeDate: String,
    ): RemoteResult<Unit> {
        val body = buildJsonObject {
            put("p_group_id", groupId)
            put("p_target_user_id", targetUserId)
            put("p_nudge_date", nudgeDate)
        }.toString()
        return executeAuthenticatedPost("/rest/v1/rpc/send_workout_nudge", body).mapUnit()
    }

    private suspend fun executeAuthenticatedGet(path: String): RemoteResult<String> =
        executeAuthenticatedWithRefresh { config, token ->
            Request.Builder()
                .url("${config.url}$path")
                .get()
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()
        }

    private suspend fun executeAuthenticatedPost(path: String, bodyJson: String): RemoteResult<String> =
        executeAuthenticatedWithRefresh { config, token ->
            Request.Builder()
                .url("${config.url}$path")
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("apikey", config.anonKey)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .build()
        }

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
                    ?: return@withContext expiredSessionError()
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
                        expiredSessionError()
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
    ): RemoteResult<String> {
        val config = validateConfig() ?: return notConfiguredError()
        val session = ensureFreshSession(config) ?: return unauthenticatedError()
        if (!isOnline()) return offlineError()

        return withContext(Dispatchers.IO) {
            val firstRes = executeCallRaw(requestFactory(config, session.accessToken))
            if (firstRes.httpCode == 401) {
                val refreshed = refreshSessionSafe(config, failedAccessToken = session.accessToken)
                if (refreshed == null) {
                    onSessionExpired()
                    return@withContext expiredSessionError()
                }
                val retryRes = executeCallRaw(requestFactory(config, refreshed.accessToken))
                if (retryRes.httpCode == 401) {
                    onSessionExpired()
                    return@withContext expiredSessionError()
                }
                return@withContext retryRes.toResult()
            }
            firstRes.toResult()
        }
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
            executeCallRaw(request).toResult()
        }
        when (raw) {
            is RemoteResult.Error -> null
            is RemoteResult.Success -> {
                val root = runCatching { json.decodeFromString<JsonObject>(raw.data) }.getOrNull() ?: return@withLock null
                val access = (root["access_token"] as? JsonPrimitive)?.content.orEmpty()
                val refresh = (root["refresh_token"] as? JsonPrimitive)?.content.orEmpty().ifBlank { latest.refreshToken }
                val expiresIn = (root["expires_in"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 3600L
                val expiresAt = (root["expires_at"] as? JsonPrimitive)?.content?.toLongOrNull()
                    ?: (nowEpochSecProvider() + expiresIn)
                val userObj = root["user"] as? JsonObject
                val userId = (userObj?.get("id") as? JsonPrimitive)?.content.orEmpty().ifBlank { latest.userId }
                val email = (userObj?.get("email") as? JsonPrimitive)?.content.orEmpty().ifBlank { latest.email }
                if (access.isBlank()) return@withLock null
                val updated = StoredSupabaseSession(
                    accessToken = access,
                    refreshToken = refresh,
                    expiresAtEpochSec = expiresAt,
                    userId = userId,
                    email = email,
                )
                onSessionUpdated(updated)
                updated
            }
        }
    }

    private suspend fun validateConfig(): SupabaseRuntimeConfig? {
        val raw = configProvider()
        val normalizedUrl = normalizeSupabaseProjectUrl(raw.url)
        if (normalizedUrl.isBlank() || raw.anonKey.isBlank()) return null
        val parsed = normalizedUrl.toHttpUrlOrNull() ?: return null
        if (requireHttps && !parsed.isHttps) return null
        return raw.copy(url = normalizedUrl)
    }

    private fun executeCallRaw(request: Request): RawHttpResponse {
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                RawHttpResponse(httpCode = response.code, body = response.body.string(), error = null)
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
            HttpBytesOutcome.Error(RemoteResult.Error(RemoteErrorKind.TIMEOUT, "Tempo esgotado ao baixar foto do treino."))
        } catch (_: IOException) {
            HttpBytesOutcome.Error(RemoteResult.Error(RemoteErrorKind.NETWORK_ERROR, "Falha de rede ao baixar foto do treino."))
        }
    }

    private fun mapHttpError(code: Int, rawBody: String): RemoteResult.Error {
        val combined = rawBody.lowercase()
        val friendly = when {
            "pgrst202" in combined || "pgrst205" in combined || code == 404 ->
                "Recursos de treino ainda não encontrados no Supabase. Aplique a migration de Agenda/Treino no painel."
            "already_nudged_today" in combined ->
                "Você já enviou uma cutucada hoje para este amigo neste grupo."
            "target_schedule_private" in combined ->
                "Este amigo não compartilhou os dias de treino nas configurações."
            "future_workout_date_not_allowed" in combined ->
                "Não é possível confirmar um treino em uma data futura."
            "forbidden_group" in combined || "forbidden" in combined || code == 403 ->
                "Você não tem permissão para realizar esta ação no grupo."
            code == 429 ->
                "Muitas solicitações seguidas. Aguarde alguns instantes."
            else ->
                "Erro ao sincronizar treino com o servidor (HTTP $code)."
        }

        val kind = when {
            code == 401 || code == 403 || "forbidden" in combined -> RemoteErrorKind.INVALID_API_KEY
            code == 429 -> RemoteErrorKind.RATE_LIMITED
            code == 404 || "pgrst202" in combined || "pgrst205" in combined -> RemoteErrorKind.NOT_FOUND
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

    private fun notConfiguredError() = RemoteResult.Error(
        kind = RemoteErrorKind.MISSING_API_KEY,
        messagePtBr = "Conecte um projeto Supabase para sincronizar treinos em grupo.",
    )

    private fun unauthenticatedError() = RemoteResult.Error(
        kind = RemoteErrorKind.INVALID_API_KEY,
        messagePtBr = "Faça login na aba Amigos para sincronizar seus treinos.",
    )

    private fun expiredSessionError() = RemoteResult.Error(
        kind = RemoteErrorKind.INVALID_API_KEY,
        messagePtBr = "Sua sessão expirou. Entre novamente na aba Amigos.",
    )

    private fun offlineError() = RemoteResult.Error(
        kind = RemoteErrorKind.OFFLINE,
        messagePtBr = "Sem internet. O treino foi salvo localmente e será enviado automaticamente.",
    )

    private fun parseError() = RemoteResult.Error(
        kind = RemoteErrorKind.PARSE_ERROR,
        messagePtBr = "Não foi possível interpretar a resposta do servidor.",
    )

    private data class RawHttpResponse(
        val httpCode: Int,
        val body: String,
        val error: RemoteResult.Error?,
    )

    private fun RawHttpResponse.toResult(): RemoteResult<String> {
        if (error != null) return error
        return if (httpCode in 200..299) RemoteResult.Success(body) else mapHttpError(httpCode, body)
    }

    private sealed interface HttpBytesOutcome {
        data class Success(val bytes: ByteArray) : HttpBytesOutcome
        data class Error(val error: RemoteResult.Error) : HttpBytesOutcome
        data object Unauthorized : HttpBytesOutcome
    }

    @Serializable
    private data class WorkoutScheduleRowDto(
        @SerialName("user_id") val userId: String,
        @SerialName("planned_weekdays") val plannedWeekdays: List<Int> = emptyList(),
        @SerialName("weekly_goal") val weeklyGoal: Int = 3,
        @SerialName("reminder_enabled") val reminderEnabled: Boolean = false,
        @SerialName("reminder_time") val reminderTime: String = "18:00",
        @SerialName("share_schedule_with_groups") val shareScheduleWithGroups: Boolean = true,
        @SerialName("updated_at") val updatedAt: String = "",
    ) {
        fun toDomain() = WorkoutSchedule(
            userId = userId,
            plannedWeekdays = plannedWeekdays.filter { it in 1..7 }.toSet(),
            weeklyGoal = weeklyGoal.coerceIn(1, 7),
            reminderEnabled = reminderEnabled,
            reminderTime = reminderTime,
            shareScheduleWithGroups = shareScheduleWithGroups,
            updatedAtIso = updatedAt,
        )
    }

    @Serializable
    private data class WorkoutScheduleOverrideRowDto(
        @SerialName("user_id") val userId: String,
        @SerialName("target_date") val targetDate: String,
        val status: String,
        @SerialName("updated_at") val updatedAt: String = "",
    ) {
        fun toDomain(): WorkoutScheduleOverrideRemoteDto? {
            val st = WorkoutOverrideStatus.fromRaw(status) ?: return null
            return WorkoutScheduleOverrideRemoteDto(userId, targetDate, st, updatedAt)
        }
    }

    @Serializable
    private data class WorkoutCheckinRowDto(
        val id: String,
        @SerialName("user_id") val userId: String,
        @SerialName("workout_date") val workoutDate: String,
        val category: String,
        @SerialName("duration_min") val durationMin: Int? = null,
        val caption: String = "",
        @SerialName("photo_path") val photoPath: String,
        @SerialName("photo_source") val photoSource: String,
        @SerialName("exif_taken_at") val exifTakenAt: String? = null,
        @SerialName("is_retroactive") val isRetroactive: Boolean = false,
        @SerialName("created_at") val createdAt: String = "",
        @SerialName("updated_at") val updatedAt: String = "",
    ) {
        fun toDomain(groupIds: List<String>) = WorkoutCheckin(
            id = id,
            userId = userId,
            workoutDate = workoutDate,
            category = WorkoutCategory.fromRaw(category),
            durationMin = durationMin,
            caption = caption,
            localPhotoPath = null,
            remotePhotoPath = photoPath,
            photoSource = WorkoutPhotoSource.fromRaw(photoSource),
            exifTakenAtIso = exifTakenAt,
            isRetroactive = isRetroactive,
            syncStatus = WorkoutSyncStatus.SYNCED,
            lastSyncError = null,
            createdAtIso = createdAt,
            updatedAtIso = updatedAt,
            groupIds = groupIds,
        )
    }

    @Serializable
    private data class WorkoutCheckinGroupRowDto(
        @SerialName("checkin_id") val checkinId: String,
        @SerialName("group_id") val groupId: String,
        @SerialName("created_at") val createdAt: String = "",
    )

    @Serializable
    private data class GroupChallengeRowDto(
        val id: String,
        @SerialName("group_id") val groupId: String,
        @SerialName("created_by") val createdBy: String,
        val title: String,
        @SerialName("target_count") val targetCount: Int,
        @SerialName("count_mode") val countMode: String = "unique_days",
        @SerialName("start_date") val startDate: String,
        @SerialName("end_date") val endDate: String,
        val status: String = "active",
        @SerialName("created_at") val createdAt: String = "",
    ) {
        fun toDomain() = GroupChallenge(
            id = id,
            groupId = groupId,
            createdBy = createdBy,
            title = title,
            targetCount = targetCount,
            countMode = ChallengeCountMode.fromRaw(countMode),
            startDate = startDate,
            endDate = endDate,
            status = status,
            createdAtIso = createdAt,
        )
    }

    @Serializable
    private data class WorkoutMeetupRowDto(
        val id: String,
        @SerialName("group_id") val groupId: String,
        @SerialName("creator_id") val creatorId: String,
        val title: String,
        @SerialName("scheduled_date") val scheduledDate: String,
        @SerialName("scheduled_time") val scheduledTime: String,
        @SerialName("location_note") val locationNote: String = "",
        @SerialName("created_at") val createdAt: String = "",
    ) {
        fun toDomain() = WorkoutMeetupRemoteDto(
            id = id,
            groupId = groupId,
            creatorId = creatorId,
            title = title,
            scheduledDate = scheduledDate,
            scheduledTime = scheduledTime,
            locationNote = locationNote,
            createdAtIso = createdAt,
        )
    }

    @Serializable
    private data class WorkoutMeetupRsvpRowDto(
        @SerialName("meetup_id") val meetupId: String,
        @SerialName("user_id") val userId: String,
        val status: String,
        @SerialName("responded_at") val respondedAt: String = "",
    ) {
        fun toDomain() = WorkoutMeetupRsvpRemoteDto(
            meetupId = meetupId,
            userId = userId,
            status = MeetupRsvpStatus.fromRaw(status),
            respondedAtIso = respondedAt,
        )
    }

    @Serializable
    private data class WorkoutNudgeRowDto(
        @SerialName("sender_id") val senderId: String,
        @SerialName("target_user_id") val targetUserId: String,
        @SerialName("group_id") val groupId: String,
        @SerialName("nudge_date") val nudgeDate: String,
        @SerialName("created_at") val createdAt: String = "",
    ) {
        fun toDomain() = WorkoutNudgeRemoteDto(
            senderId = senderId,
            targetUserId = targetUserId,
            groupId = groupId,
            nudgeDate = nudgeDate,
            createdAtIso = createdAt,
        )
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
