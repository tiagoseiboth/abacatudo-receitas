package com.abacatudo.receitas

import android.app.Application
import com.abacatudo.receitas.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Classe Application responsável por inicializar o container de dependências e o seed inicial. */
class AbacatudoApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            container.databaseSeeder.seedIfNeeded()
            container.appUpdateManager.cleanupInstalledUpdates()
        }
    }
}
