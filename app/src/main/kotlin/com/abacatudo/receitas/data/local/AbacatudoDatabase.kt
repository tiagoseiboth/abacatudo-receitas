package com.abacatudo.receitas.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.abacatudo.receitas.data.local.dao.BodyMetricDao
import com.abacatudo.receitas.data.local.dao.FoodItemDao
import com.abacatudo.receitas.data.local.dao.GoalHistoryDao
import com.abacatudo.receitas.data.local.dao.MealLogDao
import com.abacatudo.receitas.data.local.dao.MealTemplateDao
import com.abacatudo.receitas.data.local.dao.RecipeDao
import com.abacatudo.receitas.data.local.dao.SocialDao
import com.abacatudo.receitas.data.local.dao.UserProfileDao
import com.abacatudo.receitas.data.local.dao.WaterLogDao
import com.abacatudo.receitas.data.local.entity.BlockedUserCacheEntity
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.FriendshipCacheEntity
import com.abacatudo.receitas.data.local.entity.FriendshipRequestCacheEntity
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.GroupCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.GroupMemberCacheEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateItemEntity
import com.abacatudo.receitas.data.local.entity.PendingResultSyncEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.local.entity.SharedResultCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialNotificationCacheEntity
import com.abacatudo.receitas.data.local.entity.SocialProfileCacheEntity
import com.abacatudo.receitas.data.local.entity.UserInviteCacheEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.local.entity.WaterLogEntity

/** Banco de dados local Room do Abacatudo Receitas. */
@Database(
    entities = [
        UserProfileEntity::class,
        GoalHistoryEntity::class,
        FoodItemEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class,
        MealLogEntryEntity::class,
        WaterLogEntity::class,
        BodyMetricEntity::class,
        MealTemplateEntity::class,
        MealTemplateItemEntity::class,
        SocialProfileCacheEntity::class,
        FriendshipCacheEntity::class,
        BlockedUserCacheEntity::class,
        FriendshipRequestCacheEntity::class,
        UserInviteCacheEntity::class,
        GroupCacheEntity::class,
        GroupMemberCacheEntity::class,
        GroupInviteCacheEntity::class,
        SharedResultCacheEntity::class,
        SocialNotificationCacheEntity::class,
        PendingResultSyncEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AbacatudoDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun goalHistoryDao(): GoalHistoryDao
    abstract fun foodItemDao(): FoodItemDao
    abstract fun recipeDao(): RecipeDao
    abstract fun mealLogDao(): MealLogDao
    abstract fun waterLogDao(): WaterLogDao
    abstract fun bodyMetricDao(): BodyMetricDao
    abstract fun mealTemplateDao(): MealTemplateDao
    abstract fun socialDao(): SocialDao

    companion object {
        private const val DATABASE_NAME = "abacatudo_receitas.db"

        fun create(context: Context): AbacatudoDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AbacatudoDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(
                    DatabaseMigrations.MIGRATION_1_2,
                    DatabaseMigrations.MIGRATION_2_3,
                )
                .build()
    }
}
