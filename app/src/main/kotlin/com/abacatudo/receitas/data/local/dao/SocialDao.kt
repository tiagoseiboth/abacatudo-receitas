package com.abacatudo.receitas.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.abacatudo.receitas.data.local.entity.BlockedUserCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipRequestCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupMemberCacheEntity
import com.abacatudo.receitas.data.local.entity.PendingResultSyncEntity
import com.abacatudo.receitas.data.local.entity.SharedResultCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialNotificationCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialProfileCacheEntity
import com.abacatudo.receitas.data.local.entity.UserInviteCacheEntity
import kotlinx.coroutines.flow.Flow

/** DAO para cache offline e fila de sincronização social (Amigos, Grupos, Ranking e Notificações). */
@Dao
interface SocialDao {

    @Query("SELECT * FROM social_profiles ORDER BY displayName ASC")
    fun observeAllProfiles(): Flow<List<SocialProfileCacheEntity>>

    @Query("SELECT * FROM social_profiles WHERE userId = :userId LIMIT 1")
    fun observeProfile(userId: String): Flow<SocialProfileCacheEntity?>

    @Query("SELECT * FROM friendships ORDER BY createdAtIso DESC")
    fun observeFriendships(): Flow<List<FriendshipCacheEntity>>

    @Query("SELECT * FROM blocked_users ORDER BY createdAtIso DESC")
    fun observeBlockedUsers(): Flow<List<BlockedUserCacheEntity>>

    @Query("SELECT * FROM friendship_requests ORDER BY createdAtIso DESC")
    fun observeFriendshipRequests(): Flow<List<FriendshipRequestCacheEntity>>

    @Query("SELECT * FROM user_invites ORDER BY createdAtIso DESC")
    fun observeUserInvites(): Flow<List<UserInviteCacheEntity>>

    @Query("SELECT * FROM groups ORDER BY updatedAtIso DESC, name ASC")
    fun observeGroups(): Flow<List<GroupCacheEntity>>

    @Query("SELECT * FROM groups WHERE id = :groupId LIMIT 1")
    fun observeGroup(groupId: String): Flow<GroupCacheEntity?>

    @Query("SELECT * FROM group_members WHERE groupId = :groupId ORDER BY joinedAtIso ASC")
    fun observeGroupMembers(groupId: String): Flow<List<GroupMemberCacheEntity>>

    @Query("SELECT * FROM group_invites ORDER BY createdAtIso DESC")
    fun observeGroupInvites(): Flow<List<GroupInviteCacheEntity>>

    @Query("SELECT * FROM shared_results WHERE userId IN (:userIds) ORDER BY resultDate DESC")
    fun observeSharedResultsForUsers(userIds: List<String>): Flow<List<SharedResultCacheEntity>>

    @Query("SELECT * FROM shared_results ORDER BY resultDate DESC")
    fun observeAllSharedResults(): Flow<List<SharedResultCacheEntity>>

    @Query("SELECT * FROM notifications ORDER BY createdAtEpochMs DESC")
    fun observeNotifications(): Flow<List<SocialNotificationCacheEntity>>

    @Query("SELECT COUNT(*) FROM pending_result_sync")
    fun observePendingSyncCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfiles(items: List<SocialProfileCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFriendships(items: List<FriendshipCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockedUsers(items: List<BlockedUserCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFriendshipRequests(items: List<FriendshipRequestCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUserInvites(items: List<UserInviteCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(items: List<GroupCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroupMembers(items: List<GroupMemberCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroupInvites(items: List<GroupInviteCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSharedResults(items: List<SharedResultCacheEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotifications(items: List<SocialNotificationCacheEntity>)

    @Query("DELETE FROM social_profiles")
    suspend fun clearProfiles()

    @Query("DELETE FROM friendships")
    suspend fun clearFriendships()

    @Query("DELETE FROM blocked_users")
    suspend fun clearBlockedUsers()

    @Query("DELETE FROM friendship_requests")
    suspend fun clearFriendshipRequests()

    @Query("DELETE FROM user_invites")
    suspend fun clearUserInvites()

    @Query("DELETE FROM group_members")
    suspend fun clearGroupMembers()

    @Query("DELETE FROM groups")
    suspend fun clearGroups()

    @Query("DELETE FROM group_invites")
    suspend fun clearGroupInvites()

    @Query("DELETE FROM shared_results")
    suspend fun clearSharedResults()

    @Query("DELETE FROM notifications")
    suspend fun clearNotifications()

    @Query("DELETE FROM pending_result_sync")
    suspend fun clearPendingSync()

    @Transaction
    suspend fun replaceSocialSnapshot(
        profiles: List<SocialProfileCacheEntity>,
        friendships: List<FriendshipCacheEntity>,
        blockedUsers: List<BlockedUserCacheEntity>,
        friendshipRequests: List<FriendshipRequestCacheEntity>,
        userInvites: List<UserInviteCacheEntity>,
        groups: List<GroupCacheEntity>,
        groupMembers: List<GroupMemberCacheEntity>,
        groupInvites: List<GroupInviteCacheEntity>,
        sharedResults: List<SharedResultCacheEntity>,
        notifications: List<SocialNotificationCacheEntity>,
    ) {
        clearGroupMembers()
        clearGroupInvites()
        clearGroups()
        clearFriendships()
        clearBlockedUsers()
        clearFriendshipRequests()
        clearUserInvites()
        clearSharedResults()
        clearNotifications()
        clearProfiles()

        if (profiles.isNotEmpty()) insertProfiles(profiles)
        if (friendships.isNotEmpty()) insertFriendships(friendships)
        if (blockedUsers.isNotEmpty()) insertBlockedUsers(blockedUsers)
        if (friendshipRequests.isNotEmpty()) insertFriendshipRequests(friendshipRequests)
        if (userInvites.isNotEmpty()) insertUserInvites(userInvites)
        if (groups.isNotEmpty()) insertGroups(groups)
        if (groupMembers.isNotEmpty()) insertGroupMembers(groupMembers)
        if (groupInvites.isNotEmpty()) insertGroupInvites(groupInvites)
        if (sharedResults.isNotEmpty()) upsertSharedResults(sharedResults)
        if (notifications.isNotEmpty()) insertNotifications(notifications)
    }

    @Transaction
    suspend fun clearAllSocialCache() {
        clearGroupMembers()
        clearGroupInvites()
        clearGroups()
        clearFriendships()
        clearBlockedUsers()
        clearFriendshipRequests()
        clearUserInvites()
        clearSharedResults()
        clearNotifications()
        clearProfiles()
        clearPendingSync()
    }

    @Query("DELETE FROM shared_results WHERE userId = :userId AND resultDate = :resultDate")
    suspend fun deleteSharedResult(userId: String, resultDate: String)

    @Query("DELETE FROM groups WHERE id = :groupId")
    suspend fun deleteGroupCascade(groupId: String)

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :notificationId")
    suspend fun markNotificationRead(notificationId: String)

    @Query("UPDATE notifications SET isRead = 1")
    suspend fun markAllNotificationsRead()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueuePendingSync(item: PendingResultSyncEntity)

    @Query("SELECT * FROM pending_result_sync ORDER BY resultDate DESC")
    suspend fun getPendingSyncItems(): List<PendingResultSyncEntity>

    @Query("UPDATE pending_result_sync SET attemptCount = attemptCount + 1, lastError = :error WHERE resultDate = :date")
    suspend fun updatePendingSyncFailure(date: String, error: String?)

    @Query("DELETE FROM pending_result_sync WHERE resultDate = :date")
    suspend fun removePendingSync(date: String)
}
