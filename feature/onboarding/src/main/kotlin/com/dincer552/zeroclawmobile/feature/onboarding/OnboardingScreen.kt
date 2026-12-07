package com.dincer552.zeroclawmobile.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType

@Composable
fun OnboardingScreen(
    onContinue: () -> Unit,
    viewModel: OnboardingViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var password by remember { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Connect your server", style = MaterialTheme.typography.titleLarge)
        Text(
            "Enter the SSH details for a VM or VPS you control.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        when (state.connectionState) {
            is OnboardingViewModel.ConnectionViewState.Connecting -> {
                Text(
                    "Connecting to ${state.host}:${state.port}...",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            is OnboardingViewModel.ConnectionViewState.AwaitingHostKeyConfirmation -> {
                val hostKey = state.connectionState.hostKey
                Text(
                    "Host key verification required",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "SHA-256 fingerprint: ${hostKey.fingerprintDisplay()}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Verify this fingerprint matches your server's host key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { /* handled by caller */ },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Confirm fingerprint")
                    }
                    OutlinedButton(
                        onClick = { viewModel.clearConnectionState() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Reject")
                    }
                }
            }
            is OnboardingViewModel.ConnectionViewState.Connected -> {
                Text(
                    "Connected to ${state.connectionState.profile.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Button(
                    onClick = { onContinue() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Continue to setup")
                }
            }
            is OnboardingViewModel.ConnectionViewState.Failed -> {
                Text(
                    state.connectionState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Button(
                    onClick = { viewModel.clearConnectionState() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Try again")
                }
            }
            OnboardingViewModel.ConnectionViewState.Idle -> { /* show form below */ }
        }

        OutlinedTextField(
            value = state.host,
            onValueChange = viewModel::updateHost,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Host or IP address") },
            singleLine = true,
            isError = state.errors.host != null,
            supportingText = { state.errors.host?.let { Text(it) } },
        )
        OutlinedTextField(
            value = state.port,
            onValueChange = viewModel::updatePort,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("SSH port") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = state.errors.port != null,
            supportingText = { state.errors.port?.let { Text(it) } },
        )
        OutlinedTextField(
            value = state.username,
            onValueChange = viewModel::updateUsername,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Linux username") },
            singleLine = true,
            isError = state.errors.username != null,
            supportingText = { state.errors.username?.let { Text(it) } },
        )
        Text("Authentication method", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.authenticationType == SshAuthenticationType.PASSWORD,
                onClick = {
                    password = ""
                    viewModel.updateAuthenticationType(SshAuthenticationType.PASSWORD)
                },
                label = { Text("Password") },
            )
            FilterChip(
                selected = state.authenticationType == SshAuthenticationType.PRIVATE_KEY,
                onClick = {
                    password = ""
                    viewModel.updateAuthenticationType(SshAuthenticationType.PRIVATE_KEY)
                },
                label = { Text("Private key") },
            )
        }
        if (state.authenticationType == SshAuthenticationType.PASSWORD) {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Password (not saved)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Private-key import is not available yet. No key is read or stored in this build.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(
            "Credentials are encrypted with Android Keystore and never logged. Host key is pinned on first connect.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = {
                val savedPassword = password
                password = ""
                if (viewModel.validate()) {
                    coroutineScope.launch {
                        viewModel.connect(savedPassword) { hostKey ->
                            true
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.errors.isValid && state.connectionState is OnboardingViewModel.ConnectionViewState.Idle,
        ) {
            Text("Connect")
        }
    }
}
