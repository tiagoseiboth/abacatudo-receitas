package com.abacatudo.receitas.core.update

import com.abacatudo.receitas.data.remote.AppUpdateClient
import com.abacatudo.receitas.data.remote.AppUpdateManifest
import com.abacatudo.receitas.data.remote.RemoteResult
import com.abacatudo.receitas.data.remote.UpdateCheckResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Estado do fluxo de verificação, download e instalação de atualização do app. */
sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data class Checking(val isManual: Boolean) : AppUpdateStatus
    data class UpToDate(val latestVersionName: String, val showFeedback: Boolean) : AppUpdateStatus
    data class Available(val manifest: AppUpdateManifest) : AppUpdateStatus
    data class Downloading(
        val manifest: AppUpdateManifest,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : AppUpdateStatus
    data class ReadyToInstall(
        val manifest: AppUpdateManifest,
        val apkFilePath: String,
        val needsInstallPermission: Boolean = false,
    ) : AppUpdateStatus
    data class Error(
        val messagePtBr: String,
        val manifest: AppUpdateManifest? = null,
        val showDialog: Boolean = false,
    ) : AppUpdateStatus
}

/** Estado de interface consumido pelo diálogo global de atualização e pela aba Perfil. */
data class AppUpdateUiState(
    val currentVersionCode: Int,
    val currentVersionName: String,
    val status: AppUpdateStatus = AppUpdateStatus.Idle,
    val showDialog: Boolean = false,
    val lastAvailableManifest: AppUpdateManifest? = null,
)

