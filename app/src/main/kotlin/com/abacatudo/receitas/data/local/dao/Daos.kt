package com.abacatudo.receitas.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import com.abacatudo.receitas.data.local.entity.BodyMetricEntity
import com.abacatudo.receitas.data.local.entity.FoodItemEntity
import com.abacatudo.receitas.data.local.entity.GoalHistoryEntity
import com.abacatudo.receitas.data.local.entity.MealLogEntryEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateEntity
import com.abacatudo.receitas.data.local.entity.MealTemplateItemEntity
import com.abacatudo.receitas.data.local.entity.RecipeEntity
import com.abacatudo.receitas.data.local.entity.RecipeIngredientEntity
import com.abacatudo.receitas.data.local.entity.UserProfileEntity
import com.abacatudo.receitas.data.local.entity.WaterLogEntity
import com.abacatudo.receitas.domain.model.MealType
import kotlinx.coroutines.flow.Flow

/** Receita agregada com sua lista de ingredientes. */
data class RecipeWithIngredients(
    @Embedded val recipe: RecipeEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "recipeId",
    )
    val ingredients: List<RecipeIngredientEntity>,
)

/** Modelo de refeição padrão agregado com seus itens salvos. */
data class MealTemplateWithItems(
    @Embedded val template: MealTemplateEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "templateId",
    )
    val items: List<MealTemplateItemEntity>,
)

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun observeProfile(): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun getProfile(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: UserProfileEntity)
}

@Dao
interface GoalHistoryDao {
    @Query("SELECT * FROM goal_history ORDER BY effectiveDate ASC")
    fun observeAll(): Flow<List<GoalHistoryEntity>>

    @Query("SELECT * FROM goal_history ORDER BY effectiveDate ASC")
    suspend fun getAll(): List<GoalHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: GoalHistoryEntity)
}

@Dao
interface FoodItemDao {
    @Query("SELECT * FROM food_items ORDER BY isCustom DESC, name ASC")
    fun observeAll(): Flow<List<FoodItemEntity>>

    @Query("SELECT * FROM food_items WHERE normalizedName LIKE '%' || :query || '%' ORDER BY isCustom DESC, name ASC")
    fun searchByNormalizedName(query: String): Flow<List<FoodItemEntity>>

    @Query("SELECT * FROM food_items ORDER BY isCustom DESC, name ASC")
    suspend fun getAll(): List<FoodItemEntity>

    @Query("SELECT * FROM food_items WHERE id = :id")
    suspend fun getById(id: Long): FoodItemEntity?

    @Query("SELECT * FROM food_items WHERE name = :name LIMIT 1")
    suspend fun getByExactName(name: String): FoodItemEntity?

