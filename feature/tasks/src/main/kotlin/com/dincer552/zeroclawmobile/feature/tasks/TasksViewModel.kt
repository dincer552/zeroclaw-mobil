package com.dincer552.zeroclawmobile.feature.tasks

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.gateway.GatewayClient
import com.dincer552.zeroclawmobile.core.model.AgentSession
import com.dincer552.zeroclawmobile.core.model.AgentTask
import com.dincer552.zeroclawmobile.core.model.TaskStatus
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TasksViewModel : ViewModel() {
    private var gatewayClient: GatewayClient? = null

    private val _sessions = MutableStateFlow<List<AgentSession>>(emptyList())
    val sessions: StateFlow<List<AgentSession>> = _sessions.asStateFlow()
    private val _tasks = MutableStateFlow<List<AgentTask>>(emptyList())
    val tasks: StateFlow<List<AgentTask>> = _tasks.asStateFlow()

    fun setGatewayClient(client: GatewayClient) {
        gatewayClient = client
        loadData()
    }

    fun loadData() {
        viewModelScope.launch { gatewayClient?.loadHistory() } // This would load sessions/tasks from Gateway
        // For now, we'll use mock data structure
        // Real implementation would parse Gateway history into sessions/tasks
    }

    fun refreshTasks() {
        viewModelScope.launch { gatewayClient?.loadHistory() }
    }
}
