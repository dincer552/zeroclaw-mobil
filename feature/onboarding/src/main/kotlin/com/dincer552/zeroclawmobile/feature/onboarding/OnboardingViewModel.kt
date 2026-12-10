package com.dincer552.zeroclawmobile.feature.onboarding

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.common.SshConnectionInputErrors
import com.dincer552.zeroclawmobile.core.common.SshConnectionInputValidator
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.security.SecretStore
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import com.dincer552.zeroclawmobile.core.ssh.SshConnectionInfo
import com.dincer552.zeroclawmobile.core.ssh.SshCredentials
import com.dincer552.zeroclawmobile.core.ssh.SshHostKey
import com.dincer552.zeroclawmobile.core.ssh.PrivateKeyParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val host: String = "",
    val port: String = "22",
    val username: String = "",
    val authenticationType: SshAuthenticationType = SshAuthenticationType.PASSWORD,
    val errors: SshConnectionInputErrors = SshConnectionInputErrors(),
    val connectionState: ConnectionViewState = ConnectionViewState.Idle,
    val pendingHostKey: SshHostKey? = null,
    /** Raw private key bytes read via SAF/ContentResolver; never a filesystem path. */
    val privateKeyData: ByteArray? = null,
    /** Display name only (e.g. from OpenableColumns); not usable as a file path. */
    val privateKeyName: String? = null,
    val privateKeyError: String? = null,
    val passphrase: String = "",
)

sealed class ConnectionViewState {
    object Idle : ConnectionViewState()
    object Connecting : ConnectionViewState()
    data class AwaitingHostKeyConfirmation(val hostKey: SshHostKey) : ConnectionViewState()
    data class Connected(val profile: ServerProfile) : ConnectionViewState()
    data class Failed(val message: String) : ConnectionViewState()
}

class OnboardingViewModel : ViewModel() {
    private var hostKeyDecision: CompletableDeferred<Boolean>? = null
    private val sshClient: SshClient by lazy { SshAppContainer.sshClient }
    private val secretStore: SecretStore by lazy { SshAppContainer.secretStore }

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun updateHost(value: String) = _uiState.update { it.copy(host = value, errors = SshConnectionInputErrors()) }

    fun updatePort(value: String) = _uiState.update { it.copy(port = value, errors = SshConnectionInputErrors()) }

    fun updateUsername(value: String) = _uiState.update { it.copy(username = value, errors = SshConnectionInputErrors()) }

    fun updateAuthenticationType(value: SshAuthenticationType) =
        _uiState.update { it.copy(authenticationType = value, privateKeyError = null) }

    /**
     * Stores private key bytes picked via the Storage Access Framework.
     * [displayName] is for UI only; the bytes are validated immediately but kept
     * even when validation fails so the user can fix the passphrase and retry.
     * Pass null bytes to clear the selection.
     */
    fun updatePrivateKeyData(bytes: ByteArray?, displayName: String?) {
        _uiState.update { s ->
            if (bytes == null) {
                s.copy(privateKeyData = null, privateKeyName = null, privateKeyError = null)
            } else {
                val error = try {
                    PrivateKeyParser.parse(bytes, s.passphrase.ifBlank { null })
                    null
                } catch (e: Exception) {
                    privateKeyErrorMessage(e)
                }
                s.copy(privateKeyData = bytes, privateKeyName = displayName, privateKeyError = error)
            }
        }
    }

    fun updatePassphrase(value: String) = _uiState.update { s ->
        // Re-validate an already-picked key so passphrase errors clear/appear live.
        val data = s.privateKeyData
        val error = if (data == null) {
            s.privateKeyError
        } else {
            try {
                PrivateKeyParser.parse(data, value.ifBlank { null })
                null
            } catch (e: Exception) {
                privateKeyErrorMessage(e)
            }
        }
        s.copy(passphrase = value, privateKeyError = error)
    }

    /** Maps key parsing failures to fixed Turkish messages; never leaks key material. */
    private fun privateKeyErrorMessage(e: Exception): String {
        val message = e.message.orEmpty()
        return when {
            e is java.io.IOException -> "Private key okunamadı."
            message.contains("Passphrase required", ignoreCase = true) ->
                "Bu anahtar parola ile korunuyor. Parolayı girin."
            e.javaClass.simpleName == "PKCSException" ||
                message.contains("mac", ignoreCase = true) ||
                message.contains("decrypt", ignoreCase = true) ->
                "Anahtar parolası hatalı."
            else -> "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin."
        }
    }

    fun validate(): Boolean {
        val state = _uiState.value
        val errors = SshConnectionInputValidator.validate(state.host, state.port, state.username)
        _uiState.update { it.copy(errors = errors) }
        return errors.isValid
    }

