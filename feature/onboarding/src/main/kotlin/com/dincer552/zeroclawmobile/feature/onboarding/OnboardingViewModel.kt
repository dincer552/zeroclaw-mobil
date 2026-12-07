package com.dincer552.zeroclawmobile.feature.onboarding

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.common.SshConnectionInputErrors
import com.dincer552.zeroclawmobile.core.common.SshConnectionInputValidator
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class OnboardingUiState(
    val host: String = "",
    val port: String = "22",
    val username: String = "",
    val authenticationType: SshAuthenticationType = SshAuthenticationType.PASSWORD,
    val errors: SshConnectionInputErrors = SshConnectionInputErrors(),
)

class OnboardingViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun updateHost(value: String) = _uiState.update { it.copy(host = value, errors = SshConnectionInputErrors()) }

    fun updatePort(value: String) = _uiState.update { it.copy(port = value, errors = SshConnectionInputErrors()) }

    fun updateUsername(value: String) = _uiState.update { it.copy(username = value, errors = SshConnectionInputErrors()) }

    fun updateAuthenticationType(value: SshAuthenticationType) =
        _uiState.update { it.copy(authenticationType = value) }

    fun validate(): Boolean {
        val state = _uiState.value
        val errors = SshConnectionInputValidator.validate(state.host, state.port, state.username)
        _uiState.update { it.copy(errors = errors) }
        return errors.isValid
    }
}
