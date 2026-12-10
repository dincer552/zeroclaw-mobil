package com.dincer552.zeroclawmobile.feature.chat

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.gateway.GatewayClient
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import androidx.lifecycle.viewModelScope
import com.dincer552.zeroclawmobile.core.common.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ChatViewModel : ViewModel() {
    private var gatewayClient: GatewayClient? = null
    private var currentProfile: ServerProfile? = null

    data class ChatUiState(
        val messages: List<ChatMessage> = emptyList(),
        val connectionState: GatewayConnectionState = GatewayConnectionState.DISCONNECTED,
        val isSending: Boolean = false,
        val currentTaskId: String? = null,
        val error: String? = null,
    )

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    fun initialize(profile: ServerProfile, localPort: Int) {
        currentProfile = profile
        gatewayClient = GatewayClient(SshAppContainer.sshClient, profile, localPort)
        _uiState.update { it.copy(connectionState = GatewayConnectionState.CONNECTING) }
        // Observe connection state
        viewModelScope.launch(Dispatchers.Default) {
            gatewayClient?.connectionState?.collect { state ->
                _uiState.update { it.copy(connectionState = state) }
            }
            gatewayClient?.messages?.collect { messages ->
                _uiState.update { it.copy(messages = messages) }
            }
        }
    }

    fun connectWithPairingToken(token: String) {
        viewModelScope.launch {
            val client = gatewayClient ?: return@launch
            val result = client.pair(token)
            if (result is AppResult.Failure) {
                _uiState.update { it.copy(error = result.error.toString()) }
            }
        }
    }

    fun sendMessage(content: String) {
        _uiState.update { it.copy(isSending = true, error = null) }
        val client = gatewayClient
        if (client == null) {
            _uiState.update { it.copy(isSending = false, error = "Not connected to Gateway") }
            return
        }
        viewModelScope.launch {
            when (val result = client.sendMessage(content)) {
                is AppResult.Success ->
                    _uiState.update { it.copy(isSending = false, currentTaskId = result.value) }
                is AppResult.Failure ->
                    _uiState.update { it.copy(isSending = false, error = result.error.toString()) }
                is AppResult.Loading ->
                    _uiState.update { it.copy(isSending = false) }
            }
        }
    }

    fun stopCurrentTask() {
        _uiState.value.currentTaskId?.let { taskId ->
            viewModelScope.launch { gatewayClient?.stopTask(taskId) }
            _uiState.update { it.copy(currentTaskId = null) }
        }
    }

    fun loadHistory() {
        viewModelScope.launch { gatewayClient?.loadHistory() }
    }

    override fun onCleared() {
        gatewayClient?.disconnect()
        super.onCleared()
    }
}
