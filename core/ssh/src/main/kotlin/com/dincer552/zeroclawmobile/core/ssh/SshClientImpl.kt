package com.dincer552.zeroclawmobile.core.ssh

import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.security.SecretStore
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.ssh.SshClient.ConnectionState
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.SSHException
import net.schmizz.sshj.connection.channel.direct.Parameters
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.transport.verification.PromiscuousVerifier
import net.schmizz.sshj.userauth.keyprovider.OpenSSHKeyFile
import net.schmizz.sshj.userauth.password.PasswordUtils
import java.io.File
import java.io.StringReader
import java.net.InetAddress
import java.net.ServerSocket
import java.security.PublicKey
import java.security.Security
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.openssl.PEMParser
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter
import org.bouncycastle.pkcs.PKCS8EncryptedPrivateKeyInfo
import org.bouncycastle.pkcs.PKCSException
import org.bouncycastle.pkcs.jcajce.JcePKCSPBEInputDecryptorProviderBuilder
import org.bouncycastle.util.io.pem.PemObject
import org.bouncycastle.openssl.PEMKeyPair

class SshClientImpl(
    private val secretStore: SecretStore,
) : SshClient {

    private val sshClient = SSHClient()
    private var sftpClient: SFTPClient? = null
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = sshClient.isConnected

    /** Last successful connection info for reconnection. */
    private var lastConnectionInfo: SshConnectionInfo? = null
    /** Keep-alive configuration. */
    private var _keepAliveConfig = KeepAliveConfig()
    override val keepAliveConfig: KeepAliveConfig
        get() = _keepAliveConfig

    /** Keep-alive job for maintaining connection. */
    private var keepAliveJob: Job? = null
    /** Reconnection job. */
    private var reconnectJob: Job? = null
    /** Scope for background jobs. */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Host key presented by the server during the current handshake, captured for manual pinning. */
    private var observedServerHostKey: PublicKey? = null

    /**
     * Accepts host keys during the handshake (like [PromiscuousVerifier]) but
     * records the presented key so [connect] can apply the manual
     * trust-on-first-use / pinning flow afterwards.
     */
    private val capturingHostKeyVerifier = object : HostKeyVerifier {
        private val promiscuous = PromiscuousVerifier()

        override fun verify(hostname: String, port: Int, hostKey: PublicKey): Boolean {
            observedServerHostKey = hostKey
            return promiscuous.verify(hostname, port, hostKey)
        }

        override fun findExistingAlgorithms(hostname: String, port: Int): MutableList<String> =
            promiscuous.findExistingAlgorithms(hostname, port)
    }

    init {
        Security.addProvider(BouncyCastleProvider())
        // Capture the server host key during handshake; trust is decided manually in connect().
        sshClient.addHostKeyVerifier(capturingHostKeyVerifier)
    }

    override suspend fun connect(
        info: SshConnectionInfo,
        onUntrustedHostKey: suspend (hostKey: SshHostKey) -> Boolean,
        keepAliveConfig: KeepAliveConfig,
    ): AppResult<Unit> = withContext(Dispatchers.Default) {
        _connectionState.value = ConnectionState.Connecting
        _keepAliveConfig = keepAliveConfig
        lastConnectionInfo = info

        try {
            // Set connection timeout, then connect (SSHJ 0.37 has no connect(host, port, timeout) overload)
            sshClient.connectTimeout = 10_000
            observedServerHostKey = null
            sshClient.connect(info.host, info.port)

            val serverHostKey = observedServerHostKey
                ?: return@withContext AppResult.Failure(
                    AppError.Unexpected("Server did not present a host key"),
                )
            val keyAlgorithm = serverHostKey.algorithm
            val keyData = serverHostKey.encoded
            val fingerprint = sha256Hex(keyData)

            val observedHostKey = SshHostKey(
                host = info.host,
                port = info.port,
                algorithm = keyAlgorithm,
                keyData = keyData,
                fingerprintSha256 = fingerprint,
            )

            val savedKeyId = SecretId("hostkey_${info.host}_${info.port}")
            val savedResult = secretStore.get(savedKeyId)

            val savedFingerprint = (savedResult as? AppResult.Success)?.value
                ?.let { String(it, Charsets.UTF_8) }

            if (savedFingerprint != null && fingerprint != savedFingerprint) {
                val mismatch = SshException.HostKeyMismatch(savedFingerprint, fingerprint)
                _connectionState.value = ConnectionState.Failed(mismatch)
                sshClient.disconnect()
                return@withContext AppResult.Failure(AppError.Unexpected(mismatch.message ?: "Host key changed", mismatch))
            }

            val isTrusted = savedFingerprint == fingerprint
            if (!isTrusted) {
                val userApproved = onUntrustedHostKey(observedHostKey)
                if (!userApproved) {
                    _connectionState.value = ConnectionState.Failed(
                        SshException.HostKeyNotTrusted(observedHostKey.fingerprintSha256),
                    )
                    sshClient.disconnect()
                    return@withContext AppResult.Failure(
                        AppError.Unexpected("Host key not trusted by user"),
                    )
                }

                val storeResult = secretStore.put(
                    savedKeyId,
                    fingerprint.toByteArray(Charsets.UTF_8),
                )
                if (storeResult is AppResult.Failure) {
                    _connectionState.value = ConnectionState.Failed(
                        SshException.Unexpected("Failed to store host key"),
                    )
                    sshClient.disconnect()
                    return@withContext storeResult
                }
            }

            val authResult = when (info.credentials) {
                is SshCredentials.Password -> authenticatePassword(info.username, info.credentials.value)
                is SshCredentials.PrivateKey -> authenticatePrivateKey(info.username, info.credentials)
            }

            if (authResult is AppResult.Failure) {
                val sshError = ((authResult.error as? AppError.Unexpected)?.cause as? SshException)
                    ?: SshException.Unexpected("Authentication failed")
                _connectionState.value = ConnectionState.Failed(sshError)
                sshClient.disconnect()
                return@withContext authResult
            }

            _connectionState.value = ConnectionState.Connected
            startKeepAlive()
            AppResult.Success(Unit)
        } catch (e: SSHException) {
            _connectionState.value = ConnectionState.Failed(
                SshException.ConnectionFailed("SSH connection failed: ${e.message}", e),
            )
            try { sshClient.disconnect() } catch (_: Exception) {}
            AppResult.Failure(AppError.Unexpected("SSH connection failed: ${e.message}", e))
        } catch (e: Exception) {
            _connectionState.value = ConnectionState.Failed(
                SshException.Unexpected("Connection error: ${e.message}", e),
            )
            try { sshClient.disconnect() } catch (_: Exception) {}
            AppResult.Failure(AppError.Unexpected("Connection error: ${e.message}", e))
        }
    }

    override suspend fun disconnect(): AppResult<Unit> = withContext(Dispatchers.Default) {
        stopKeepAlive()
        stopReconnect()
        try {
            sftpClient?.close()
            sftpClient = null
            sshClient.disconnect()
            _connectionState.value = ConnectionState.Disconnected
            lastConnectionInfo = null
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("Disconnect failed: ${e.message}", e))
        }
    }

    override suspend fun executeCommand(
        command: String,
        timeoutMillis: Long,
    ): AppResult<SshCommandResult> = withContext(Dispatchers.Default) {
        if (!sshClient.isConnected) {
            return@withContext AppResult.Failure(
                AppError.Unexpected(SshException.NotConnected().message ?: "SSH client is not connected"),
            )
        }

        suspendCancellableCoroutine<AppResult<SshCommandResult>> { cont ->
            val session = sshClient.startSession()
            try {
                val execCommand = session.exec(command)

                execCommand.join(timeoutMillis, TimeUnit.MILLISECONDS)

                val exitCode = execCommand.exitStatus
                val stdout = readFully(execCommand.inputStream)
                val stderr = readFully(execCommand.errorStream)

                val result = if (exitCode == null || exitCode == 0) {
                    AppResult.Success(
                        SshCommandResult(
                            exitCode = exitCode ?: -1,
                            stdout = stdout,
                            stderr = stderr,
                        ),
                    )
                } else {
                    val failure = SshException.CommandExecutionFailed(exitCode, stderr)
                    AppResult.Failure(AppError.Unexpected(failure.message ?: "Command failed", failure))
                }
                cont.resume(result)
            } catch (e: Exception) {
                cont.resume(AppResult.Failure(AppError.Unexpected("Command execution error: ${e.message}", e)))
            } finally {
                try { session.close() } catch (_: Exception) {}
            }
        }
    }

    override suspend fun uploadFile(
        localPath: String,
        remotePath: String,
    ): AppResult<SftpUploadResult> = withContext(Dispatchers.Default) {
        if (!sshClient.isConnected) {
            return@withContext AppResult.Failure(
                AppError.Unexpected(SshException.NotConnected().message ?: "SSH client is not connected"),
            )
        }

        try {
            val sftp = getSftpClient()
            sftp.fileTransfer.upload(localPath, remotePath)
            try { sftp.chmod(remotePath, 384) } catch (_: Exception) {} // 384 == 0600

            val file = File(localPath)
            val bytesTransferred = if (file.exists()) file.length() else 0L

            AppResult.Success(
                SftpUploadResult(remotePath = remotePath, bytesTransferred = bytesTransferred),
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("SFTP upload failed: ${e.message}", e))
        }
    }

    override suspend fun downloadFile(
        remotePath: String,
        localPath: String,
    ): AppResult<Unit> = withContext(Dispatchers.Default) {
        if (!sshClient.isConnected) {
            return@withContext AppResult.Failure(
                AppError.Unexpected(SshException.NotConnected().message ?: "SSH client is not connected"),
            )
        }

        try {
            val sftp = getSftpClient()
            sftp.fileTransfer.download(remotePath, localPath)
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("SFTP download failed: ${e.message}", e))
        }
    }

    override suspend fun createPortForward(
        remoteHost: String,
        remotePort: Int,
        bindAddress: String,
    ): AppResult<PortForward> = withContext(Dispatchers.Default) {
        if (!sshClient.isConnected) {
            return@withContext AppResult.Failure(
                AppError.Unexpected(SshException.NotConnected().message ?: "SSH client is not connected"),
            )
        }

        var serverSocket: ServerSocket? = null
        try {
            serverSocket = ServerSocket(0, 50, InetAddress.getByName(bindAddress))
            val localPort = serverSocket.localPort
            val parameters = Parameters(remoteHost, remotePort, bindAddress, localPort)
            val localForward = sshClient.newLocalPortForwarder(parameters, serverSocket)
            localForward.listen()

            AppResult.Success(object : PortForward {
                override val localPort: Int = localPort
                override suspend fun close() {
                    try { localForward.close() } catch (_: Exception) {}
                }
            })
        } catch (e: Exception) {
            try { serverSocket?.close() } catch (_: Exception) {}
            AppResult.Failure(AppError.Unexpected("Port forward failed: ${e.message}", e))
        }
    }

    private fun authenticatePassword(username: String, password: String): AppResult<Unit> {
        try {
            sshClient.authPassword(username, password)
            return AppResult.Success(Unit)
        } catch (e: Exception) {
            val failure = SshException.AuthenticationFailed("Password authentication failed", e)
            return AppResult.Failure(AppError.Unexpected(failure.message ?: "Password authentication failed", failure))
        }
    }

    private fun authenticatePrivateKey(username: String, credentials: SshCredentials.PrivateKey): AppResult<Unit> {
        try {
            val keyProvider = OpenSSHKeyFile()
            keyProvider.init(
                StringReader(String(credentials.keyData, Charsets.UTF_8)),
                PasswordUtils.createOneOff(credentials.passphrase?.toCharArray() ?: CharArray(0)),
            )
            sshClient.authPublickey(username, keyProvider)
            return AppResult.Success(Unit)
        } catch (e: Exception) {
            val failure = SshException.AuthenticationFailed("Private key authentication failed", e)
            return AppResult.Failure(AppError.Unexpected(failure.message ?: "Private key authentication failed", failure))
        }
    }

    private fun getSftpClient(): SFTPClient {
        return sftpClient ?: run {
            val client = SFTPClient(sshClient)
            sftpClient = client
            client
        }
    }

    companion object {
        internal fun sha256Hex(data: ByteArray): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(data)
            return hash.joinToString("") { "%02x".format(it) }
        }

        fun readFully(input: java.io.InputStream): String {
            val buffer = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var len: Int
            while (input.read(buffer).also { len = it } != -1) {
                out.write(buffer, 0, len)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    override suspend fun reconnect(): AppResult<Unit> = withContext(Dispatchers.Default) {
        val info = lastConnectionInfo
            ?: return@withContext AppResult.Failure(AppError.Unexpected("No previous connection to reconnect"))
        val config = _keepAliveConfig

        stopReconnect()
        reconnectJob = backgroundScope.launch {
            var attempt = 0
            while (attempt < config.maxRetries && !sshClient.isConnected) {
                attempt++
                _connectionState.value = ConnectionState.Reconnecting(attempt, config.maxRetries)

                try {
                    val result = connect(info, { true }, config) // Host key already trusted
                    if (result is AppResult.Success) {
                        _connectionState.value = ConnectionState.Connected
                        return@launch
                    }
                } catch (e: Exception) {
                    // Continue retrying
                }

                if (attempt < config.maxRetries) {
                    delay(2000L * attempt) // Linear backoff
                }
            }

            if (!sshClient.isConnected) {
                _connectionState.value = ConnectionState.Failed(
                    SshException.ConnectionFailed("Reconnection failed after $attempt attempts")
                )
            }
        }

        reconnectJob?.join()
        if (sshClient.isConnected) AppResult.Success(Unit) else AppResult.Failure(AppError.Unexpected("Reconnection failed"))
    }

    private fun startKeepAlive() {
        stopKeepAlive()
        if (!_keepAliveConfig.enabled) return

        keepAliveJob = backgroundScope.launch {
            while (sshClient.isConnected) {
                delay(_keepAliveConfig.intervalSeconds * 1000L)
                if (!sshClient.isConnected) break

                try {
                    // Send a keep-alive packet (SSH_MSG_GLOBAL_REQUEST with keepalive@openssh.com)
                    sshClient.connection.sendGlobalRequest("keepalive@openssh.com", false, ByteArray(0))
                } catch (e: Exception) {
                    // Connection lost, trigger reconnection
                    _connectionState.value = ConnectionState.Failed(
                        SshException.ConnectionFailed("Keep-alive failed: ${e.message}", e)
                    )
                    reconnect()
                    break
                }
            }
        }
    }

    private fun stopKeepAlive() {
        keepAliveJob?.cancel()
        keepAliveJob = null
    }

    private fun stopReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
    }
}

