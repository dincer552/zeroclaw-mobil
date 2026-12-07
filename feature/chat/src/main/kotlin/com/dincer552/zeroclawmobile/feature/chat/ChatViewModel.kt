package com.dincer552.zeroclawmobile.feature.chat

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val connectionState: GatewayConnectionState = GatewayConnectionState.DISCONNECTED,
)

class ChatViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()
}
