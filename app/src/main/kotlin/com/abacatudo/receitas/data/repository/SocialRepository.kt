package com.abacatudo.receitas.data.repository

import com.abacatudo.receitas.data.local.SettingsDataStore
import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import com.abacatudo.receitas.data.local.dao.SocialDao
import com.abacatudo.receitas.data.local.entity.BlockedUserCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipRequestCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupMemberCacheEntity
import com.abacatudo.receitas.data.local.entity.SharedResultCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialNotificationCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialProfileCacheEntity
import com.abacatudo.receitas.data.local.entity.UserInviteCacheEntity
import com.abacatudo.receitas.data.remote.AuthResult
import com.abacatudo.receitas.data.remote.GroupRemoteDto
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.SocialBackendClient
import com.abacatudo.receitas.data.remote.SocialRemoteSnapshot
import com.abacatudo.receitas.data.remote.SupabaseRealtimeClient
import com.abacatudo.receitas.domain.calculator.GroupRankingCalculator
import com.abacatudo.receitas.domain.model.BlockedUserItem
import com.abacatudo.receitas.domain.model.EmailInviteResult
import com.abacatudo.receitas.domain.model.FriendDailyMealsItem
import com.abacatudo.receitas.domain.model.FriendSummary
import com.abacatudo.receitas.domain.model.FriendshipRequestItem
import com.abacatudo.receitas.domain.model.GroupInviteItem
import com.abacatudo.receitas.domain.model.GroupMemberItem
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.GroupSummary
import com.abacatudo.receitas.domain.model.InviteCodePreview
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SharedMealItem
import com.abacatudo.receitas.domain.model.SocialNotificationItem
import com.abacatudo.receitas.domain.model.SocialNotificationType
import com.abacatudo.receitas.domain.model.SocialProfile
import com.abacatudo.receitas.domain.model.UserInviteItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/** Visão reativa completa dos dados sociais em cache para a aba Amigos. */
data class SocialDashboardData(
    val config: SupabaseRuntimeConfig,
    val session: StoredSupabaseSession?,
    val myProfile: SocialProfile?,
    val friends: List<FriendSummary>,
    val incomingFriendRequests: List<FriendshipRequestItem>,
    val outgoingFriendRequests: List<FriendshipRequestItem>,
    val pendingEmailInvites: List<UserInviteItem>,
    val blockedUsers: List<BlockedUserItem>,
    val groups: List<GroupSummary>,
    val incomingGroupInvites: List<GroupInviteItem>,
    val notifications: List<SocialNotificationItem>,
    val pendingSyncCount: Int,
    val mealFeedEntries: List<FriendDailyMealsItem> = emptyList(),
) {
    val unreadNotificationsCount: Int
        get() = notifications.count { !it.isRead }

    val pendingInvitesCount: Int
        get() = incomingFriendRequests.size + incomingGroupInvites.size
}

/** Dados reativos em cache de um grupo privado e seus participantes/resultados reais. */
data class GroupDetailData(
    val myUserId: String,
    val group: GroupSummary,
    val members: List<GroupMemberItem>,
    val sharedResults: List<SharedDailyResult>,
    val friendsNotInGroup: List<SocialProfile>,
)

