package com.dincer552.zeroclawmobile.core.ssh

import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.security.SecretStore
import com.dincer552.zeroclawmobile.core.security.SecretId
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.SSHException
import net.schmizz.sshj.userauth.keyprovider.ResourceKeyProvider
import java.io.ByteArrayInputStream
import java.io.File
import java.security.Security
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.bouncycastle.jce.provider.BouncyCastleProvider

class SshClientImpl(
    private val secretStore: SecretStore,
) : SshClient {

    private val sshClient = SSHClient()
    private var sftpClient: net.schmizz.sshj.SFTPClient? = null
    private val _connectionState = MutableStateFlow(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    override val isConnected: Boolean
        get() = sshClient.isConnected

    init {
        Security.addProvider(BouncyCastleProvider())
    }

    override suspend fun connect(
        info: SshConnectionInfo,
        onUntrustedHostKey: suspend (hostKey: SshHostKey) -> Boolean,
    ): AppResult<Unit> = withContext(Dispatchers.Default) {
        _connectionState.value = ConnectionState.Connecting

        try {
            sshClient.connect(info.host, info.port, 10_000)

            val serverHostKey = sshClient.serverHostKey
            val keyAlgorithm = serverHostKey.getAlgorithm()
            val keyData = serverHostKey.getEncoded()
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
                return@withContext AppResult.Failure(AppError.Unexpected(mismatch))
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
                _connectionState.value = ConnectionState.Failed(
                    (authResult.error as? SshException) ?: SshException.Unexpected("Authentication failed"),
                )
                sshClient.disconnect()
                return@withContext authResult
            }

            _connectionState.value = ConnectionState.Connected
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
        try {
            sftpClient?.close()
            sftpClient = null
            sshClient.disconnect()
            _connectionState.value = ConnectionState.Disconnected
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("Disconnect failed: ${e.message}", e))
        }
    }

    override suspend fun executeCommand(
        command: String,
        timeoutMillis: Long = 30_000,
    ): AppResult<SshCommandResult> = withContext(Dispatchers.Default) {
        if (!sshClient.isConnected) {
            return@withContext AppResult.Failure(AppError.Unexpected(SshException.NotConnected().message))
        }

        suspendCancellableCoroutine<AppResult<SshCommandResult>> { cont ->
            val session = sshClient.startSession()
            try {
                session.allocatePTY()
                session.exec(command)

                session.join(timeoutMillis.toInt())

                val exitCode = session.getExitStatus()
                val stdout = readFully(session.getStandardOutputStream())
                val stderr = readFully(session.getStandardErrorStream())

                val result = if (exitCode == null || exitCode == 0) {
                    AppResult.Success(
                        SshCommandResult(
                            exitCode = exitCode ?: -1,
                            stdout = stdout,
                            stderr = stderr,
                        ),
                    )
                } else {
                    AppResult.Failure(
                        AppError.Unexpected(
                            SshException.CommandExecutionFailed(
                                exitCode,
                                stderr,
                            ),
                        ),
                    )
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
            return@withContext AppResult.Failure(AppError.Unexpected(SshException.NotConnected().message))
        }

        try {
            val sftp = getSftpClient()
            sftp.upload(localPath, remotePath)
            try { sftp.chmod(0o600.toInt(), remotePath) } catch (_: Exception) {}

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
            return@withContext AppResult.Failure(AppError.Unexpected(SshException.NotConnected().message))
        }

        try {
            val sftp = getSftpClient()
            sftp.download(remotePath, localPath)
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("SFTP download failed: ${e.message}", e))
        }
    }

    override suspend fun createPortForward(
        remoteHost: String,
        remotePort: Int,
        bindAddress: String = "127.0.0.1",
    ): AppResult<PortForward> = withContext(Dispatchers.Default) {
        if (!sshClient.isConnected) {
            return@withContext AppResult.Failure(AppError.Unexpected(SshException.NotConnected().message))
        }

        try {
            val localForward = sshClient.newPortForwarding(bindAddress, 0)
            localForward.start()

            val localPort = localForward.getLocalPort()

            AppResult.Success(object : PortForward {
                override val localPort: Int = localPort
                override suspend fun close() {
                    try { localForward.close() } catch (_: Exception) {}
                }
            })
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("Port forward failed: ${e.message}", e))
        }
    }

    private fun authenticatePassword(username: String, password: String): AppResult<Unit> {
        try {
            sshClient.authPassword(username, password)
            return AppResult.Success(Unit)
        } catch (e: Exception) {
            return AppResult.Failure(AppError.Unexpected(
                SshException.AuthenticationFailed("Password authentication failed", e),
            ))
        }
    }

    private fun authenticatePrivateKey(username: String, credentials: SshCredentials.PrivateKey): AppResult<Unit> {
        try {
            val keyProvider = ResourceKeyProvider(
                ByteArrayInputStream(credentials.keyData),
                credentials.passphrase ?: "",
            )
            sshClient.authPublickey(username, keyProvider)
            return AppResult.Success(Unit)
        } catch (e: Exception) {
            return AppResult.Failure(AppError.Unexpected(
                SshException.AuthenticationFailed("Private key authentication failed", e),
            ))
        }
    }

    private fun getSftpClient(): net.schmizz.sshj.SFTPClient {
        return sftpClient ?: run {
            val client = sshClient.newSftpClient()
            sftpClient = client
            client
        }
    }

    private companion object {
        fun sha256Hex(data: ByteArray): String {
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
}