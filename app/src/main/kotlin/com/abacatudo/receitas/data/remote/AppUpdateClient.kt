package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Manifesto remoto de atualização publicado no GitHub (`update.json`). */
@Serializable
data class AppUpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val tag: String = "",
    val publishedAt: String = "",
    val apkUrl: String,
    val apkSizeBytes: Long = 0L,
    val apkSha256: String = "",
    val releaseUrl: String = "",
    val changelog: List<String> = emptyList(),
)

/** Resultado da verificação de atualização no GitHub. */
sealed interface UpdateCheckResult {
    data class UpdateAvailable(val manifest: AppUpdateManifest) : UpdateCheckResult
    data class UpToDate(val currentVersionCode: Int, val latestVersionName: String) : UpdateCheckResult
    data class Failure(val kind: RemoteErrorKind, val messagePtBr: String) : UpdateCheckResult
}

/** Progresso de download do APK de atualização. */
data class DownloadProgress(
    val bytesRead: Long,
    val totalBytes: Long,
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

/** Cliente HTTP puro para verificação e download seguro (com SHA-256) de atualizações via GitHub. */
class AppUpdateClient(
    private val manifestUrls: List<String> = defaultManifestUrls(),
    private val allowedDownloadHosts: Set<String> = DEFAULT_ALLOWED_DOWNLOAD_HOSTS,
    private val requireHttps: Boolean = true,
    private val isOnline: () -> Boolean = { true },
    private val manifestHttpClient: OkHttpClient = defaultManifestClient(),
    private val downloadHttpClient: OkHttpClient = defaultDownloadClient(),
    private val json: Json = defaultJson(),
    private val userAgent: String = "AbacatudoReceitas/${BuildConfig.VERSION_NAME} (Android)",
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    fun isTrustedUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim().toHttpUrlOrNull() ?: return false
        if (requireHttps && !url.isHttps) return false
        if (!requireHttps && url.scheme != "https" && url.scheme != "http") return false
        return url.host.lowercase(Locale.ROOT) in allowedDownloadHosts
    }

    suspend fun checkForUpdate(
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
    ): UpdateCheckResult {
        if (!isOnline()) {
            return UpdateCheckResult.Failure(
                kind = RemoteErrorKind.OFFLINE,
                messagePtBr = "Sem conexão com a internet para verificar atualizações.",
            )
        }
        if (manifestUrls.isEmpty()) {
            return UpdateCheckResult.Failure(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Endereço de atualização não configurado.",
            )
        }

        return withContext(ioDispatcher) {
            var lastFailure: UpdateCheckResult.Failure? = null
            var saw404Only = true

            for (url in manifestUrls) {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache")
                    .header("User-Agent", userAgent)
                    .build()

                try {
                    manifestHttpClient.newCall(request).execute().use { response ->
                        val code = response.code
                        if (code == 404) {
                            lastFailure = UpdateCheckResult.Failure(
                                kind = RemoteErrorKind.NOT_FOUND,
                                messagePtBr = "Nenhuma atualização publicada no GitHub ainda.",
                            )
                            return@use
                        }
                        saw404Only = false
                        if (!response.isSuccessful) {
                            lastFailure = UpdateCheckResult.Failure(
                                kind = RemoteErrorKind.NETWORK_ERROR,
                                messagePtBr = "Não foi possível verificar atualizações (HTTP $code).",
                            )
                            return@use
                        }

                        val rawBody = response.body.string().trimStart('\uFEFF').trim()
                        if (rawBody.isBlank()) {
                            lastFailure = UpdateCheckResult.Failure(
                                kind = RemoteErrorKind.PARSE_ERROR,
                                messagePtBr = "Manifesto de atualização vazio.",
                            )
                            return@use
                        }

                        val decoded = runCatching {
                            json.decodeFromString(AppUpdateManifest.serializer(), rawBody)
                        }.getOrElse {
                            lastFailure = UpdateCheckResult.Failure(
                                kind = RemoteErrorKind.PARSE_ERROR,
                                messagePtBr = "Não foi possível ler os dados da atualização.",
                            )
                            return@use
                        }

                        val validated = validateManifest(decoded)
                        if (validated is RemoteResult.Error) {
                            lastFailure = UpdateCheckResult.Failure(
                                kind = validated.kind,
                                messagePtBr = validated.messagePtBr,
                            )
                            return@use
                        }

                        val manifest = (validated as RemoteResult.Success).data
                        return@withContext if (manifest.versionCode > currentVersionCode) {
                            UpdateCheckResult.UpdateAvailable(manifest)
                        } else {
                            UpdateCheckResult.UpToDate(
                                currentVersionCode = currentVersionCode,
                                latestVersionName = manifest.versionName,
                            )
                        }
                    }
                } catch (e: SocketTimeoutException) {
                    saw404Only = false
                    lastFailure = UpdateCheckResult.Failure(
                        kind = RemoteErrorKind.TIMEOUT,
                        messagePtBr = "Tempo esgotado ao verificar atualizações no GitHub.",
                    )
                } catch (e: InterruptedIOException) {
                    saw404Only = false
                    lastFailure = UpdateCheckResult.Failure(
                        kind = RemoteErrorKind.TIMEOUT,
                        messagePtBr = "Tempo esgotado ao verificar atualizações no GitHub.",
                    )
                } catch (e: IOException) {
                    saw404Only = false
                    lastFailure = UpdateCheckResult.Failure(
                        kind = RemoteErrorKind.NETWORK_ERROR,
                        messagePtBr = "Falha de conexão ao consultar atualizações no GitHub.",
                    )
                }
            }

            if (saw404Only) {
                UpdateCheckResult.Failure(
                    kind = RemoteErrorKind.NOT_FOUND,
                    messagePtBr = "Nenhuma atualização publicada no GitHub ainda.",
                )
            } else {
                lastFailure ?: UpdateCheckResult.Failure(
                    kind = RemoteErrorKind.NETWORK_ERROR,
                    messagePtBr = "Não foi possível verificar atualizações.",
                )
            }
        }
    }

    private fun validateManifest(manifest: AppUpdateManifest): RemoteResult<AppUpdateManifest> {
        if (manifest.versionCode <= 0 || manifest.versionName.isBlank()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Manifesto de atualização com versão inválida.",
            )
        }
        if (!isTrustedUrl(manifest.apkUrl)) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "URL de download do APK não pertence ao domínio autorizado do GitHub.",
            )
        }
        val cleanSha = manifest.apkSha256.trim()
        if (cleanSha.isNotEmpty() && !SHA256_HEX_REGEX.matches(cleanSha)) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Assinatura SHA-256 do manifesto está em formato inválido.",
            )
        }
        val safeReleaseUrl = if (manifest.releaseUrl.isNotBlank() && isTrustedUrl(manifest.releaseUrl)) {
            manifest.releaseUrl.trim()
        } else {
            ""
        }
        return RemoteResult.Success(
            manifest.copy(
                versionName = manifest.versionName.trim(),
                apkUrl = manifest.apkUrl.trim(),
                apkSha256 = cleanSha.lowercase(Locale.ROOT),
                releaseUrl = safeReleaseUrl,
                changelog = manifest.changelog.map { it.trim() }.filter { it.isNotEmpty() },
            ),
        )
    }

    suspend fun downloadApk(
        manifest: AppUpdateManifest,
        targetDir: File,
        onProgress: (DownloadProgress) -> Unit = {},
    ): RemoteResult<File> {
        if (!isTrustedUrl(manifest.apkUrl)) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "URL de download do APK não autorizada.",
            )
        }
        val expectedSha = manifest.apkSha256.trim().lowercase(Locale.ROOT)
        if (expectedSha.isNotEmpty() && !SHA256_HEX_REGEX.matches(expectedSha)) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.PARSE_ERROR,
                messagePtBr = "Assinatura SHA-256 inválida no manifesto.",
            )
        }

        targetDir.mkdirs()
        val finalFile = File(targetDir, apkFileNameFor(manifest.versionCode))
        if (isValidCachedApk(finalFile, expectedSha, manifest.apkSizeBytes)) {
            val size = finalFile.length()
            onProgress(DownloadProgress(bytesRead = size, totalBytes = size))
            return RemoteResult.Success(finalFile)
        } else if (finalFile.exists()) {
            runCatching { finalFile.delete() }
        }

        if (!isOnline()) {
            return RemoteResult.Error(
                kind = RemoteErrorKind.OFFLINE,
                messagePtBr = "Sem conexão com a internet para baixar a atualização.",
            )
        }

        return withContext(ioDispatcher) {
            cleanupStrayUpdateFiles(targetDir, keepFileName = null)
            val partFile = File(targetDir, "update_${manifest.versionCode}.apk.part")
            if (partFile.exists()) {
                runCatching { partFile.delete() }
            }

            val request = Request.Builder()
                .url(manifest.apkUrl.trim())
                .get()
                .header("User-Agent", userAgent)
                .build()

            try {
                downloadHttpClient.newCall(request).execute().use { response ->
                    if (!isTrustedUrl(response.request.url.toString())) {
                        return@withContext RemoteResult.Error(
                            kind = RemoteErrorKind.PARSE_ERROR,
                            messagePtBr = "Redirecionamento para origem não confiável bloqueado.",
                        )
                    }
                    if (!response.isSuccessful) {
                        return@withContext RemoteResult.Error(
                            kind = RemoteErrorKind.NETWORK_ERROR,
                            messagePtBr = "Erro ao baixar atualização (HTTP ${response.code}).",
                        )
                    }

                    val body = response.body
                    val totalBytes = body.contentLength().takeIf { it > 0L }
                        ?: manifest.apkSizeBytes.coerceAtLeast(0L)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var bytesRead = 0L
                    var lastReportedBytes = 0L

                    onProgress(DownloadProgress(bytesRead = 0L, totalBytes = totalBytes))

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                if (read > 0) {
                                    output.write(buffer, 0, read)
                                    digest.update(buffer, 0, read)
                                    bytesRead += read
                                    if (bytesRead - lastReportedBytes >= PROGRESS_STEP_BYTES) {
                                        lastReportedBytes = bytesRead
                                        onProgress(DownloadProgress(bytesRead = bytesRead, totalBytes = totalBytes))
                                    }
                                }
                            }
                            output.flush()
                        }
                    }

                    onProgress(
                        DownloadProgress(
                            bytesRead = bytesRead,
                            totalBytes = if (totalBytes > 0L) totalBytes else bytesRead,
                        ),
                    )

                    if (bytesRead <= 0L || !hasZipMagicBytes(partFile)) {
                        runCatching { partFile.delete() }
                        return@withContext RemoteResult.Error(
                            kind = RemoteErrorKind.PARSE_ERROR,
                            messagePtBr = "O arquivo baixado não é um APK válido.",
                        )
                    }
                    if (manifest.apkSizeBytes > 0L && bytesRead != manifest.apkSizeBytes) {
                        runCatching { partFile.delete() }
                        return@withContext RemoteResult.Error(
                            kind = RemoteErrorKind.PARSE_ERROR,
                            messagePtBr = "Download incompleto: tamanho divergente do esperado.",
                        )
                    }

                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (expectedSha.isNotEmpty() && !actualSha.equals(expectedSha, ignoreCase = true)) {
                        runCatching { partFile.delete() }
                        return@withContext RemoteResult.Error(
                            kind = RemoteErrorKind.PARSE_ERROR,
                            messagePtBr = "Falha na verificação de integridade SHA-256 do APK.",
                        )
                    }

                    if (finalFile.exists()) {
                        runCatching { finalFile.delete() }
                    }
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        runCatching { partFile.delete() }
                    }

                    RemoteResult.Success(finalFile)
                }
            } catch (e: CancellationException) {
                runCatching { partFile.delete() }
                throw e
            } catch (e: SocketTimeoutException) {
                runCatching { partFile.delete() }
                RemoteResult.Error(
                    kind = RemoteErrorKind.TIMEOUT,
                    messagePtBr = "Tempo esgotado durante o download do APK.",
                )
            } catch (e: InterruptedIOException) {
                runCatching { partFile.delete() }
                RemoteResult.Error(
                    kind = RemoteErrorKind.TIMEOUT,
                    messagePtBr = "Download interrompido por tempo esgotado.",
                )
            } catch (e: IOException) {
                runCatching { partFile.delete() }
                RemoteResult.Error(
                    kind = RemoteErrorKind.NETWORK_ERROR,
                    messagePtBr = "Falha de rede durante o download da atualização.",
                )
            }
        }
    }

    private fun isValidCachedApk(
        file: File,
        expectedSha: String,
        expectedSizeBytes: Long,
    ): Boolean {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return false
        if (expectedSha.isBlank()) return false
        if (expectedSizeBytes > 0L && file.length() != expectedSizeBytes) return false
        if (!hasZipMagicBytes(file)) return false
        return computeSha256(file).equals(expectedSha, ignoreCase = true)
    }

    private fun cleanupStrayUpdateFiles(targetDir: File, keepFileName: String?) {
        runCatching {
            targetDir.listFiles()?.forEach { file ->
                if (file.name != keepFileName && (file.name.endsWith(".part") || file.name.endsWith(".apk"))) {
                    file.delete()
                }
            }
        }
    }

    fun cleanupOldApks(targetDir: File, currentVersionCode: Int) {
        if (!targetDir.exists() || !targetDir.isDirectory) return
        runCatching {
            targetDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".part")) {
                    runCatching { file.delete() }
                    return@forEach
                }
                val match = APK_FILENAME_REGEX.matchEntire(file.name) ?: return@forEach
                val version = match.groupValues[1].toIntOrNull() ?: return@forEach
                if (version <= currentVersionCode) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    companion object {
        private const val PROGRESS_STEP_BYTES = 64L * 1024L
        private val SHA256_HEX_REGEX = Regex("^[0-9a-fA-F]{64}$")
        private val APK_FILENAME_REGEX = Regex("^abacatudo-receitas-build-(\\d+)\\.apk$")

        val DEFAULT_ALLOWED_DOWNLOAD_HOSTS: Set<String> = setOf(
            "github.com",
            "raw.githubusercontent.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com",
        )

        fun defaultManifestUrls(
            owner: String = BuildConfig.GITHUB_REPO_OWNER,
            repo: String = BuildConfig.GITHUB_REPO_NAME,
        ): List<String> = listOf(
            "https://github.com/$owner/$repo/releases/latest/download/update.json",
            "https://raw.githubusercontent.com/$owner/$repo/main/update.json",
        )

        fun apkFileNameFor(versionCode: Int): String = "abacatudo-receitas-build-$versionCode.apk"

        fun hasZipMagicBytes(file: File): Boolean {
            if (!file.exists() || file.length() < 4L) return false
            return runCatching {
                file.inputStream().use { input ->
                    val header = ByteArray(4)
                    val read = input.read(header)
                    read == 4 &&
                        header[0] == 0x50.toByte() &&
                        header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() &&
                        header[3] == 0x04.toByte()
                }
            }.getOrDefault(false)
        }

        fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (read > 0) {
                        digest.update(buffer, 0, read)
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun defaultManifestClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        fun defaultDownloadClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(300, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