/** Repositório central para Amigos, Grupos Privados, Autenticação, Cache Room e Storage de Avatares. */
class SocialRepository(
    private val socialDao: SocialDao,
    private val backend: SocialBackendClient,
    private val sessionFlow: Flow<StoredSupabaseSession?>,
    private val configFlow: Flow<SupabaseRuntimeConfig>,
    private val saveSession: suspend (StoredSupabaseSession) -> Unit,
    private val clearSession: suspend () -> Unit,
    private val saveConfigOverride: suspend (String, String) -> Unit,
    private val clearConfigOverride: suspend () -> Unit,
    private val avatarCacheDir: File? = null,
    private val realtimeClient: SupabaseRealtimeClient? = null,
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
) {
    constructor(
        socialDao: SocialDao,
        backend: SocialBackendClient,
        settingsDataStore: SettingsDataStore,
        avatarCacheDir: File?,
        realtimeClient: SupabaseRealtimeClient?,
        json: Json,
    ) : this(
        socialDao = socialDao,
        backend = backend,
        sessionFlow = settingsDataStore.supabaseSessionFlow,
        configFlow = settingsDataStore.supabaseConfigFlow,
        saveSession = settingsDataStore::saveSupabaseSession,
        clearSession = settingsDataStore::clearSupabaseSession,
        saveConfigOverride = settingsDataStore::saveSupabaseConfigOverride,
        clearConfigOverride = settingsDataStore::clearSupabaseConfigOverride,
        avatarCacheDir = avatarCacheDir,
        realtimeClient = realtimeClient,
        json = json,
    )

    private val avatarCacheRevision = MutableStateFlow(0)
    val avatarVersionFlow: Flow<Int> = avatarCacheRevision

    fun observeConfig(): Flow<SupabaseRuntimeConfig> = configFlow

    fun observeSession(): Flow<StoredSupabaseSession?> = sessionFlow

    fun observeUnreadBadgeCount(): Flow<Int> = combine(
        sessionFlow,
        socialDao.observeNotifications(),
        socialDao.observeFriendshipRequests(),
        socialDao.observeGroupInvites(),
    ) { session, notifications, friendReqs, groupInvites ->
        if (session == null) return@combine 0
        val unreadNotifs = notifications.count { !it.isRead }
        val pendingFriend = friendReqs.count { it.status == "pending" && it.receiverId == session.userId }
        val pendingGroup = groupInvites.count { it.status == "pending" && it.inviteeId == session.userId }
        unreadNotifs + pendingFriend + pendingGroup
    }

    fun observeDashboardData(): Flow<SocialDashboardData> {
        val coreFlow = combine(
            configFlow,
            sessionFlow,
            socialDao.observeAllProfiles(),
            socialDao.observeFriendships(),
            socialDao.observeBlockedUsers(),
        ) { config, session, profiles, friendships, blocked ->
            CoreBundle(config, session, profiles, friendships, blocked)
        }
        val requestAndGroupFlow = combine(
            socialDao.observeFriendshipRequests(),
            socialDao.observeUserInvites(),
            socialDao.observeGroups(),
            socialDao.observeGroupInvites(),
            socialDao.observeAllSharedResults(),
        ) { friendReqs, userInvites, groups, groupInvites, sharedResults ->
            SecondaryBundle(friendReqs, userInvites, groups, groupInvites, sharedResults)
        }
        return combine(
            coreFlow,
            requestAndGroupFlow,
            socialDao.observeNotifications(),
            socialDao.observePendingSyncCount(),
        ) { core, sec, notifications, pendingSync ->
            val myUid = core.session?.userId.orEmpty()
            val profileMap = core.profiles.associate { it.userId to it.toDomain(json) }
            val myProfile = if (myUid.isNotBlank()) profileMap[myUid] else null
            val today = todayProvider()
            val last7Start = today.minusDays(6).toString()
            val todayStr = today.toString()

            val resultsByUser = sec.sharedResults
                .map { it.toDomain(json) }
                .groupBy { it.userId }

            val friends = core.friendships.map { friendship ->
                val profile = profileMap[friendship.friendUserId] ?: SocialProfile(
                    userId = friendship.friendUserId,
                    displayName = "Participante",
                )
                val userResults = resultsByUser[friendship.friendUserId].orEmpty()
                    .filter { it.resultDate <= todayStr }
                    .sortedBy { it.resultDate }
                val latest = userResults.lastOrNull()
                val streak = GroupRankingCalculator.computeBestGoalStreak(userResults)
                val loggedLast7 = userResults.count { it.resultDate in last7Start..todayStr }
                FriendSummary(
                    friendshipId = friendship.id,
                    profile = profile,
                    latestResult = latest,
                    activeStreakDays = streak,
                    loggedDaysLast7 = loggedLast7,
                    recentResults = userResults.sortedByDescending { it.resultDate }.take(30),
                )
            }.sortedBy { it.profile.displayName.lowercase() }

            val friendIds = core.friendships.map { it.friendUserId }.toSet()
            val mealFeedEntries = resultsByUser
                .asSequence()
                .filter { (userId, _) -> userId == myUid || userId in friendIds }
                .flatMap { (userId, userResults) ->
                    val profile = profileMap[userId] ?: SocialProfile(
                        userId = userId,
                        displayName = if (userId == myUid) "Você" else "Participante",
                    )
                    if (!profile.consent.shareResultsEnabled || !profile.consent.shareMeals) {
                        emptySequence()
                    } else {
                        userResults.asSequence()
                            .filter { it.resultDate <= todayStr && it.meals.isNotEmpty() }
                            .map { res ->
                                FriendDailyMealsItem(
                                    profile = profile,
                                    isMe = userId == myUid,
                                    result = res,
                                )
                            }
                    }
                }
                .sortedWith(
                    compareByDescending<FriendDailyMealsItem> { it.result.resultDate }
                        .thenByDescending { it.result.updatedAtEpochMs },
                )
                .toList()

            val pendingRequests = sec.friendReqs.filter { it.status == "pending" }.map { req ->
                val isIncoming = req.receiverId == myUid
                val otherId = if (isIncoming) req.senderId else req.receiverId
                val knownProfile = profileMap[otherId]
                FriendshipRequestItem(
                    id = req.id,
                    senderId = req.senderId,
                    receiverId = req.receiverId,
                    otherUserName = knownProfile?.displayName ?: req.otherUserName,
                    otherUserAvatarUrl = knownProfile?.avatarUrl ?: req.otherUserAvatarUrl,
                    source = req.source,
                    isIncoming = isIncoming,
                    createdAtIso = req.createdAtIso,
                )
            }

            SocialDashboardData(
                config = core.config,
                session = core.session,
                myProfile = myProfile,
                friends = friends,
                incomingFriendRequests = pendingRequests.filter { it.isIncoming },
                outgoingFriendRequests = pendingRequests.filter { !it.isIncoming },
                pendingEmailInvites = sec.userInvites.filter { it.status == "pending" }.map {
                    UserInviteItem(it.id, it.invitedEmailMasked, it.inviteToken, it.status, it.createdAtIso, it.expiresAtIso)
                },
                blockedUsers = core.blocked.map {
                    BlockedUserItem(it.blockedUserId, it.displayName, it.createdAtIso)
                },
                groups = sec.groups.map { it.toDomain() },
                incomingGroupInvites = sec.groupInvites
                    .filter { it.status == "pending" && it.inviteeId == myUid }
                    .map {
                        GroupInviteItem(
                            id = it.id,
                            groupId = it.groupId,
                            groupName = it.groupName,
                            groupIconKey = it.groupIconKey,
                            inviterId = it.inviterId,
                            inviterName = profileMap[it.inviterId]?.displayName ?: it.inviterName,
                            createdAtIso = it.createdAtIso,
                        )
                    },
                notifications = notifications.mapNotNull { it.toDomain() },
                pendingSyncCount = pendingSync,
                mealFeedEntries = mealFeedEntries,
            )
        }
    }

    fun observeGroupDetailData(groupId: String): Flow<GroupDetailData?> {
        val primary = combine(
            sessionFlow,
            socialDao.observeGroup(groupId),
            socialDao.observeGroupMembers(groupId),
            socialDao.observeAllProfiles(),
            socialDao.observeFriendships(),
        ) { session, group, members, profiles, friendships ->
            GroupDetailCoreBundle(session, group, members, profiles, friendships)
        }
        return combine(
            primary,
            socialDao.observeAllSharedResults(),
        ) { bundle, allResults ->
            val myUid = bundle.session?.userId ?: return@combine null
            val groupEntity = bundle.group ?: return@combine null
            val profileMap = bundle.profiles.associate { it.userId to it.toDomain(json) }

            val memberIds = bundle.members.map { it.userId }.toSet()
            val memberItems = bundle.members.map { gm ->
                val prof = profileMap[gm.userId] ?: SocialProfile(
                    userId = gm.userId,
                    displayName = "Participante",
                )
                GroupMemberItem(
                    groupId = groupId,
                    profile = prof,
                    role = GroupRole.fromRaw(gm.role),
                    joinedAtIso = gm.joinedAtIso,
                )
            }

            val groupResults = allResults
                .filter { it.userId in memberIds }
                .map { it.toDomain(json) }

            val friendsNotInGroup = bundle.friendships
                .mapNotNull { fr -> profileMap[fr.friendUserId] }
                .filter { it.userId !in memberIds }
                .sortedBy { it.displayName.lowercase() }

            GroupDetailData(
                myUserId = myUid,
                group = groupEntity.toDomain(),
                members = memberItems,
                sharedResults = groupResults,
                friendsNotInGroup = friendsNotInGroup,
            )
        }
    }

    suspend fun saveRuntimeConfig(url: String, anonKey: String) {
        saveConfigOverride(url, anonKey)
    }

    suspend fun clearRuntimeConfig() {
        clearConfigOverride()
    }

    suspend fun signIn(email: String, password: String): RemoteResult<AuthResult> {
        val res = backend.signIn(email, password)
        if (res is RemoteResult.Success && !res.data.requiresEmailConfirmation) {
            saveSession(res.data.session)
            connectRealtimeIfReady(res.data.session)
            backend.ensureProfile(null)
            refreshSnapshot()
        }
        return res
    }

    suspend fun signUp(email: String, password: String, displayName: String): RemoteResult<AuthResult> {
        val res = backend.signUp(email, password, displayName)
        if (res is RemoteResult.Success && !res.data.requiresEmailConfirmation) {
            saveSession(res.data.session)
            connectRealtimeIfReady(res.data.session)
            backend.ensureProfile(displayName)
            refreshSnapshot()
        }
        return res
    }

    suspend fun signOut() {
        realtimeClient?.disconnect()
        runCatching { backend.signOut() }
        clearSession()
        socialDao.clearAllSocialCache()
        clearAvatarDiskCache()
    }

    suspend fun refreshSnapshot(): RemoteResult<Unit> {
        val session = sessionFlow.first()
            ?: return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Faça login para sincronizar.")
        val snapshotRes = backend.fetchFullSnapshot()
        if (snapshotRes is RemoteResult.Error) return snapshotRes
        val snapshot = (snapshotRes as RemoteResult.Success).data

        // Garante criação do perfil caso ainda não exista no snapshot
        val resolvedSnapshot = if (snapshot.profiles.none { it.userId == session.userId }) {
            backend.ensureProfile(null)
            when (val retry = backend.fetchFullSnapshot()) {
                is RemoteResult.Success -> retry.data
                is RemoteResult.Error -> snapshot
            }
        } else {
            snapshot
        }

        persistSnapshot(session.userId, resolvedSnapshot)
        return RemoteResult.Success(Unit)
    }

    suspend fun updateProfileAndPrivacy(
        displayName: String,
        activityStatus: String,
        avatarUrl: String?,
        consent: PrivacyConsentSettings,
        notificationPreferences: NotificationPreferences,
    ): RemoteResult<SocialProfile> {
        val res = backend.updateProfile(
            displayName = displayName,
            activityStatus = activityStatus,
            avatarUrl = avatarUrl,
            consent = consent,
            notificationPreferences = notificationPreferences,
        )
        if (res is RemoteResult.Success) {
            socialDao.insertProfiles(listOf(res.data.toCacheEntity(json)))
            refreshSnapshot()
        }
        return res
    }

    suspend fun uploadMyAvatar(jpegBytes: ByteArray): RemoteResult<SocialProfile> {
        val session = sessionFlow.first()
            ?: return RemoteResult.Error(RemoteErrorKind.INVALID_API_KEY, "Faça login para enviar foto.")
        val current = socialDao.observeProfile(session.userId).first()?.toDomain(json)
            ?: SocialProfile(userId = session.userId, displayName = "Participante")
        val path = "users/${session.userId}.jpg"
        val uploadRes = backend.uploadAvatar(path, jpegBytes)
        if (uploadRes is RemoteResult.Error) return uploadRes

        writeAvatarCacheFile(path, jpegBytes)
        avatarCacheRevision.update { it + 1 }

        return updateProfileAndPrivacy(
            displayName = current.displayName,
            activityStatus = current.activityStatus,
            avatarUrl = path,
            consent = current.consent,
            notificationPreferences = current.notificationPreferences,
        )
    }

    suspend fun uploadGroupAvatar(groupId: String, jpegBytes: ByteArray): RemoteResult<GroupRemoteDto> {
        val currentGroup = socialDao.observeGroup(groupId).first()
            ?: return RemoteResult.Error(RemoteErrorKind.NOT_FOUND, "Grupo não encontrado.")
        val path = "groups/$groupId.jpg"
        val uploadRes = backend.uploadAvatar(path, jpegBytes)
        if (uploadRes is RemoteResult.Error) return uploadRes

        writeAvatarCacheFile(path, jpegBytes)
        avatarCacheRevision.update { it + 1 }

        return updateGroup(
            groupId = groupId,
            name = currentGroup.name,
            description = currentGroup.description,
            iconKey = currentGroup.iconKey,
            imageUrl = path,
        )
    }

    suspend fun loadAvatarBytes(objectPath: String): ByteArray? {
        if (objectPath.isBlank()) return null
        val cachedFile = resolveAvatarCacheFile(objectPath)
        if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 0L) {
            return runCatching { cachedFile.readBytes() }.getOrNull()
        }
        return when (val res = backend.downloadAvatarBytes(objectPath)) {
            is RemoteResult.Success -> {
                writeAvatarCacheFile(objectPath, res.data)
                res.data
            }
            is RemoteResult.Error -> null
        }
    }

    suspend fun previewInviteCode(code: String): RemoteResult<InviteCodePreview> =
        backend.previewInviteCode(code)

    suspend fun requestFriendByCode(code: String): RemoteResult<String> {
        val res = backend.requestFriendByCode(code)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun requestOrInviteByEmail(email: String): RemoteResult<EmailInviteResult> {
        val res = backend.requestOrInviteByEmail(email)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun respondFriendRequest(requestId: String, accept: Boolean): RemoteResult<Unit> {
        val res = backend.respondFriendRequest(requestId, accept)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun removeFriend(friendUserId: String): RemoteResult<Unit> {
        val res = backend.removeFriend(friendUserId)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun blockUser(targetUserId: String): RemoteResult<Unit> {
        val res = backend.blockUser(targetUserId)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun unblockUser(targetUserId: String): RemoteResult<Unit> {
        val res = backend.unblockUser(targetUserId)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun cancelUserInvite(inviteId: String): RemoteResult<Unit> {
        val res = backend.cancelUserInvite(inviteId)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun createGroup(
        name: String,
        description: String,
        iconKey: String,
        imageBytes: ByteArray? = null,
    ): RemoteResult<GroupRemoteDto> {
        val createRes = backend.createGroup(name, description, iconKey, imageUrl = null)
        if (createRes is RemoteResult.Error) return createRes
        var group = (createRes as RemoteResult.Success).data
        if (imageBytes != null && imageBytes.isNotEmpty()) {
            val path = "groups/${group.id}.jpg"
            val up = backend.uploadAvatar(path, imageBytes)
            if (up is RemoteResult.Success) {
                writeAvatarCacheFile(path, imageBytes)
                val upd = backend.updateGroup(group.id, name, description, iconKey, path)
                if (upd is RemoteResult.Success) group = upd.data
            }
        }
        refreshSnapshot()
        return RemoteResult.Success(group)
    }

    suspend fun updateGroup(
        groupId: String,
        name: String,
        description: String,
        iconKey: String,
        imageUrl: String?,
    ): RemoteResult<GroupRemoteDto> {
        val res = backend.updateGroup(groupId, name, description, iconKey, imageUrl)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun joinGroupByCode(code: String): RemoteResult<GroupRemoteDto> {
        val res = backend.joinGroupByCode(code)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun inviteFriendToGroup(groupId: String, friendUserId: String): RemoteResult<Unit> {
        val res = backend.inviteFriendToGroup(groupId, friendUserId)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun respondGroupInvite(inviteId: String, accept: Boolean): RemoteResult<Unit> {
        val res = backend.respondGroupInvite(inviteId, accept)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun updateGroupMemberRole(
        groupId: String,
        targetUserId: String,
        role: GroupRole,
    ): RemoteResult<Unit> {
        val res = backend.updateGroupMemberRole(groupId, targetUserId, role)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun removeGroupMember(groupId: String, targetUserId: String): RemoteResult<Unit> {
        val res = backend.removeGroupMember(groupId, targetUserId)
        if (res is RemoteResult.Success) refreshSnapshot()
        return res
    }

    suspend fun leaveGroup(groupId: String): RemoteResult<Unit> {
        val res = backend.leaveGroup(groupId)
        if (res is RemoteResult.Success) {
            socialDao.deleteGroupCascade(groupId)
            refreshSnapshot()
        }
        return res
    }

    suspend fun markAllNotificationsRead(): RemoteResult<Unit> {
        socialDao.markAllNotificationsRead()
        return backend.markNotificationsRead(null)
    }

    suspend fun markNotificationRead(notificationId: String): RemoteResult<Unit> {
        socialDao.markNotificationRead(notificationId)
        return backend.markNotificationsRead(listOf(notificationId))
    }

    suspend fun syncSingleDayResult(
        userId: String,
        date: String,
        resultOrNull: SharedDailyResult?,
    ): RemoteResult<Unit> {
        return if (resultOrNull == null) {
            val res = backend.deleteSharedResult(date)
            if (res is RemoteResult.Success) {
                socialDao.deleteSharedResult(userId, date)
            }
            res
        } else {
            when (val res = backend.upsertSharedResult(resultOrNull)) {
                is RemoteResult.Error -> res
                is RemoteResult.Success -> {
                    val saved = res.data
                    if (saved != null) {
                        socialDao.upsertSharedResults(listOf(saved.toCacheEntity(json)))
                    } else {
                        socialDao.deleteSharedResult(userId, date)
                    }
                    RemoteResult.Success(Unit)
                }
            }
        }
    }

    private suspend fun connectRealtimeIfReady(session: StoredSupabaseSession) {
        val config = configFlow.first()
        if (config.isConfigured && session.accessToken.isNotBlank()) {
            realtimeClient?.connect(config, session.accessToken)
        }
    }

    private suspend fun persistSnapshot(myUserId: String, snapshot: SocialRemoteSnapshot) {
        val profileMap = snapshot.profiles.associateBy { it.userId }
        val groupMap = snapshot.groups.associateBy { it.id }

        val profileEntities = snapshot.profiles.map { it.toCacheEntity(json) }
        val friendshipEntities = snapshot.friendships.map { fr ->
            val friendId = if (fr.userLowId == myUserId) fr.userHighId else fr.userLowId
            FriendshipCacheEntity(
                id = fr.id,
                friendUserId = friendId,
                createdAtIso = fr.createdAtIso,
            )
        }
        val blockedEntities = snapshot.blockedUsers.map { bu ->
            BlockedUserCacheEntity(
                blockedUserId = bu.blockedUserId,
                displayName = profileMap[bu.blockedUserId]?.displayName ?: "Usuário bloqueado",
                createdAtIso = bu.createdAtIso,
            )
        }
        val friendReqEntities = snapshot.friendshipRequests.map { req ->
            val otherId = if (req.receiverId == myUserId) req.senderId else req.receiverId
            val other = profileMap[otherId]
            FriendshipRequestCacheEntity(
                id = req.id,
                senderId = req.senderId,
                receiverId = req.receiverId,
                otherUserName = other?.displayName ?: "Participante",
                otherUserAvatarUrl = other?.avatarUrl,
                source = req.source,
                status = req.status,
                createdAtIso = req.createdAtIso,
            )
        }
        val inviteEntities = snapshot.userInvites.map { inv ->
            UserInviteCacheEntity(
                id = inv.id,
                invitedEmailMasked = inv.invitedEmailMasked,
                inviteToken = inv.inviteToken,
                status = inv.status,
                createdAtIso = inv.createdAtIso,
                expiresAtIso = inv.expiresAtIso,
            )
        }
        val membersByGroup = snapshot.groupMembers.groupBy { it.groupId }
        val groupEntities = snapshot.groups.map { g ->
            val members = membersByGroup[g.id].orEmpty()
            val myRole = members.firstOrNull { it.userId == myUserId }?.role ?: GroupRole.MEMBER
            GroupCacheEntity(
                id = g.id,
                name = g.name,
                description = g.description,
                iconKey = g.iconKey,
                imageUrl = g.imageUrl,
                inviteCode = g.inviteCode,
                isPrivate = g.isPrivate,
                createdBy = g.createdBy,
                myRole = myRole.rawValue,
                memberCount = members.size,
                createdAtIso = g.createdAtIso,
                updatedAtIso = g.updatedAtIso,
            )
        }
        val groupMemberEntities = snapshot.groupMembers.map { gm ->
            GroupMemberCacheEntity(
                groupId = gm.groupId,
                userId = gm.userId,
                role = gm.role.rawValue,
                joinedAtIso = gm.joinedAtIso,
            )
        }
        val groupInviteEntities = snapshot.groupInvites.map { gi ->
            val g = groupMap[gi.groupId]
            val inviter = profileMap[gi.inviterId]
            GroupInviteCacheEntity(
                id = gi.id,
                groupId = gi.groupId,
                groupName = g?.name ?: "Grupo privado",
                groupIconKey = g?.iconKey ?: "avocado",
                inviterId = gi.inviterId,
                inviterName = inviter?.displayName ?: "Participante",
                inviteeId = gi.inviteeId,
                status = gi.status,
                createdAtIso = gi.createdAtIso,
            )
        }
        val sharedResultEntities = snapshot.sharedResults.map { it.toCacheEntity(json) }
        val notificationEntities = snapshot.notifications.map { n ->
            SocialNotificationCacheEntity(
                id = n.id,
                type = n.type.rawValue,
                actorId = n.actorId,
                groupId = n.groupId,
                title = n.title,
                body = n.body,
                isRead = n.isRead,
                createdAtEpochMs = n.createdAtEpochMs,
            )
        }

        socialDao.replaceSocialSnapshot(
            profiles = profileEntities,
            friendships = friendshipEntities,
            blockedUsers = blockedEntities,
            friendshipRequests = friendReqEntities,
            userInvites = inviteEntities,
            groups = groupEntities,
            groupMembers = groupMemberEntities,
            groupInvites = groupInviteEntities,
            sharedResults = sharedResultEntities,
            notifications = notificationEntities,
        )
    }

    private fun resolveAvatarCacheFile(objectPath: String): File? {
        val dir = avatarCacheDir ?: return null
        val safeName = objectPath.replace('/', '_').replace("..", "_")
        return File(dir, safeName)
    }

    private suspend fun writeAvatarCacheFile(objectPath: String, bytes: ByteArray) {
        val file = resolveAvatarCacheFile(objectPath) ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            }
        }
    }

    private suspend fun clearAvatarDiskCache() {
        val dir = avatarCacheDir ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private data class CoreBundle(
        val config: SupabaseRuntimeConfig,
        val session: StoredSupabaseSession?,
        val profiles: List<SocialProfileCacheEntity>,
        val friendships: List<FriendshipCacheEntity>,
        val blocked: List<BlockedUserCacheEntity>,
    )

    private data class SecondaryBundle(
        val friendReqs: List<FriendshipRequestCacheEntity>,
        val userInvites: List<UserInviteCacheEntity>,
        val groups: List<GroupCacheEntity>,
        val groupInvites: List<GroupInviteCacheEntity>,
        val sharedResults: List<SharedResultCacheEntity>,
    )

    private data class GroupDetailCoreBundle(
        val session: StoredSupabaseSession?,
        val group: GroupCacheEntity?,
        val members: List<GroupMemberCacheEntity>,
        val profiles: List<SocialProfileCacheEntity>,
        val friendships: List<FriendshipCacheEntity>,
    )
}

private fun SocialProfileCacheEntity.toDomain(json: Json): SocialProfile {
    val prefs = runCatching {
        json.decodeFromString<NotificationPreferences>(notificationPrefsJson)
    }.getOrDefault(NotificationPreferences())
    return SocialProfile(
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
        notificationPreferences = prefs,
        lastActiveAtIso = lastActiveAtIso,
        updatedAtIso = updatedAtIso,
    )
}

private fun SocialProfile.toCacheEntity(json: Json): SocialProfileCacheEntity = SocialProfileCacheEntity(
    userId = userId,
    displayName = displayName,
    avatarUrl = avatarUrl,
    activityStatus = activityStatus,
    inviteCode = inviteCode,
    shareResultsEnabled = consent.shareResultsEnabled,
    shareCalories = consent.shareCalories,
    shareMacros = consent.shareMacros,
    shareWater = consent.shareWater,
    shareBodyMetrics = consent.shareBodyMetrics,
    shareActivityStatus = consent.shareActivityStatus,
    notificationPrefsJson = json.encodeToString(notificationPreferences),
    lastActiveAtIso = lastActiveAtIso,
    updatedAtIso = updatedAtIso,
    shareMeals = consent.shareMeals,
)

private fun GroupCacheEntity.toDomain(): GroupSummary = GroupSummary(
    id = id,
    name = name,
    description = description,
    iconKey = iconKey,
    imageUrl = imageUrl,
    inviteCode = inviteCode,
    isPrivate = isPrivate,
    createdBy = createdBy,
    myRole = GroupRole.fromRaw(myRole),
    memberCount = memberCount,
    createdAtIso = createdAtIso,
    updatedAtIso = updatedAtIso,
)

private fun SharedResultCacheEntity.toDomain(json: Json): SharedDailyResult {
    val decodedMeals = if (mealsJson.isBlank() || mealsJson == "[]") {
        emptyList()
    } else {
        runCatching { json.decodeFromString<List<SharedMealItem>>(mealsJson) }.getOrDefault(emptyList())
    }
    return SharedDailyResult(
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
        updatedAtEpochMs = updatedAtEpochMs,
        meals = decodedMeals,
    )
}

private fun SharedDailyResult.toCacheEntity(json: Json): SharedResultCacheEntity = SharedResultCacheEntity(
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
    updatedAtEpochMs = updatedAtEpochMs,
    mealsJson = if (meals.isEmpty()) "[]" else json.encodeToString(meals),
)

private fun SocialNotificationCacheEntity.toDomain(): SocialNotificationItem? {
    val parsedType = SocialNotificationType.fromRaw(type) ?: return null
    return SocialNotificationItem(
        id = id,
        type = parsedType,
        actorId = actorId,
        groupId = groupId,
        title = title,
        body = body,
        isRead = isRead,
        createdAtEpochMs = createdAtEpochMs,
    )
}
