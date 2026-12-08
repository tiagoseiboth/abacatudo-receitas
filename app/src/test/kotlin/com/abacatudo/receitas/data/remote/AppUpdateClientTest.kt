package com.abacatudo.receitas.data.remote

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class AppUpdateClientTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var mockWebServer: MockWebServer

    @Before
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
    }

    @After
    fun teardown() {
        mockWebServer.shutdown()
    }

    private fun testClient(
        manifestUrls: List<String> = listOf(mockWebServer.url("/releases/latest/download/update.json").toString()),
        allowedHosts: Set<String> = setOf("localhost", "127.0.0.1"),
        requireHttps: Boolean = false,
        isOnline: () -> Boolean = { true },
    ): AppUpdateClient {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return AppUpdateClient(
            manifestUrls = manifestUrls,
            allowedDownloadHosts = allowedHosts,
            requireHttps = requireHttps,
            isOnline = isOnline,
            manifestHttpClient = okHttp,
            downloadHttpClient = okHttp,
        )
    }

    private fun fakeZipApkBytes(payloadText: String = "fake-apk-content"): ByteArray {
        val header = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        return header + payloadText.toByteArray(Charsets.UTF_8)
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    @Test
    fun `returns UpdateAvailable when remote versionCode is higher than current`() = runTest {
        val apkUrl = mockWebServer.url("/releases/download/v2.2.0/app.apk").toString()
        val body = """
            |﻿{
            |  "versionCode": 7,
            |  "versionName": "2.2.0",
            |  "tag": "v2.2.0",
            |  "publishedAt": "2026-12-08T15:00:00Z",
            |  "apkUrl": "$apkUrl",
            |  "apkSizeBytes": 123456,
            |  "apkSha256": "${"a".repeat(64)}",
            |  "releaseUrl": "${mockWebServer.url("/releases/tag/v2.2.0")}",
            |  "changelog": ["Correção A", "Melhoria B"]
            |}
        """.trimMargin()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val result = testClient().checkForUpdate(currentVersionCode = 6)

        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val available = result as UpdateCheckResult.UpdateAvailable
        assertEquals(7, available.manifest.versionCode)
        assertEquals("2.2.0", available.manifest.versionName)
        assertEquals(listOf("Correção A", "Melhoria B"), available.manifest.changelog)
    }

    @Test
    fun `returns UpToDate when remote versionCode equals or is lower than current`() = runTest {
        val apkUrl = mockWebServer.url("/releases/download/v2.1.0/app.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":6,"versionName":"2.1.0","apkUrl":"$apkUrl"}"""
            )
        )
        val eqResult = testClient().checkForUpdate(currentVersionCode = 6)
        assertTrue(eqResult is UpdateCheckResult.UpToDate)
        assertEquals("2.1.0", (eqResult as UpdateCheckResult.UpToDate).latestVersionName)

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":5,"versionName":"2.0.3","apkUrl":"$apkUrl"}"""
            )
        )
        val lowerResult = testClient().checkForUpdate(currentVersionCode = 6)
        assertTrue(lowerResult is UpdateCheckResult.UpToDate)
    }

    @Test
    fun `falls back to secondary manifest URL when primary returns 404`() = runTest {
        val primary = mockWebServer.url("/primary/update.json").toString()
        val secondary = mockWebServer.url("/secondary/update.json").toString()
        val apkUrl = mockWebServer.url("/app.apk").toString()
        mockWebServer.enqueue(MockResponse().setResponseCode(404))
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":8,"versionName":"2.3.0","apkUrl":"$apkUrl"}"""
            )
        )

        val result = testClient(manifestUrls = listOf(primary, secondary)).checkForUpdate(6)

        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals(8, (result as UpdateCheckResult.UpdateAvailable).manifest.versionCode)
        assertEquals(2, mockWebServer.requestCount)
    }

    @Test
    fun `returns OFFLINE failure without calling server when offline`() = runTest {
        val result = testClient(isOnline = { false }).checkForUpdate(6)

        assertTrue(result is UpdateCheckResult.Failure)
        assertEquals(RemoteErrorKind.OFFLINE, (result as UpdateCheckResult.Failure).kind)
        assertEquals(0, mockWebServer.requestCount)
    }

    @Test
    fun `rejects untrusted non-allowed apkUrl host in manifest`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"https://evil.example.com/app.apk"}"""
            )
        )
        val badHostResult = testClient().checkForUpdate(6)
        assertTrue(badHostResult is UpdateCheckResult.Failure)

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"http://github.com/tiagoseiboth/app.apk"}"""
            )
        )
        val httpResult = testClient(
            allowedHosts = setOf("localhost", "127.0.0.1", "github.com"),
            requireHttps = true,
        ).checkForUpdate(6)
        assertTrue(httpResult is UpdateCheckResult.Failure)
    }

    @Test
    fun `rejects malformed sha256 in manifest`() = runTest {
        val apkUrl = mockWebServer.url("/app.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"$apkUrl","apkSha256":"xyz123"}"""
            )
        )

        val result = testClient().checkForUpdate(6)
        assertTrue(result is UpdateCheckResult.Failure)
        assertEquals(RemoteErrorKind.PARSE_ERROR, (result as UpdateCheckResult.Failure).kind)
    }

    @Test
    fun `clears untrusted releaseUrl instead of exposing it`() = runTest {
        val apkUrl = mockWebServer.url("/app.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"$apkUrl","releaseUrl":"https://phishing.example.org/tag"}"""
            )
        )

        val result = testClient().checkForUpdate(6)
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        assertEquals("", (result as UpdateCheckResult.UpdateAvailable).manifest.releaseUrl)
    }

    @Test
    fun `downloads valid zip-header apk, verifies sha256, and reports progress`() = runTest {
        val bytes = fakeZipApkBytes("apk-payload-" + "x".repeat(128 * 1024))
        val sha = sha256Hex(bytes)
        val apkUrl = mockWebServer.url("/abacatudo.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(bytes))
        )

        val targetDir = tempFolder.newFolder("updates")
        val manifest = AppUpdateManifest(
            versionCode = 7,
            versionName = "2.2.0",
            apkUrl = apkUrl,
            apkSizeBytes = bytes.size.toLong(),
            apkSha256 = sha,
        )
        val progressUpdates = mutableListOf<DownloadProgress>()

        val result = testClient().downloadApk(manifest, targetDir) { progress ->
            progressUpdates.add(progress)
        }

        assertTrue(result is RemoteResult.Success)
        val downloaded = (result as RemoteResult.Success).data
        assertTrue(downloaded.exists())
        assertEquals(bytes.size.toLong(), downloaded.length())
        assertEquals(sha, AppUpdateClient.computeSha256(downloaded))
        assertTrue(progressUpdates.isNotEmpty())
        assertEquals(bytes.size.toLong(), progressUpdates.last().bytesRead)
    }

    @Test
    fun `deletes partial file and fails when sha256 mismatches`() = runTest {
        val bytes = fakeZipApkBytes("tampered")
        val apkUrl = mockWebServer.url("/abacatudo.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(bytes))
        )

        val targetDir = tempFolder.newFolder("updates_bad_sha")
        val manifest = AppUpdateManifest(
            versionCode = 7,
            versionName = "2.2.0",
            apkUrl = apkUrl,
            apkSizeBytes = bytes.size.toLong(),
            apkSha256 = "f".repeat(64),
        )

        val result = testClient().downloadApk(manifest, targetDir)

        assertTrue(result is RemoteResult.Error)
        assertFalse(File(targetDir, AppUpdateClient.apkFileNameFor(7)).exists())
        assertTrue(targetDir.listFiles()?.none { it.name.endsWith(".part") } == true)
    }

    @Test
    fun `deletes partial file and fails when downloaded payload is not a valid zip apk`() = runTest {
        val bytes = "<html>not an apk</html>".toByteArray(Charsets.UTF_8)
        val sha = sha256Hex(bytes)
        val apkUrl = mockWebServer.url("/abacatudo.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(bytes))
        )

        val targetDir = tempFolder.newFolder("updates_not_zip")
        val manifest = AppUpdateManifest(
            versionCode = 7,
            versionName = "2.2.0",
            apkUrl = apkUrl,
            apkSizeBytes = bytes.size.toLong(),
            apkSha256 = sha,
        )

        val result = testClient().downloadApk(manifest, targetDir)

        assertTrue(result is RemoteResult.Error)
        assertFalse(File(targetDir, AppUpdateClient.apkFileNameFor(7)).exists())
        assertTrue(targetDir.listFiles()?.none { it.name.endsWith(".part") } == true)
    }

    @Test
    fun `deletes partial file and fails when apkSizeBytes mismatches`() = runTest {
        val bytes = fakeZipApkBytes("short-body")
        val sha = sha256Hex(bytes)
        val apkUrl = mockWebServer.url("/abacatudo.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(bytes))
        )

        val targetDir = tempFolder.newFolder("updates_bad_size")
        val manifest = AppUpdateManifest(
            versionCode = 7,
            versionName = "2.2.0",
            apkUrl = apkUrl,
            apkSizeBytes = bytes.size.toLong() + 50L,
            apkSha256 = sha,
        )

        val result = testClient().downloadApk(manifest, targetDir)

        assertTrue(result is RemoteResult.Error)
        assertFalse(File(targetDir, AppUpdateClient.apkFileNameFor(7)).exists())
        assertTrue(targetDir.listFiles()?.none { it.name.endsWith(".part") } == true)
    }

    @Test
    fun `reuses cached apk without network request when sha256 already matches`() = runTest {
        val bytes = fakeZipApkBytes("already-downloaded")
        val sha = sha256Hex(bytes)
        val targetDir = tempFolder.newFolder("updates_cached")
        val cachedFile = File(targetDir, AppUpdateClient.apkFileNameFor(7))
        cachedFile.writeBytes(bytes)

        val manifest = AppUpdateManifest(
            versionCode = 7,
            versionName = "2.2.0",
            apkUrl = mockWebServer.url("/abacatudo.apk").toString(),
            apkSizeBytes = bytes.size.toLong(),
            apkSha256 = sha,
        )

        val result = testClient().downloadApk(manifest, targetDir)

        assertTrue(result is RemoteResult.Success)
        assertEquals(cachedFile.absolutePath, (result as RemoteResult.Success).data.absolutePath)
        assertEquals(0, mockWebServer.requestCount)
    }

    @Test
    fun `cleanupOldApks removes apks at or below currentVersionCode and stray part files while keeping newer apk`() {
        val targetDir = tempFolder.newFolder("updates_cleanup")
        val olderApk = File(targetDir, AppUpdateClient.apkFileNameFor(5)).apply { writeBytes(fakeZipApkBytes("5")) }
        val sameApk = File(targetDir, AppUpdateClient.apkFileNameFor(6)).apply { writeBytes(fakeZipApkBytes("6")) }
        val newerApk = File(targetDir, AppUpdateClient.apkFileNameFor(7)).apply { writeBytes(fakeZipApkBytes("7")) }
        val partFile = File(targetDir, "update_7.apk.part").apply { writeText("partial") }

        testClient().cleanupOldApks(targetDir, currentVersionCode = 6)

        assertFalse(olderApk.exists())
        assertFalse(sameApk.exists())
        assertFalse(partFile.exists())
        assertTrue(newerApk.exists())
    }
}
