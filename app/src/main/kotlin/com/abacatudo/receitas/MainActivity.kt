package com.abacatudo.receitas

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.core.reminder.WorkoutReminderScheduler
import com.abacatudo.receitas.data.local.ThemePreference
import com.abacatudo.receitas.ui.navigation.AbacatudoNavHost
import com.abacatudo.receitas.ui.theme.AbacatudoTheme

/** Activity única do aplicativo Abacatudo Receitas. */
class MainActivity : ComponentActivity() {

    private var openAgendaFromIntent by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        openAgendaFromIntent = intent?.getBooleanExtra(
            WorkoutReminderScheduler.EXTRA_OPEN_AGENDA_TREINO,
            false,
        ) == true
        val container = (application as AbacatudoApplication).container

        enableEdgeToEdge()
        setContent {
            val themePreference by container.settingsDataStore.themePreferenceFlow
                .collectAsStateWithLifecycle(initialValue = ThemePreference.SYSTEM)
            val isSystemDark = isSystemInDarkTheme()
            val darkTheme = when (themePreference) {
                ThemePreference.SYSTEM -> isSystemDark
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }

            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
            }

            AbacatudoTheme(darkTheme = darkTheme) {
                AbacatudoNavHost(
                    container = container,
                    openAgendaOnLaunch = openAgendaFromIntent,
                    onAgendaLaunchConsumed = { openAgendaFromIntent = false },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(WorkoutReminderScheduler.EXTRA_OPEN_AGENDA_TREINO, false)) {
            openAgendaFromIntent = true
        }
    }

    override fun onStart() {
        super.onStart()
        val container = (application as AbacatudoApplication).container
        container.connectivityObserver.refresh()
        container.appUpdateManager.checkOnAppOpen()
        container.socialSyncCoordinator.onAppForeground()
    }

    override fun onResume() {
        super.onResume()
        (application as AbacatudoApplication).container.connectivityObserver.refresh()
    }

    override fun onStop() {
        super.onStop()
        (application as AbacatudoApplication).container.socialSyncCoordinator.onAppBackground()
    }
}
