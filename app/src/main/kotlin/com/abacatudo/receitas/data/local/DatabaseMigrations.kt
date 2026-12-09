package com.abacatudo.receitas.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Migrações explícitas do banco Room preservando integralmente dados de versões anteriores. */
object DatabaseMigrations {

    val MIGRATION_1_2_STATEMENTS: List<String> = listOf(
        "ALTER TABLE user_profile ADD COLUMN waterGoalMl INTEGER",
        "ALTER TABLE food_items ADD COLUMN category TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE food_items ADD COLUMN proteinType TEXT",
        "ALTER TABLE food_items ADD COLUMN barcode TEXT",
        "ALTER TABLE food_items ADD COLUMN brand TEXT",
        "CREATE UNIQUE INDEX IF NOT EXISTS index_food_items_barcode ON food_items (barcode)",
        "ALTER TABLE recipes ADD COLUMN category TEXT NOT NULL DEFAULT ''",
        "ALTER TABLE recipes ADD COLUMN proteinType TEXT",
        """
        CREATE TABLE IF NOT EXISTS water_logs (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            date TEXT NOT NULL,
            amountMl INTEGER NOT NULL,
            loggedAt INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_water_logs_date ON water_logs (date)",
        """
        CREATE TABLE IF NOT EXISTS body_metrics (
            date TEXT PRIMARY KEY NOT NULL,
            weightKg REAL NOT NULL,
            bodyFatPercent REAL,
            updatedAt INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS meal_templates (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            name TEXT NOT NULL,
            defaultMealType TEXT,
            createdAt INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS meal_template_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            templateId INTEGER NOT NULL,
            entryType TEXT NOT NULL,
            recipeId INTEGER,
            foodItemId INTEGER,
            titleSnapshot TEXT NOT NULL,
            servings REAL,
            amountInGrams REAL,
            displayUnit TEXT,
            displayQuantity REAL,
            kcalSnapshot REAL NOT NULL,
            proteinSnapshotG REAL NOT NULL,
            carbsSnapshotG REAL NOT NULL,
            fatSnapshotG REAL NOT NULL,
            fiberSnapshotG REAL NOT NULL,
            FOREIGN KEY(templateId) REFERENCES meal_templates(id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(recipeId) REFERENCES recipes(id) ON UPDATE NO ACTION ON DELETE SET NULL,
            FOREIGN KEY(foodItemId) REFERENCES food_items(id) ON UPDATE NO ACTION ON DELETE SET NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_meal_template_items_templateId ON meal_template_items (templateId)",
        "CREATE INDEX IF NOT EXISTS index_meal_template_items_recipeId ON meal_template_items (recipeId)",
        "CREATE INDEX IF NOT EXISTS index_meal_template_items_foodItemId ON meal_template_items (foodItemId)",
    )

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MIGRATION_1_2_STATEMENTS.forEach { sql ->
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS social_profiles (
            userId TEXT NOT NULL PRIMARY KEY,
            displayName TEXT NOT NULL,
            avatarUrl TEXT,
            activityStatus TEXT NOT NULL,
            inviteCode TEXT NOT NULL,
            shareResultsEnabled INTEGER NOT NULL,
            shareCalories INTEGER NOT NULL,
            shareMacros INTEGER NOT NULL,
            shareWater INTEGER NOT NULL,
            shareBodyMetrics INTEGER NOT NULL,
            shareActivityStatus INTEGER NOT NULL,
            notificationPrefsJson TEXT NOT NULL,
            lastActiveAtIso TEXT NOT NULL,
            updatedAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS friendships (
            id TEXT NOT NULL PRIMARY KEY,
            friendUserId TEXT NOT NULL,
            createdAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_friendships_friendUserId ON friendships (friendUserId)",
        """
        CREATE TABLE IF NOT EXISTS blocked_users (
            blockedUserId TEXT NOT NULL PRIMARY KEY,
            displayName TEXT NOT NULL,
            createdAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS friendship_requests (
            id TEXT NOT NULL PRIMARY KEY,
            senderId TEXT NOT NULL,
            receiverId TEXT NOT NULL,
            otherUserName TEXT NOT NULL,
            otherUserAvatarUrl TEXT,
            source TEXT NOT NULL,
            status TEXT NOT NULL,
            createdAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_friendship_requests_status ON friendship_requests (status)",
        """
        CREATE TABLE IF NOT EXISTS user_invites (
            id TEXT NOT NULL PRIMARY KEY,
            invitedEmailMasked TEXT NOT NULL,
            inviteToken TEXT NOT NULL,
            status TEXT NOT NULL,
            createdAtIso TEXT NOT NULL,
            expiresAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_user_invites_status ON user_invites (status)",
        """
        CREATE TABLE IF NOT EXISTS groups (
            id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            description TEXT NOT NULL,
            iconKey TEXT NOT NULL,
            imageUrl TEXT,
            inviteCode TEXT NOT NULL,
            isPrivate INTEGER NOT NULL,
            createdBy TEXT NOT NULL,
            myRole TEXT NOT NULL,
            memberCount INTEGER NOT NULL,
            createdAtIso TEXT NOT NULL,
            updatedAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS group_members (
            groupId TEXT NOT NULL,
            userId TEXT NOT NULL,
            role TEXT NOT NULL,
            joinedAtIso TEXT NOT NULL,
            PRIMARY KEY(groupId, userId),
            FOREIGN KEY(groupId) REFERENCES groups(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_group_members_groupId ON group_members (groupId)",
        "CREATE INDEX IF NOT EXISTS index_group_members_userId ON group_members (userId)",
        """
        CREATE TABLE IF NOT EXISTS group_invites (
            id TEXT NOT NULL PRIMARY KEY,
            groupId TEXT NOT NULL,
            groupName TEXT NOT NULL,
            groupIconKey TEXT NOT NULL,
            inviterId TEXT NOT NULL,
            inviterName TEXT NOT NULL,
            inviteeId TEXT NOT NULL,
            status TEXT NOT NULL,
            createdAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_group_invites_groupId ON group_invites (groupId)",
        "CREATE INDEX IF NOT EXISTS index_group_invites_status ON group_invites (status)",
        """
        CREATE TABLE IF NOT EXISTS shared_results (
            userId TEXT NOT NULL,
            resultDate TEXT NOT NULL,
            kcalConsumed INTEGER,
            calorieGoal INTEGER,
            calorieGoalMet INTEGER,
            proteinConsumedG REAL,
            proteinGoalG INTEGER,
            proteinGoalMet INTEGER,
            carbsConsumedG REAL,
            fatConsumedG REAL,
            fiberConsumedG REAL,
            waterConsumedMl INTEGER,
            waterGoalMl INTEGER,
            waterGoalMet INTEGER,
            mealEntryCount INTEGER NOT NULL,
            weightDeltaKg REAL,
            bodyFatPercent REAL,
            adherencePercent REAL,
            goalsMetCount INTEGER NOT NULL,
            goalsEvaluatedCount INTEGER NOT NULL,
            updatedAtEpochMs INTEGER NOT NULL,
            PRIMARY KEY(userId, resultDate)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_shared_results_resultDate ON shared_results (resultDate)",
        """
        CREATE TABLE IF NOT EXISTS notifications (
            id TEXT NOT NULL PRIMARY KEY,
            type TEXT NOT NULL,
            actorId TEXT,
            groupId TEXT,
            title TEXT NOT NULL,
            body TEXT NOT NULL,
            isRead INTEGER NOT NULL,
            createdAtEpochMs INTEGER NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_notifications_isRead ON notifications (isRead)",
        """
        CREATE TABLE IF NOT EXISTS pending_result_sync (
            resultDate TEXT NOT NULL PRIMARY KEY,
            queuedAtEpochMs INTEGER NOT NULL,
            attemptCount INTEGER NOT NULL,
            lastError TEXT
        )
        """.trimIndent(),
    )

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MIGRATION_2_3_STATEMENTS.forEach { sql ->
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_3_4_STATEMENTS: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS workout_schedules (
            userId TEXT NOT NULL PRIMARY KEY,
            plannedWeekdaysCsv TEXT NOT NULL,
            weeklyGoal INTEGER NOT NULL,
            reminderEnabled INTEGER NOT NULL,
            reminderTime TEXT NOT NULL,
            shareScheduleWithGroups INTEGER NOT NULL,
            updatedAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS workout_schedule_overrides (
            userId TEXT NOT NULL,
            targetDate TEXT NOT NULL,
            status TEXT NOT NULL,
            updatedAtIso TEXT NOT NULL,
            PRIMARY KEY(userId, targetDate)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_workout_schedule_overrides_targetDate ON workout_schedule_overrides (targetDate)",
        """
        CREATE TABLE IF NOT EXISTS workout_checkins (
            id TEXT NOT NULL PRIMARY KEY,
            userId TEXT NOT NULL,
            workoutDate TEXT NOT NULL,
            category TEXT NOT NULL,
            durationMin INTEGER,
            caption TEXT NOT NULL,
            localPhotoPath TEXT,
            remotePhotoPath TEXT,
            photoSource TEXT NOT NULL,
            exifTakenAtIso TEXT,
            isRetroactive INTEGER NOT NULL,
            syncStatus TEXT NOT NULL,
            lastSyncError TEXT,
            createdAtIso TEXT NOT NULL,
            updatedAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_workout_checkins_userId ON workout_checkins (userId)",
        "CREATE INDEX IF NOT EXISTS index_workout_checkins_workoutDate ON workout_checkins (workoutDate)",
        """
        CREATE TABLE IF NOT EXISTS workout_checkin_groups (
            checkinId TEXT NOT NULL,
            groupId TEXT NOT NULL,
            createdAtIso TEXT NOT NULL,
            PRIMARY KEY(checkinId, groupId),
            FOREIGN KEY(checkinId) REFERENCES workout_checkins(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_workout_checkin_groups_checkinId ON workout_checkin_groups (checkinId)",
        "CREATE INDEX IF NOT EXISTS index_workout_checkin_groups_groupId ON workout_checkin_groups (groupId)",
        """
        CREATE TABLE IF NOT EXISTS group_challenges (
            id TEXT NOT NULL PRIMARY KEY,
            groupId TEXT NOT NULL,
            createdBy TEXT NOT NULL,
            title TEXT NOT NULL,
            targetCount INTEGER NOT NULL,
            countMode TEXT NOT NULL,
            startDate TEXT NOT NULL,
            endDate TEXT NOT NULL,
            status TEXT NOT NULL,
            createdAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_group_challenges_groupId ON group_challenges (groupId)",
        """
        CREATE TABLE IF NOT EXISTS workout_meetups (
            id TEXT NOT NULL PRIMARY KEY,
            groupId TEXT NOT NULL,
            creatorId TEXT NOT NULL,
            title TEXT NOT NULL,
            scheduledDate TEXT NOT NULL,
            scheduledTime TEXT NOT NULL,
            locationNote TEXT NOT NULL,
            createdAtIso TEXT NOT NULL
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_workout_meetups_groupId ON workout_meetups (groupId)",
        "CREATE INDEX IF NOT EXISTS index_workout_meetups_scheduledDate ON workout_meetups (scheduledDate)",
        """
        CREATE TABLE IF NOT EXISTS workout_meetup_rsvps (
            meetupId TEXT NOT NULL,
            userId TEXT NOT NULL,
            status TEXT NOT NULL,
            respondedAtIso TEXT NOT NULL,
            PRIMARY KEY(meetupId, userId),
            FOREIGN KEY(meetupId) REFERENCES workout_meetups(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_workout_meetup_rsvps_meetupId ON workout_meetup_rsvps (meetupId)",
        "CREATE INDEX IF NOT EXISTS index_workout_meetup_rsvps_userId ON workout_meetup_rsvps (userId)",
        """
        CREATE TABLE IF NOT EXISTS workout_nudges (
            senderId TEXT NOT NULL,
            targetUserId TEXT NOT NULL,
            groupId TEXT NOT NULL,
            nudgeDate TEXT NOT NULL,
            createdAtIso TEXT NOT NULL,
            PRIMARY KEY(senderId, targetUserId, groupId, nudgeDate)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_workout_nudges_groupId ON workout_nudges (groupId)",
        """
        CREATE TABLE IF NOT EXISTS workout_sync_queue (
            opKey TEXT NOT NULL PRIMARY KEY,
            opType TEXT NOT NULL,
            entityId TEXT NOT NULL,
            payloadJson TEXT NOT NULL,
            queuedAtEpochMs INTEGER NOT NULL,
            attemptCount INTEGER NOT NULL,
            lastError TEXT
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS index_workout_sync_queue_queuedAtEpochMs ON workout_sync_queue (queuedAtEpochMs)",
    )

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MIGRATION_3_4_STATEMENTS.forEach { sql ->
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_4_5_STATEMENTS: List<String> = listOf(
        "ALTER TABLE social_profiles ADD COLUMN shareMeals INTEGER NOT NULL DEFAULT 1",
        "ALTER TABLE shared_results ADD COLUMN mealsJson TEXT NOT NULL DEFAULT '[]'",
    )

    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MIGRATION_4_5_STATEMENTS.forEach { sql ->
                db.execSQL(sql)
            }
        }
    }
}
