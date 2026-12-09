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

class Migration4To5Test {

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
    fun `migration 4 to 5 preserves v4 data with defaults and matches exported Room schema 5`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                st.execute("PRAGMA foreign_keys = ON")
                createV1Schema(st)
                DatabaseMigrations.MIGRATION_1_2_STATEMENTS.forEach { sql -> st.execute(sql) }
                DatabaseMigrations.MIGRATION_2_3_STATEMENTS.forEach { sql -> st.execute(sql) }
                DatabaseMigrations.MIGRATION_3_4_STATEMENTS.forEach { sql -> st.execute(sql) }
                seedV4Data(st)

                DatabaseMigrations.MIGRATION_4_5_STATEMENTS.forEach { sql -> st.execute(sql) }
            }

            assertV4DataPreservedWithDefaults(conn)
            assertMigratedSqliteMatchesExportedSchema5(conn)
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

    private fun seedV4Data(st: java.sql.Statement) {
        st.execute(
            """
            INSERT INTO social_profiles (
                userId, displayName, avatarUrl, activityStatus, inviteCode,
                shareResultsEnabled, shareCalories, shareMacros, shareWater,
                shareBodyMetrics, shareActivityStatus, notificationPrefsJson,
                lastActiveAtIso, updatedAtIso
            ) VALUES (
                'usr-1', 'Ana', NULL, 'Foco', 'ABAC-123456',
                1, 1, 1, 1, 0, 1, '{}', '2026-12-09T10:00:00Z', '2026-12-09T10:00:00Z'
            )
            """.trimIndent(),
        )
        st.execute(
            """
            INSERT INTO shared_results (
                userId, resultDate, kcalConsumed, calorieGoal, calorieGoalMet,
                proteinConsumedG, proteinGoalG, proteinGoalMet, carbsConsumedG,
                fatConsumedG, fiberConsumedG, waterConsumedMl, waterGoalMl, waterGoalMet,
                mealEntryCount, weightDeltaKg, bodyFatPercent, adherencePercent,
                goalsMetCount, goalsEvaluatedCount, updatedAtEpochMs
            ) VALUES (
                'usr-1', '2026-12-09', 1800, 2000, 1,
                140.0, 140, 1, 180.0,
                55.0, 24.0, 2200, 2200, 1,
                3, NULL, NULL, 100.0,
                3, 3, 123456
            )
            """.trimIndent(),
        )
    }

    private fun assertV4DataPreservedWithDefaults(conn: Connection) {
        conn.createStatement().use { st ->
            st.executeQuery("SELECT displayName, shareMeals FROM social_profiles WHERE userId = 'usr-1'").use { rs ->
                assertTrue(rs.next())
                assertEquals("Ana", rs.getString("displayName"))
                assertEquals(1, rs.getInt("shareMeals"))
            }
            st.executeQuery("SELECT kcalConsumed, mealsJson FROM shared_results WHERE userId = 'usr-1' AND resultDate = '2026-12-09'").use { rs ->
                assertTrue(rs.next())
                assertEquals(1800, rs.getInt("kcalConsumed"))
                assertEquals("[]", rs.getString("mealsJson"))
            }
        }
    }

    private fun assertMigratedSqliteMatchesExportedSchema5(conn: Connection) {
        val schemaFile = resolveSchemaFile("5.json")
        assertTrue("Expected Room exported schema 5.json at ${schemaFile.absolutePath}", schemaFile.exists())

        val schema = json.decodeFromString<RoomSchemaRoot>(schemaFile.readText(Charsets.UTF_8)).database
        assertEquals(5, schema.version)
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
