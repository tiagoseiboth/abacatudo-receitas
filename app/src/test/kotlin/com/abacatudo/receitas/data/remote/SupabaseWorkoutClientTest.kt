package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import com.abacatudo.receitas.domain.model.WorkoutCategory
import com.abacatudo.receitas.domain.model.WorkoutPhotoSource
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class SupabaseWorkoutClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    private fun buildClient(
        session: StoredSupabaseSession? = StoredSupabaseSession(
            accessToken = "jwt-user-1",
            refreshToken = "ref-1",
            expiresAtEpochSec = 9_999_999_999L,
            userId = "u-1",
            email = "ana@teste.com",
        ),
        anonKey: String = "sb_publishable_workout_key",
        isOnline: () -> Boolean = { true },
        onSessionUpdated: (StoredSupabaseSession) -> Unit = {},
    ): SupabaseWorkoutClient {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return SupabaseWorkoutClient(
            configProvider = {
                SupabaseRuntimeConfig(
                    url = "${server.url("/").toString().trimEnd('/')}/rest/v1/",
                    anonKey = anonKey,
                    isFromBuildConfig = true,
                )
            },
            sessionProvider = { session },
            onSessionUpdated = { onSessionUpdated(it) },
            isOnline = isOnline,
            okHttpClient = okHttp,
            requireHttps = false,
            nowEpochSecProvider = { 1_000L },
        )
    }

    @Test
    fun `uploadCheckinPhoto sends apikey and x-upsert header to private checkin-photos bucket`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Key":"checkin-photos/u-1/c-1.jpg"}"""))

        val res = buildClient().uploadCheckinPhoto("u-1/c-1.jpg", byteArrayOf(1, 2, 3, 4))
        assertTrue(res is RemoteResult.Success)
        assertEquals("u-1/c-1.jpg", (res as RemoteResult.Success).data)

        val req = server.takeRequest()
        assertEquals("/storage/v1/object/checkin-photos/u-1/c-1.jpg", req.path)
        assertEquals("sb_publishable_workout_key", req.getHeader("apikey"))
        assertEquals("Bearer jwt-user-1", req.getHeader("Authorization"))
        assertEquals("true", req.getHeader("x-upsert"))
    }

    @Test
    fun `createWorkoutCheckin refreshes expired JWT once on 401 and strips rest v1 suffix`() = runTest {
        var current = StoredSupabaseSession("expired-jwt", "ref-1", 9_999_999_999L, "u-1", "ana@teste.com")
        val okHttp = OkHttpClient.Builder().build()
        val client = SupabaseWorkoutClient(
            configProvider = {
                SupabaseRuntimeConfig("${server.url("/").toString().trimEnd('/')}/rest/v1/", "sb_pub", false)
            },
            sessionProvider = { current },
            onSessionUpdated = { current = it },
            okHttpClient = okHttp,
            requireHttps = false,
        )

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"JWT expired"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"access_token":"fresh-jwt","refresh_token":"ref-2","expires_in":3600,"user":{"id":"u-1","email":"ana@teste.com"}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":"c-1","user_id":"u-1","workout_date":"2026-12-09","category":"strength","duration_min":50,"caption":"Pernas","photo_path":"u-1/c-1.jpg","photo_source":"camera","is_retroactive":false,"created_at":"2026-12-09T10:00:00Z","updated_at":"2026-12-09T10:00:00Z"}""",
            ),
        )

        val res = client.createWorkoutCheckin(
            id = "c-1",
            workoutDate = "2026-12-09",
            category = WorkoutCategory.STRENGTH,
            durationMin = 50,
            caption = "Pernas",
            photoPath = "u-1/c-1.jpg",
            photoSource = WorkoutPhotoSource.CAMERA,
            exifTakenAtIso = null,
            isRetroactive = false,
            groupIds = listOf("grp-1", "grp-2"),
        )
        assertTrue(res is RemoteResult.Success)
        assertEquals("fresh-jwt", current.accessToken)

        val r1 = server.takeRequest()
        val rRefresh = server.takeRequest()
        val rRetry = server.takeRequest()
        assertEquals("/rest/v1/rpc/create_workout_checkin", r1.path)
        assertEquals("Bearer expired-jwt", r1.getHeader("Authorization"))
        assertEquals("/auth/v1/token?grant_type=refresh_token", rRefresh.path)
        assertNull(rRefresh.getHeader("Authorization"))
        assertEquals("/rest/v1/rpc/create_workout_checkin", rRetry.path)
        assertEquals("Bearer fresh-jwt", rRetry.getHeader("Authorization"))
    }

    @Test
    fun `maps ALREADY_NUDGED_TODAY, 404 migration missing and offline cleanly`() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"message":"ALREADY_NUDGED_TODAY"}"""))
        val nudgeRes = buildClient().sendWorkoutNudge("g-1", "u-2", "2026-12-09")
        assertTrue(nudgeRes is RemoteResult.Error)
        assertTrue((nudgeRes as RemoteResult.Error).messagePtBr.contains("hoje", ignoreCase = true))

        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"code":"PGRST202","message":"Not found"}"""))
        val missingRes = buildClient().deleteWorkoutCheckin("c-1")
        assertTrue(missingRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.NOT_FOUND, (missingRes as RemoteResult.Error).kind)
        assertTrue(missingRes.messagePtBr.contains("migration", ignoreCase = true))

        val offlineRes = buildClient(isOnline = { false }).fetchWorkoutSnapshot()
        assertTrue(offlineRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.OFFLINE, (offlineRes as RemoteResult.Error).kind)
    }
}
