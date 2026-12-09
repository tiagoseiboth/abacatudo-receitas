package com.abacatudo.receitas.data.local

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

class Migration3To4Test {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class RoomSchemaRoot(val database: RoomDatabaseSchema)

    @Serializable
    private data class RoomDatabaseSchema(val version: Int, val entities: List<RoomEntitySchema>)

    @Serializable
    private data class RoomEntitySchema(
        val tableName: String,
        val fields: List<RoomFieldSchema>,
        val indices: List<RoomIndexSchema> = emptyList(),
    )

    @Serializable
    private data class RoomFieldSchema(
        val columnName: String,
        val affinity: String,
        val notNull: Boolean = false,
        val defaultValue: String? = null,
    )

    @Serializable
    private data class RoomIndexSchema(
        val name: String,
        val unique: Boolean = false,
        val columnNames: List<String>,
    )

    @Test
    fun `migration 3 to 4 preserves v3 data, enforces workout constraints and matches exported Room schema 4`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                st.execute("PRAGMA foreign_keys = ON")
                createV1Schema(st)
                DatabaseMigrations.MIGRATION_1_2_STATEMENTS.forEach { sql -> st.execute(sql) }
                DatabaseMigrations.MIGRATION_2_3_STATEMENTS.forEach { sql -> st.execute(sql) }
                seedV3Data(st)

