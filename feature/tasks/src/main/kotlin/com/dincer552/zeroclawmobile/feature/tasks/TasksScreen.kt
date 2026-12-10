package com.dincer552.zeroclawmobile.feature.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.designsystem.TaskStatusBadge
import com.dincer552.zeroclawmobile.core.model.AgentTask
import com.dincer552.zeroclawmobile.core.model.TaskStatus
import com.dincer552.zeroclawmobile.feature.server.GatewayHolder

@Composable
fun TasksScreen(viewModel: TasksViewModel = viewModel()) {
    val tasks by viewModel.tasks.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Görevler ve Oturumlar", style = MaterialTheme.typography.titleLarge)

        val currentError = error
        if (currentError != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(
                    text = currentError,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        if (isLoading) {
            Text("Yenileniyor...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (tasks.isEmpty()) {
            Text(
                "Henüz görev yok. Gateway'e bağlanarak sohbet yapın.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(tasks) { task ->
                    TaskCard(task)
                }
            }
        }

        // Action buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(
                onClick = { viewModel.refreshTasks() },
                enabled = connectionState == com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.CONNECTED,
            ) { Text("Yenile") }

            OutlinedButton(
                onClick = { viewModel.stopCurrentTask() },
                enabled = connectionState == com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.CONNECTED && _hasRunningTask(tasks),
                modifier = Modifier.weight(1f),
            ) { Text("Durdur") }
        }

        // Connection status
        Text(
            connectionStatusLabel(connectionState),
            style = MaterialTheme.typography.bodySmall,
            color = when (connectionState) {
                com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
fun TaskCard(task: AgentTask) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(task.title, style = MaterialTheme.typography.titleSmall)
                TaskStatusBadge(task.status)
            }
            Text("ID: ${task.id}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun _hasRunningTask(tasks: List<AgentTask>): Boolean {
    return tasks.any { it.status == TaskStatus.RUNNING }
}

private fun connectionStatusLabel(state: com.dincer552.zeroclawmobile.core.model.GatewayConnectionState): String = when (state) {
    com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.UNKNOWN -> "Durum bilinmiyor"
    com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.DISCONNECTED -> "Bağlantı yok"
    com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.CONNECTING -> "Bağlanıyor..."
    com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.CONNECTED -> "Bağlı"
    com.dincer552.zeroclawmobile.core.model.GatewayConnectionState.FAILED -> "Bağlantı hatası"
}