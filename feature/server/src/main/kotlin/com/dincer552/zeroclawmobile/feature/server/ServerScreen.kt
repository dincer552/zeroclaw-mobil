package com.dincer552.zeroclawmobile.feature.server

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.designsystem.ConnectionStatus
import com.dincer552.zeroclawmobile.core.model.ConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile

@Composable
fun ServerScreen(
    modifier: Modifier = Modifier,
    onAddServer: () -> Unit,
    onEditServer: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onRestartService: () -> Unit,
    viewModel: ServerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val connectionLabel = when (state.connectionState) {
        ConnectionState.Disconnected -> "Not connected"
        ConnectionState.Connecting -> "Connecting"
        is ConnectionState.AwaitingHostKeyConfirmation -> "Host verification required"
        ConnectionState.Connected -> "Connected"
        is ConnectionState.Failed -> "Connection failed"
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Server", style = MaterialTheme.typography.titleLarge)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(state.profile?.name ?: "No server profile", style = MaterialTheme.typography.titleSmall)
                Text(state.profile?.let { "${it.username}@${it.host}:${it.port}" } ?: "Add your own VM or VPS to begin setup.", style = MaterialTheme.typography.bodyMedium)
                ConnectionStatus(label = if (state.profile == null) "Not configured" else connectionLabel, connected = state.connectionState == ConnectionState.Connected)
                Text("ZeroClaw version: ${state.zeroClawVersion ?: "Not detected"}")
                Text("Gateway: ${if (state.gatewayConnected) "Connected" else "Disconnected"}")
                Text("CPU: ${state.cpuUsage ?: "N/A"} | RAM: ${state.ramUsage ?: "N/A"} | Disk: ${state.diskUsage ?: "N/A"}")
            }
        }
        if (state.profile == null) {
            Button(onClick = onAddServer, modifier = Modifier.fillMaxWidth()) { Text("Add server") }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onEditServer, modifier = Modifier.weight(1f)) { Text("Edit server") }
                Button(onClick = onConnect, modifier = Modifier.weight(1f), enabled = state.connectionState != ConnectionState.Connected) { Text("Connect") }
                Button(onClick = onDisconnect, modifier = Modifier.weight(1f), enabled = state.connectionState == ConnectionState.Connected) { Text("Disconnect") }
            }
            Text("Service Controls", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onStartService, modifier = Modifier.weight(1f), enabled = state.serviceStatus != "active") { Text("Start") }
                Button(onClick = onStopService, modifier = Modifier.weight(1f), enabled = state.serviceStatus == "active") { Text("Stop") }
                Button(onClick = onRestartService, modifier = Modifier.weight(1f), enabled = state.serviceStatus == "active") { Text("Restart") }
            }
            if (state.lastLogs.isNotBlank()) {
                Text("Recent Logs", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(state.lastLogs, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp).fillMaxWidth())
                }
            }
        }
    }
}