/** Coordena verificação automática/manual, download em cache e preparação da instalação in-place. */
class AppUpdateManager(
    private val client: AppUpdateClient,
    private val updatesDir: File,
    private val currentVersionCode: Int,
    private val currentVersionName: String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val autoCheckCooldownMs: Long = 60_000L,
) {

    private val _uiState = MutableStateFlow(
        AppUpdateUiState(
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
        ),
    )
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var lastAutoCheckMs: Long? = null
    private var dismissedVersionCodeInSession: Int? = null
    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    fun cleanupInstalledUpdates() {
        client.cleanupOldApks(updatesDir, currentVersionCode)
    }

    fun checkOnAppOpen() {
        val current = _uiState.value
        if (current.status is AppUpdateStatus.Checking ||
            current.status is AppUpdateStatus.Downloading ||
            current.status is AppUpdateStatus.ReadyToInstall ||
            current.showDialog
        ) {
            return
        }

        val now = clockMs()
        val last = lastAutoCheckMs
        if (last != null && (now - last) < autoCheckCooldownMs) {
            return
        }
        lastAutoCheckMs = now
        runCheck(isManual = false)
    }

    fun checkManually() {
        val current = _uiState.value
        if (current.status is AppUpdateStatus.Downloading ||
            current.status is AppUpdateStatus.Checking
        ) {
            return
        }
        dismissedVersionCodeInSession = null
        lastAutoCheckMs = clockMs()
        runCheck(isManual = true)
    }

    private fun runCheck(isManual: Boolean) {
        checkJob?.cancel()
        _uiState.update { state ->
            state.copy(
                status = AppUpdateStatus.Checking(isManual = isManual),
                showDialog = false,
            )
        }

        checkJob = scope.launch {
            val result = withContext(ioDispatcher) {
                client.checkForUpdate(currentVersionCode)
            }
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val manifest = result.manifest
                    val dismissed = dismissedVersionCodeInSession
                    val shouldShow = if (isManual) {
                        true
                    } else {
                        dismissed == null || manifest.versionCode > dismissed
                    }
                    _uiState.update { state ->
                        state.copy(
                            status = AppUpdateStatus.Available(manifest),
                            lastAvailableManifest = manifest,
                            showDialog = shouldShow,
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update { state ->
                        state.copy(
                            status = AppUpdateStatus.UpToDate(
                                latestVersionName = result.latestVersionName,
                                showFeedback = isManual,
                            ),
                            lastAvailableManifest = null,
                            showDialog = false,
                        )
                    }
                }
                is UpdateCheckResult.Failure -> {
                    if (isManual) {
                        _uiState.update { state ->
                            state.copy(
                                status = AppUpdateStatus.Error(
                                    messagePtBr = result.messagePtBr,
                                    manifest = state.lastAvailableManifest,
                                    showDialog = false,
                                ),
                                showDialog = false,
                            )
                        }
                    } else {
                        _uiState.update { state ->
                            val fallbackStatus = state.lastAvailableManifest?.let {
                                AppUpdateStatus.Available(it)
                            } ?: AppUpdateStatus.Idle
                            state.copy(
                                status = fallbackStatus,
                                showDialog = false,
                            )
                        }
                    }
                }
            }
        }
    }

    fun startDownload(manifestOverride: AppUpdateManifest? = null) {
        val current = _uiState.value
        if (current.status is AppUpdateStatus.Downloading) return

        val manifest = manifestOverride
            ?: (current.status as? AppUpdateStatus.Available)?.manifest
            ?: (current.status as? AppUpdateStatus.Error)?.manifest
            ?: current.lastAvailableManifest
            ?: return

        val initialTotal = manifest.apkSizeBytes.coerceAtLeast(0L)
        _uiState.update {
            it.copy(
                status = AppUpdateStatus.Downloading(
                    manifest = manifest,
                    bytesRead = 0L,
                    totalBytes = initialTotal,
                ),
                lastAvailableManifest = manifest,
                showDialog = true,
            )
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            try {
                val result = withContext(ioDispatcher) {
                    client.downloadApk(manifest, updatesDir) { progress ->
                        _uiState.update { state ->
                            if (state.status is AppUpdateStatus.Downloading) {
                                state.copy(
                                    status = AppUpdateStatus.Downloading(
                                        manifest = manifest,
                                        bytesRead = progress.bytesRead,
                                        totalBytes = progress.totalBytes,
                                    ),
                                )
                            } else {
                                state
                            }
                        }
                    }
                }

                when (result) {
                    is RemoteResult.Success -> {
                        _uiState.update { state ->
                            state.copy(
                                status = AppUpdateStatus.ReadyToInstall(
                                    manifest = manifest,
                                    apkFilePath = result.data.absolutePath,
                                    needsInstallPermission = false,
                                ),
                                lastAvailableManifest = manifest,
                                showDialog = true,
                            )
                        }
                    }
                    is RemoteResult.Error -> {
                        _uiState.update { state ->
                            state.copy(
                                status = AppUpdateStatus.Error(
                                    messagePtBr = result.messagePtBr,
                                    manifest = manifest,
                                    showDialog = true,
                                ),
                                lastAvailableManifest = manifest,
                                showDialog = true,
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update { state ->
            val manifest = state.lastAvailableManifest
            if (manifest != null) {
                state.copy(
                    status = AppUpdateStatus.Available(manifest),
                    showDialog = true,
                )
            } else {
                state.copy(
                    status = AppUpdateStatus.Idle,
                    showDialog = false,
                )
            }
        }
    }

    fun onInstallPermissionRequired() {
        _uiState.update { state ->
            val status = state.status
            if (status is AppUpdateStatus.ReadyToInstall) {
                state.copy(status = status.copy(needsInstallPermission = true))
            } else {
                state
            }
        }
    }

    fun onInstallPermissionGranted() {
        _uiState.update { state ->
            val status = state.status
            if (status is AppUpdateStatus.ReadyToInstall) {
                state.copy(status = status.copy(needsInstallPermission = false))
            } else {
                state
            }
        }
    }

    fun onInstallLaunchError(messagePtBr: String) {
        _uiState.update { state ->
            state.copy(
                status = AppUpdateStatus.Error(
                    messagePtBr = messagePtBr,
                    manifest = state.lastAvailableManifest,
                    showDialog = true,
                ),
                showDialog = true,
            )
        }
    }

    fun openUpdateDialog() {
        _uiState.update { state ->
            when (state.status) {
                is AppUpdateStatus.Downloading,
                is AppUpdateStatus.ReadyToInstall -> state.copy(showDialog = true)
                else -> {
                    val manifest = state.lastAvailableManifest ?: return@update state
                    state.copy(
                        status = AppUpdateStatus.Available(manifest),
                        showDialog = true,
                    )
                }
            }
        }
    }

    fun dismissDialog() {
        val current = _uiState.value
        when (val status = current.status) {
            is AppUpdateStatus.Downloading -> return
            is AppUpdateStatus.Available -> {
                dismissedVersionCodeInSession = status.manifest.versionCode
                _uiState.update { it.copy(showDialog = false) }
            }
            is AppUpdateStatus.ReadyToInstall -> {
                dismissedVersionCodeInSession = status.manifest.versionCode
                _uiState.update { it.copy(showDialog = false) }
            }
            is AppUpdateStatus.Error -> {
                if (status.showDialog) {
                    val nextStatus = status.manifest?.let { AppUpdateStatus.Available(it) }
                        ?: AppUpdateStatus.Idle
                    _uiState.update { it.copy(status = nextStatus, showDialog = false) }
                } else {
                    _uiState.update { it.copy(showDialog = false) }
                }
            }
            else -> _uiState.update { it.copy(showDialog = false) }
        }
    }
}
