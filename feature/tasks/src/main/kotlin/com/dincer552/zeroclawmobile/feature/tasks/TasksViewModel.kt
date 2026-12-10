package com.dincer552.zeroclawmobile.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dincer552.zeroclawmobile.core.gateway.GatewayClient
import com.dincer552.zeroclawmobile.core.model.AgentTask
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.ChatRole
import com.dincer552.zeroclawmobile.core.model.TaskStatus
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.feature.server.GatewayHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TasksViewModel : ViewModel() {

    private val _tasks = MutableStateFlow<List<AgentTask>>(emptyList())
    val tasks: StateFlow<List<AgentTask>> = _tasks.asStateFlow()
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _connectionState = MutableStateFlow(GatewayConnectionState.DISCONNECTED)
    val connectionState: StateFlow<GatewayConnectionState> = _connectionState.asStateFlow()

    init {
        observeGateway()
    }

    private fun observeGateway() {
        val client = GatewayHolder.client
        if (client == null) {
            _connectionState.value = GatewayConnectionState.DISCONNECTED
            return
        }
        _connectionState.value = client.connectionState.value
        viewModelScope.launch {
            client.connectionState.collect { state ->
                _connectionState.value = state
                if (state == GatewayConnectionState.CONNECTED) {
                    refreshTasks()
                }
            }
        }
        viewModelScope.launch {
            client.messages.collect { messages ->
                rebuildTasks(messages)
            }
        }
    }

    /** Refresh tasks: load history + get status. */
    fun refreshTasks() {
        val client = GatewayHolder.client ?: return
        _isLoading.value = true
        viewModelScope.launch {
            client.loadHistory()
            client.getStatus()
            _isLoading.value = false
        }
    }

    /** Stop the current/last running task. */
    fun stopCurrentTask() {
        val client = GatewayHolder.client ?: return
        val lastTaskId = _tasks.value.lastOrNull()?.id ?: return
        viewModelScope.launch {
            client.stopTask(lastTaskId)
        }
    }

    /** Rebuild tasks from raw chat messages (GatewayClient has no /api/v1/tasks REST endpoint). */
    private fun rebuildTasks(messages: List<ChatMessage>) {
        val taskList = mutableListOf<AgentTask>()
        for ((index, message) in messages.withIndex()) {
            if (message.role != ChatRole.USER) continue

            // Find next assistant message after this user message to determine status
            var status = TaskStatus.PENDING
            var i = index + 1
            while (i < messages.size && messages[i].role != ChatRole.ASSISTANT) i++
            if (i < messages.size) {
                if (messages[i].content.isBlank()) status = TaskStatus.RUNNING
                else status = TaskStatus.COMPLETED
            }

            val title = if (message.content.length > 60) message.content.substring(0, 60) + "..." else message.content
            taskList.add(AgentTask(id = message.id, title = title, status = status))
        }
        _tasks.update { taskList.toList() }
    }
}