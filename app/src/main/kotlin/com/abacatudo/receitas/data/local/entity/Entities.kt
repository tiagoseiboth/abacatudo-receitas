package com.abacatudo.receitas.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.RecipeSource

/** Perfil nutricional único do usuário (linha fixa `id = 1`). */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    val sex: BiologicalSex,
    val age: Int,
    val heightCm: Int,
    val weightKg: Double,
    val activityLevel: ActivityLevel,
    val goalPace: GoalPace,
    val useAutoGoal: Boolean,
    val calorieGoal: Int,
    val proteinGoalG: Int,
    val carbsGoalG: Int,
    val fatGoalG: Int,
    val onboardingCompleted: Boolean,
    val waterGoalMl: Int? = null,
)

/** Histórico versionado de metas diárias por data de vigência (`YYYY-MM-DD`). */
@Entity(tableName = "goal_history")
data class GoalHistoryEntity(
    @PrimaryKey val effectiveDate: String,
    val calorieGoal: Int,
    val proteinGoalG: Int,
    val carbsGoalG: Int,
    val fatGoalG: Int,
)

/** Alimento da Tabela TACO ou personalizado/escaneado cadastrado pelo usuário. */
@Entity(
    tableName = "food_items",
    indices = [
        Index(value = ["normalizedName"]),
        Index(value = ["barcode"], unique = true),
    ],
)
data class FoodItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val normalizedName: String,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double,
    val householdMeasuresJson: String,
    val isCustom: Boolean,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "") val category: String = "",
    val proteinType: String? = null,
    val barcode: String? = null,
    val brand: String? = null,
)

/** Receita salva na biblioteca ou gerada/importada. */
@Entity(
    tableName = "recipes",
    indices = [
        Index(value = ["normalizedTitle"]),
    ],
)
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val normalizedTitle: String,
    val servingsYield: Double,
    val prepInstructions: String,
    val source: RecipeSource,
    val sourceUrl: String? = null,
    val isInLibrary: Boolean,
    val isFavorite: Boolean,
    val cachedTipsJson: String? = null,
    val cachedTipsUpdatedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "") val category: String = "",
    val proteinType: String? = null,
)

/** Ingrediente de uma receita com peso em gramas e nutrientes calculados. */
@Entity(
    tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FoodItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodItemId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["recipeId"]),
        Index(value = ["foodItemId"]),
    ],
)
data class RecipeIngredientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val foodItemId: Long? = null,
    val displayName: String,
    val amountInGrams: Double,
    val displayUnit: String,
    val displayQuantity: Double,
    val kcalTotal: Double,
    val proteinTotalG: Double,
    val carbsTotalG: Double,
    val fatTotalG: Double,
    val fiberTotalG: Double,
    val resolutionStatus: IngredientResolutionStatus,
)

/** Lançamento imutável de refeição no diário com snapshot nutricional preservado. */
@Entity(
    tableName = "meal_log_entries",
    indices = [
        Index(value = ["date"]),
    ],
)
data class MealLogEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val mealType: MealType,
    val entryType: LogEntryType,
    val recipeId: Long? = null,
    val foodItemId: Long? = null,
    val titleSnapshot: String,
    val servingsConsumed: Double? = null,
    val amountInGrams: Double? = null,
    val displayUnit: String? = null,
    val displayQuantity: Double? = null,
    val kcalConsumed: Double,
    val proteinConsumedG: Double,
    val carbsConsumedG: Double,
    val fatConsumedG: Double,
    val fiberConsumedG: Double,
    val loggedAt: Long,
)

/** Registro individual de consumo de água em mililitros por data (`YYYY-MM-DD`). */
@Entity(
    tableName = "water_logs",
    indices = [Index(value = ["date"])],
)
data class WaterLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val amountMl: Int,
    val loggedAt: Long,
)

/** Medição diária de peso corporal e percentual opcional de gordura. */
@Entity(tableName = "body_metrics")
data class BodyMetricEntity(
    @PrimaryKey val date: String,
    val weightKg: Double,
    val bodyFatPercent: Double? = null,
    val updatedAt: Long,
)

/** Modelo salvo de refeição padrão / combo reutilizável no diário. */
@Entity(tableName = "meal_templates")
data class MealTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val defaultMealType: MealType? = null,
    val createdAt: Long,
)

/** Item de um modelo de refeição padrão com snapshot nutricional preservado. */
@Entity(
    tableName = "meal_template_items",
    foreignKeys = [
        ForeignKey(
            entity = MealTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = FoodItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodItemId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["templateId"]),
        Index(value = ["recipeId"]),
        Index(value = ["foodItemId"]),
    ],
)
data class MealTemplateItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val templateId: Long,
    val entryType: LogEntryType,
    val recipeId: Long? = null,
    val foodItemId: Long? = null,
    val titleSnapshot: String,
    val servings: Double? = null,
    val amountInGrams: Double? = null,
    val displayUnit: String? = null,
    val displayQuantity: Double? = null,
    val kcalSnapshot: Double,
    val proteinSnapshotG: Double,
    val carbsSnapshotG: Double,
    val fatSnapshotG: Double,
    val fiberSnapshotG: Double,
)
