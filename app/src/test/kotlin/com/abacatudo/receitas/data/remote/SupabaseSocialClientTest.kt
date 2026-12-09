package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.data.local.StoredSupabaseSession
import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import com.abacatudo.receitas.data.local.normalizeSupabaseProjectUrl
import com.abacatudo.receitas.domain.model.EmailInviteOutcome
import com.abacatudo.receitas.domain.model.InviteRelationshipState
import com.abacatudo.receitas.domain.model.SharedDailyResult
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

class SupabaseSocialClientTest {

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

    private fun client(
        session: StoredSupabaseSession? = StoredSupabaseSession(
            accessToken = "user-jwt-1",
            refreshToken = "refresh-1",
            expiresAtEpochSec = 9_999_999_999L,
            userId = "user-1",
            email = "ana@teste.com",
        ),
        anonKey: String = "sb_publishable_test_key_123",
        isOnline: () -> Boolean = { true },
        onSessionUpdated: (StoredSupabaseSession) -> Unit = {},
        onSessionExpired: () -> Unit = {},
    ): SupabaseSocialClient {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return SupabaseSocialClient(
            configProvider = {
                SupabaseRuntimeConfig(
                    url = mockWebServer.url("/").toString().trimEnd('/'),
                    anonKey = anonKey,
                    isFromBuildConfig = false,
                )
            },
            sessionProvider = { session },
            onSessionUpdated = { onSessionUpdated(it) },
            onSessionExpired = { onSessionExpired() },
            isOnline = isOnline,
            okHttpClient = okHttp,
            requireHttps = false,
            nowEpochSecProvider = { 1_000L },
        )
    }