    @Query("SELECT * FROM food_items WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun getByNormalizedName(normalizedName: String): FoodItemEntity?

    @Query("SELECT * FROM food_items WHERE barcode = :barcode LIMIT 1")
    suspend fun getByBarcode(barcode: String): FoodItemEntity?

    @Query("SELECT COUNT(*) FROM food_items")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(food: FoodItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(foods: List<FoodItemEntity>): List<Long>

    @Update
    suspend fun update(food: FoodItemEntity)

    @Query("DELETE FROM food_items WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface RecipeDao {
    @Transaction
    @Query("SELECT * FROM recipes WHERE isInLibrary = 1 ORDER BY isFavorite DESC, updatedAt DESC")
    fun observeLibraryRecipes(): Flow<List<RecipeWithIngredients>>

    @Transaction
    @Query("SELECT * FROM recipes WHERE isFavorite = 1 AND isInLibrary = 1 ORDER BY updatedAt DESC")
    fun observeFavoriteRecipes(): Flow<List<RecipeWithIngredients>>

    @Transaction
    @Query("SELECT * FROM recipes ORDER BY updatedAt DESC")
    fun observeAllWithIngredients(): Flow<List<RecipeWithIngredients>>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    fun observeByIdWithIngredients(id: Long): Flow<RecipeWithIngredients?>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun getByIdWithIngredients(id: Long): RecipeWithIngredients?

    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun getById(id: Long): RecipeEntity?

    @Query("SELECT * FROM recipes WHERE normalizedTitle = :normalizedTitle LIMIT 1")
    suspend fun getByNormalizedTitle(normalizedTitle: String): RecipeEntity?

    @Query("SELECT * FROM recipes WHERE source = 'BUILTIN'")
    suspend fun getBuiltinRecipes(): List<RecipeEntity>

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId ORDER BY id ASC")
    suspend fun getIngredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity>

    @Query("SELECT COUNT(*) FROM recipes")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecipe(recipe: RecipeEntity): Long

    @Update
    suspend fun updateRecipe(recipe: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun deleteRecipeById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIngredients(items: List<RecipeIngredientEntity>)

    @Query("DELETE FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun deleteIngredientsForRecipe(recipeId: Long)

    @Query("UPDATE recipes SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long)

    @Query("UPDATE recipes SET isInLibrary = :isInLibrary, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateInLibrary(id: Long, isInLibrary: Boolean, updatedAt: Long)

    @Query("UPDATE recipes SET cachedTipsJson = :tipsJson, cachedTipsUpdatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCachedTips(id: Long, tipsJson: String, updatedAt: Long)
}

@Dao
interface MealLogDao {
    @Query("SELECT * FROM meal_log_entries WHERE date = :date ORDER BY loggedAt ASC, id ASC")
    fun observeByDate(date: String): Flow<List<MealLogEntryEntity>>

    @Query("SELECT * FROM meal_log_entries WHERE date BETWEEN :startDate AND :endDate ORDER BY date DESC, loggedAt ASC")
    fun observeByDateRange(startDate: String, endDate: String): Flow<List<MealLogEntryEntity>>

    @Query("SELECT * FROM meal_log_entries WHERE date = :date ORDER BY loggedAt ASC, id ASC")
    suspend fun getByDate(date: String): List<MealLogEntryEntity>

    @Query("SELECT * FROM meal_log_entries WHERE mealType = :mealType ORDER BY loggedAt DESC, id DESC LIMIT :limit")
    suspend fun getRecentForMealType(mealType: MealType, limit: Int = 20): List<MealLogEntryEntity>

    @Query("SELECT * FROM meal_log_entries WHERE id = :id")
    suspend fun getById(id: Long): MealLogEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: MealLogEntryEntity): Long

    @Update
    suspend fun update(entry: MealLogEntryEntity)

    @Query("DELETE FROM meal_log_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM meal_log_entries WHERE date = :date")
    suspend fun deleteByDate(date: String)
}

@Dao
interface WaterLogDao {
    @Query("SELECT * FROM water_logs WHERE date = :date ORDER BY loggedAt ASC, id ASC")
    fun observeByDate(date: String): Flow<List<WaterLogEntity>>

    @Query("SELECT * FROM water_logs WHERE date BETWEEN :startDate AND :endDate ORDER BY date DESC, loggedAt ASC")
    fun observeByDateRange(startDate: String, endDate: String): Flow<List<WaterLogEntity>>

    @Query("SELECT * FROM water_logs WHERE date = :date ORDER BY loggedAt DESC, id DESC LIMIT 1")
    suspend fun getLatestForDate(date: String): WaterLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: WaterLogEntity): Long

    @Query("DELETE FROM water_logs WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface BodyMetricDao {
    @Query("SELECT * FROM body_metrics ORDER BY date DESC")
    fun observeAllDesc(): Flow<List<BodyMetricEntity>>

    @Query("SELECT * FROM body_metrics WHERE date BETWEEN :startDate AND :endDate ORDER BY date ASC")
    fun observeByDateRange(startDate: String, endDate: String): Flow<List<BodyMetricEntity>>

    @Query("SELECT * FROM body_metrics ORDER BY date DESC LIMIT 1")
    suspend fun getLatest(): BodyMetricEntity?

    @Query("SELECT * FROM body_metrics WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): BodyMetricEntity?

    @Query("SELECT COUNT(*) FROM body_metrics")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(metric: BodyMetricEntity)

    @Query("DELETE FROM body_metrics WHERE date = :date")
    suspend fun deleteByDate(date: String)
}

@Dao
interface MealTemplateDao {
    @Transaction
    @Query("SELECT * FROM meal_templates ORDER BY createdAt DESC, id DESC")
    fun observeAllWithItems(): Flow<List<MealTemplateWithItems>>

    @Transaction
    @Query("SELECT * FROM meal_templates WHERE id = :id")
    suspend fun getByIdWithItems(id: Long): MealTemplateWithItems?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: MealTemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<MealTemplateItemEntity>)

    @Query("DELETE FROM meal_templates WHERE id = :id")
    suspend fun deleteTemplateById(id: Long)
}
