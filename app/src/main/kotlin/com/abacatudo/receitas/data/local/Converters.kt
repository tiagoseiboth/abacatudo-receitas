package com.abacatudo.receitas.data.local

import androidx.room.TypeConverter
import com.abacatudo.receitas.domain.model.ActivityLevel
import com.abacatudo.receitas.domain.model.BiologicalSex
import com.abacatudo.receitas.domain.model.GoalPace
import com.abacatudo.receitas.domain.model.IngredientResolutionStatus
import com.abacatudo.receitas.domain.model.LogEntryType
import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.RecipeSource

/** Conversores de tipos enum para persistência no Room. */
class Converters {

    @TypeConverter
    fun fromBiologicalSex(value: BiologicalSex): String = value.name

    @TypeConverter
    fun toBiologicalSex(value: String): BiologicalSex = BiologicalSex.valueOf(value)

    @TypeConverter
    fun fromActivityLevel(value: ActivityLevel): String = value.name

    @TypeConverter
    fun toActivityLevel(value: String): ActivityLevel = ActivityLevel.valueOf(value)

    @TypeConverter
    fun fromGoalPace(value: GoalPace): String = value.name

    @TypeConverter
    fun toGoalPace(value: String): GoalPace = GoalPace.valueOf(value)

    @TypeConverter
    fun fromMealType(value: MealType): String = value.name

    @TypeConverter
    fun toMealType(value: String): MealType = MealType.valueOf(value)

    @TypeConverter
    fun fromRecipeSource(value: RecipeSource): String = value.name

    @TypeConverter
    fun toRecipeSource(value: String): RecipeSource = RecipeSource.valueOf(value)

    @TypeConverter
    fun fromIngredientResolutionStatus(value: IngredientResolutionStatus): String = value.name

    @TypeConverter
    fun toIngredientResolutionStatus(value: String): IngredientResolutionStatus =
        IngredientResolutionStatus.valueOf(value)

    @TypeConverter
    fun fromLogEntryType(value: LogEntryType): String = value.name

    @TypeConverter
    fun toLogEntryType(value: String): LogEntryType = LogEntryType.valueOf(value)
}