    @Test
    fun `signIn sends sb_publishable key only in apikey header and never in Authorization header`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "jwt-abc",
                  "refresh_token": "ref-xyz",
                  "expires_in": 3600,
                  "user": { "id": "u-123", "email": "ana@teste.com" }
                }
                """.trimIndent(),
            ),
        )

        val res = client(session = null, anonKey = "sb_publishable_abc123").signIn("ana@teste.com", "segredo123")

        assertTrue(res is RemoteResult.Success)
        val auth = (res as RemoteResult.Success).data
        assertEquals("jwt-abc", auth.session.accessToken)
        assertEquals("u-123", auth.session.userId)

        val req = mockWebServer.takeRequest()
        assertEquals("/auth/v1/token?grant_type=password", req.path)
        assertEquals("sb_publishable_abc123", req.getHeader("apikey"))
        assertNull(req.getHeader("Authorization"))
    }

    @Test
    fun `authenticated RPC refreshes expired JWT once on 401 and retries request`() = runTest {
        var currentSession = StoredSupabaseSession(
            accessToken = "expired-jwt",
            refreshToken = "valid-refresh",
            expiresAtEpochSec = 9_999_999_999L,
            userId = "u-1",
            email = "ana@teste.com",
        )
        val c = SupabaseSocialClient(
            configProvider = {
                SupabaseRuntimeConfig(mockWebServer.url("/").toString().trimEnd('/'), "sb_publishable_k", false)
            },
            sessionProvider = { currentSession },
            onSessionUpdated = { currentSession = it },
            okHttpClient = OkHttpClient(),
            requireHttps = false,
            nowEpochSecProvider = { 1_000L },
        )

        mockWebServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"JWT expired"}"""))
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"access_token":"fresh-jwt","refresh_token":"ref-2","expires_in":3600,"user":{"id":"u-1","email":"ana@teste.com"}}""",
            ),
        )
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"user_id":"u-2","display_name":"Bruno","avatar_url":null,"activity_status":"Em treino","relationship_state":"NONE"}""",
            ),
        )

        val res = c.previewInviteCode("ABAC-999999")

        assertTrue(res is RemoteResult.Success)
        assertEquals("Bruno", (res as RemoteResult.Success).data.displayName)
        assertEquals(InviteRelationshipState.NONE, res.data.relationshipState)
        assertEquals("fresh-jwt", currentSession.accessToken)

        val req1 = mockWebServer.takeRequest()
        val reqRefresh = mockWebServer.takeRequest()
        val reqRetry = mockWebServer.takeRequest()
        assertEquals("Bearer expired-jwt", req1.getHeader("Authorization"))
        assertEquals("/auth/v1/token?grant_type=refresh_token", reqRefresh.path)
        assertNull(reqRefresh.getHeader("Authorization"))
        assertEquals("Bearer fresh-jwt", reqRetry.getHeader("Authorization"))
    }

    @Test
    fun `maps forbidden and email invite RPC responses cleanly`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"outcome":"invite_recorded","masked_email":"c***@gmail.com","invite_token":"CONV-1234"}""",
            ),
        )
        val inviteRes = client().requestOrInviteByEmail("carlos@gmail.com")
        assertTrue(inviteRes is RemoteResult.Success)
        assertEquals(EmailInviteOutcome.INVITE_RECORDED, (inviteRes as RemoteResult.Success).data.outcome)
        assertEquals("CONV-1234", inviteRes.data.inviteToken)

        mockWebServer.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"FORBIDDEN"}"""))
        val forbiddenRes = client().removeGroupMember("grp-1", "u-2")
        assertTrue(forbiddenRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.INVALID_API_KEY, (forbiddenRes as RemoteResult.Error).kind)
    }

    @Test
    fun `offline returns OFFLINE without calling server and uploadAvatar sends upsert header`() = runTest {
        val offlineRes = client(isOnline = { false }).upsertSharedResult(
            SharedDailyResult(userId = "u-1", resultDate = "2026-12-08", mealEntryCount = 2),
        )
        assertTrue(offlineRes is RemoteResult.Error)
        assertEquals(RemoteErrorKind.OFFLINE, (offlineRes as RemoteResult.Error).kind)
        assertEquals(0, mockWebServer.requestCount)

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"Key":"avatars/users/u-1.jpg"}"""))
        val uploadRes = client().uploadAvatar("users/u-1.jpg", byteArrayOf(1, 2, 3))
        assertTrue(uploadRes is RemoteResult.Success)
        val req = mockWebServer.takeRequest()
        assertEquals("/storage/v1/object/avatars/users/u-1.jpg", req.path)
        assertEquals("true", req.getHeader("x-upsert"))
        assertEquals("Bearer user-jwt-1", req.getHeader("Authorization"))
    }

    @Test
    fun `signIn strips trailing rest v1 suffix from configured project url`() = runTest {
        assertEquals(
            "https://wjcankdbbbmjggttctsa.supabase.co",
            normalizeSupabaseProjectUrl("https://wjcankdbbbmjggttctsa.supabase.co/rest/v1/"),
        )
        assertEquals(
            "https://wjcankdbbbmjggttctsa.supabase.co",
            normalizeSupabaseProjectUrl("  https://wjcankdbbbmjggttctsa.supabase.co/Auth/V1  "),
        )

        mockWebServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "access_token": "jwt-norm",
                  "refresh_token": "ref-norm",
                  "expires_in": 3600,
                  "user": { "id": "u-norm", "email": "ana@teste.com" }
                }
                """.trimIndent(),
            ),
        )
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        val suffixedClient = SupabaseSocialClient(
            configProvider = {
                SupabaseRuntimeConfig(
                    url = "${mockWebServer.url("/").toString().trimEnd('/')}/rest/v1/",
                    anonKey = "sb_publishable_abc123",
                    isFromBuildConfig = true,
                )
            },
            sessionProvider = { null },
            okHttpClient = okHttp,
            requireHttps = false,
        )

        val res = suffixedClient.signIn("ana@teste.com", "segredo123")
        assertTrue(res is RemoteResult.Success)
        val req = mockWebServer.takeRequest()
        assertEquals("/auth/v1/token?grant_type=password", req.path)
        assertEquals("sb_publishable_abc123", req.getHeader("apikey"))
    }
}
