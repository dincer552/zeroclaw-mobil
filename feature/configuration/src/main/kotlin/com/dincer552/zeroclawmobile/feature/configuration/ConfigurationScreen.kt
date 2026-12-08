package com.dincer552.zeroclawmobile.feature.configuration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.model.ProviderConfiguration

@Composable
fun ConfigurationScreen(
    onSave: (ProviderConfiguration) -> Unit,
    viewModel: ConfigurationViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var apiKey by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("AI Provider Configuration", style = MaterialTheme.typography.titleLarge)
        Text(
            "Select provider and model. API key will be encrypted and sent to server.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = state.provider,
            onValueChange = viewModel::updateProvider,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Provider") },
            placeholder = { Text("e.g., openai, anthropic, ollama") },
            singleLine = true,
        )

        OutlinedTextField(
            value = state.model,
            onValueChange = viewModel::updateModel,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model") },
            placeholder = { Text("e.g., gpt-4, claude-3, llama3") },
            singleLine = true,
        )

        OutlinedTextField(
            value = state.endpoint,
            onValueChange = viewModel::updateEndpoint,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API Endpoint (optional)") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API Key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            isError = apiKey.isBlank() && state.canSave,
            supportingText = { if (apiKey.isBlank() && state.canSave) Text("API key required", color = MaterialTheme.colorScheme.error) },
        )

        Text(
            "API key is encrypted with Android Keystore and transmitted securely via SSH.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
            onClick = {
                val config = ProviderConfiguration(
                    providerId = state.provider,
                    modelId = state.model,
                    endpoint = state.endpoint.ifBlank { null },
                    apiKeySecretId = null, // Will be set by ViewModel
                )
                onSave(config)
            },
            enabled = state.canSave && apiKey.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save Configuration")
        }
    }
}
