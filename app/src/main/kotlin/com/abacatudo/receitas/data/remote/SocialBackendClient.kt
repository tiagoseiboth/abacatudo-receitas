package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.domain.model.EmailInviteResult
import com.abacatudo.receitas.domain.model.GroupRole
import com.abacatudo.receitas.domain.model.InviteCodePreview
import com.abacatudo.receitas.domain.model.NotificationPreferences
import com.abacatudo.receitas.domain.model.PrivacyConsentSettings
import com.abacatudo.receitas.domain.model.SharedDailyResult
import com.abacatudo.receitas.domain.model.SocialNotificationItem
import com.abacatudo.receitas.domain.model.SocialProfile

data class AuthResult(
    val session: StoredSupabaseSession,
    val requiresEmailConfirmation: Boolean = false,
)

data class FriendshipRemoteDto(
    val id: String,
    val userLowId: String,
    val userHighId: String,
    val createdAtIso: String,
)

data class BlockedUserRemoteDto(
    val blockedUserId: String,
    val createdAtIso: String,
)

data class FriendshipRequestRemoteDto(
    val id: String,
    val senderId: String,
    val receiverId: String,
    val source: String,
    val status: String,
    val createdAtIso: String,
)

data class UserInviteRemoteDto(
    val id: String,
    val invitedEmailMasked: String,
    val inviteToken: String,
    val status: String,
    val createdAtIso: String,
    val expiresAtIso: String,
)

data class GroupRemoteDto(
    val id: String,
    val name: String,
    val description: String,
    val iconKey: String,
    val imageUrl: String?,
    val inviteCode: String,
    val isPrivate: Boolean,
    val createdBy: String,
    val createdAtIso: String,
    val updatedAtIso: String,
)

data class GroupMemberRemoteDto(
    val groupId: String,
    val userId: String,
    val role: GroupRole,
    val joinedAtIso: String,
)

data class GroupInviteRemoteDto(
    val id: String,
    val groupId: String,
    val inviterId: String,
    val inviteeId: String,
    val status: String,
    val createdAtIso: String,
)

data class SocialRemoteSnapshot(
    val profiles: List<SocialProfile>,
    val friendships: List<FriendshipRemoteDto>,
    val blockedUsers: List<BlockedUserRemoteDto>,
    val friendshipRequests: List<FriendshipRequestRemoteDto>,
    val userInvites: List<UserInviteRemoteDto>,
    val groups: List<GroupRemoteDto>,
    val groupMembers: List<GroupMemberRemoteDto>,
    val groupInvites: List<GroupInviteRemoteDto>,
    val sharedResults: List<SharedDailyResult>,
    val notifications: List<SocialNotificationItem>,
)

/** Contrato de acesso ao backend social (Supabase Auth, PostgREST, RPC, Storage). */
interface SocialBackendClient {
    suspend fun signUp(email: String, password: String, displayName: String): RemoteResult<AuthResult>

    suspend fun signIn(email: String, password: String): RemoteResult<AuthResult>

    suspend fun signOut(): RemoteResult<Unit>

    suspend fun ensureProfile(displayName: String? = null): RemoteResult<SocialProfile>

    suspend fun updateProfile(
        displayName: String,
        activityStatus: String,
        avatarUrl: String?,
        consent: PrivacyConsentSettings,
        notificationPreferences: NotificationPreferences,
    ): RemoteResult<SocialProfile>

    suspend fun fetchFullSnapshot(): RemoteResult<SocialRemoteSnapshot>

    suspend fun previewInviteCode(code: String): RemoteResult<InviteCodePreview>

    suspend fun requestFriendByCode(code: String): RemoteResult<String>

    suspend fun requestOrInviteByEmail(email: String): RemoteResult<EmailInviteResult>

    suspend fun respondFriendRequest(requestId: String, accept: Boolean): RemoteResult<Unit>

    suspend fun removeFriend(friendUserId: String): RemoteResult<Unit>

    suspend fun blockUser(targetUserId: String): RemoteResult<Unit>

    suspend fun unblockUser(targetUserId: String): RemoteResult<Unit>

    suspend fun cancelUserInvite(inviteId: String): RemoteResult<Unit>

    suspend fun createGroup(
        name: String,
        description: String,
        iconKey: String,
        imageUrl: String? = null,
    ): RemoteResult<GroupRemoteDto>

    suspend fun updateGroup(
        groupId: String,
        name: String,
        description: String,
        iconKey: String,
        imageUrl: String?,
    ): RemoteResult<GroupRemoteDto>

    suspend fun joinGroupByCode(code: String): RemoteResult<GroupRemoteDto>

    suspend fun inviteFriendToGroup(groupId: String, friendUserId: String): RemoteResult<Unit>

    suspend fun respondGroupInvite(inviteId: String, accept: Boolean): RemoteResult<Unit>

    suspend fun updateGroupMemberRole(groupId: String, targetUserId: String, role: GroupRole): RemoteResult<Unit>

    suspend fun removeGroupMember(groupId: String, targetUserId: String): RemoteResult<Unit>

    suspend fun leaveGroup(groupId: String): RemoteResult<Unit>

    suspend fun upsertSharedResult(result: SharedDailyResult): RemoteResult<SharedDailyResult?>

    suspend fun deleteSharedResult(date: String): RemoteResult<Unit>

    suspend fun markNotificationsRead(notificationIds: List<String>? = null): RemoteResult<Unit>

    suspend fun uploadAvatar(objectPath: String, jpegBytes: ByteArray): RemoteResult<String>

    suspend fun downloadAvatarBytes(objectPath: String): RemoteResult<ByteArray>
}
