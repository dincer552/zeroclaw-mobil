package com.dincer552.zeroclawmobile.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.TurkishErrorMapper
import com.dincer552.zeroclawmobile.core.gateway.GatewayClient
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.feature.server.GatewayHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ChatViewModel : ViewModel() {

    data class ChatUiState(
        val messages: List<ChatMessage> = emptyList(),
        val connectionState: GatewayConnectionState = GatewayConnectionState.DISCONNECTED,
        val isSending: Boolean = false,
        val currentTaskId: String? = null,
        val error: String? = null,
        val isLoadingHistory: Boolean = false,
    )

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /** Refresh client reference from GatewayHolder and observe its state flows. */
    fun refreshClient() {
        val client = GatewayHolder.client
        if (client == null) {
            _uiState.update {
                it.copy(
                    connectionState = GatewayConnectionState.DISCONNECTED,
                    error = "Gateway'e bağlı değil. Önce Sunucu sekmesinden bağlanın.",
                    messages = emptyList(),
                )
            }
            return
        }

        _uiState.update { it.copy(error = null) }

        // Observe connection state
        viewModelScope.launch(Dispatchers.Default) {
            client.connectionState.collect { state ->
                _uiState.update { it.copy(connectionState = state) }
                if (state == GatewayConnectionState.CONNECTED) {
                    // Load history when connected
                    loadHistory()
                }
            }
        }

        // Observe messages
        viewModelScope.launch(Dispatchers.Default) {
            client.messages.collect { messages ->
                _uiState.update { it.copy(messages = messages) }
            }
        }
    }

    /** Send a chat message. */
    fun sendMessage(content: String) {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return

        val client = GatewayHolder.client
        if (client == null || _uiState.value.connectionState != GatewayConnectionState.CONNECTED) {
            _uiState.update {
                it.copy(
                    isSending = false,
                    error = "Gateway'e bağlı değil. Önce Sunucu sekmesinden bağlanın.",
                )
            }
            return
        }

        _uiState.update { it.copy(isSending = true, error = null) }

        viewModelScope.launch {
            val result = client.sendMessage(trimmed)
            when (result) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSending = false, currentTaskId = result.value) }
                }
                is AppResult.Failure -> {
                    val errorMsg = TurkishErrorMapper.mapAppError(result.error)
                    _uiState.update { it.copy(isSending = false, error = errorMsg) }
                }
                is AppResult.Loading -> {
                    _uiState.update { it.copy(isSending = false) }
                }
            }
        }
    }

    /** Stop the current running task. */
    fun stopCurrentTask() {
        val client = GatewayHolder.client ?: return
        val taskId = findLastTaskId() ?: return

        viewModelScope.launch {
            client.stopTask(taskId)
            _uiState.update { it.copy(currentTaskId = null) }
        }
    }

    /** Load chat history from Gateway. */
    fun loadHistory() {
        val client = GatewayHolder.client ?: return
        _uiState.update { it.copy(isLoadingHistory = true) }

        viewModelScope.launch {
            client.loadHistory()
            _uiState.update { it.copy(isLoadingHistory = false) }
        }
    }

    /** Find the last task ID (last user or assistant message ID). */
    private fun findLastTaskId(): String? {
        val messages = _uiState.value.messages
        if (messages.isEmpty()) return null
        // Prefer last user message ID, fallback to last assistant message ID
        val lastUser = messages.lastOrNull { it.role == com.dincer552.zeroclawmobile.core.model.ChatRole.USER }
        return lastUser?.id ?: messages.lastOrNull()?.id
    }

    override fun onCleared() {
        super.onCleared()
        // Note: GatewayHolder.client lifecycle managed elsewhere, do not disconnect here
    }
}