package com.abacatudo.receitas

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
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abacatudo.receitas.data.local.ThemePreference
import com.abacatudo.receitas.ui.navigation.AbacatudoNavHost
import com.abacatudo.receitas.ui.theme.AbacatudoTheme

/** Activity única do aplicativo Abacatudo Receitas. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
                    modifier = Modifier.fillMaxSize(),
                )
            }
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
