package com.dincer552.zeroclawmobile.feature.server

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.model.ConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ServerUiState(
    val profile: ServerProfile? = null,
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val zeroClawVersion: String? = null,
)

class ServerViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(ServerUiState())
    val uiState: StateFlow<ServerUiState> = _uiState.asStateFlow()
}
