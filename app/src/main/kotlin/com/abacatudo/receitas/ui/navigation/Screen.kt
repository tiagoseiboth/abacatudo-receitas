package com.abacatudo.receitas.ui.navigation

import com.abacatudo.receitas.domain.model.MealType
import com.abacatudo.receitas.domain.model.SmartEntryMode
import kotlinx.serialization.Serializable

/** Rotas tipadas de navegação do Abacatudo Receitas. */
@Serializable
sealed interface Screen {
    @Serializable
    data object Onboarding : Screen

    @Serializable
    data class Hoje(val date: String? = null) : Screen

    @Serializable
    data class AgendaTreino(
        val initialDate: String? = null,
        val openCheckinOnStart: Boolean = false,
    ) : Screen

    @Serializable
    data object Receitas : Screen

    @Serializable
    data object Amigos : Screen

    @Serializable
    data class DetalheGrupo(val groupId: String) : Screen

    @Serializable
    data object Historico : Screen

    @Serializable
    data object Perfil : Screen

    @Serializable
    data class DetalheReceita(val recipeId: Long) : Screen

    @Serializable
    data class CriarEditarReceita(val recipeId: Long? = null) : Screen

    @Serializable
    data object ImportarReceita : Screen

    @Serializable
    data class Cardapios(val targetDate: String? = null) : Screen

    @Serializable
    data class RegistroInteligente(
        val date: String,
        val mealType: MealType,
        val initialMode: SmartEntryMode = SmartEntryMode.PLATE_PHOTO,
    ) : Screen

    @Serializable
    data class ScannerProduto(
        val returnToDate: String? = null,
        val returnToMealTypeName: String? = null,
    ) : Screen {
        fun resolvedMealType(): MealType? =
            returnToMealTypeName?.let { runCatching { MealType.valueOf(it) }.getOrNull() }
    }

    @Serializable
    data class SugestoesSaldo(
        val date: String,
        val mealType: MealType,
    ) : Screen

    @Serializable
    data object Geladeira : Screen
}
