package com.abacatudo.receitas.data.remote

import com.abacatudo.receitas.data.local.SupabaseRuntimeConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Estado atual da assinatura WebSocket do Supabase Realtime. */
enum class RealtimeConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
}

/** Cliente WebSocket Phoenix/Supabase Realtime para atualização instantânea de resultados, grupos e alertas. */
class SupabaseRealtimeClient(
    private val okHttpClient: OkHttpClient = defaultWebSocketClient(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val _connectionState = MutableStateFlow(RealtimeConnectionState.DISCONNECTED)
    val connectionState: StateFlow<RealtimeConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val refCounter = AtomicInteger(1)
    private var activeWebSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var activeConfig: SupabaseRuntimeConfig? = null
    private var activeAccessToken: String? = null
    private var reconnectAttempt = 0
    private var shouldBeConnected = false

    @Synchronized
    fun connect(config: SupabaseRuntimeConfig, accessToken: String) {
        if (!config.isConfigured || accessToken.isBlank()) return
        if (shouldBeConnected &&
            activeConfig == config &&
            activeAccessToken == accessToken &&
            activeWebSocket != null
        ) {
            return
        }
        activeConfig = config
        activeAccessToken = accessToken
        shouldBeConnected = true
        reconnectAttempt = 0
        openSocket(config, accessToken)
    }

    @Synchronized
    fun updateAccessToken(accessToken: String) {
        activeAccessToken = accessToken
        val ws = activeWebSocket ?: return
        val payload = buildJsonObject {
            put("topic", CHANNEL_TOPIC)
            put("event", "access_token")
            put("payload", buildJsonObject { put("access_token", accessToken) })
            put("ref", refCounter.getAndIncrement().toString())
        }.toString()
        ws.send(payload)
    }

    @Synchronized
    fun disconnect() {
        shouldBeConnected = false
        reconnectJob?.cancel()
        reconnectJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        activeWebSocket?.close(1000, "App em segundo plano")
        activeWebSocket = null
        _connectionState.value = RealtimeConnectionState.DISCONNECTED
    }

    private fun openSocket(config: SupabaseRuntimeConfig, accessToken: String) {
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        activeWebSocket?.close(1000, "Reconectando")
        activeWebSocket = null

        val httpUrl = config.url.toHttpUrlOrNull() ?: return
        val wsScheme = if (httpUrl.isHttps) "wss" else "ws"
        val portSuffix = if ((httpUrl.isHttps && httpUrl.port == 443) || (!httpUrl.isHttps && httpUrl.port == 80)) {
            ""
        } else {
            ":${httpUrl.port}"
        }
        val wsUrl = "$wsScheme://${httpUrl.host}$portSuffix/realtime/v1/websocket?apikey=${config.anonKey}&vsn=1.0.0"

        _connectionState.value = if (reconnectAttempt > 0) {
            RealtimeConnectionState.RECONNECTING
        } else {
            RealtimeConnectionState.CONNECTING
        }

        val request = Request.Builder().url(wsUrl).build()
        activeWebSocket = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    reconnectAttempt = 0
                    _connectionState.value = RealtimeConnectionState.CONNECTED
                    val joinMessage = buildJoinPayload(activeAccessToken ?: accessToken)
                    webSocket.send(joinMessage)
                    startHeartbeat(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleIncomingMessage(text)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    heartbeatJob?.cancel()
                    scheduleReconnectIfNeeded()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    heartbeatJob?.cancel()
                    scheduleReconnectIfNeeded()
                }
            },
        )
    }

    private fun buildJoinPayload(accessToken: String): String {
        val changesArray = buildJsonArray {
            WATCHED_TABLES.forEach { table ->
                add(
                    buildJsonObject {
                        put("event", "*")
                        put("schema", "public")
                        put("table", table)
                    },
                )
            }
        }
        val root = buildJsonObject {
            put("topic", CHANNEL_TOPIC)
            put("event", "phx_join")
            put(
                "payload",
                buildJsonObject {
                    put("config", buildJsonObject { put("postgres_changes", changesArray) })
                    put("access_token", accessToken)
                },
            )
            put("ref", refCounter.getAndIncrement().toString())
        }
        return root.toString()
    }

    private fun startHeartbeat(webSocket: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && shouldBeConnected) {
                delay(HEARTBEAT_INTERVAL_MS)
                val beat = buildJsonObject {
                    put("topic", "phoenix")
                    put("event", "heartbeat")
                    put("payload", buildJsonObject {})
                    put("ref", refCounter.getAndIncrement().toString())
                }.toString()
                if (!webSocket.send(beat)) break
            }
        }
    }

    private fun handleIncomingMessage(text: String) {
        val obj = runCatching { json.decodeFromString<JsonObject>(text) }.getOrNull() ?: return
        val event = (obj["event"] as? JsonPrimitive)?.content ?: return
        if (event == "postgres_changes") {
            val payload = obj["payload"] as? JsonObject
            val data = payload?.get("data") as? JsonObject
            val table = (data?.get("table") as? JsonPrimitive)?.content ?: "unknown"
            _events.tryEmit(table)
        }
    }

    @Synchronized
    private fun scheduleReconnectIfNeeded() {
        activeWebSocket = null
        if (!shouldBeConnected) {
            _connectionState.value = RealtimeConnectionState.DISCONNECTED
            return
        }
        val config = activeConfig ?: return
        val token = activeAccessToken ?: return
        _connectionState.value = RealtimeConnectionState.RECONNECTING
        reconnectJob?.cancel()
        val delayMs = BACKOFF_DELAYS_MS[reconnectAttempt.coerceAtMost(BACKOFF_DELAYS_MS.lastIndex)]
        reconnectAttempt++
        reconnectJob = scope.launch {
            delay(delayMs)
            if (shouldBeConnected) {
                openSocket(config, token)
            }
        }
    }

    companion object {
        private const val CHANNEL_TOPIC = "realtime:abacatudo-social"
        private const val HEARTBEAT_INTERVAL_MS = 25_000L
        private val BACKOFF_DELAYS_MS = longArrayOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L)
        private val WATCHED_TABLES = listOf(
            "shared_results",
            "friendships",
            "friendship_requests",
            "group_members",
            "group_invites",
            "notifications",
            "workout_schedules",
            "workout_schedule_overrides",
            "workout_checkins",
            "workout_checkin_groups",
            "group_challenges",
            "workout_meetups",
            "workout_meetup_rsvps",
            "workout_nudges",
        )

        fun defaultWebSocketClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
}
