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
}
