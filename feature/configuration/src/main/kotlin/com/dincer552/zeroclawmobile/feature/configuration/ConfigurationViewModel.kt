package com.dincer552.zeroclawmobile.feature.configuration

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.model.ProviderConfiguration
import com.dincer552.zeroclawmobile.core.security.SecretStore
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ConfigurationViewModel : ViewModel() {
    private val secretStore = com.dincer552.zeroclawmobile.core.ssh.SshAppContainer.secretStore

    data class ConfigurationUiState(
        val provider: String = "",
        val model: String = "",
        val endpoint: String = "",
        val canSave: Boolean = false,
        val isSaving: Boolean = false,
        val lastError: String? = null,
    )

    private val _uiState = MutableStateFlow(ConfigurationUiState())
    val uiState: StateFlow<ConfigurationUiState> = _uiState.asStateFlow()

    fun updateProvider(value: String) = _uiState.update { it.copy(provider = value, canSave = value.isNotBlank() && it.model.isNotBlank()) }
    fun updateModel(value: String) = _uiState.update { it.copy(model = value, canSave = it.provider.isNotBlank() && value.isNotBlank()) }
    fun updateEndpoint(value: String) = _uiState.update { it.copy(endpoint = value) }

    suspend fun saveConfiguration(apiKey: String): AppResult<ProviderConfiguration> {
        val state = _uiState.value
        _uiState.update { it.copy(isSaving = true, lastError = null) }

        val secretId = SecretId("apikey_${state.provider}_${state.model.hashCode()}")
        val storeResult = secretStore.put(secretId, apiKey.toByteArray(java.nio.charset.StandardCharsets.UTF_8))
        if (storeResult is AppResult.Failure) {
            _uiState.update { it.copy(isSaving = false, lastError = "Failed to store API key") }
            return AppResult.Failure(AppError.StorageUnavailable)
        }

        val config = ProviderConfiguration(
            providerId = state.provider,
            modelId = state.model,
            endpoint = state.endpoint.ifBlank { null },
            apiKeySecretId = secretId.value,
        )

        _uiState.update { it.copy(isSaving = false) }
        return AppResult.Success(config)
    }

    fun clearError() = _uiState.update { it.copy(lastError = null) }
}
