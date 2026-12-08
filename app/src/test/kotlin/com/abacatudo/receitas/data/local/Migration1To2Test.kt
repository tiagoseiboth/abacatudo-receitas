package com.abacatudo.receitas.data.local

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

class Migration1To2Test {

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
    fun `migration 1 to 2 preserves v1 data, enforces constraints and matches exported Room schema 2`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                st.execute("PRAGMA foreign_keys = ON")
                createV1Schema(st)
                seedV1Data(st)

                DatabaseMigrations.MIGRATION_1_2_STATEMENTS.forEach { sql ->
                    st.execute(sql)
                }
            }

            assertV1DataPreserved(conn)
            assertBarcodeUniqueAllowsMultipleNullsAndRejectsDuplicate(conn)
            assertMealTemplateCascadeDelete(conn)
            assertMigratedSqliteMatchesExportedSchema2(conn)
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

    private fun seedV1Data(st: java.sql.Statement) {
        st.execute(
            """
            INSERT INTO user_profile VALUES (1, 'FEMALE', 30, 165, 70.5, 'MODERATE', 'MODERATE_500', 1, 1750, 131, 175, 58, 1)
            """.trimIndent(),
        )
        st.execute("INSERT INTO goal_history VALUES ('2026-12-01', 1750, 131, 175, 58)")
        st.execute(
            """
            INSERT INTO food_items (id, name, normalizedName, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, fiberPer100g, householdMeasuresJson, isCustom, createdAt)
            VALUES
              (1, 'Arroz branco cozido', 'arroz branco cozido', 128.0, 2.5, 28.1, 0.2, 1.6, '[]', 0, 1000),
              (2, 'Whey Caseiro', 'whey caseiro', 380.0, 75.0, 10.0, 4.0, 1.0, '[]', 1, 1001)
            """.trimIndent(),
        )
        st.execute(
            """
            INSERT INTO recipes (id, title, normalizedTitle, servingsYield, prepInstructions, source, sourceUrl, isInLibrary, isFavorite, cachedTipsJson, cachedTipsUpdatedAt, createdAt, updatedAt)
            VALUES (1, 'Frango com Arroz', 'frango com arroz', 2.0, 'Cozinhar', 'MANUAL', NULL, 1, 1, NULL, NULL, 1000, 1000)
            """.trimIndent(),
        )
        st.execute(
            """
            INSERT INTO recipe_ingredients (id, recipeId, foodItemId, displayName, amountInGrams, displayUnit, displayQuantity, kcalTotal, proteinTotalG, carbsTotalG, fatTotalG, fiberTotalG, resolutionStatus)
            VALUES (1, 1, 1, 'Arroz', 200.0, 'g', 200.0, 256.0, 5.0, 56.2, 0.4, 3.2, 'MATCHED_TACO')
            """.trimIndent(),
        )
        st.execute(
            """
            INSERT INTO meal_log_entries (id, date, mealType, entryType, recipeId, foodItemId, titleSnapshot, servingsConsumed, amountInGrams, displayUnit, displayQuantity, kcalConsumed, proteinConsumedG, carbsConsumedG, fatConsumedG, fiberConsumedG, loggedAt)
            VALUES (1, '2026-12-02', 'LUNCH', 'RECIPE', 1, NULL, 'Frango com Arroz', 1.0, NULL, 'porção', 1.0, 128.0, 2.5, 28.1, 0.2, 1.6, 2000)
            """.trimIndent(),
        )
    }

    private fun assertV1DataPreserved(conn: Connection) {
        conn.createStatement().use { st ->
            st.executeQuery("SELECT weightKg, waterGoalMl FROM user_profile WHERE id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals(70.5, rs.getDouble("weightKg"), 0.001)
                assertNull(rs.getObject("waterGoalMl"))
            }
            st.executeQuery("SELECT name, category, barcode FROM food_items WHERE id = 2").use { rs ->
                assertTrue(rs.next())
                assertEquals("Whey Caseiro", rs.getString("name"))
                assertEquals("", rs.getString("category"))
                assertNull(rs.getString("barcode"))
            }
            st.executeQuery("SELECT title, category FROM recipes WHERE id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals("Frango com Arroz", rs.getString("title"))
                assertEquals("", rs.getString("category"))
            }
            st.executeQuery("SELECT COUNT(*) FROM meal_log_entries").use { rs ->
                assertTrue(rs.next())
                assertEquals(1, rs.getInt(1))
            }
        }
    }

    private fun assertBarcodeUniqueAllowsMultipleNullsAndRejectsDuplicate(conn: Connection) {
        conn.createStatement().use { st ->
            st.execute(
                """
                INSERT INTO food_items (name, normalizedName, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, fiberPer100g, householdMeasuresJson, isCustom, createdAt, barcode)
                VALUES ('Item Sem EAN', 'item sem ean', 100.0, 1.0, 10.0, 1.0, 0.0, '[]', 1, 2000, NULL)
                """.trimIndent(),
            )
            st.execute(
                """
                INSERT INTO food_items (name, normalizedName, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, fiberPer100g, householdMeasuresJson, isCustom, createdAt, barcode)
                VALUES ('Iogurte A', 'iogurte a', 60.0, 4.0, 6.0, 2.0, 0.0, '[]', 1, 2001, '7891000100103')
                """.trimIndent(),
            )
            var duplicateRejected = false
            try {
                st.execute(
                    """
                    INSERT INTO food_items (name, normalizedName, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g, fiberPer100g, householdMeasuresJson, isCustom, createdAt, barcode)
                    VALUES ('Iogurte Duplicado', 'iogurte duplicado', 60.0, 4.0, 6.0, 2.0, 0.0, '[]', 1, 2002, '7891000100103')
                    """.trimIndent(),
                )
            } catch (_: SQLException) {
                duplicateRejected = true
            }
            assertTrue("Expected UNIQUE constraint on non-null barcode", duplicateRejected)
        }
    }

    private fun assertMealTemplateCascadeDelete(conn: Connection) {
        conn.createStatement().use { st ->
            st.execute("INSERT INTO meal_templates (id, name, defaultMealType, createdAt) VALUES (10, 'Café Padrão', 'BREAKFAST', 3000)")
            st.execute(
                """
                INSERT INTO meal_template_items (templateId, entryType, recipeId, foodItemId, titleSnapshot, servings, amountInGrams, displayUnit, displayQuantity, kcalSnapshot, proteinSnapshotG, carbsSnapshotG, fatSnapshotG, fiberSnapshotG)
                VALUES (10, 'FOOD', NULL, 1, 'Arroz branco', NULL, 100.0, 'g', 100.0, 128.0, 2.5, 28.1, 0.2, 1.6)
                """.trimIndent(),
            )
            st.execute("DELETE FROM meal_templates WHERE id = 10")
            st.executeQuery("SELECT COUNT(*) FROM meal_template_items WHERE templateId = 10").use { rs ->
                assertTrue(rs.next())
                assertEquals(0, rs.getInt(1))
            }
        }
    }

    private fun assertMigratedSqliteMatchesExportedSchema2(conn: Connection) {
        val schemaFile = resolveSchemaFile("2.json")
        assertTrue("Expected Room exported schema 2.json at ${schemaFile.absolutePath}", schemaFile.exists())

        val schema = json.decodeFromString<RoomSchemaRoot>(schemaFile.readText(Charsets.UTF_8)).database
        assertEquals(2, schema.version)
        assertEquals(10, schema.entities.size)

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
