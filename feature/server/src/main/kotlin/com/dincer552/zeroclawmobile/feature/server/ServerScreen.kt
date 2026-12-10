package com.dincer552.zeroclawmobile.feature.server

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dincer552.zeroclawmobile.core.model.ConnectionState
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.model.label
import com.dincer552.zeroclawmobile.core.ssh.SshHostKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ServerScreen(
    modifier: Modifier = Modifier,
    viewModel: ServerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var showAddEdit by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ServerProfile?>(null) }
    var profileToDelete by remember { mutableStateOf<ServerProfile?>(null) }
    var pendingPairingToken by remember { mutableStateOf("") }
    var serviceConfirm by remember { mutableStateOf<Pair<String, String>?>(null) } // profileId to "stop"/"restart"
    var logsForProfileId by remember { mutableStateOf<String?>(null) }
    var showTestReport by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.load() }

    if (showAddEdit) {
        BackHandler { showAddEdit = false; editingProfile = null }
        AddEditServerScreen(
            profile = editingProfile,
            viewModel = viewModel,
            onDone = { showAddEdit = false; editingProfile = null },
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.errorMessage?.let { msg ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { viewModel.clearError() }) { Text("Kapat") }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sunucular", style = MaterialTheme.typography.titleLarge)
                Button(
                    onClick = {
                        editingProfile = null
                        showAddEdit = true
                    },
                ) { Text("Sunucu Ekle") }
            }

            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            if (state.profiles.isEmpty() && !state.isLoading) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Henüz sunucu eklenmedi", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Kendi VM/VPS sunucunuzu ekleyin. Uygulama SSH üzerinden bağlanır, ZeroClaw kurulumunu ve Gateway bağlantısını yönetir.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = { editingProfile = null; showAddEdit = true }) { Text("Sunucu Ekle") }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.profiles, key = { it.id }) { profile ->
                        val runtime = state.runtime[profile.id] ?: ServerViewModel.ServerRuntimeInfo()
                        ServerProfileCard(
                            profile = profile,
                            runtime = runtime,
                            isSelected = state.selectedProfileId == profile.id,
                            onSelect = { viewModel.selectProfile(profile.id) },
                            onConnect = { viewModel.connect(profile.id) },
                            onDisconnect = { viewModel.disconnect(profile.id) },
                            onRefresh = { viewModel.refresh(profile.id) },
                            onEdit = { editingProfile = profile; showAddEdit = true },
                            onDelete = { profileToDelete = profile },
                            onSetDefault = { viewModel.setDefault(profile.id) },
                            onTest = { viewModel.selectProfile(profile.id); showTestReport = true; viewModel.testConnectionForProfile(profile.id) },
                            onStartService = { viewModel.startService(profile.id) },
                            onStopServiceConfirm = { serviceConfirm = profile.id to "stop" },
                            onRestartServiceConfirm = { serviceConfirm = profile.id to "restart" },
                            onViewLogs = { viewModel.selectProfile(profile.id); logsForProfileId = profile.id; viewModel.loadLogs(profile.id) },
                        )
                    }
                }
            }
        }
    }

    state.pendingHostKey?.let { hostKey ->
        HostKeyConfirmationDialog(
            hostKey = hostKey,
            onConfirm = { viewModel.confirmHostKey() },
            onReject = { viewModel.rejectHostKey() },
        )
    }

    if (state.pendingPairingProfileId != null) {
        AlertDialog(
            onDismissRequest = { pendingPairingToken = "" },
            title = { Text("Gateway Eşleştirme") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ZeroClaw Gateway ile eşleştirmek için pairing token girin. En fazla bir kez sorulur, güvenli depolamaya kaydedilir.")
                    OutlinedTextField(
                        value = pendingPairingToken,
                        onValueChange = { pendingPairingToken = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Pairing token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pendingPairingToken.isNotBlank(),
                    onClick = {
                        state.pendingPairingProfileId?.let { viewModel.savePairingToken(it, pendingPairingToken) }
                        pendingPairingToken = ""
                    },
                ) { Text("Kaydet ve Bağlan") }
            },
            dismissButton = { TextButton(onClick = { pendingPairingToken = "" }) { Text("İptal") } },
        )
    }

    profileToDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { profileToDelete = null },
            title = { Text("Sunucuyu Sil") },
            text = { Text("\"${profile.name}\" profili ve kayıtlı kimlik bilgileri silinecek. Bu işlem geri alınamaz.") },
            confirmButton = {
                Button(onClick = { viewModel.deleteProfile(profile.id); profileToDelete = null }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { profileToDelete = null }) { Text("İptal") } },
        )
    }

    serviceConfirm?.let { (profileId, action) ->
        val verb = if (action == "stop") "durdurulacak" else "yeniden başlatılacak"
        AlertDialog(
            onDismissRequest = { serviceConfirm = null },
            title = { Text("Servis İşlemi") },
            text = { Text("ZeroClaw servisi $verb. Emin misiniz?") },
            confirmButton = {
                Button(onClick = {
                    if (action == "stop") viewModel.stopService(profileId) else viewModel.restartService(profileId)
                    serviceConfirm = null
                }) { Text(if (action == "stop") "Durdur" else "Yeniden Başlat") }
            },
            dismissButton = { TextButton(onClick = { serviceConfirm = null }) { Text("İptal") } },
        )
    }

    logsForProfileId?.let { pid ->
        val logs = state.runtime[pid]?.lastLogs.orEmpty()
        AlertDialog(
            onDismissRequest = { logsForProfileId = null },
            title = { Text("Servis Logları") },
            text = {
                Text(
                    logs.ifBlank { "Loglar yükleniyor..." },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = { TextButton(onClick = { logsForProfileId = null }) { Text("Kapat") } },
        )
    }

    if (showTestReport) {
        AlertDialog(
            onDismissRequest = { showTestReport = false },
            title = { Text("Bağlantı Testi") },
            text = {
                val report = state.testReport
                if (report.isNullOrEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        Text("Test çalışıyor...")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.forEach { step ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (step.ok) "✓" else "✗", color = if (step.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                Column {
                                    Text(step.label, style = MaterialTheme.typography.bodyMedium)
                                    if (step.detail.isNotBlank()) Text(step.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTestReport = false }) { Text("Kapat") } },
        )
    }
}

@Composable
private fun ServerProfileCard(
    profile: ServerProfile,
    runtime: ServerViewModel.ServerRuntimeInfo,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSetDefault: () -> Unit,
    onTest: () -> Unit,
    onStartService: () -> Unit,
    onStopServiceConfirm: () -> Unit,
    onRestartServiceConfirm: () -> Unit,
    onViewLogs: () -> Unit,
) {
    val connState = runtime.connectionState
    val (statusLabel, statusColor) = when (connState) {
        ConnectionState.Disconnected -> "Bağlı değil" to MaterialTheme.colorScheme.onSurfaceVariant
        ConnectionState.Connecting -> "Bağlanıyor..." to MaterialTheme.colorScheme.tertiary
        is ConnectionState.AwaitingHostKeyConfirmation -> "Host key onayı bekleniyor" to MaterialTheme.colorScheme.tertiary
        ConnectionState.Connected -> "Bağlı" to MaterialTheme.colorScheme.primary
        is ConnectionState.Failed -> "Hata: ${connState.reason}" to MaterialTheme.colorScheme.error
    }
    val connected = connState == ConnectionState.Connected

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = if (isSelected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface),
        onClick = onSelect,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(profile.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (profile.isDefault) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                            Text("Varsayılan", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.size(10.dp).background(statusColor, RoundedCornerShape(5.dp)))
                    Text(statusLabel, style = MaterialTheme.typography.labelMedium, color = statusColor)
                }
            }

            Text("${profile.username}@${profile.host}:${profile.port}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(profile.connectionType.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            profile.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("ZeroClaw sürümü: ${runtime.zeroClawVersion ?: "—"}", style = MaterialTheme.typography.bodySmall)
                Text("Gateway: ${gatewayLabel(runtime.gatewayState)}", style = MaterialTheme.typography.bodySmall)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("CPU: ${runtime.cpu ?: "—"}", style = MaterialTheme.typography.bodySmall)
                Text("RAM: ${runtime.ram ?: "—"}", style = MaterialTheme.typography.bodySmall)
                Text("Disk: ${runtime.disk ?: "—"}", style = MaterialTheme.typography.bodySmall)
            }
            profile.lastConnectedAt?.let { ts ->
                Text("Son bağlantı: ${formatDate(ts)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (runtime.busy) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                    Text("İşlem sürüyor...", style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onConnect, enabled = !connected && !runtime.busy, modifier = Modifier.weight(1f)) { Text("Bağlan") }
                OutlinedButton(onClick = onDisconnect, enabled = connected, modifier = Modifier.weight(1f)) { Text("Bağlantıyı Kes") }
                OutlinedButton(onClick = onRefresh, enabled = connected && !runtime.busy, modifier = Modifier.weight(1f)) { Text("Yenile") }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Düzenle") }
                OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) { Text("Sil") }
                OutlinedButton(onClick = onSetDefault, enabled = !profile.isDefault, modifier = Modifier.weight(1f)) { Text("Varsayılan yap") }
            }
            TextButton(onClick = onTest) { Text("Bağlantıyı Test Et") }

            if (isSelected && connected) {
                Text("Servis Kontrolü", style = MaterialTheme.typography.titleSmall)
                Text("Servis: ${runtime.serviceName ?: "Bilinmiyor"} (${runtime.serviceStatus})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onStartService, enabled = runtime.serviceStatus != "active" && !runtime.busy, modifier = Modifier.weight(1f)) { Text("Başlat") }
                    OutlinedButton(onClick = onStopServiceConfirm, enabled = runtime.serviceStatus == "active" && !runtime.busy, modifier = Modifier.weight(1f)) { Text("Durdur") }
                    OutlinedButton(onClick = onRestartServiceConfirm, enabled = runtime.serviceStatus == "active" && !runtime.busy, modifier = Modifier.weight(1f)) { Text("Yeniden Başlat") }
                    OutlinedButton(onClick = onViewLogs, modifier = Modifier.weight(1f)) { Text("Loglar") }
                }
            }
        }
    }
}

@Composable
fun HostKeyConfirmationDialog(hostKey: SshHostKey, onConfirm: () -> Unit, onReject: () -> Unit) {
    AlertDialog(
        onDismissRequest = onReject,
        title = { Text("Host Key Doğrulaması") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sunucu parmak izi (SHA-256):", style = MaterialTheme.typography.bodyMedium)
                Text(hostKey.fingerprintDisplay(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Text("Algoritma: ${hostKey.algorithm}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Bağlanmak istediğiniz sunucunun parmak iziyle eşleştiğinden emin olun. Eşleşmiyorsa bu bir MITM (ortadaki adam) saldırısı olabilir; Reddet'e dokunun.")
            }
        },
        confirmButton = { Button(onClick = onConfirm) { Text("Onayla") } },
        dismissButton = { OutlinedButton(onClick = onReject) { Text("Reddet") } },
    )
}

private fun gatewayLabel(state: GatewayConnectionState): String = when (state) {
    GatewayConnectionState.CONNECTED -> "Bağlı"
    GatewayConnectionState.CONNECTING -> "Bağlanıyor"
    GatewayConnectionState.DISCONNECTED -> "Bağlı değil"
    GatewayConnectionState.FAILED -> "Hata"
    GatewayConnectionState.UNKNOWN -> "Bilinmiyor"
}

private fun formatDate(timestampMs: Long): String =
    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(timestampMs))