    suspend fun connect(
        password: String?,
    ): AppResult<ServerProfile> {
        val state = _uiState.value
        if (!validate()) {
            return AppResult.Failure(AppError.Validation("Invalid connection fields"))
        }

        val port = state.port.toIntOrNull() ?: 22
        // Parsed key bytes captured here are reused for the profile-save branch below.
        var privateKeyBytes: ByteArray? = null
        val credentials = when (state.authenticationType) {
            SshAuthenticationType.PASSWORD -> {
                if (password == null || password.isBlank()) {
                    return AppResult.Failure(AppError.Validation("Enter a password."))
                }
                SshCredentials.Password(password)
            }
            SshAuthenticationType.PRIVATE_KEY -> {
                val keyData = state.privateKeyData
                if (keyData == null) {
                    _uiState.update { it.copy(privateKeyError = "Select a private key file") }
                    return AppResult.Failure(AppError.Validation("No private key selected"))
                }
                try {
                    val parsedKey = PrivateKeyParser.parse(keyData, state.passphrase.ifBlank { null })
                    privateKeyBytes = parsedKey
                    SshCredentials.PrivateKey(parsedKey, state.passphrase.ifBlank { null })
                } catch (e: Exception) {
                    val msg = privateKeyErrorMessage(e)
                    _uiState.update { it.copy(privateKeyError = msg) }
                    return AppResult.Failure(AppError.Validation(msg))
                }
            }
        }

        val info = SshConnectionInfo(
            host = state.host,
            port = port,
            username = state.username,
            credentials = credentials,
        )

        _uiState.update { it.copy(connectionState = ConnectionViewState.Connecting) }

        val result = sshClient.connect(info, onUntrustedHostKey = { hostKey ->
            val decision = CompletableDeferred<Boolean>()
            hostKeyDecision = decision
            _uiState.update {
                it.copy(
                    connectionState = ConnectionViewState.AwaitingHostKeyConfirmation(hostKey),
                    pendingHostKey = hostKey,
                )
            }
            decision.await()
        })

        return when (result) {
            is AppResult.Success -> {
                val profileId = "profile_${state.host}_$port"
                val profile = ServerProfile(
                    id = profileId,
                    name = "${state.username}@${state.host}:$port",
                    host = state.host,
                    port = port,
                    username = state.username,
                    authenticationType = state.authenticationType,
                    passwordSecretId = if (state.authenticationType == SshAuthenticationType.PASSWORD) {
                        val secretId = SecretId("password_$profileId")
                        val storeResult = secretStore.put(secretId, password.orEmpty().toByteArray(Charsets.UTF_8))
                        if (storeResult is AppResult.Failure) {
                            return AppResult.Failure(AppError.StorageUnavailable)
                        }
                        secretId.value
                    } else null,
                    privateKeySecretId = if (state.authenticationType == SshAuthenticationType.PRIVATE_KEY) {
                        val secretId = SecretId("privatekey_$profileId")
                        // Bytes parsed above; guaranteed non-null on this path.
                        val keyData = privateKeyBytes ?: state.privateKeyData!!
                        val storeResult = secretStore.put(secretId, keyData)
                        if (storeResult is AppResult.Failure) {
                            return AppResult.Failure(AppError.StorageUnavailable)
                        }
                        secretId.value
                    } else null,
                    passphraseSecretId = if (state.authenticationType == SshAuthenticationType.PRIVATE_KEY && state.passphrase.isNotBlank()) {
                        val secretId = SecretId("passphrase_$profileId")
                        val storeResult = secretStore.put(secretId, state.passphrase.toByteArray(Charsets.UTF_8))
                        if (storeResult is AppResult.Failure) {
                            return AppResult.Failure(AppError.StorageUnavailable)
                        }
                        secretId.value
                    } else null,
                    hostKeyFingerprint = null,
                )
                _uiState.update { it.copy(connectionState = ConnectionViewState.Connected(profile)) }
                AppResult.Success(profile)
            }
            is AppResult.Failure -> {
                val msg = when (result.error) {
                    is AppError.Unexpected -> {
                        val unexpected = result.error as AppError.Unexpected
                        val e = unexpected.cause
                            as? com.dincer552.zeroclawmobile.core.ssh.SshException
                        when (e) {
                            is com.dincer552.zeroclawmobile.core.ssh.SshException.HostKeyMismatch ->
                                "Host key mismatch: possible MITM attack"
                            is com.dincer552.zeroclawmobile.core.ssh.SshException.HostKeyNotTrusted ->
                                "Host key not trusted"
                            is com.dincer552.zeroclawmobile.core.ssh.SshException.AuthenticationFailed ->
                                "Authentication failed: check username/password or key"
                            else -> e?.message ?: unexpected.message
                        }
                    }
                    else -> result.error.toString()
                }
                _uiState.update { it.copy(connectionState = ConnectionViewState.Failed(msg)) }
                AppResult.Failure(result.error)
            }
            is AppResult.Loading -> {
                _uiState.update { it.copy(connectionState = ConnectionViewState.Connecting) }
                AppResult.Failure(AppError.Unexpected("Connection already in progress"))
            }
        }
    }

    fun confirmHostKey() {
        hostKeyDecision?.complete(true)
        hostKeyDecision = null
    }

    fun rejectHostKey() {
        hostKeyDecision?.complete(false)
        hostKeyDecision = null
        _uiState.update { it.copy(connectionState = ConnectionViewState.Idle, pendingHostKey = null) }
    }

    fun clearConnectionState() {
        rejectHostKey()
    }
}