/**
 * Parses PEM/PKCS#8 private key files and extracts the key bytes for SSHJ.
 * Supports both unencrypted and passphrase-encrypted keys.
 */
object PrivateKeyParser {

    /**
     * Parses a private key from PEM or PKCS#8 format.
     * Returns the raw key bytes that can be used with SSHJ's ResourceKeyProvider.
     */
    @Throws(PKCSException::class, java.io.IOException::class)
    fun parse(keyData: ByteArray, passphrase: String? = null): ByteArray {
        // OpenSSH PEM must be handled before PEMParser: BC 1.79 PEMParser.readObject()
        // throws IOException("unrecognised object: OPENSSH PRIVATE KEY") for it.
        // SSHJ parses this format itself at auth time (including passphrase-protected
        // keys, e.g. aes256-ctr), so here we only verify the PEM body is well-formed
        // Base64 and return the original bytes.
        val text = String(keyData, Charsets.UTF_8)
        val openSshBegin = "-----BEGIN OPENSSH PRIVATE KEY-----"
        val openSshEnd = "-----END OPENSSH PRIVATE KEY-----"
        if (text.contains(openSshBegin)) {
            require(text.contains(openSshEnd)) {
                "Malformed OpenSSH private key: missing END marker"
            }
            val body = text.substringAfter(openSshBegin)
                .substringBefore(openSshEnd)
                .filter { !it.isWhitespace() }
            require(body.isNotEmpty()) { "Malformed OpenSSH private key: empty PEM body" }
            val decoded = try {
                java.util.Base64.getDecoder().decode(body)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Malformed OpenSSH private key: invalid Base64 body", e)
            }
            require(decoded.isNotEmpty()) { "Malformed OpenSSH private key: empty PEM body" }
            return keyData
        }

        val pemParser = PEMParser(StringReader(text))
        val pemObject = pemParser.readObject()
        pemParser.close()

        when (pemObject) {
            is PemObject -> {
                // Unencrypted PEM private key (PKCS#1 or PKCS#8)
                if (pemObject.type != "PRIVATE KEY" && pemObject.type != "RSA PRIVATE KEY" &&
                    pemObject.type != "EC PRIVATE KEY" && pemObject.type != "DSA PRIVATE KEY" &&
                    pemObject.type != "OPENSSH PRIVATE KEY") {
                    throw IllegalArgumentException("Unsupported PEM type: ${pemObject.type}")
                }
            }
            is PKCS8EncryptedPrivateKeyInfo -> {
                // Encrypted PKCS#8 private key — validate passphrase by decrypting, keep original bytes for SSHJ
                if (passphrase.isNullOrBlank()) {
                    throw IllegalArgumentException("Passphrase required for encrypted private key")
                }
                val decryptorProvider = JcePKCSPBEInputDecryptorProviderBuilder()
                    .setProvider("BC")
                    .build(passphrase.toCharArray())
                val privateKeyInfo = pemObject.decryptPrivateKeyInfo(decryptorProvider)
                require(JcaPEMKeyConverter().setProvider("BC").getPrivateKey(privateKeyInfo) != null) {
                    "Failed to decode private key"
                }
            }
            is PEMKeyPair -> {
                // PEM key pair (unencrypted) — validate, keep original bytes for SSHJ
                val keyPair = JcaPEMKeyConverter().setProvider("BC").getKeyPair(pemObject)
                require(keyPair.private.encoded != null) { "Failed to decode private key" }
            }
            is PrivateKeyInfo -> {
                // Unencrypted PKCS#8 ("BEGIN PRIVATE KEY") — BC returns PrivateKeyInfo.
                // Validate it converts to a JCA private key, keep original bytes for SSHJ.
                require(JcaPEMKeyConverter().setProvider("BC").getPrivateKey(pemObject) != null) {
                    "Failed to decode private key"
                }
            }
            else -> throw IllegalArgumentException("Unsupported key format: ${pemObject?.javaClass?.simpleName}")
        }
        // Return the original key bytes; SSHJ parses PEM/PKCS#8 itself during authentication.
        return keyData
    }
}