                DatabaseMigrations.MIGRATION_3_4_STATEMENTS.forEach { sql -> st.execute(sql) }
            }

            assertV3DataPreserved(conn)
            assertWorkoutForeignKeysAndCompositePks(conn)
            assertMigratedSqliteMatchesExportedSchema4(conn)
        }
    }

    private fun createV1Schema(st: java.sql.Statement) {
        st.execute(
            """
            CREATE TABLE user_profile (
                id INTEGER NOT NULL PRIMARY KEY,
                sex TEXT NOT NULL,
                age INTEGER NOT NULL,
                heightCm INTEGER NOT NULL,
                weightKg REAL NOT NULL,
                activityLevel TEXT NOT NULL,
                goalPace TEXT NOT NULL,
                useAutoGoal INTEGER NOT NULL,
                calorieGoal INTEGER NOT NULL,
                proteinGoalG INTEGER NOT NULL,
                carbsGoalG INTEGER NOT NULL,
                fatGoalG INTEGER NOT NULL,
                onboardingCompleted INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        st.execute(
            """
            CREATE TABLE goal_history (
                effectiveDate TEXT NOT NULL PRIMARY KEY,
                calorieGoal INTEGER NOT NULL,
                proteinGoalG INTEGER NOT NULL,
                carbsGoalG INTEGER NOT NULL,
                fatGoalG INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        st.execute(
            """
            CREATE TABLE food_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                normalizedName TEXT NOT NULL,
                kcalPer100g REAL NOT NULL,
                proteinPer100g REAL NOT NULL,
                carbsPer100g REAL NOT NULL,
                fatPer100g REAL NOT NULL,
                fiberPer100g REAL NOT NULL,
                householdMeasuresJson TEXT NOT NULL,
                isCustom INTEGER NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        st.execute("CREATE INDEX index_food_items_normalizedName ON food_items (normalizedName)")
        st.execute(
            """
            CREATE TABLE recipes (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                title TEXT NOT NULL,
                normalizedTitle TEXT NOT NULL,
                servingsYield REAL NOT NULL,
                prepInstructions TEXT NOT NULL,
                source TEXT NOT NULL,
                sourceUrl TEXT,
                isInLibrary INTEGER NOT NULL,
                isFavorite INTEGER NOT NULL,
                cachedTipsJson TEXT,
                cachedTipsUpdatedAt INTEGER,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        st.execute("CREATE INDEX index_recipes_normalizedTitle ON recipes (normalizedTitle)")
        st.execute(
            """
            CREATE TABLE recipe_ingredients (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                recipeId INTEGER NOT NULL,
                foodItemId INTEGER,
                displayName TEXT NOT NULL,
                amountInGrams REAL NOT NULL,
                displayUnit TEXT NOT NULL,
                displayQuantity REAL NOT NULL,
                kcalTotal REAL NOT NULL,
                proteinTotalG REAL NOT NULL,
                carbsTotalG REAL NOT NULL,
                fatTotalG REAL NOT NULL,
                fiberTotalG REAL NOT NULL,
                resolutionStatus TEXT NOT NULL,
                FOREIGN KEY(recipeId) REFERENCES recipes(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(foodItemId) REFERENCES food_items(id) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent(),
        )
        st.execute("CREATE INDEX index_recipe_ingredients_recipeId ON recipe_ingredients (recipeId)")
        st.execute("CREATE INDEX index_recipe_ingredients_foodItemId ON recipe_ingredients (foodItemId)")
        st.execute(
            """
            CREATE TABLE meal_log_entries (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                date TEXT NOT NULL,
                mealType TEXT NOT NULL,
                entryType TEXT NOT NULL,
                recipeId INTEGER,
                foodItemId INTEGER,
                titleSnapshot TEXT NOT NULL,
                servingsConsumed REAL,
                amountInGrams REAL,
                displayUnit TEXT,
                displayQuantity REAL,
                kcalConsumed REAL NOT NULL,
                proteinConsumedG REAL NOT NULL,
                carbsConsumedG REAL NOT NULL,
                fatConsumedG REAL NOT NULL,
                fiberConsumedG REAL NOT NULL,
                loggedAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        st.execute("CREATE INDEX index_meal_log_entries_date ON meal_log_entries (date)")
    }

    private fun seedV3Data(st: java.sql.Statement) {
        st.execute("INSERT INTO user_profile VALUES (1, 'MALE', 28, 178, 80.0, 'MODERATE', 'MAINTAIN', 1, 2400, 160, 260, 80, 1, 2800)")
        st.execute(
            """
            INSERT INTO groups (id, name, description, iconKey, imageUrl, inviteCode, isPrivate, createdBy, myRole, memberCount, createdAtIso, updatedAtIso)
            VALUES ('grp-1', 'Time Abacate', 'Grupo teste', 'avocado', NULL, 'GRP-TEST01', 1, 'usr-1', 'owner', 1, '2026-12-08T10:00:00Z', '2026-12-08T10:00:00Z')
            """.trimIndent(),
        )
    }

    private fun assertV3DataPreserved(conn: Connection) {
        conn.createStatement().use { st ->
            st.executeQuery("SELECT name FROM groups WHERE id = 'grp-1'").use { rs ->
                assertTrue(rs.next())
                assertEquals("Time Abacate", rs.getString("name"))
            }
        }
    }

    private fun assertWorkoutForeignKeysAndCompositePks(conn: Connection) {
        conn.createStatement().use { st ->
            st.execute(
                """
                INSERT INTO workout_checkins (id, userId, workoutDate, category, durationMin, caption, localPhotoPath, remotePhotoPath, photoSource, exifTakenAtIso, isRetroactive, syncStatus, lastSyncError, createdAtIso, updatedAtIso)
                VALUES ('chk-1', 'usr-1', '2026-12-09', 'strength', 55, 'Treino A', '/tmp/chk-1.jpg', NULL, 'camera', NULL, 0, 'PENDING', NULL, '2026-12-09T10:00:00Z', '2026-12-09T10:00:00Z')
                """.trimIndent(),
            )
            st.execute(
                """
                INSERT INTO workout_checkin_groups (checkinId, groupId, createdAtIso)
                VALUES ('chk-1', 'grp-1', '2026-12-09T10:00:00Z')
                """.trimIndent(),
            )
            st.execute("DELETE FROM workout_checkins WHERE id = 'chk-1'")
            st.executeQuery("SELECT COUNT(*) FROM workout_checkin_groups WHERE checkinId = 'chk-1'").use { rs ->
                assertTrue(rs.next())
                assertEquals(0, rs.getInt(1))
            }

            st.execute(
                """
                INSERT INTO workout_nudges (senderId, targetUserId, groupId, nudgeDate, createdAtIso)
                VALUES ('usr-1', 'usr-2', 'grp-1', '2026-12-09', '2026-12-09T10:00:00Z')
                """.trimIndent(),
            )
            var duplicateNudgeRejected = false
            try {
                st.execute(
                    """
                    INSERT INTO workout_nudges (senderId, targetUserId, groupId, nudgeDate, createdAtIso)
                    VALUES ('usr-1', 'usr-2', 'grp-1', '2026-12-09', '2026-12-09T11:00:00Z')
                    """.trimIndent(),
                )
            } catch (_: SQLException) {
                duplicateNudgeRejected = true
            }
            assertTrue("Expected composite PK on workout_nudges to reject duplicate", duplicateNudgeRejected)
        }
    }

    private fun assertMigratedSqliteMatchesExportedSchema4(conn: Connection) {
        val schemaFile = resolveSchemaFile("4.json")
        assertTrue("Expected Room exported schema 4.json at ${schemaFile.absolutePath}", schemaFile.exists())

        val schema = json.decodeFromString<RoomSchemaRoot>(schemaFile.readText(Charsets.UTF_8)).database
        assertEquals(4, schema.version)
        assertEquals(30, schema.entities.size)

        schema.entities.forEach { entity ->
            val actualColumns = mutableMapOf<String, Triple<String, Boolean, String?>>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA table_info('${entity.tableName}')").use { rs ->
                    while (rs.next()) {
                        val name = rs.getString("name")
                        val type = rs.getString("type").uppercase()
                        val notNull = rs.getInt("notnull") == 1
                        val dflt = rs.getString("dflt_value")
                        actualColumns[name] = Triple(type, notNull, dflt)
                    }
                }
            }
            assertFalse("Missing migrated table ${entity.tableName}", actualColumns.isEmpty())

            entity.fields.forEach { field ->
                val actual = actualColumns[field.columnName]
                    ?: error("Missing column ${entity.tableName}.${field.columnName}")
                assertEquals("Affinity mismatch for ${entity.tableName}.${field.columnName}", field.affinity, actual.first)
                assertEquals("notNull mismatch for ${entity.tableName}.${field.columnName}", field.notNull, actual.second)
                if (field.defaultValue != null) {
                    assertEquals("defaultValue mismatch for ${entity.tableName}.${field.columnName}", field.defaultValue, actual.third)
                }
            }

            val actualIndices = mutableMapOf<String, Pair<Boolean, List<String>>>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA index_list('${entity.tableName}')").use { rs ->
                    while (rs.next()) {
                        val idxName = rs.getString("name")
                        val isUnique = rs.getInt("unique") == 1
                        if (!idxName.startsWith("sqlite_autoindex_")) {
                            actualIndices[idxName] = isUnique to emptyList()
                        }
                    }
                }
                actualIndices.keys.toList().forEach { idxName ->
                    val cols = mutableListOf<String>()
                    st.executeQuery("PRAGMA index_info('$idxName')").use { rs ->
                        while (rs.next()) {
                            cols += rs.getString("name")
                        }
                    }
                    actualIndices[idxName] = actualIndices.getValue(idxName).first to cols
                }
            }

            entity.indices.forEach { expectedIdx ->
                val actualIdx = actualIndices[expectedIdx.name]
                    ?: error("Missing index ${expectedIdx.name} on ${entity.tableName}")
                assertEquals("Unique flag mismatch on ${expectedIdx.name}", expectedIdx.unique, actualIdx.first)
                assertEquals("Columns mismatch on ${expectedIdx.name}", expectedIdx.columnNames, actualIdx.second)
            }
        }
    }

    private fun resolveSchemaFile(fileName: String): File {
        val pkgPath = "com.abacatudo.receitas.data.local.AbacatudoDatabase/$fileName"
        val candidates = listOf(
            File("schemas/$pkgPath"),
            File("app/schemas/$pkgPath"),
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.last()
    }
}
