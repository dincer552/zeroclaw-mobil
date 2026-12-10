package com.dincer552.zeroclawmobile.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.designsystem.ConnectionStatus
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.ChatRole
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState

@Composable
fun ChatScreen(
    viewModel: ChatViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var draft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Sohbet", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { viewModel.loadHistory() }) { Text("Geçmiş") }
        }

        // Connection status
        ConnectionStatus(
            label = connectionLabel(state.connectionState),
            connected = state.connectionState == GatewayConnectionState.CONNECTED,
        )

        // Error message
        state.error?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        }

        // Loading history indicator
        if (state.isLoadingHistory) {
            Text(
                text = "Geçmiş yükleniyor...",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
        }

        // Message list or empty state
        if (state.messages.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Henüz mesaj yok",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "Gateway'e bağlandıktan sonra sohbet başlayacak.",
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                reverseLayout = true, // Show newest at bottom
            ) {
                items(state.messages.reversed(), key = ChatMessage::id) { message ->
                    MessageBubble(message)
                }
            }
        }

        // Input area
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Mesaj") },
                placeholder = { Text("Mesaj yazın...") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (draft.isNotBlank()) {
                        viewModel.sendMessage(draft)
                        draft = ""
                    }
                }),
                enabled = state.connectionState == GatewayConnectionState.CONNECTED && !state.isSending,
                singleLine = false,
                maxLines = 5,
                textStyle = MaterialTheme.typography.bodyMedium,
            )

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { viewModel.stopCurrentTask() },
                    enabled = state.connectionState == GatewayConnectionState.CONNECTED && state.currentTaskId != null,
                    modifier = Modifier.weight(1f),
                ) { Text("Görevi Durdur") }

                Button(
                    onClick = {
                        if (draft.isNotBlank()) {
                            viewModel.sendMessage(draft)
                            draft = ""
                        }
                    },
                    enabled = state.connectionState == GatewayConnectionState.CONNECTED && draft.isNotBlank() && !state.isSending,
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.isSending) {
                        Text("Gönderiliyor...")
                    } else {
                        Text("Gönder")
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == ChatRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.86f).padding(vertical = 4.dp),
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = when (message.role) {
                        ChatRole.USER -> "Siz"
                        ChatRole.ASSISTANT -> "ZeroClaw"
                        ChatRole.SYSTEM -> "Sistem"
                    },
                    style = MaterialTheme.typography.labelSmall,
                )
                Text(text = message.content, modifier = Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun connectionLabel(state: GatewayConnectionState): String = when (state) {
    GatewayConnectionState.UNKNOWN -> "Durum bilinmiyor"
    GatewayConnectionState.DISCONNECTED -> "Bağlantı yok"
    GatewayConnectionState.CONNECTING -> "Bağlanıyor..."
    GatewayConnectionState.CONNECTED -> "Bağlı"
    GatewayConnectionState.FAILED -> "Bağlantı hatası"
}