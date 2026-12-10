package com.dincer552.zeroclawmobile.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.installer.ZeroClawInstaller
import com.dincer552.zeroclawmobile.core.model.InstallationState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import kotlinx.coroutines.launch

@Composable
fun SetupScreen(
    serverProfile: ServerProfile,
    onBack: () -> Unit,
    viewModel: SetupViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("ZeroClaw Installation", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = onBack) { Text("Back") }
        }

        Text(
            "Server: ${serverProfile.username}@${serverProfile.host}:${serverProfile.port}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        when (state.installState) {
            InstallationState.NOT_STARTED -> {
                Text(
                    "Ready to install ZeroClaw on your server. This will:\n1. Run preflight checks (OS, CPU, RAM, disk, sudo)\n2. Download latest ZeroClaw release from GitHub\n3. Verify binary checksum\n4. Install to /usr/local/bin/zeroclaw\n5. Configure systemd service\n6. Start ZeroClaw Gateway on localhost:42617",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = { coroutineScope.launch { viewModel.startInstallation(serverProfile) } },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.installState == InstallationState.NOT_STARTED,
                ) { Text("Start Installation", fontSize = 14.sp) }
            }
            InstallationState.RUNNING -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(12.dp))
                        Text(state.currentStep ?: "Installing...", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                    if (state.progress > 0) {
                        LinearProgressIndicator(progress = state.progress / 100f, modifier = Modifier.fillMaxWidth())
                    }
                }
                Button(onClick = { viewModel.cancelInstallation() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            }
            InstallationState.SUCCEEDED -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.foundation.Image(
                        imageVector = Icons.Default.CheckCircleOutline,
                        contentDescription = "Success",
                        modifier = Modifier.size(48.dp),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.primary),
                    )
                    Text("Installation Successful!", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "ZeroClaw ${state.installedVersion ?: "unknown"} is now running.\nGateway at localhost:42617",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { viewModel.navigateToConfiguration() }, modifier = Modifier.fillMaxWidth()) { Text("Configure Provider") }
                }
            }
            InstallationState.FAILED -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.foundation.Image(
                        imageVector = Icons.Default.Error,
                        contentDescription = "Error",
                        modifier = Modifier.size(48.dp),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.error),
                    )
                    Text("Installation Failed", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    Text(state.errorMessage ?: "Unknown error", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { coroutineScope.launch { viewModel.startInstallation(serverProfile) } }, modifier = Modifier.weight(1f)) { Text("Retry") }
                        OutlinedButton(onClick = { viewModel.resetInstallation() }, modifier = Modifier.weight(1f)) { Text("Reset") }
                    }
                }
            }
            else -> { /* PLAN_READY, AWAITING_APPROVAL */ }
        }
    }
}
