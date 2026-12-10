package com.dincer552.zeroclawmobile.feature.server

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.model.ConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ServerViewModel : ViewModel() {
    private val sshClient: SshClient = SshAppContainer.sshClient

    data class ServerUiState(
        val profile: ServerProfile? = null,
        val connectionState: ConnectionState = ConnectionState.Disconnected,
        val zeroClawVersion: String? = null,
        val gatewayConnected: Boolean = false,
        val cpuUsage: String? = null,
        val ramUsage: String? = null,
        val diskUsage: String? = null,
        val serviceStatus: String = "unknown",
        val lastLogs: String = "",
    )

    private val _uiState = MutableStateFlow(ServerUiState())
    val uiState: StateFlow<ServerUiState> = _uiState.asStateFlow()

    fun setProfile(profile: ServerProfile) {
        _uiState.update { it.copy(profile = profile) }
        if (profile.id.isNotBlank()) {
            refreshAll()
        }
    }

    fun refreshAll() {
        val profile = _uiState.value.profile ?: return
        viewModelScope.launch(Dispatchers.Default) {
            // Fetch ZeroClaw version
            val versionResult = sshClient.executeCommand("zeroclaw --version 2>/dev/null || echo 'not installed'")
            if (versionResult is com.dincer552.zeroclawmobile.core.common.AppResult.Success) {
                val v = versionResult.value.stdout.trim()
                if (v != "not installed") _uiState.update { it.copy(zeroClawVersion = v) }
            }

            // Fetch service status
            val statusResult = sshClient.executeCommand("systemctl is-active zeroclaw 2>/dev/null || echo 'inactive'")
            if (statusResult is com.dincer552.zeroclawmobile.core.common.AppResult.Success) {
                _uiState.update { it.copy(serviceStatus = statusResult.value.stdout.trim()) }
            }

            // Fetch system metrics
            val cpuResult = sshClient.executeCommand("top -bn1 | grep 'Cpu(s)' | awk '{print \$2}' | cut -d'%' -f1")
            if (cpuResult is com.dincer552.zeroclawmobile.core.common.AppResult.Success) {
                _uiState.update { it.copy(cpuUsage = "${cpuResult.value.stdout.trim()}%") }
            }

            val ramResult = sshClient.executeCommand("free | awk '/^Mem:/{printf \"%.1f%%\", \$3/\$2*100}'")
            if (ramResult is com.dincer552.zeroclawmobile.core.common.AppResult.Success) {
                _uiState.update { it.copy(ramUsage = ramResult.value.stdout.trim()) }
            }

            val diskResult = sshClient.executeCommand("df -h / | awk 'NR==2{print \$5}'")
            if (diskResult is com.dincer552.zeroclawmobile.core.common.AppResult.Success) {
                _uiState.update { it.copy(diskUsage = diskResult.value.stdout.trim()) }
            }

            // Check Gateway
            val gwResult = sshClient.executeCommand("ss -tlnp | grep :42617")
            if (gwResult is com.dincer552.zeroclawmobile.core.common.AppResult.Success) {
                _uiState.update { it.copy(gatewayConnected = gwResult.value.stdout.trim().isNotBlank()) }
            }

            // Fetch logs
            val logResult = sshClient.executeCommand("journalctl -u zeroclaw -n 20 --no-pager 2>/dev/null | tail -10")
            if (logResult is com.dincer552.zeroclawmobile.core.common.AppResult.Success) {
                _uiState.update { it.copy(lastLogs = logResult.value.stdout.trim()) }
            }
        }
    }
}
