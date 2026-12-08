package com.abacatudo.receitas.core.update

import com.abacatudo.receitas.data.remote.AppUpdateClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateManagerTest {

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

    private fun fakeZipApkBytes(text: String = "apk-data"): ByteArray =
        byteArrayOf(0x50, 0x4B, 0x03, 0x04) + text.toByteArray(Charsets.UTF_8)

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private var folderSeq = 0

    private fun createManager(
        testScope: TestScope,
        isOnline: () -> Boolean = { true },
        clockMs: () -> Long = { 100_000L },
    ): AppUpdateManager {
        val dispatcher = StandardTestDispatcher(testScope.testScheduler)
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        val client = AppUpdateClient(
            manifestUrls = listOf(mockWebServer.url("/update.json").toString()),
            allowedDownloadHosts = setOf("localhost", "127.0.0.1"),
            requireHttps = false,
            isOnline = isOnline,
            manifestHttpClient = okHttp,
            downloadHttpClient = okHttp,
            ioDispatcher = dispatcher,
        )
        folderSeq++
        return AppUpdateManager(
            client = client,
            updatesDir = tempFolder.newFolder("apk_updates_$folderSeq"),
            currentVersionCode = 6,
            currentVersionName = "2.1.0",
            scope = testScope,
            ioDispatcher = dispatcher,
            clockMs = clockMs,
            autoCheckCooldownMs = 60_000L,
        )
    }

    @Test
    fun `checkOnAppOpen shows dialog when newer version is available`() = runTest {
        val apkUrl = mockWebServer.url("/app.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"$apkUrl","changelog":["Novidade"]}"""
            )
        )
        val manager = createManager(this)

        manager.checkOnAppOpen()
        advanceUntilIdle()

        val state = manager.uiState.value
        assertTrue(state.showDialog)
        assertTrue(state.status is AppUpdateStatus.Available)
        assertEquals(7, state.lastAvailableManifest?.versionCode)
    }

    @Test
    fun `checkOnAppOpen fails silently without dialog when offline or server returns 500`() = runTest {
        val offlineManager = createManager(this, isOnline = { false })
        offlineManager.checkOnAppOpen()
        advanceUntilIdle()

        assertFalse(offlineManager.uiState.value.showDialog)
        assertTrue(offlineManager.uiState.value.status is AppUpdateStatus.Idle)
        assertEquals(0, mockWebServer.requestCount)

        mockWebServer.enqueue(MockResponse().setResponseCode(500))
        val errorManager = createManager(this)
        errorManager.checkOnAppOpen()
        advanceUntilIdle()

        assertFalse(errorManager.uiState.value.showDialog)
        assertTrue(errorManager.uiState.value.status is AppUpdateStatus.Idle)
    }

    @Test
    fun `checkOnAppOpen respects 60s cooldown between rapid foreground resumes and checks again after cooldown`() = runTest {
        var fakeNow = 10_000L
        val apkUrl = mockWebServer.url("/app.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":6,"versionName":"2.1.0","apkUrl":"$apkUrl"}"""
            )
        )
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"$apkUrl"}"""
            )
        )

        val manager = createManager(this, clockMs = { fakeNow })

        manager.checkOnAppOpen()
        advanceUntilIdle()
        assertEquals(1, mockWebServer.requestCount)

        fakeNow += 30_000L
        manager.checkOnAppOpen()
        advanceUntilIdle()
        assertEquals(1, mockWebServer.requestCount)

        fakeNow += 31_000L
        manager.checkOnAppOpen()
        advanceUntilIdle()
        assertEquals(2, mockWebServer.requestCount)
        assertTrue(manager.uiState.value.showDialog)
    }

    @Test
    fun `dismissDialog hides prompt for same version during session while keeping lastAvailableManifest, and shows again for even newer version`() = runTest {
        var fakeNow = 10_000L
        val apkUrl = mockWebServer.url("/app.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"$apkUrl"}"""
            )
        )
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"$apkUrl"}"""
            )
        )
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":8,"versionName":"2.3.0","apkUrl":"$apkUrl"}"""
            )
        )

        val manager = createManager(this, clockMs = { fakeNow })

        manager.checkOnAppOpen()
        advanceUntilIdle()
        assertTrue(manager.uiState.value.showDialog)

        manager.dismissDialog()
        assertFalse(manager.uiState.value.showDialog)
        assertEquals(7, manager.uiState.value.lastAvailableManifest?.versionCode)

        fakeNow += 70_000L
        manager.checkOnAppOpen()
        advanceUntilIdle()
        assertFalse(manager.uiState.value.showDialog)
        assertEquals(7, manager.uiState.value.lastAvailableManifest?.versionCode)

        fakeNow += 70_000L
        manager.checkOnAppOpen()
        advanceUntilIdle()
        assertTrue(manager.uiState.value.showDialog)
        assertEquals(8, manager.uiState.value.lastAvailableManifest?.versionCode)
    }

    @Test
    fun `checkManually bypasses cooldown and dismissed state and reports UpToDate feedback`() = runTest {
        var fakeNow = 10_000L
        val apkUrl = mockWebServer.url("/app.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":6,"versionName":"2.1.0","apkUrl":"$apkUrl"}"""
            )
        )
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":6,"versionName":"2.1.0","apkUrl":"$apkUrl"}"""
            )
        )

        val manager = createManager(this, clockMs = { fakeNow })
        manager.checkOnAppOpen()
        advanceUntilIdle()
        assertEquals(1, mockWebServer.requestCount)

        fakeNow += 1_000L
        manager.checkManually()
        advanceUntilIdle()
        assertEquals(2, mockWebServer.requestCount)

        val status = manager.uiState.value.status
        assertTrue(status is AppUpdateStatus.UpToDate)
        assertTrue((status as AppUpdateStatus.UpToDate).showFeedback)
        assertEquals("2.1.0", status.latestVersionName)
    }

    @Test
    fun `startDownload transitions to ReadyToInstall with downloaded apk path and updates progress`() = runTest {
        val bytes = fakeZipApkBytes("binary-release-payload-" + "z".repeat(80 * 1024))
        val sha = sha256Hex(bytes)
        val apkUrl = mockWebServer.url("/abacatudo.apk").toString()
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"versionCode":7,"versionName":"2.2.0","apkUrl":"$apkUrl","apkSizeBytes":${bytes.size},"apkSha256":"$sha"}"""
            )
        )
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(Buffer().write(bytes))
        )

        val manager = createManager(this)
        manager.checkOnAppOpen()
        advanceUntilIdle()

        manager.startDownload()
        advanceUntilIdle()

        val status = manager.uiState.value.status
        assertTrue(status is AppUpdateStatus.ReadyToInstall)
        val ready = status as AppUpdateStatus.ReadyToInstall
        assertTrue(manager.uiState.value.showDialog)
        assertNotNull(ready.apkFilePath)
        assertTrue(java.io.File(ready.apkFilePath).exists())
    }
}
