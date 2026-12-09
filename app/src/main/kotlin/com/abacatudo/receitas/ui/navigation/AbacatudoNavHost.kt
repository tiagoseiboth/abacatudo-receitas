package com.abacatudo.receitas.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.abacatudo.receitas.di.AppContainer
import com.abacatudo.receitas.ui.components.AppUpdateDialogHost
import com.abacatudo.receitas.ui.screens.amigos.AmigosScreen
import com.abacatudo.receitas.ui.screens.amigos.AmigosViewModel
import com.abacatudo.receitas.ui.screens.amigos.GrupoDetalheScreen
import com.abacatudo.receitas.ui.screens.amigos.GrupoDetalheViewModel
import com.abacatudo.receitas.ui.screens.cardapios.CardapiosScreen
import com.abacatudo.receitas.ui.screens.cardapios.CardapiosViewModel
import com.abacatudo.receitas.ui.screens.criar.CriarEditarReceitaScreen
import com.abacatudo.receitas.ui.screens.criar.CriarEditarReceitaViewModel
import com.abacatudo.receitas.ui.screens.detalhe.DetalheReceitaScreen
import com.abacatudo.receitas.ui.screens.detalhe.DetalheReceitaViewModel
import com.abacatudo.receitas.ui.screens.geladeira.GeladeiraScreen
import com.abacatudo.receitas.ui.screens.geladeira.GeladeiraViewModel
import com.abacatudo.receitas.ui.screens.historico.HistoricoScreen
import com.abacatudo.receitas.ui.screens.historico.HistoricoViewModel
import com.abacatudo.receitas.ui.screens.hoje.HojeScreen
import com.abacatudo.receitas.ui.screens.hoje.HojeViewModel
import com.abacatudo.receitas.ui.screens.importar.ImportarReceitaScreen
import com.abacatudo.receitas.ui.screens.importar.ImportarReceitaViewModel
import com.abacatudo.receitas.ui.screens.inteligente.RegistroInteligenteScreen
import com.abacatudo.receitas.ui.screens.inteligente.RegistroInteligenteViewModel
import com.abacatudo.receitas.ui.screens.onboarding.OnboardingScreen
import com.abacatudo.receitas.ui.screens.onboarding.OnboardingViewModel
import com.abacatudo.receitas.ui.screens.perfil.PerfilScreen
import com.abacatudo.receitas.ui.screens.perfil.PerfilViewModel
import com.abacatudo.receitas.ui.screens.receitas.ReceitasScreen
import com.abacatudo.receitas.ui.screens.receitas.ReceitasViewModel
import com.abacatudo.receitas.ui.screens.saldo.SugestoesSaldoScreen
import com.abacatudo.receitas.ui.screens.saldo.SugestoesSaldoViewModel
import com.abacatudo.receitas.ui.screens.scanner.ScannerProdutoScreen
import com.abacatudo.receitas.ui.screens.scanner.ScannerProdutoViewModel
import com.abacatudo.receitas.ui.screens.treino.AgendaTreinoScreen
import com.abacatudo.receitas.ui.screens.treino.AgendaTreinoViewModel

private data class BottomTabItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Screen,
    val isSelected: (androidx.navigation.NavDestination?) -> Boolean,
)

