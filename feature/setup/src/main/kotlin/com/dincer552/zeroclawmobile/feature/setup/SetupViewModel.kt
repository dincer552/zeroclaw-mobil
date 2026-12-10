package com.dincer552.zeroclawmobile.feature.setup

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.installer.ZeroClawInstaller
import com.dincer552.zeroclawmobile.core.model.InstallationState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SetupViewModel : ViewModel() {
    private val installer by lazy { ZeroClawInstaller(SshAppContainer.sshClient, ServerProfile(
        id = "", name = "", host = "", port = 22, username = "",
        authenticationType = com.dincer552.zeroclawmobile.core.model.SshAuthenticationType.PASSWORD
    )) }

    private var currentProfile: ServerProfile? = null

    data class SetupUiState(
        val installState: InstallationState = InstallationState.NOT_STARTED,
        val currentStep: String? = null,
        val progress: Int = 0,
        val installedVersion: String? = null,
        val errorMessage: String? = null,
    )

    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    fun startInstallation(profile: ServerProfile) {
        currentProfile = profile
        val newInstaller = ZeroClawInstaller(SshAppContainer.sshClient, profile)
        newInstaller.onStateChange = { state, message ->
            _uiState.update { it.copy(installState = state, currentStep = message) }
        }
        _uiState.update { it.copy(installState = InstallationState.RUNNING, errorMessage = null) }
        viewModelScope.launch(Dispatchers.Default) {
            when (val result = newInstaller.install()) {
                is com.dincer552.zeroclawmobile.core.common.AppResult.Success ->
                    _uiState.update { it.copy(installState = InstallationState.SUCCEEDED, installedVersion = "latest") }
                is com.dincer552.zeroclawmobile.core.common.AppResult.Failure ->
                    _uiState.update { it.copy(installState = InstallationState.FAILED, errorMessage = result.error.toString()) }
                is com.dincer552.zeroclawmobile.core.common.AppResult.Loading -> Unit
            }
        }
    }

    fun cancelInstallation() {
        _uiState.update { it.copy(installState = InstallationState.FAILED, errorMessage = "Cancelled by user") }
    }

    fun resetInstallation() {
        _uiState.update { it.copy(installState = InstallationState.NOT_STARTED, currentStep = null, progress = 0, errorMessage = null) }
    }

    fun navigateToConfiguration() {
        // Navigation handled by parent
    }
}
