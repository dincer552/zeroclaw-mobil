package com.dincer552.zeroclawmobile.core.gateway

import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.ChatRole
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.lang.reflect.Type
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Client for communicating with ZeroClaw Gateway via REST and WebSocket.
 * Handles pairing, chat streaming, and task management.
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
    private val gson = Gson()
    private var webSocket: WebSocket? = null
    private var shouldReconnect = true
    private val scope = CoroutineScope(Dispatchers.Default)

    private val _connectionState = MutableStateFlow(GatewayConnectionState.DISCONNECTED)
    val connectionState: StateFlow<GatewayConnectionState> = _connectionState.asStateFlow()
    private val _messages = MutableStateFlow<MutableList<ChatMessage>>(mutableListOf())
    val messages: StateFlow<MutableList<ChatMessage>> = _messages.asStateFlow()

    /** Pair with the Gateway using the pairing token from ZeroClaw. */
    suspend fun pair(pairingToken: String): AppResult<Unit> = withContext(Dispatchers.Default) {
        shouldReconnect = true
        _connectionState.value = GatewayConnectionState.CONNECTING
        val url = "http://127.0.0.1:$localGatewayPort/api/v1/pair"
        val body = gson.toJson(mapOf("token" to pairingToken))
        val request = Request.Builder()
            .url(url)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    _connectionState.value = GatewayConnectionState.CONNECTED
                    connectWebSocket()
                    AppResult.Success(Unit)
                } else {
                    _connectionState.value = GatewayConnectionState.FAILED
                    AppResult.Failure(AppError.Unexpected("Pairing failed: ${response.code} ${response.message}"))
                }
            }
        } catch (e: Exception) {
            _connectionState.value = GatewayConnectionState.FAILED
            AppResult.Failure(AppError.Unexpected("Pairing error: ${e.message}", e))
        }
    }

    /** Connect WebSocket for real-time chat streaming. */
    private fun connectWebSocket() {
        if (!shouldReconnect) return
        val url = "ws://127.0.0.1:$localGatewayPort/api/v1/ws"
        val request = Request.Builder().url(url).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val msg = gson.fromJson(text, GatewayMessage::class.java)
                    when (msg.type) {
                        "chat_chunk" -> {
                            _messages.update { list ->
                                val last = list.lastOrNull()
                                if (last != null && last.role == ChatRole.ASSISTANT) {
                                    (list.dropLast(1) + last.copy(content = last.content + msg.content)).toMutableList()
                                } else {
                                    (list + ChatMessage(
                                        id = msg.id ?: java.util.UUID.randomUUID().toString(),
                                        role = ChatRole.ASSISTANT,
                                        content = msg.content ?: "",
                                    )).toMutableList()
                                }
                            }
                        }
                        "chat_complete" -> {
                            // Message complete
                        }
                        "task_update" -> {
                            // Handle task updates
                        }
                        else -> {}
                    }
                } catch (e: Exception) {
                    // Ignore parse errors
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connectionState.value = GatewayConnectionState.FAILED
                // Attempt reconnection after delay only if shouldReconnect is true
                if (shouldReconnect) {
                    scope.launch { kotlinx.coroutines.delay(5000); connectWebSocket() }
                }
            }
        })
    }

    /** Send a chat message and receive streaming response. */
    suspend fun sendMessage(content: String): AppResult<String> = withContext(Dispatchers.Default) {
        if (_connectionState.value != GatewayConnectionState.CONNECTED) {
            return@withContext AppResult.Failure(AppError.Unexpected("Not connected to Gateway"))
        }

        val msg = GatewayMessage(
            type = "chat",
            id = java.util.UUID.randomUUID().toString(),
            content = content,
            role = "user",
        )
        webSocket?.send(gson.toJson(msg))

        // Add user message immediately
        val userMsg = ChatMessage(
            id = msg.id ?: java.util.UUID.randomUUID().toString(),
            role = ChatRole.USER,
            content = content,
        )
        _messages.update { (it + userMsg).toMutableList() }

        // Add placeholder for assistant response
        val assistantId = java.util.UUID.randomUUID().toString()
        _messages.update { (it + ChatMessage(id = assistantId, role = ChatRole.ASSISTANT, content = "")).toMutableList() }

        AppResult.Success(assistantId)
    }

    /** Stop/abort the current task. */
    suspend fun stopTask(taskId: String): AppResult<Unit> = withContext(Dispatchers.Default) {
        val msg = GatewayMessage(type = "stop", id = taskId)
        webSocket?.send(gson.toJson(msg))
        AppResult.Success(Unit)
    }

    /** Load chat history from Gateway. */
    suspend fun loadHistory(): AppResult<List<ChatMessage>> = withContext(Dispatchers.Default) {
        val url = "http://127.0.0.1:$localGatewayPort/api/v1/history"
        val request = Request.Builder().url(url).get().build()
        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val json = response.body?.string() ?: "[]"
                    val type = object : TypeToken<List<GatewayHistoryMessage>>() {}.type
                    val history: List<GatewayHistoryMessage>? = gson.fromJson(json, type)
                    val messages = history?.map { hm ->
                        ChatMessage(id = hm.id, role = ChatRole.valueOf(hm.role.uppercase()), content = hm.content)
                    } ?: emptyList()
                    _messages.value = messages.toMutableList()
                    AppResult.Success(messages)
                } else {
                    AppResult.Failure(AppError.Unexpected("History load failed: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("History error: ${e.message}", e))
        }
    }

    /** Get Gateway status and model info. */
    suspend fun getStatus(): AppResult<GatewayStatus> = withContext(Dispatchers.Default) {
        val url = "http://127.0.0.1:$localGatewayPort/api/v1/status"
        val request = Request.Builder().url(url).get().build()
        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val json = response.body?.string() ?: "{}"
                    AppResult.Success(gson.fromJson(json, GatewayStatus::class.java))
                } else {
                    AppResult.Failure(AppError.Unexpected("Status failed: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("Status error: ${e.message}", e))
        }
    }

    /** Disconnect from Gateway. Cancels WebSocket and prevents reconnection. */
    fun disconnect() {
        shouldReconnect = false
        webSocket?.cancel()
        webSocket = null
        _connectionState.value = GatewayConnectionState.DISCONNECTED
    }

    data class GatewayMessage(
        val type: String,
        val id: String? = null,
        val content: String? = null,
        val role: String? = null,
    )

    data class GatewayHistoryMessage(
        val id: String,
        val role: String,
        val content: String,
    )

    data class GatewayStatus(
        val connected: Boolean = false,
        val model: String? = null,
        val provider: String? = null,
        val activeTasks: Int = 0,
    )
}
