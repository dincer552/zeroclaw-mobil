package com.dincer552.zeroclawmobile.feature.server

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dincer552.zeroclawmobile.core.common.SshConnectionInputValidator
import com.dincer552.zeroclawmobile.core.model.ConnectionType
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import com.dincer552.zeroclawmobile.core.model.isSupported
import com.dincer552.zeroclawmobile.core.model.label
import com.dincer552.zeroclawmobile.core.ssh.PrivateKeyParser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditServerScreen(
    profile: ServerProfile?,
    viewModel: ServerViewModel,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val isEditing = profile != null

    var name by remember(profile?.id) { mutableStateOf(profile?.name ?: "") }
    var host by remember(profile?.id) { mutableStateOf(profile?.host ?: "") }
    var portText by remember(profile?.id) { mutableStateOf(profile?.port?.toString() ?: "22") }
    var username by remember(profile?.id) { mutableStateOf(profile?.username ?: "") }
    var description by remember(profile?.id) { mutableStateOf(profile?.description ?: "") }
    var connectionType by remember(profile?.id) { mutableStateOf(profile?.connectionType ?: ConnectionType.DIRECT) }
    var authType by remember(profile?.id) { mutableStateOf(profile?.authenticationType ?: SshAuthenticationType.PASSWORD) }
    var password by remember { mutableStateOf("") }
    var privateKeyBytes by remember { mutableStateOf<ByteArray?>(null) }
    var privateKeyFileName by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun validateKey(bytes: ByteArray?): Boolean {
        if (bytes == null) return true
        return try {
            PrivateKeyParser.parse(bytes, passphrase.ifBlank { null })
            keyError = null
            true
        } catch (e: Exception) {
            keyError = "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin."
            false
        }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null) {
                keyError = "Anahtar dosyası okunamadı."
                return@rememberLauncherForActivityResult
            }
            privateKeyBytes = bytes
            val displayName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }.getOrNull()
            privateKeyFileName = displayName ?: uri.lastPathSegment ?: "özel-anahtar"
            validateKey(bytes)
        } catch (e: Exception) {
            keyError = "Anahtar dosyası okunamadı: ${e.message}"
            privateKeyBytes = null
            privateKeyFileName = ""
        }
    }

    val errors = SshConnectionInputValidator.validate(host, portText, username)
    val port = portText.toIntOrNull()
    val authValid = when (authType) {
        SshAuthenticationType.PASSWORD -> password.isNotBlank() || (isEditing && profile.passwordSecretId != null)
        SshAuthenticationType.PRIVATE_KEY -> privateKeyBytes != null || (isEditing && profile.privateKeySecretId != null)
    }
    val formValid = name.isNotBlank() && errors.isValid && authValid && keyError == null

    state.pendingHostKey?.let { hostKey ->
        HostKeyConfirmationDialog(
            hostKey = hostKey,
            onConfirm = { viewModel.confirmHostKey() },
            onReject = { viewModel.rejectHostKey() },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEditing) "Sunucu Düzenle" else "Yeni Sunucu") },
                navigationIcon = { TextButton(onClick = onDone) { Text("‹ Geri") } },
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Profil adı") }, singleLine = true,
                isError = name.isBlank(),
                supportingText = { if (name.isBlank()) Text("Profil adı zorunludur", color = MaterialTheme.colorScheme.error) },
            )
            OutlinedTextField(
                value = host, onValueChange = { host = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Host / IP / domain") }, singleLine = true,
                isError = errors.host != null,
                supportingText = { errors.host?.let { Text(it, color = MaterialTheme.colorScheme.error) } },
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = portText, onValueChange = { portText = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("SSH portu") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = errors.port != null,
                    supportingText = { errors.port?.let { Text(it, color = MaterialTheme.colorScheme.error) } },
                )
                OutlinedTextField(
                    value = username, onValueChange = { username = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Kullanıcı adı") }, singleLine = true,
                    isError = errors.username != null,
                    supportingText = { errors.username?.let { Text(it, color = MaterialTheme.colorScheme.error) } },
                )
            }
            OutlinedTextField(
                value = description, onValueChange = { description = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Açıklama (isteğe bağlı)") }, singleLine = true,
            )

            Text("Bağlantı türü", style = MaterialTheme.typography.titleSmall)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ConnectionType.DIRECT, ConnectionType.LOCAL_NETWORK, ConnectionType.VPN).forEach { type ->
                    FilterChip(
                        selected = connectionType == type,
                        onClick = { connectionType = type },
                        enabled = type.isSupported(),
                        label = { Text(type.label()) },
                    )
                }
            }
            Text(
                "Tailscale / VPN: cihazınızda VPN bağlantısı kuruluysa bu seçenekle aynı sunucuya SSH üzerinden ulaşılır.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ConnectionType.CLOUDFLARE_ACCESS, ConnectionType.GATEWAY_ONLY).forEach { type ->
                    FilterChip(
                        selected = connectionType == type,
                        onClick = { },
                        enabled = false,
                        label = { Text(type.label()) },
                    )
                }
            }
            Text(
                "Cloudflare Access ve Gateway-only: Yakında / bu sürümde desteklenmiyor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text("Kimlik doğrulama", style = MaterialTheme.typography.titleSmall)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = authType == SshAuthenticationType.PASSWORD,
                    onClick = { authType = SshAuthenticationType.PASSWORD },
                    label = { Text("Parola") },
                )
                FilterChip(
                    selected = authType == SshAuthenticationType.PRIVATE_KEY,
                    onClick = { authType = SshAuthenticationType.PRIVATE_KEY },
                    label = { Text("Private Key") },
                )
            }

            if (authType == SshAuthenticationType.PASSWORD) {
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Parola") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = !authValid,
                    supportingText = {
                        when {
                            !authValid -> Text("Parola zorunludur", color = MaterialTheme.colorScheme.error)
                            isEditing -> Text("Boş bırakırsanız kayıtlı parola korunur", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else -> null
                        }
                    },
                )
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = privateKeyFileName,
                        onValueChange = { },
                        modifier = Modifier.weight(1f),
                        label = { Text("Özel anahtar dosyası") },
                        placeholder = { Text("PEM / OpenSSH özel anahtarı seçin") },
                        singleLine = true,
                        isError = keyError != null || !authValid,
                    )
                    OutlinedButton(onClick = { pickFile.launch(arrayOf("*/*")) }) { Text("Gözat") }
                    if (privateKeyBytes != null) {
                        OutlinedButton(onClick = { privateKeyBytes = null; privateKeyFileName = ""; keyError = null }) { Text("Temizle") }
                    }
                }
                keyError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (isEditing && privateKeyBytes == null) {
                    Text("Boş bırakırsanız kayıtlı özel anahtar korunur.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = passphrase, onValueChange = { passphrase = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Anahtar şifresi (isteğe bağlı)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }

            OutlinedButton(
                onClick = {
                    if (authType == SshAuthenticationType.PRIVATE_KEY && privateKeyBytes != null && !validateKey(privateKeyBytes)) return@OutlinedButton
                    val testPassword = when {
                        authType != SshAuthenticationType.PASSWORD -> null
                        password.isNotBlank() -> password
                        isEditing && profile.passwordSecretId != null -> password // VM testConnectionForProfile yolu yerine taslak testi: boş parola kaydedilmiş parolayla test edilemez
                        else -> password
                    }
                    viewModel.testConnectionDraft(
                        host = host,
                        port = port ?: 22,
                        username = username,
                        authType = authType,
                        password = testPassword,
                        privateKey = privateKeyBytes,
                        passphrase = passphrase.ifBlank { null },
                    )
                },
                enabled = host.isNotBlank() && port != null && username.isNotBlank() && !saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Bağlantıyı Test Et") }

            val report = state.testReport
            if (!report.isNullOrEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Test Sonuçları", style = MaterialTheme.typography.titleMedium)
                        report.forEach { step ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    if (step.ok) "✓" else "✗",
                                    color = if (step.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold,
                                )
                                Column {
                                    Text(step.label, style = MaterialTheme.typography.bodyMedium)
                                    if (step.detail.isNotBlank()) {
                                        Text(step.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            state.errorMessage?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = {
                    if (!formValid || saving) return@Button
                    if (authType == SshAuthenticationType.PRIVATE_KEY && privateKeyBytes != null && !validateKey(privateKeyBytes)) return@Button
                    saving = true
                    val p = port ?: 22
                    if (!isEditing) {
                        viewModel.addProfile(
                            name = name.trim(),
                            host = host.trim(),
                            port = p,
                            username = username.trim(),
                            authType = authType,
                            password = password.ifBlank { null },
                            privateKey = privateKeyBytes,
                            passphrase = passphrase.ifBlank { null },
                            description = description.ifBlank { null },
                            connectionType = connectionType,
                        )
                    } else {
                        viewModel.editProfile(
                            profileId = profile.id,
                            name = name.trim(),
                            host = host.trim(),
                            port = p,
                            username = username.trim(),
                            authType = authType,
                            password = password.ifBlank { null },
                            privateKey = privateKeyBytes,
                            passphrase = passphrase.ifBlank { null },
                            description = description.ifBlank { null },
                            connectionType = connectionType,
                        )
                    }
                    saving = false
                    onDone()
                },
                enabled = formValid && !saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (isEditing) "Güncelle" else "Kaydet") }
        }
    }
}
