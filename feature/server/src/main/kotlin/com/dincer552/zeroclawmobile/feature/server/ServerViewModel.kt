package com.dincer552.zeroclawmobile.feature.server

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.TurkishErrorMapper
import com.dincer552.zeroclawmobile.core.gateway.GatewayClient
import com.dincer552.zeroclawmobile.core.model.ChatMessage
import com.dincer552.zeroclawmobile.core.model.ConnectionState
import com.dincer552.zeroclawmobile.core.model.ConnectionType
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.security.SecretStore
import com.dincer552.zeroclawmobile.core.ssh.PortForward
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import com.dincer552.zeroclawmobile.core.ssh.SshConnectionInfo
import com.dincer552.zeroclawmobile.core.ssh.SshCredentials
import com.dincer552.zeroclawmobile.core.ssh.SshHostKey
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ServerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: ServerProfileRepository by lazy {
        ServerProfileRepository(application, SshAppContainer.secretStore)
    }
    private val sshClient: SshClient get() = SshAppContainer.sshClient
    private val secretStore: SecretStore get() = SshAppContainer.secretStore

    data class ServerRuntimeInfo(
        val connectionState: ConnectionState = ConnectionState.Disconnected,
        val zeroClawVersion: String? = null,
        val serviceName: String? = null,
        val serviceStatus: String = "unknown",
        val gatewayState: GatewayConnectionState = GatewayConnectionState.DISCONNECTED,
        val cpu: String? = null,
        val ram: String? = null,
        val disk: String? = null,
        val lastLogs: String = "",
        val busy: Boolean = false,
    )

    data class TestStep(val label: String, val ok: Boolean, val detail: String)

    data class UiState(
        val profiles: List<ServerProfile> = emptyList(),
        val selectedProfileId: String? = null,
        val runtime: Map<String, ServerRuntimeInfo> = emptyMap(),
        val pendingHostKey: SshHostKey? = null,
        val pendingProfileId: String? = null,
        val pendingPairingProfileId: String? = null,
        val testReport: List<TestStep>? = null,
        val errorMessage: String? = null,
        val isLoading: Boolean = false,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    val gatewayClient: GatewayClient? get() = GatewayHolder.client
    val gatewayState: StateFlow<GatewayConnectionState>? get() = GatewayHolder.client?.connectionState
    val chatMessages: StateFlow<MutableList<ChatMessage>>? get() = GatewayHolder.client?.messages

    private data class ActiveSession(val portForward: PortForward, val gatewayClient: GatewayClient)

    private val activeSessions = mutableMapOf<String, ActiveSession>()
    private var hostKeyDeferred: CompletableDeferred<Boolean>? = null
    private val connectMutex = Mutex()
    private val isConnecting = AtomicBoolean(false)

    init { load() }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            repository.ensureLoaded()
            _uiState.update {
                it.copy(
                    profiles = repository.profiles.value,
                    selectedProfileId = it.selectedProfileId ?: repository.defaultProfile()?.id,
                    isLoading = false,
                )
            }
        }
    }

    fun selectProfile(profileId: String) {
        _uiState.update { it.copy(selectedProfileId = profileId) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun addProfile(
        name: String,
        host: String,
        port: Int,
        username: String,
        authType: SshAuthenticationType,
        password: String?,
        privateKey: ByteArray?,
        passphrase: String?,
        description: String?,
        connectionType: ConnectionType,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            val id = UUID.randomUUID().toString()
            val passwordSecretId = if (authType == SshAuthenticationType.PASSWORD && !password.isNullOrEmpty()) {
                val sid = "password_$id"
                putSecret(sid, password.toByteArray(Charsets.UTF_8), "Parola kaydedilemedi")
                sid
            } else null
            val privateKeySecretId = if (authType == SshAuthenticationType.PRIVATE_KEY && privateKey != null) {
                val sid = "privatekey_$id"
                putSecret(sid, privateKey, "Özel anahtar kaydedilemedi")
                sid
            } else null
            val passphraseSecretId = if (!passphrase.isNullOrBlank()) {
                val sid = "passphrase_$id"
                putSecret(sid, passphrase.toByteArray(Charsets.UTF_8), "Anahtar şifresi kaydedilemedi")
                sid
            } else null
            val profile = ServerProfile(
                id = id, name = name, host = host, port = port, username = username,
                authenticationType = authType,
                passwordSecretId = passwordSecretId,
                privateKeySecretId = privateKeySecretId,
                passphraseSecretId = passphraseSecretId,
                hostKeyFingerprint = null,
                description = description?.takeIf { it.isNotBlank() },
                connectionType = connectionType,
                isDefault = repository.profiles.value.isEmpty(),
                lastConnectedAt = null,
            )
            when (val r = repository.save(profile)) {
                is AppResult.Failure -> _uiState.update { it.copy(errorMessage = TurkishErrorMapper.mapAppError(r.error)) }
                else -> Unit
            }
            _uiState.update { it.copy(profiles = repository.profiles.value, selectedProfileId = id) }
        }
    }

    fun editProfile(
        profileId: String,
        name: String? = null,
        host: String? = null,
        port: Int? = null,
        username: String? = null,
        authType: SshAuthenticationType? = null,
        password: String? = null,
        privateKey: ByteArray? = null,
        passphrase: String? = null,
        description: String? = null,
        connectionType: ConnectionType? = null,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null) }
            repository.ensureLoaded()
            val existing = repository.profiles.value.firstOrNull { it.id == profileId } ?: return@launch
            val passwordSecretId = if (!password.isNullOrBlank()) {
                val sid = existing.passwordSecretId ?: "password_$profileId"
                putSecret(sid, password.toByteArray(Charsets.UTF_8), "Parola güncellenemedi")
                sid
            } else existing.passwordSecretId
            val privateKeySecretId = if (privateKey != null) {
                val sid = existing.privateKeySecretId ?: "privatekey_$profileId"
                putSecret(sid, privateKey, "Özel anahtar güncellenemedi")
                sid
            } else existing.privateKeySecretId
            val passphraseSecretId = if (!passphrase.isNullOrBlank()) {
                val sid = existing.passphraseSecretId ?: "passphrase_$profileId"
                putSecret(sid, passphrase.toByteArray(Charsets.UTF_8), "Anahtar şifresi güncellenemedi")
                sid
            } else existing.passphraseSecretId
            val updated = existing.copy(
                name = name?.takeIf { it.isNotBlank() } ?: existing.name,
                host = host?.takeIf { it.isNotBlank() } ?: existing.host,
                port = port ?: existing.port,
                username = username?.takeIf { it.isNotBlank() } ?: existing.username,
                authenticationType = authType ?: existing.authenticationType,
                passwordSecretId = passwordSecretId,
                privateKeySecretId = privateKeySecretId,
                passphraseSecretId = passphraseSecretId,
                description = description ?: existing.description,
                connectionType = connectionType ?: existing.connectionType,
            )
            when (val r = repository.save(updated)) {
                is AppResult.Failure -> _uiState.update { it.copy(errorMessage = TurkishErrorMapper.mapAppError(r.error)) }
                else -> Unit
            }
            _uiState.update { it.copy(profiles = repository.profiles.value) }
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            if (activeSessions.containsKey(profileId)) teardown(profileId)
            when (val r = repository.delete(profileId)) {
                is AppResult.Failure -> _uiState.update { it.copy(errorMessage = TurkishErrorMapper.mapAppError(r.error)) }
                else -> Unit
            }
            _uiState.update {
                it.copy(
                    profiles = repository.profiles.value,
                    runtime = it.runtime - profileId,
                    selectedProfileId = if (it.selectedProfileId == profileId) repository.defaultProfile()?.id else it.selectedProfileId,
                )
            }
        }
    }

    fun setDefault(profileId: String) {
        viewModelScope.launch {
            when (val r = repository.setDefault(profileId)) {
                is AppResult.Failure -> _uiState.update { it.copy(errorMessage = TurkishErrorMapper.mapAppError(r.error)) }
                else -> Unit
            }
            _uiState.update { it.copy(profiles = repository.profiles.value) }
        }
    }

    fun confirmHostKey() { hostKeyDeferred?.complete(true) }
    fun rejectHostKey() { hostKeyDeferred?.complete(false) }

    fun connect(profileId: String) {
        if (!isConnecting.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.Default) {
            try {
                connectMutex.withLock { connectInternal(profileId) }
            } finally {
                isConnecting.set(false)
            }
        }
    }

    private suspend fun connectInternal(profileId: String) {
        _uiState.update { it.copy(selectedProfileId = profileId, errorMessage = null) }
        repository.ensureLoaded()
        val profile = repository.profiles.value.firstOrNull { it.id == profileId }
        if (profile == null) {
            _uiState.update { it.copy(errorMessage = "Profil bulunamadı") }
            return
        }
        setRuntime(profileId, ServerRuntimeInfo(connectionState = ConnectionState.Connecting, busy = true))
        val credentials = when (val r = loadCredentials(profile)) {
            is AppResult.Success -> r.value
            is AppResult.Failure -> {
                val msg = TurkishErrorMapper.mapAppError(r.error)
                failProfile(profileId, msg)
                return
            }
            else -> { failProfile(profileId, "Beklenmeyen bir hata oluştu."); return }
        }
        var observedFingerprint: String? = null
        val info = SshConnectionInfo(profile.host, profile.port, profile.username, credentials)
        when (val r = sshClient.connect(info, { hostKey ->
            observedFingerprint = hostKey.fingerprintSha256
            askHostKeyConfirmation(hostKey, profileId)
        })) {
            is AppResult.Success -> Unit
            is AppResult.Failure -> {
                val msg = TurkishErrorMapper.mapAppError(r.error)
                failProfile(profileId, msg)
                return
            }
            else -> { failProfile(profileId, "Beklenmeyen bir hata oluştu."); return }
        }
        val fingerprint = observedFingerprint ?: profile.hostKeyFingerprint
        if (fingerprint != null) repository.updateHostKeyFingerprint(profileId, fingerprint)
        repository.updateLastConnected(profileId, System.currentTimeMillis())
        _uiState.update { it.copy(profiles = repository.profiles.value) }
        val diagnostics = runDiagnostics(profileId)
        setRuntime(profileId, diagnostics.copy(connectionState = ConnectionState.Connected, busy = false))
        startTunnelAndGateway(profileId, profile)
    }

    private suspend fun askHostKeyConfirmation(hostKey: SshHostKey, profileId: String?): Boolean {
        _uiState.update { it.copy(pendingHostKey = hostKey, pendingProfileId = profileId, runtime = it.runtime + profileIdLabel(profileId) { r -> r.copy(connectionState = ConnectionState.AwaitingHostKeyConfirmation(com.dincer552.zeroclawmobile.core.model.HostFingerprint(hostKey.algorithm, hostKey.fingerprintSha256))) }) }
        val deferred = CompletableDeferred<Boolean>()
        hostKeyDeferred = deferred
        val approved = deferred.await()
        hostKeyDeferred = null
        _uiState.update { it.copy(pendingHostKey = null, pendingProfileId = null) }
        return approved
    }

    private fun profileIdLabel(profileId: String?, transform: (ServerRuntimeInfo) -> ServerRuntimeInfo): Map<String, ServerRuntimeInfo> {
        if (profileId == null) return emptyMap()
        val current = _uiState.value.runtime[profileId] ?: ServerRuntimeInfo()
        return mapOf(profileId to transform(current))
    }

    private suspend fun startTunnelAndGateway(profileId: String, profile: ServerProfile) {
        val forward = when (val r = sshClient.createPortForward("127.0.0.1", 42617, "127.0.0.1")) {
            is AppResult.Success -> r.value
            is AppResult.Failure -> {
                _uiState.update { it.copy(errorMessage = "Gateway tüneli oluşturulamadı: ${TurkishErrorMapper.mapAppError(r.error)}") }
                return
            }
            else -> return
        }
        val gateway = GatewayClient(sshClient, profile, forward.localPort)
        activeSessions[profileId] = ActiveSession(forward, gateway)
        GatewayHolder.client = gateway
        viewModelScope.launch {
            gateway.connectionState.collect { gw ->
                _uiState.update { s ->
                    val cur = s.runtime[profileId] ?: ServerRuntimeInfo()
                    s.copy(runtime = s.runtime + (profileId to cur.copy(gatewayState = gw)))
                }
            }
        }
        when (val tokenResult = repository.loadPairingToken(profileId)) {
            is AppResult.Success -> {
                val token = tokenResult.value
                if (!token.isNullOrBlank()) {
                    gateway.pair(token)
                } else {
                    _uiState.update { it.copy(pendingPairingProfileId = profileId) }
                }
            }
            is AppResult.Failure -> _uiState.update { it.copy(errorMessage = TurkishErrorMapper.mapAppError(tokenResult.error), pendingPairingProfileId = profileId) }
            else -> _uiState.update { it.copy(pendingPairingProfileId = profileId) }
        }
    }

    fun disconnect(profileId: String) {
        viewModelScope.launch { teardown(profileId) }
    }

    private suspend fun teardown(profileId: String) {
        val session = activeSessions.remove(profileId)
        session?.gatewayClient?.disconnect()
        session?.portForward?.close()
        if (GatewayHolder.client === session?.gatewayClient) GatewayHolder.client = null
        sshClient.disconnect()
        _uiState.update { s ->
            val cur = s.runtime[profileId] ?: ServerRuntimeInfo()
            s.copy(
                runtime = s.runtime + (profileId to cur.copy(connectionState = ConnectionState.Disconnected, gatewayState = GatewayConnectionState.DISCONNECTED, busy = false)),
                pendingPairingProfileId = if (s.pendingPairingProfileId == profileId) null else s.pendingPairingProfileId,
            )
        }
    }

    fun reconnect(profileId: String) {
        viewModelScope.launch(Dispatchers.Default) {
            setBusy(profileId, true)
            when (val r = sshClient.reconnect()) {
                is AppResult.Success -> {
                    repository.ensureLoaded()
                    val profile = repository.profiles.value.firstOrNull { it.id == profileId }
                    if (profile != null) {
                        activeSessions.remove(profileId)?.let { old ->
                            old.gatewayClient.disconnect(); old.portForward.close()
                        }
                        startTunnelAndGateway(profileId, profile)
                    }
                    val diagnostics = runDiagnostics(profileId)
                    setRuntime(profileId, diagnostics.copy(connectionState = ConnectionState.Connected, busy = false))
                }
                is AppResult.Failure -> {
                    val msg = "Yeniden bağlanma başarısız: ${TurkishErrorMapper.mapAppError(r.error)}"
                    failProfile(profileId, msg)
                    _uiState.update { it.copy(errorMessage = msg) }
                }
                else -> setBusy(profileId, false)
            }
        }
    }

    fun refresh(profileId: String) {
        viewModelScope.launch(Dispatchers.Default) {
            if (!sshClient.isConnected) {
                _uiState.update { it.copy(errorMessage = "Önce sunucuya bağlanın") }
                return@launch
            }
            setRuntime(profileId, runDiagnostics(profileId).copy(busy = false))
        }
    }

    fun startService(profileId: String, confirmed: Boolean = true) = serviceAction(profileId, "start", confirmed)
    fun stopService(profileId: String, confirmed: Boolean = true) = serviceAction(profileId, "stop", confirmed)
    fun restartService(profileId: String, confirmed: Boolean = true) = serviceAction(profileId, "restart", confirmed)

    private fun serviceAction(profileId: String, action: String, confirmed: Boolean) {
        if (!confirmed) return
        viewModelScope.launch(Dispatchers.Default) {
            val unit = discoverServiceName()
            if (unit == null || !unit.matches(Regex("^[A-Za-z0-9_.@-]+$"))) {
                _uiState.update { it.copy(errorMessage = "Servis adı bulunamadı veya geçersiz") }
                return@launch
            }
            setRuntime(profileId, (_uiState.value.runtime[profileId] ?: ServerRuntimeInfo()).copy(serviceName = unit, busy = true))
            val cmd = "systemctl $action $unit"
            var result = sshClient.executeCommand(cmd)
            if (result is AppResult.Failure) result = sshClient.executeCommand("sudo -n $cmd")
            when (result) {
                is AppResult.Success -> {
                    setRuntime(profileId, runDiagnostics(profileId).copy(busy = false))
                }
                is AppResult.Failure -> {
                    val verb = when (action) { "start" -> "başlatılamadı"; "stop" -> "durdurulamadı"; else -> "yeniden başlatılamadı" }
                    _uiState.update { it.copy(errorMessage = "Servis $verb: ${TurkishErrorMapper.mapAppError(result.error)}") }
                    setBusy(profileId, false)
                }
                else -> setBusy(profileId, false)
            }
        }
    }

    fun loadLogs(profileId: String) {
        viewModelScope.launch(Dispatchers.Default) {
            val logs = fetchLogs(profileId)
            _uiState.update { s ->
                val cur = s.runtime[profileId] ?: ServerRuntimeInfo()
                s.copy(runtime = s.runtime + (profileId to cur.copy(lastLogs = logs)))
            }
        }
    }

    suspend fun fetchLogs(profileId: String): String = withContext(Dispatchers.Default) {
        val unit = _uiState.value.runtime[profileId]?.serviceName ?: discoverServiceName()
        if (unit == null || !unit.matches(Regex("^[A-Za-z0-9_.@-]+$"))) {
            return@withContext "Servis bulunamadı, log gösterilemiyor."
        }
        when (val r = sshClient.executeCommand("journalctl -u $unit -n 50 --no-pager 2>/dev/null | tail -50")) {
            is AppResult.Success -> r.value.stdout.trim().ifBlank { "Log kaydı bulunamadı." }
            else -> "Loglar alınamadı."
        }
    }

    @Deprecated("Use fetchLogs/loadLogs with profile id")
    suspend fun getLogs(profileId: String): String = fetchLogs(profileId)

    fun testConnectionDraft(
        host: String,
        port: Int,
        username: String,
        authType: SshAuthenticationType,
        password: String?,
        privateKey: ByteArray?,
        passphrase: String?,
    ): List<TestStep> {
        viewModelScope.launch(Dispatchers.Default) {
            runTest(host, port, username, authType, password, privateKey, passphrase)
        }
        return _uiState.value.testReport ?: emptyList()
    }

    fun testConnectionForProfile(profileId: String) {
        viewModelScope.launch(Dispatchers.Default) {
            repository.ensureLoaded()
            val profile = repository.profiles.value.firstOrNull { it.id == profileId } ?: run {
                _uiState.update { it.copy(errorMessage = "Profil bulunamadı") }
                return@launch
            }
            val creds = when (val r = loadCredentials(profile)) {
                is AppResult.Success -> r.value
                is AppResult.Failure -> {
                    val steps = listOf(TestStep("Kimlik bilgileri", false, TurkishErrorMapper.mapAppError(r.error)))
                    _uiState.update { it.copy(testReport = steps, errorMessage = steps.first().detail) }
                    return@launch
                }
                else -> return@launch
            }
            val (pw, key, pass) = when (creds) {
                is SshCredentials.Password -> Triple(creds.value, null, null)
                is SshCredentials.PrivateKey -> Triple(null, creds.keyData, creds.passphrase)
            }
            runTest(profile.host, profile.port, profile.username, profile.authenticationType, pw, key, pass)
        }
    }

    private suspend fun runTest(
        host: String, port: Int, username: String,
        authType: SshAuthenticationType, password: String?, privateKey: ByteArray?, passphrase: String?,
    ) {
        val report = mutableListOf<TestStep>()
        fun step(label: String, ok: Boolean, detail: String) {
            report.add(TestStep(label, ok, detail))
            _uiState.update { it.copy(testReport = report.toList()) }
        }
        if (host.isBlank() || port !in 1..65535 || username.isBlank()) {
            step("Host/Port/Kullanıcı", false, "Geçersiz host, port veya kullanıcı adı")
            return
        }
        step("Host/Port/Kullanıcı", true, "$username@$host:$port")
        val credentials: SshCredentials = when (authType) {
            SshAuthenticationType.PASSWORD ->
                if (password.isNullOrEmpty()) { step("Kimlik bilgileri", false, "Parola boş"); return }
                else SshCredentials.Password(password)
            SshAuthenticationType.PRIVATE_KEY ->
                if (privateKey == null) { step("Kimlik bilgileri", false, "Özel anahtar seçilmedi"); return }
                else SshCredentials.PrivateKey(privateKey, passphrase?.takeIf { it.isNotBlank() })
        }
        step("Kimlik bilgileri", true, "Hazır")
        val info = SshConnectionInfo(host, port, username, credentials)
        when (val r = sshClient.connect(info, { hostKey -> askHostKeyConfirmation(hostKey, null) })) {
            is AppResult.Success -> step("SSH Bağlantısı", true, "Bağlantı kuruldu")
            is AppResult.Failure -> { step("SSH Bağlantısı", false, TurkishErrorMapper.mapAppError(r.error)); return }
            else -> { step("SSH Bağlantısı", false, "Beklenmeyen bir hata oluştu"); return }
        }
        suspend fun exec(cmd: String): String = when (val r = sshClient.executeCommand(cmd)) {
            is AppResult.Success -> r.value.stdout.trim()
            else -> ""
        }
        val whoami = exec("whoami"); val hostname = exec("hostname")
        step("Kullanıcı/Hostname", whoami.isNotBlank(), if (hostname.isNotBlank()) "$whoami@$hostname" else whoami.ifBlank { "?" })
        val osRelease = exec("cat /etc/os-release 2>/dev/null | head -5")
        val distro = osRelease.lineSequence().firstOrNull { it.startsWith("PRETTY_NAME=") }
            ?.removePrefix("PRETTY_NAME=")?.trim()?.trim('"') ?: ""
        step("Dağıtım", distro.isNotBlank(), distro.ifBlank { osRelease.lineSequence().firstOrNull().orEmpty() })
        val arch = exec("uname -m")
        step("Mimari", arch.isNotBlank(), arch.ifBlank { "?" })
        val mem = exec("free -h").lineSequence().firstOrNull { it.startsWith("Mem:") } ?: ""
        step("Bellek", mem.isNotBlank(), mem.ifBlank { "?" })
        val cpu = exec("nproc; grep -m1 'model name' /proc/cpuinfo")
        step("CPU", cpu.isNotBlank(), cpu.replace("\n", " · ").ifBlank { "?" })
        val disk = exec("df -h / | awk 'NR==2{print $3\"/\"$2\" (\"$5\")'}'")
        step("Disk", disk.isNotBlank(), disk.ifBlank { "?" })
        val sudo = exec("sudo -n true 2>/dev/null && echo SUDO_OK || echo SUDO_NO")
        step("Sudo (parolasız)", sudo == "SUDO_OK", if (sudo == "SUDO_OK") "Sudo kullanılabilir" else "Parolasız sudo yok")
        val version = zeroclawVersionRaw()
        step("ZeroClaw sürümü", version != null, version ?: "Kurulu değil")
        val unit = discoverServiceName()
        step("Systemd servisi", unit != null, unit ?: "Bulunamadı")
        val gw = exec("ss -tln 2>/dev/null | grep ':42617 ' || ss -tlnp 2>/dev/null | grep ':42617 ' || echo NO_LISTENER")
        val gwOk = gw.isNotBlank() && gw != "NO_LISTENER"
        step("Gateway dinleyici (42617)", gwOk, if (gwOk) "42617 dinleniyor" else "Dinleyici bulunamadı")
        sshClient.disconnect()
    }

    fun savePairingToken(profileId: String, token: String) {
        viewModelScope.launch {
            when (val r = repository.storePairingToken(profileId, token.trim())) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(pendingPairingProfileId = null) }
                    activeSessions[profileId]?.gatewayClient?.pair(token.trim())
                }
                is AppResult.Failure -> _uiState.update { it.copy(errorMessage = TurkishErrorMapper.mapAppError(r.error)) }
                else -> Unit
            }
        }
    }

    // --- Internals ---

    private suspend fun putSecret(id: String, bytes: ByteArray, errorTr: String) {
        when (val r = secretStore.put(SecretId(id), bytes)) {
            is AppResult.Failure -> _uiState.update { it.copy(errorMessage = "$errorTr: ${TurkishErrorMapper.mapAppError(r.error)}") }
            else -> Unit
        }
    }

    private suspend fun loadCredentials(profile: ServerProfile): AppResult<SshCredentials> = withContext(Dispatchers.Default) {
        when (profile.authenticationType) {
            SshAuthenticationType.PASSWORD -> {
                val sid = profile.passwordSecretId
                    ?: return@withContext AppResult.Failure(AppError.Validation("Parola kimlik doğrulaması seçildi ancak parola kaydedilmemiş"))
                when (val r = secretStore.get(SecretId(sid))) {
                    is AppResult.Success -> {
                        val bytes = r.value
                        if (bytes != null) AppResult.Success(SshCredentials.Password(String(bytes, Charsets.UTF_8)))
                        else AppResult.Failure(AppError.Validation("Kayıtlı parola bulunamadı"))
                    }
                    is AppResult.Failure -> r
                    else -> AppResult.Failure(AppError.Unexpected("Parola yüklenemedi"))
                }
            }
            SshAuthenticationType.PRIVATE_KEY -> {
                val sid = profile.privateKeySecretId
                    ?: return@withContext AppResult.Failure(AppError.Validation("Özel anahtar kimlik doğrulaması seçildi ancak anahtar kaydedilmemiş"))
                val keyBytes = when (val r = secretStore.get(SecretId(sid))) {
                    is AppResult.Success -> r.value
                    is AppResult.Failure -> return@withContext r
                    else -> null
                } ?: return@withContext AppResult.Failure(AppError.Validation("Kayıtlı özel anahtar bulunamadı"))
                val passphrase = profile.passphraseSecretId?.let { pid ->
                    when (val r = secretStore.get(SecretId(pid))) {
                        is AppResult.Success -> r.value?.let { String(it, Charsets.UTF_8) }
                        else -> null
                    }
                }
                AppResult.Success(SshCredentials.PrivateKey(keyBytes, passphrase?.takeIf { it.isNotBlank() }))
            }
        }
    }

    private suspend fun runDiagnostics(profileId: String): ServerRuntimeInfo = withContext(Dispatchers.Default) {
        val unit = discoverServiceName()
        val version = zeroclawVersionRaw()
        val osRelease = execOrEmpty("cat /etc/os-release 2>/dev/null | head -5")
        val distro = osRelease.lineSequence().firstOrNull { it.startsWith("PRETTY_NAME=") }?.removePrefix("PRETTY_NAME=")?.trim('"') ?: ""
        val arch = execOrEmpty("uname -m")
        val cpuRaw = execOrEmpty("nproc; grep -m1 'model name' /proc/cpuinfo")
        val ramRaw = execOrEmpty("free -h")
        val ramLine = ramRaw.lineSequence().firstOrNull { it.startsWith("Mem:") } ?: ""
        val diskRaw = execOrEmpty("df -h /")
        val diskLine = diskRaw.lineSequence().nthOrNull(1) ?: ""
        val serviceStatus = if (unit != null) execOrEmpty("systemctl is-active $unit").ifBlank { "unknown" } else "unknown"
        val gw = execOrEmpty("ss -tln 2>/dev/null | grep ':42617 ' || ss -tlnp 2>/dev/null | grep ':42617 ' || echo NO_LISTENER")
        val prev = _uiState.value.runtime[profileId] ?: ServerRuntimeInfo()
        ServerRuntimeInfo(
            connectionState = ConnectionState.Connected,
            zeroClawVersion = version ?: distro.ifBlank { null },
            serviceName = unit,
            serviceStatus = serviceStatus,
            gatewayState = if (gw.isNotBlank() && gw != "NO_LISTENER") GatewayConnectionState.CONNECTED else prev.gatewayState,
            cpu = listOf(cpuRaw, arch).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
            ram = ramLine.ifBlank { null },
            disk = diskLine.ifBlank { null },
            lastLogs = prev.lastLogs,
            busy = false,
        )
    }

    private suspend fun execOrEmpty(command: String): String = when (val r = sshClient.executeCommand(command)) {
        is AppResult.Success -> r.value.stdout.trim()
        else -> ""
    }

    private suspend fun zeroclawVersionRaw(): String? {
        val out = execOrEmpty("zeroclaw --version 2>/dev/null || ~/.local/bin/zeroclaw --version 2>/dev/null || /usr/local/bin/zeroclaw --version 2>/dev/null || echo NOT_INSTALLED")
        return if (out.isBlank() || out == "NOT_INSTALLED") null else out.lineSequence().firstOrNull().orEmpty().ifBlank { null }
    }

    private suspend fun discoverServiceName(): String? {
        val first = execOrEmpty("systemctl list-units --type=service --all --no-legend --plain 2>/dev/null | grep -i zero | head -1")
        first.split(Regex("\\s+")).firstOrNull { it.endsWith(".service") }?.let { return it }
        val second = execOrEmpty("systemctl list-unit-files --no-legend 2>/dev/null | grep -i zero | head -1")
        second.split(Regex("\\s+")).firstOrNull { it.endsWith(".service") }?.let { return it }
        val binary = execOrEmpty("command -v zeroclaw")
        return if (binary.isNotBlank()) "zeroclaw.service" else null
    }

    private fun setRuntime(profileId: String, info: ServerRuntimeInfo) {
        _uiState.update { it.copy(runtime = it.runtime + (profileId to info)) }
    }

    private fun setBusy(profileId: String, busy: Boolean) {
        _uiState.update { s ->
            val cur = s.runtime[profileId] ?: ServerRuntimeInfo()
            s.copy(runtime = s.runtime + (profileId to cur.copy(busy = busy)))
        }
    }

    private fun failProfile(profileId: String, message: String) {
        _uiState.update { s ->
            val cur = s.runtime[profileId] ?: ServerRuntimeInfo()
            s.copy(
                errorMessage = message,
                runtime = s.runtime + (profileId to cur.copy(connectionState = ConnectionState.Failed(message), busy = false)),
            )
        }
    }
}

private fun <T> Sequence<T>.nthOrNull(index: Int): T? = drop(index).firstOrNull()
