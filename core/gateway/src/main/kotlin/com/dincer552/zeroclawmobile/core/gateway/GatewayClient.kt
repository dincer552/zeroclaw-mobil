package com.dincer552.zeroclawmobile.core.gateway

import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.ChatRole
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Client for the ZeroClaw Gateway.
 * Uses POST /pair, /api/status, /api/sessions/{id}/messages,
 * /api/sessions/{id}/abort and /ws/chat with a bearer token.
 */
class GatewayClient(
    private val sshClient: SshClient,
    private val serverProfile: ServerProfile,
    private val localGatewayPort: Int,
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSocket: WebSocket? = null
    @Volatile private var currentSessionId: String? = null
    @Volatile private var activeAssistantMessageId: String? = null
    @Volatile private var explicitlyDisconnected = false

    private val _connectionState = MutableStateFlow(GatewayConnectionState.DISCONNECTED)
    val connectionState: StateFlow<GatewayConnectionState> = _connectionState.asStateFlow()
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private fun tokenSecretId() = SecretId("gateway_token_${serverProfile.id}")
    private fun sessionSecretId() = SecretId("gateway_session_${serverProfile.id}")

    private suspend fun readSecret(id: SecretId): String? =
        when (val result = SshAppContainer.secretStore.get(id)) {
            is AppResult.Success -> result.value?.toString(Charsets.UTF_8)
            is AppResult.Failure -> throw IllegalStateException("Secure storage read failed: ${result.error}")
            AppResult.Loading -> throw IllegalStateException("Secure storage is busy")
        }

    private suspend fun saveSecret(id: SecretId, value: String) {
        when (val result = SshAppContainer.secretStore.put(id, value.toByteArray(Charsets.UTF_8))) {
            is AppResult.Success -> Unit
            is AppResult.Failure -> throw IllegalStateException("Secure storage write failed: ${result.error}")
            AppResult.Loading -> throw IllegalStateException("Secure storage is busy")
        }
    }

    /** Exchange the one-time pairing code printed by the ZeroClaw gateway for a bearer token. */
    suspend fun pair(pairingCode: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (pairingCode.isBlank()) {
            return@withContext AppResult.Failure(AppError.Validation("Pairing code is required"))
        }
        _connectionState.value = GatewayConnectionState.CONNECTING
        explicitlyDisconnected = false

        try {
            val request = Request.Builder()
                .url(httpUrl("/pair"))
                .header("X-Pairing-Code", pairingCode.trim())
                .post(ByteArray(0).toRequestBody("application/json".toMediaType()))
                .build()

            val responseBody: String
            httpClient.newCall(request).execute().use { response ->
                responseBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    _connectionState.value = GatewayConnectionState.FAILED
                    return@withContext AppResult.Failure(
                        AppError.Unexpected("Gateway pairing failed: HTTP ${response.code} ${response.message}"),
                    )
                }
            }

            val json = JsonParser.parseString(responseBody).asJsonObject
            val token = json.get("token")?.takeIf { !it.isJsonNull }?.asString
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Gateway pairing response did not contain a bearer token")

            saveSecret(tokenSecretId(), token)
            val savedSessionId = readSecret(sessionSecretId())
            val sessionId = savedSessionId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            saveSecret(sessionSecretId(), sessionId)
            currentSessionId = sessionId
            connectWebSocket(token, sessionId)
            AppResult.Success(Unit)
        } catch (error: Exception) {
            _connectionState.value = GatewayConnectionState.FAILED
            AppResult.Failure(
                AppError.Unexpected("Gateway pairing error: ${error.message ?: error.javaClass.simpleName}", error),
            )
        }
    }

    private fun httpUrl(path: String): HttpUrl =
        HttpUrl.Builder()
            .scheme("http")
            .host("127.0.0.1")
            .port(localGatewayPort)
            .addPathSegments(path.trimStart('/'))
            .build()

    private fun webSocketUrl(token: String, sessionId: String): String =
        httpUrl("ws/chat")
            .newBuilder()
            .addQueryParameter("token", token)
            .addQueryParameter("agent", "web")
            .addQueryParameter("session_id", sessionId)
            .build()
            .toString()
            .replaceFirst("http://", "ws://")

    private fun connectWebSocket(token: String, sessionId: String) {
        webSocket?.cancel()
        val request = Request.Builder().url(webSocketUrl(token, sessionId)).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connectionState.value = GatewayConnectionState.CONNECTED
                webSocket.send(
                    """{"type":"connect","session_id":"${sessionId}","device_name":"ZeroClaw Mobile","capabilities":["chat"]}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { JsonParser.parseString(text).asJsonObject }
                    .onSuccess(::handleServerFrame)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connectionState.value = GatewayConnectionState.FAILED
                if (!explicitlyDisconnected) {
                    scope.launch {
                        delay(RECONNECT_DELAY_MS)
                        if (!explicitlyDisconnected) connectWebSocket(token, sessionId)
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!explicitlyDisconnected) {
                    _connectionState.value = GatewayConnectionState.DISCONNECTED
                }
            }
        })
    }

    private fun handleServerFrame(frame: JsonObject) {
        when (frame.get("type")?.asString) {
            "connected", "session_start" -> _connectionState.value = GatewayConnectionState.CONNECTED
            "chunk" -> appendAssistantChunk(
                frame.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            )
            "done" -> {
                val fullResponse = frame.get("full_response")?.takeIf { !it.isJsonNull }?.asString
                if (fullResponse != null) replaceAssistantMessage(fullResponse)
            }
            "aborted" -> replaceAssistantMessage("Görev durduruldu.")
            "tool_call" -> {
                val toolName = frame.get("name")?.takeIf { !it.isJsonNull }?.asString ?: "tool"
                appendSystemEvent("Araç çalıştırılıyor: ${toolName}")
            }
            "tool_result" -> {
                val toolName = frame.get("name")?.takeIf { !it.isJsonNull }?.asString ?: "tool"
                appendSystemEvent("Araç tamamlandı: ${toolName}")
            }
            "approval_request" -> {
                val toolName = frame.get("tool")?.takeIf { !it.isJsonNull }?.asString ?: "araç"
                appendSystemEvent("Onay bekleniyor: ${toolName}")
            }
            "error" -> {
                val message = frame.get("message")?.takeIf { !it.isJsonNull }?.asString
                    ?: "Gateway bir hata döndürdü."
                appendSystemEvent("Gateway hatası: ${message}")
            }
        }
    }

    private fun appendAssistantChunk(chunk: String) {
        if (chunk.isEmpty()) return
        val id = activeAssistantMessageId ?: UUID.randomUUID().toString().also {
            activeAssistantMessageId = it
        }
        _messages.update { existing ->
            val index = existing.indexOfLast { it.id == id }
            if (index >= 0) {
                existing.toMutableList().also { list ->
                    list[index] = list[index].copy(content = list[index].content + chunk)
                }
            } else {
                existing + ChatMessage(id = id, role = ChatRole.ASSISTANT, content = chunk)
            }
        }
    }

    private fun replaceAssistantMessage(content: String) {
        val id = activeAssistantMessageId ?: return
        _messages.update { existing ->
            existing.map { if (it.id == id) it.copy(content = content) else it }
        }
        activeAssistantMessageId = null
    }

    private fun appendSystemEvent(content: String) {
        _messages.update {
            it + ChatMessage(UUID.randomUUID().toString(), ChatRole.SYSTEM, content)
        }
    }

    /** Send a chat message. Returns the session ID used by the abort endpoint. */
    suspend fun sendMessage(content: String): AppResult<String> = withContext(Dispatchers.IO) {
        if (_connectionState.value != GatewayConnectionState.CONNECTED) {
            return@withContext AppResult.Failure(AppError.Unexpected("Not connected to Gateway"))
        }
        if (content.isBlank()) {
            return@withContext AppResult.Failure(AppError.Validation("Message cannot be empty"))
        }
        val sessionId = currentSessionId
            ?: return@withContext AppResult.Failure(AppError.Unexpected("No active Gateway session"))
        val socket = webSocket
            ?: return@withContext AppResult.Failure(AppError.Unexpected("Gateway WebSocket is not open"))

        val assistantId = UUID.randomUUID().toString()
        activeAssistantMessageId = assistantId
        _messages.update {
            it + ChatMessage(UUID.randomUUID().toString(), ChatRole.USER, content) +
                ChatMessage(assistantId, ChatRole.ASSISTANT, "")
        }

        if (!socket.send("""{"type":"message","content":${gsonEscape(content)}}""")) {
            activeAssistantMessageId = null
            return@withContext AppResult.Failure(AppError.Unexpected("Gateway WebSocket rejected the message"))
        }
        AppResult.Success(sessionId)
    }

    private fun gsonEscape(value: String): String =
        com.google.gson.Gson().toJson(value)

    /** Abort the running response for this session using ZeroClaw's session abort API. */
    suspend fun stopTask(taskId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val token = readSecret(tokenSecretId())
                ?: return@withContext AppResult.Failure(AppError.Unexpected("Gateway has not been paired"))
            val sessionId = currentSessionId ?: taskId.takeIf { it.isNotBlank() }
                ?: return@withContext AppResult.Failure(AppError.Unexpected("No active Gateway session"))

            val request = Request.Builder()
                .url(httpUrl("api/sessions/${sessionId}/abort"))
                .header("Authorization", "Bearer ${token}")
                .post(ByteArray(0).toRequestBody(null))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) AppResult.Success(Unit)
                else AppResult.Failure(
                    AppError.Unexpected("Could not stop Gateway session: HTTP ${response.code}"),
                )
            }
        } catch (error: Exception) {
            AppResult.Failure(AppError.Unexpected("Gateway stop failed: ${error.message}", error))
        }
    }

    /** Restore messages for the last locally paired session. */
    suspend fun loadHistory(): AppResult<List<ChatMessage>> = withContext(Dispatchers.IO) {
        try {
            val token = readSecret(tokenSecretId())
                ?: return@withContext AppResult.Failure(AppError.Unexpected("Gateway has not been paired"))
            val sessionId = currentSessionId ?: readSecret(sessionSecretId())
                ?: return@withContext AppResult.Failure(AppError.Unexpected("No saved Gateway session"))
            currentSessionId = sessionId

            val request = Request.Builder()
                .url(httpUrl("api/sessions/${sessionId}/messages"))
                .header("Authorization", "Bearer ${token}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext AppResult.Failure(
                        AppError.Unexpected("Gateway history failed: HTTP ${response.code}"),
                    )
                }
                val root = JsonParser.parseString(response.body?.string().orEmpty()).asJsonObject
                val messagesJson = root.getAsJsonArray("messages")
                val loaded = messagesJson?.mapNotNull { element ->
                    if (!element.isJsonObject) return@mapNotNull null
                    val item = element.asJsonObject
                    val role = parseRole(item.get("role")?.takeIf { !it.isJsonNull }?.asString)
                    val content = item.get("content")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                    ChatMessage(UUID.randomUUID().toString(), role, content)
                }.orEmpty()

                _messages.value = loaded
                AppResult.Success(loaded)
            }
        } catch (error: Exception) {
            AppResult.Failure(AppError.Unexpected("Gateway history error: ${error.message}", error))
        }
    }

    /** Read live provider/model status from ZeroClaw's authenticated status route. */
    suspend fun getStatus(): AppResult<GatewayStatus> = withContext(Dispatchers.IO) {
        try {
            val token = readSecret(tokenSecretId())
                ?: return@withContext AppResult.Failure(AppError.Unexpected("Gateway has not been paired"))
            val request = Request.Builder()
                .url(httpUrl("api/status"))
                .header("Authorization", "Bearer ${token}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext AppResult.Failure(
                        AppError.Unexpected("Gateway status failed: HTTP ${response.code}"),
                    )
                }
                val json = JsonParser.parseString(response.body?.string().orEmpty()).asJsonObject
                AppResult.Success(
                    GatewayStatus(
                        connected = true,
                        model = json.get("model")?.takeIf { !it.isJsonNull }?.asString,
                        provider = json.get("provider")?.takeIf { !it.isJsonNull }?.asString,
                        activeTasks = json.get("active_tasks")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                    ),
                )
            }
        } catch (error: Exception) {
            AppResult.Failure(AppError.Unexpected("Gateway status error: ${error.message}", error))
        }
    }

    fun disconnect() {
        explicitlyDisconnected = true
        webSocket?.close(1000, "Client disconnected")
        webSocket = null
        _connectionState.value = GatewayConnectionState.DISCONNECTED
    }

    private fun parseRole(raw: String?): ChatRole =
        when (raw?.lowercase()) {
            "user" -> ChatRole.USER
            "system" -> ChatRole.SYSTEM
            else -> ChatRole.ASSISTANT
        }

    data class GatewayStatus(
        val connected: Boolean = false,
        val model: String? = null,
        val provider: String? = null,
        val activeTasks: Int = 0,
    )

    companion object {
        private const val RECONNECT_DELAY_MS = 5_000L
    }
}
