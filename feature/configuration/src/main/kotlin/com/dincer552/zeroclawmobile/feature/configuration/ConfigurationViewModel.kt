package com.dincer552.zeroclawmobile.feature.configuration

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ConfigurationUiState(
    val model: String = "",
    val providerOptionsAvailable: Boolean = false,
    val canSave: Boolean = false,
)

class ConfigurationViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(ConfigurationUiState())
    val uiState: StateFlow<ConfigurationUiState> = _uiState.asStateFlow()

    fun updateModel(value: String) = _uiState.update { it.copy(model = value, canSave = false) }
}