/** Host principal de navegação com barra inferior de 5 abas e fluxo inicial de onboarding. */
@Composable
fun AbacatudoNavHost(
    container: AppContainer,
    openAgendaOnLaunch: Boolean = false,
    onAgendaLaunchConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var startDestination by remember { mutableStateOf<Screen?>(null) }

    LaunchedEffect(container) {
        if (startDestination == null) {
            val profile = container.profileRepository.getProfile()
            startDestination = if (profile?.onboardingCompleted == true) {
                Screen.Hoje()
            } else {
                Screen.Onboarding
            }
        }
    }

    val resolvedStart = startDestination
    if (resolvedStart == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val updateState by container.appUpdateManager.uiState.collectAsStateWithLifecycle()
    val socialUnreadBadge by container.socialRepository.observeUnreadBadgeCount()
        .collectAsStateWithLifecycle(initialValue = 0)

    LaunchedEffect(openAgendaOnLaunch, resolvedStart) {
        if (openAgendaOnLaunch && resolvedStart != Screen.Onboarding) {
            navController.navigate(Screen.AgendaTreino(openCheckinOnStart = false)) {
                launchSingleTop = true
            }
            onAgendaLaunchConsumed()
        }
    }

    val tabs = remember {
        listOf(
            BottomTabItem(
                label = "Hoje",
                selectedIcon = Icons.Filled.Today,
                unselectedIcon = Icons.Outlined.Today,
                route = Screen.Hoje(),
                isSelected = { it?.hasRoute<Screen.Hoje>() == true },
            ),
            BottomTabItem(
                label = "Receitas",
                selectedIcon = Icons.AutoMirrored.Filled.MenuBook,
                unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook,
                route = Screen.Receitas,
                isSelected = { it?.hasRoute<Screen.Receitas>() == true },
            ),
            BottomTabItem(
                label = "Amigos",
                selectedIcon = Icons.Filled.Groups,
                unselectedIcon = Icons.Outlined.Groups,
                route = Screen.Amigos,
                isSelected = { it?.hasRoute<Screen.Amigos>() == true },
            ),
            BottomTabItem(
                label = "Histórico",
                selectedIcon = Icons.Filled.CalendarMonth,
                unselectedIcon = Icons.Outlined.CalendarMonth,
                route = Screen.Historico,
                isSelected = { it?.hasRoute<Screen.Historico>() == true },
            ),
            BottomTabItem(
                label = "Perfil",
                selectedIcon = Icons.Filled.Person,
                unselectedIcon = Icons.Outlined.Person,
                route = Screen.Perfil,
                isSelected = { it?.hasRoute<Screen.Perfil>() == true },
            ),
        )
    }

    val showBottomBar = tabs.any { it.isSelected(currentDestination) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    tabs.forEach { tab ->
                        val selected = tab.isSelected(currentDestination)
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navController.navigate(tab.route) {
                                        popUpTo<Screen.Hoje> {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                if (tab.route is Screen.Amigos && socialUnreadBadge > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge {
                                                Text(
                                                    text = if (socialUnreadBadge > 99) "99+" else socialUnreadBadge.toString(),
                                                )
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = resolvedStart,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable<Screen.Onboarding> {
                val viewModel: OnboardingViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { OnboardingViewModel(container.profileRepository) }
                    },
                )
                OnboardingScreen(
                    viewModel = viewModel,
                    onOnboardingComplete = {
                        navController.navigate(Screen.Hoje()) {
                            popUpTo<Screen.Onboarding> { inclusive = true }
                        }
                    },
                )
            }

            composable<Screen.Hoje> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.Hoje>()
                val viewModel: HojeViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            HojeViewModel(
                                diaryRepository = container.diaryRepository,
                                recipeRepository = container.recipeRepository,
                                foodRepository = container.foodRepository,
                                profileRepository = container.profileRepository,
                                connectivityObserver = container.connectivityObserver,
                                initialDate = route.date,
                                waterRepository = container.waterRepository,
                                mealTemplateRepository = container.mealTemplateRepository,
                                workoutRepository = container.workoutRepository,
                            )
                        }
                    },
                )
                HojeScreen(
                    viewModel = viewModel,
                    onOpenRecipeDetail = { recipeId ->
                        navController.navigate(Screen.DetalheReceita(recipeId = recipeId))
                    },
                    onCreateNewRecipe = {
                        navController.navigate(Screen.CriarEditarReceita(recipeId = null))
                    },
                    onOpenMealPlans = { date ->
                        navController.navigate(Screen.Cardapios(targetDate = date))
                    },
                    onOpenWorkoutAgenda = { date, openCheckin ->
                        navController.navigate(
                            Screen.AgendaTreino(
                                initialDate = date,
                                openCheckinOnStart = openCheckin,
                            ),
                        )
                    },
                    onOpenSmartEntry = { date, mealType, mode ->
                        navController.navigate(
                            Screen.RegistroInteligente(
                                date = date,
                                mealType = mealType,
                                initialMode = mode,
                            ),
                        )
                    },
                    onOpenBarcodeScanner = { date, mealType ->
                        navController.navigate(
                            Screen.ScannerProduto(
                                returnToDate = date,
                                returnToMealTypeName = mealType.name,
                            ),
                        )
                    },
                    onOpenRemainingSuggestions = { date, mealType ->
                        navController.navigate(
                            Screen.SugestoesSaldo(
                                date = date,
                                mealType = mealType,
                            ),
                        )
                    },
                )
            }

            composable<Screen.AgendaTreino> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.AgendaTreino>()
                val viewModel: AgendaTreinoViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            AgendaTreinoViewModel(
                                workoutRepository = container.workoutRepository,
                                initialDate = route.initialDate,
                            )
                        }
                    },
                )
                AgendaTreinoScreen(
                    viewModel = viewModel,
                    imageCompressor = container.imageCompressor,
                    openCheckinOnStart = route.openCheckinOnStart,
                    onBack = { navController.popBackStack() },
                )
            }

            composable<Screen.Receitas> {
                val viewModel: ReceitasViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            ReceitasViewModel(
                                recipeRepository = container.recipeRepository,
                                diaryRepository = container.diaryRepository,
                                aiNutritionService = container.aiNutritionService,
                                connectivityObserver = container.connectivityObserver,
                            )
                        }
                    },
                )
                ReceitasScreen(
                    viewModel = viewModel,
                    onOpenRecipeDetail = { recipeId ->
                        navController.navigate(Screen.DetalheReceita(recipeId = recipeId))
                    },
                    onNavigateToCreateRecipe = {
                        navController.navigate(Screen.CriarEditarReceita(recipeId = null))
                    },
                    onNavigateToImportRecipe = {
                        navController.navigate(Screen.ImportarReceita)
                    },
                    onNavigateToMealPlans = {
                        navController.navigate(Screen.Cardapios())
                    },
                    onNavigateToFridge = {
                        navController.navigate(Screen.Geladeira)
                    },
                )
            }

            composable<Screen.Amigos> {
                val viewModel: AmigosViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            AmigosViewModel(
                                socialRepository = container.socialRepository,
                                syncCoordinator = container.socialSyncCoordinator,
                                realtimeClient = container.supabaseRealtimeClient,
                            )
                        }
                    },
                )
                AmigosScreen(
                    viewModel = viewModel,
                    imageCompressor = container.imageCompressor,
                    onOpenGroup = { groupId ->
                        navController.navigate(Screen.DetalheGrupo(groupId = groupId))
                    },
                )
            }

            composable<Screen.DetalheGrupo> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.DetalheGrupo>()
                val viewModel: GrupoDetalheViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            GrupoDetalheViewModel(
                                groupId = route.groupId,
                                socialRepository = container.socialRepository,
                                syncCoordinator = container.socialSyncCoordinator,
                                realtimeClient = container.supabaseRealtimeClient,
                                workoutRepository = container.workoutRepository,
                            )
                        }
                    },
                )
                GrupoDetalheScreen(
                    viewModel = viewModel,
                    imageCompressor = container.imageCompressor,
                    onBack = { navController.popBackStack() },
                    onLeftGroup = { navController.popBackStack() },
                )
            }

            composable<Screen.Historico> {
                val viewModel: HistoricoViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            HistoricoViewModel(
                                diaryRepository = container.diaryRepository,
                                profileRepository = container.profileRepository,
                                waterRepository = container.waterRepository,
                                bodyMetricsRepository = container.bodyMetricsRepository,
                                workoutRepository = container.workoutRepository,
                            )
                        }
                    },
                )
                HistoricoScreen(
                    viewModel = viewModel,
                    onDayClick = { clickedDate ->
                        navController.navigate(Screen.Hoje(date = clickedDate)) {
                            popUpTo<Screen.Hoje> {
                                inclusive = true
                            }
                            launchSingleTop = true
                        }
                    },
                    onOpenWorkoutAgenda = {
                        navController.navigate(Screen.AgendaTreino())
                    },
                )
            }

            composable<Screen.Perfil> {
                val viewModel: PerfilViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            PerfilViewModel(
                                profileRepository = container.profileRepository,
                                foodRepository = container.foodRepository,
                                recipeRepository = container.recipeRepository,
                                settingsDataStore = container.settingsDataStore,
                                aiNutritionService = container.aiNutritionService,
                                bodyMetricsRepository = container.bodyMetricsRepository,
                            )
                        }
                    },
                )
                PerfilScreen(
                    viewModel = viewModel,
                    updateUiState = updateState,
                    onCheckUpdates = container.appUpdateManager::checkManually,
                    onOpenUpdateDialog = container.appUpdateManager::openUpdateDialog,
                )
            }

            composable<Screen.DetalheReceita> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.DetalheReceita>()
                val viewModel: DetalheReceitaViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            DetalheReceitaViewModel(
                                recipeId = route.recipeId,
                                recipeRepository = container.recipeRepository,
                                diaryRepository = container.diaryRepository,
                                profileRepository = container.profileRepository,
                                aiNutritionService = container.aiNutritionService,
                                connectivityObserver = container.connectivityObserver,
                                json = container.json,
                            )
                        }
                    },
                )
                DetalheReceitaScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onEditRecipe = { recipeId ->
                        navController.navigate(Screen.CriarEditarReceita(recipeId = recipeId))
                    },
                    onOpenDuplicatedRecipe = { newId ->
                        navController.navigate(Screen.DetalheReceita(recipeId = newId))
                    },
                    onRecipeDeleted = { navController.popBackStack() },
                )
            }

            composable<Screen.CriarEditarReceita> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.CriarEditarReceita>()
                val viewModel: CriarEditarReceitaViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            CriarEditarReceitaViewModel(
                                recipeId = route.recipeId,
                                recipeRepository = container.recipeRepository,
                                foodRepository = container.foodRepository,
                            )
                        }
                    },
                )
                CriarEditarReceitaScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onRecipeSaved = { navController.popBackStack() },
                )
            }

            composable<Screen.ImportarReceita> {
                val viewModel: ImportarReceitaViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            ImportarReceitaViewModel(
                                recipeWebScraper = container.recipeWebScraper,
                                foodRepository = container.foodRepository,
                                recipeRepository = container.recipeRepository,
                                aiNutritionService = container.aiNutritionService,
                                connectivityObserver = container.connectivityObserver,
                            )
                        }
                    },
                )
                ImportarReceitaScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onRecipeSaved = { navController.popBackStack() },
                )
            }

            composable<Screen.Cardapios> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.Cardapios>()
                val viewModel: CardapiosViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            CardapiosViewModel(
                                mealPlanRepository = container.mealPlanRepository,
                                diaryRepository = container.diaryRepository,
                                initialDate = route.targetDate,
                            )
                        }
                    },
                )
                CardapiosScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpenAppliedDate = { date ->
                        navController.navigate(Screen.Hoje(date = date)) {
                            popUpTo<Screen.Hoje> { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable<Screen.RegistroInteligente> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.RegistroInteligente>()
                val viewModel: RegistroInteligenteViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            RegistroInteligenteViewModel(
                                date = route.date,
                                initialMealType = route.mealType,
                                initialMode = route.initialMode,
                                foodRepository = container.foodRepository,
                                diaryRepository = container.diaryRepository,
                                aiNutritionService = container.aiNutritionService,
                                connectivityObserver = container.connectivityObserver,
                            )
                        }
                    },
                )
                RegistroInteligenteScreen(
                    viewModel = viewModel,
                    imageCompressor = container.imageCompressor,
                    onBack = { navController.popBackStack() },
                    onLoggedSuccessfully = { navController.popBackStack() },
                )
            }

            composable<Screen.ScannerProduto> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.ScannerProduto>()
                val viewModel: ScannerProdutoViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            ScannerProdutoViewModel(
                                returnToDate = route.returnToDate,
                                returnToMealType = route.resolvedMealType(),
                                foodRepository = container.foodRepository,
                                diaryRepository = container.diaryRepository,
                                openFoodFactsClient = container.openFoodFactsClient,
                                aiNutritionService = container.aiNutritionService,
                                connectivityObserver = container.connectivityObserver,
                            )
                        }
                    },
                )
                ScannerProdutoScreen(
                    viewModel = viewModel,
                    imageCompressor = container.imageCompressor,
                    onBack = { navController.popBackStack() },
                    onProductSaved = { navController.popBackStack() },
                )
            }

            composable<Screen.SugestoesSaldo> { backStackEntry ->
                val route = backStackEntry.toRoute<Screen.SugestoesSaldo>()
                val viewModel: SugestoesSaldoViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            SugestoesSaldoViewModel(
                                date = route.date,
                                initialMealType = route.mealType,
                                diaryRepository = container.diaryRepository,
                                profileRepository = container.profileRepository,
                                recipeRepository = container.recipeRepository,
                                aiNutritionService = container.aiNutritionService,
                                connectivityObserver = container.connectivityObserver,
                            )
                        }
                    },
                )
                SugestoesSaldoScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable<Screen.Geladeira> {
                val viewModel: GeladeiraViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            GeladeiraViewModel(
                                recipeRepository = container.recipeRepository,
                                diaryRepository = container.diaryRepository,
                                aiNutritionService = container.aiNutritionService,
                                connectivityObserver = container.connectivityObserver,
                            )
                        }
                    },
                )
                GeladeiraScreen(
                    viewModel = viewModel,
                    imageCompressor = container.imageCompressor,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }

    AppUpdateDialogHost(
        state = updateState,
        manager = container.appUpdateManager,
    )
}
