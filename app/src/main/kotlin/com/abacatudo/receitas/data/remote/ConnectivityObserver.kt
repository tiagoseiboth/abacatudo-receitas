package com.abacatudo.receitas.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Observador reativo do estado de conectividade do dispositivo. */
class ConnectivityObserver(context: Context) {

    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var currentDefaultNetwork: Network? =
        runCatching { connectivityManager?.activeNetwork }.getOrNull()

    private val _isOnlineFlow = MutableStateFlow(isCurrentlyOnline())

    /** Fluxo contínuo indicando se há rede padrão ativa com acesso à internet. */
    val isOnlineFlow: StateFlow<Boolean> = _isOnlineFlow.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            currentDefaultNetwork = network
            val capabilities = runCatching {
                connectivityManager?.getNetworkCapabilities(network)
            }.getOrNull()
            _isOnlineFlow.value = capabilities?.let(::capabilitiesHasInternet) ?: true
        }

        override fun onLost(network: Network) {
            val tracked = currentDefaultNetwork
            if (tracked != null && tracked != network) {
                return
            }
            currentDefaultNetwork = null
            _isOnlineFlow.value = isCurrentlyOnline()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            currentDefaultNetwork = network
            _isOnlineFlow.value = capabilitiesHasInternet(networkCapabilities)
        }

        override fun onUnavailable() {
            _isOnlineFlow.value = isCurrentlyOnline()
        }
    }

    init {
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
    }

    /** Verifica de forma síncrona se há rede ativa utilizável no momento. */
    fun isCurrentlyOnline(): Boolean {
        val manager = connectivityManager ?: return false
        return try {
            val activeNetwork = manager.activeNetwork
            val capabilities = activeNetwork?.let { manager.getNetworkCapabilities(it) }
            hasUsableInternet(
                hasActiveNetwork = activeNetwork != null,
                hasInternetCapability = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                isCaptivePortal = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
            )
        } catch (_: SecurityException) {
            true
        }
    }

    /** Reavalia a conectividade de forma síncrona, atualiza [isOnlineFlow] e retorna o estado atual. */
    fun refresh(): Boolean {
        val online = isCurrentlyOnline()
        _isOnlineFlow.value = online
        return online
    }

    private fun capabilitiesHasInternet(capabilities: NetworkCapabilities): Boolean =
        hasUsableInternet(
            hasActiveNetwork = true,
            hasInternetCapability = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            isCaptivePortal = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
        )

    companion object {
        /** Regra pura de elegibilidade da rede sem depender de NET_CAPABILITY_VALIDATED. */
        internal fun hasUsableInternet(
            hasActiveNetwork: Boolean,
            hasInternetCapability: Boolean?,
            isCaptivePortal: Boolean?,
        ): Boolean {
            if (!hasActiveNetwork) return false
            if (hasInternetCapability == null) return true
            return hasInternetCapability && isCaptivePortal != true
        }
    }
}
