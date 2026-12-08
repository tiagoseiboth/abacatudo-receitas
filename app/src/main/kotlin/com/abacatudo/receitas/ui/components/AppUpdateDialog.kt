package com.abacatudo.receitas.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abacatudo.receitas.core.update.ApkInstallerHelper
import com.abacatudo.receitas.core.update.AppUpdateManager
import com.abacatudo.receitas.core.update.AppUpdateStatus
import com.abacatudo.receitas.core.update.AppUpdateUiState
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Host global do diálogo de verificação, download e instalação de atualizações via GitHub. */
@Composable
fun AppUpdateDialogHost(
    state: AppUpdateUiState,
    manager: AppUpdateManager,
) {
    if (!state.showDialog) return

    val context = LocalContext.current
    var autoLaunchedApkPath by rememberSaveable { mutableStateOf<String?>(null) }

    fun launchInstall(apkFilePath: String) {
        val file = File(apkFilePath)
        if (!file.exists()) {
            manager.onInstallLaunchError("Arquivo de atualização não encontrado. Tente baixar novamente.")
            return
        }
        if (!ApkInstallerHelper.canInstallPackages(context)) {
            manager.onInstallPermissionRequired()
            return
        }
        val launched = runCatching {
            context.startActivity(ApkInstallerHelper.createInstallApkIntent(context, file))
        }
        if (launched.isFailure) {
            manager.onInstallLaunchError(
                "Não foi possível abrir o instalador do Android. Tente abrir o release no GitHub.",
            )
        }
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val currentStatus = state.status
        if (currentStatus is AppUpdateStatus.ReadyToInstall &&
            ApkInstallerHelper.canInstallPackages(context)
        ) {
            manager.onInstallPermissionGranted()
            launchInstall(currentStatus.apkFilePath)
        }
    }

    when (val status = state.status) {
        is AppUpdateStatus.Available -> {
            val manifest = status.manifest
            AlertDialog(
                onDismissRequest = manager::dismissDialog,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                title = {
                    Text(
                        text = "Nova atualização disponível",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "v${state.currentVersionName} → v${manifest.versionName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                if (manifest.apkSizeBytes > 0L) {
                                    Text(
                                        text = formatFileSizeMb(manifest.apkSizeBytes),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }

                        if (manifest.changelog.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "O que mudou:",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                manifest.changelog.forEach { item ->
                                    Text(
                                        text = "• $item",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Verificado com SHA-256 via GitHub. Seus dados serão mantidos.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (manifest.releaseUrl.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    ApkInstallerHelper.openReleaseInBrowser(context, manifest.releaseUrl)
                                },
                            ) {
                                Text("Abrir no GitHub")
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { manager.startDownload(manifest) },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Baixar e atualizar",
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = manager::dismissDialog) {
                        Text("Depois")
                    }
                },
            )
        }

        is AppUpdateStatus.Downloading -> {
            val total = status.totalBytes
            val progressFraction = if (total > 0L) {
                (status.bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
            AlertDialog(
                onDismissRequest = {},
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                title = {
                    Text(
                        text = "Baixando v${status.manifest.versionName}...",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (progressFraction != null) {
                            LinearProgressIndicator(
                                progress = { progressFraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            val percent = (progressFraction * 100f).roundToInt()
                            Text(
                                text = "$percent% • ${formatFileSizeMb(status.bytesRead)} / ${formatFileSizeMb(total)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "${formatFileSizeMb(status.bytesRead)} baixados...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = manager::cancelDownload) {
                        Text("Cancelar")
                    }
                },
            )
        }

        is AppUpdateStatus.ReadyToInstall -> {
            LaunchedEffect(status.apkFilePath) {
                if (autoLaunchedApkPath != status.apkFilePath) {
                    autoLaunchedApkPath = status.apkFilePath
                    launchInstall(status.apkFilePath)
                }
            }

            AlertDialog(
                onDismissRequest = manager::dismissDialog,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                title = {
                    Text(
                        text = if (status.needsInstallPermission) {
                            "Permitir instalação de atualização"
                        } else {
                            "Atualização v${status.manifest.versionName} pronta"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (status.needsInstallPermission) {
                                "Para concluir a atualização, ative \"Permitir desta fonte\" nas configurações do Android e volte para o app."
                            } else {
                                "Download concluído e verificado com SHA-256. Toque abaixo para atualizar sem perder seus dados."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Seus dados, receitas e histórico serão mantidos.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                confirmButton = {
                    if (status.needsInstallPermission) {
                        Button(
                            onClick = {
                                settingsLauncher.launch(
                                    ApkInstallerHelper.createUnknownSourcesSettingsIntent(context),
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Abrir configurações")
                        }
                    } else {
                        Button(
                            onClick = { launchInstall(status.apkFilePath) },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Instalar agora")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = manager::dismissDialog) {
                        Text("Depois")
                    }
                },
            )
        }

        is AppUpdateStatus.Error -> {
            val manifest = status.manifest
            AlertDialog(
                onDismissRequest = manager::dismissDialog,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                title = {
                    Text(
                        text = "Não foi possível atualizar",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = status.messagePtBr,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (manifest != null && manifest.releaseUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    ApkInstallerHelper.openReleaseInBrowser(context, manifest.releaseUrl)
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Abrir no GitHub")
                            }
                        }
                    }
                },
                confirmButton = {
                    if (manifest != null) {
                        Button(
                            onClick = { manager.startDownload(manifest) },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Tentar novamente")
                        }
                    } else {
                        Button(
                            onClick = manager::dismissDialog,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Fechar")
                        }
                    }
                },
                dismissButton = {
                    if (manifest != null) {
                        TextButton(onClick = manager::dismissDialog) {
                            Text("Fechar")
                        }
                    }
                },
            )
        }

        else -> Unit
    }
}

private fun formatFileSizeMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.forLanguageTag("pt-BR"), "%.1f MB", mb)
}
