package com.dincer552.zeroclawmobile.core.ssh

import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.security.SecretStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.LocalPortForwarder
import net.schmizz.sshj.connection.channel.direct.Parameters
import net.schmizz.sshj.sftp.SFTPClient
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.userauth.password.PasswordFinder
import net.schmizz.sshj.userauth.password.Resource
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.security.PublicKey
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * SSHJ-backed SSH implementation. Host keys are observed during key exchange,
 * but credentials are never sent until the fingerprint is approved and pinned.
 */
class SshClientImpl(
    private val secretStore: SecretStore,
) : SshClient {

    private var sshClient: SSHClient? = null
    private var sftpClient: SFTPClient? = null
    private var lastConnectionInfo: SshConnectionInfo? = null
    private var keepAliveSettings = KeepAliveConfig()
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeForwarders = ConcurrentHashMap<LocalPortForwarder, Job>()

    private val mutableConnectionState =
        MutableStateFlow<SshClient.ConnectionState>(SshClient.ConnectionState.Disconnected)

    override val connectionState: StateFlow<SshClient.ConnectionState> =
        mutableConnectionState.asStateFlow()

    override val isConnected: Boolean
        get() = sshClient?.isConnected == true && sshClient?.isAuthenticated == true

    override val keepAliveConfig: KeepAliveConfig
        get() = keepAliveSettings

    override suspend fun connect(
        info: SshConnectionInfo,
        onUntrustedHostKey: suspend (hostKey: SshHostKey) -> Boolean,
        keepAliveConfig: KeepAliveConfig,
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        closeActiveResources()
        mutableConnectionState.value = SshClient.ConnectionState.Connecting
        keepAliveSettings = keepAliveConfig
        lastConnectionInfo = info

        val client = SSHClient().apply {
            setConnectTimeout(CONNECT_TIMEOUT_MS)
            setTimeout(SOCKET_TIMEOUT_MS)
        }
        var observedPublicKey: PublicKey? = null

        client.addHostKeyVerifier(object : HostKeyVerifier {
            override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
                observedPublicKey = key
                return true
            }

            override fun findExistingAlgorithms(hostname: String, port: Int): List<String> =
                emptyList()
        })

        try {
            client.connect(info.host, info.port)

            val publicKey = observedPublicKey
                ?: throw SshException.ConnectionFailed("SSH server did not provide a verifiable host key")
            val encodedKey = publicKey.encoded
                ?: throw SshException.ConnectionFailed("SSH server host key could not be encoded")

            val hostKey = SshHostKey(
                host = info.host,
                port = info.port,
                algorithm = publicKey.algorithm,
                keyData = encodedKey,
                fingerprintSha256 = sha256Hex(encodedKey),
            )
            mutableConnectionState.value = SshClient.ConnectionState.AwaitingHostKey(hostKey)

            val secretId = SecretId("hostkey_${info.host}_${info.port}")
            val savedFingerprint = when (val result = secretStore.get(secretId)) {
                is AppResult.Success -> result.value?.toString(Charsets.UTF_8)
                is AppResult.Failure -> throw SshException.Unexpected(
                    "Could not read the saved SSH host key: ${result.error}",
                )
                AppResult.Loading -> throw SshException.Unexpected("SSH host key storage is busy")
            }

            if (savedFingerprint != null && savedFingerprint != hostKey.fingerprintSha256) {
                throw SshException.HostKeyMismatch(savedFingerprint, hostKey.fingerprintSha256)
            }

            if (savedFingerprint == null) {
                if (!onUntrustedHostKey(hostKey)) {
                    throw SshException.HostKeyNotTrusted(hostKey.fingerprintSha256)
                }

                when (val result = secretStore.put(
                    secretId,
                    hostKey.fingerprintSha256.toByteArray(Charsets.UTF_8),
                )) {
                    is AppResult.Success -> Unit
                    is AppResult.Failure -> throw SshException.Unexpected(
                        "Could not save the approved SSH host key: ${result.error}",
                    )
                    AppResult.Loading -> throw SshException.Unexpected("SSH host key storage is busy")
                }
            }

            authenticate(client, info.username, info.credentials)
            client.getConnection().getKeepAlive().setKeepAliveInterval(
                if (keepAliveConfig.enabled) keepAliveConfig.intervalSeconds.coerceAtLeast(5) else 0,
            )

            sshClient = client
            mutableConnectionState.value = SshClient.ConnectionState.Connected
            AppResult.Success(Unit)
        } catch (error: Exception) {
            try {
                client.disconnect()
            } catch (_: Exception) {
            }
            sshClient = null
            sftpClient = null

            val sshError = error as? SshException ?: SshException.ConnectionFailed(
                "SSH connection failed: ${error.message ?: error.javaClass.simpleName}",
                error,
            )
            mutableConnectionState.value = SshClient.ConnectionState.Failed(sshError)
            AppResult.Failure(
                AppError.Unexpected(sshError.message ?: "SSH connection failed", sshError),
            )
        }
    }

    override suspend fun disconnect(): AppResult<Unit> = withContext(Dispatchers.IO) {
        closeActiveResources()
        lastConnectionInfo = null
        mutableConnectionState.value = SshClient.ConnectionState.Disconnected
        AppResult.Success(Unit)
    }

    override suspend fun executeCommand(
        command: String,
        timeoutMillis: Long,
    ): AppResult<SshCommandResult> = withContext(Dispatchers.IO) {
        val client = connectedClientOrNull()
            ?: return@withContext failure(SshException.NotConnected())

        try {
            val session = client.startSession()
            try {
                val remoteCommand = session.exec(command)
                remoteCommand.setAutoExpand(true)
                remoteCommand.join(timeoutMillis.coerceAtLeast(1), TimeUnit.MILLISECONDS)

                if (!remoteCommand.isEOF) {
                    try {
                        remoteCommand.close()
                    } catch (_: Exception) {
                    }
                    return@withContext failure(
                        SshException.Timeout("Remote command timed out after ${timeoutMillis}ms"),
                    )
                }

                val stdout = remoteCommand.inputStream.use {
                    it.readBytes().toString(Charsets.UTF_8)
                }
                val stderr = remoteCommand.errorStream.use {
                    it.readBytes().toString(Charsets.UTF_8)
                }
                val exitCode = remoteCommand.exitStatus

                if (exitCode != null && exitCode != 0) {
                    failure(SshException.CommandExecutionFailed(exitCode, stderr))
                } else {
                    AppResult.Success(
                        SshCommandResult(exitCode = exitCode ?: 0, stdout = stdout, stderr = stderr),
                    )
                }
            } finally {
                session.close()
            }
        } catch (error: Exception) {
            failure(
                SshException.CommandExecutionFailed(
                    exitCode = null,
                    stderr = error.message ?: "Remote command execution failed",
                    cause = error,
                ),
            )
        }
    }

    override suspend fun uploadFile(
        localPath: String,
        remotePath: String,
    ): AppResult<SftpUploadResult> = withContext(Dispatchers.IO) {
        val client = connectedClientOrNull()
            ?: return@withContext failure(SshException.NotConnected())

        try {
            val sftp = getSftpClient(client)
            sftp.put(localPath, remotePath)
            try {
                sftp.chmod(remotePath, 0x180) // POSIX 0600
            } catch (_: Exception) {
            }

            val file = java.io.File(localPath)
            AppResult.Success(
                SftpUploadResult(
                    remotePath = remotePath,
                    bytesTransferred = if (file.isFile) file.length() else 0L,
                ),
            )
        } catch (error: Exception) {
            failure(SshException.SftpFailed("SFTP upload failed: ${error.message}", error))
        }
    }

    override suspend fun downloadFile(
        remotePath: String,
        localPath: String,
    ): AppResult<Unit> = withContext(Dispatchers.IO) {
        val client = connectedClientOrNull()
            ?: return@withContext failure(SshException.NotConnected())

        try {
            getSftpClient(client).get(remotePath, localPath)
            AppResult.Success(Unit)
        } catch (error: Exception) {
            failure(SshException.SftpFailed("SFTP download failed: ${error.message}", error))
        }
    }

    override suspend fun createPortForward(
        remoteHost: String,
        remotePort: Int,
        bindAddress: String,
    ): AppResult<PortForward> = withContext(Dispatchers.IO) {
        val client = connectedClientOrNull()
            ?: return@withContext failure(SshException.NotConnected())

        if (remotePort !in 1..65535) {
            return@withContext AppResult.Failure(
                AppError.Validation("Remote port must be between 1 and 65535"),
            )
        }

        var serverSocket: ServerSocket? = null
        var forwarder: LocalPortForwarder? = null

        try {
            val socket = ServerSocket()
            serverSocket = socket
            socket.reuseAddress = false
            socket.bind(InetSocketAddress(InetAddress.getByName(bindAddress), 0))

            val localPort = socket.localPort
            val localForwarder = client.newLocalPortForwarder(
                Parameters(bindAddress, localPort, remoteHost, remotePort),
                socket,
            )
            forwarder = localForwarder

            val started = CompletableDeferred<Unit>()
            val job = backgroundScope.launch {
                started.complete(Unit)
                try {
                    localForwarder.listen()
                } catch (error: IOException) {
                    if (!Thread.currentThread().isInterrupted &&
                        error.message?.contains("closed", ignoreCase = true) != true
                    ) {
                        mutableConnectionState.value = SshClient.ConnectionState.Failed(
                            SshException.PortForwardFailed("SSH port forward stopped: ${error.message}", error),
                        )
                    }
                } catch (error: Exception) {
                    mutableConnectionState.value = SshClient.ConnectionState.Failed(
                        SshException.PortForwardFailed("SSH port forward failed: ${error.message}", error),
                    )
                }
            }

            started.await()
            withTimeout(FORWARD_START_TIMEOUT_MS) {
                while (!localForwarder.isRunning) delay(10)
            }
            activeForwarders[localForwarder] = job

            AppResult.Success(object : PortForward {
                override val localPort: Int = localPort

                override suspend fun close() {
                    withContext(Dispatchers.IO) {
                        try {
                            localForwarder.close()
                        } catch (_: Exception) {
                        } finally {
                            activeForwarders.remove(localForwarder)
                            job.cancelAndJoin()
                        }
                    }
                }
            })
        } catch (error: Exception) {
            try {
                forwarder?.close()
            } catch (_: Exception) {
            }
            try {
                serverSocket?.close()
            } catch (_: Exception) {
            }
            failure(SshException.PortForwardFailed("Could not create SSH port forward: ${error.message}", error))
        }
    }

    override suspend fun reconnect(): AppResult<Unit> {
        val info = lastConnectionInfo
            ?: return AppResult.Failure(AppError.Unexpected("No previous SSH connection is available"))
        val config = keepAliveSettings
        val attempts = config.maxRetries.coerceAtLeast(1)
        var lastFailure: AppResult.Failure? = null

        repeat(attempts) { index ->
            val attempt = index + 1
            mutableConnectionState.value = SshClient.ConnectionState.Reconnecting(attempt, attempts)
            val result = connect(info, { false }, config)
            if (result is AppResult.Success) return result
            lastFailure = result as? AppResult.Failure
            if (attempt < attempts) delay((2_000L * attempt).coerceAtMost(10_000L))
        }

        return lastFailure ?: AppResult.Failure(AppError.Unexpected("SSH reconnect failed"))
    }

    private fun authenticate(
        client: SSHClient,
        username: String,
        credentials: SshCredentials,
    ) {
        when (credentials) {
            is SshCredentials.Password -> {
                client.authPassword(username, credentials.value.toCharArray())
            }

            is SshCredentials.PrivateKey -> {
                val keyText = credentials.keyData.toString(Charsets.UTF_8)
                val passphrase = credentials.passphrase?.toCharArray()
                val passwordFinder = object : PasswordFinder {
                    override fun reqPassword(resource: Resource<*>): CharArray? =
                        passphrase?.clone()

                    override fun shouldRetry(resource: Resource<*>): Boolean = false
                }

                try {
                    val provider = client.loadKeys(keyText, null, passwordFinder)
                    client.authPublickey(username, provider)
                } finally {
                    passphrase?.fill('\u0000')
                }
            }
        }
    }

    private fun getSftpClient(client: SSHClient): SFTPClient =
        sftpClient ?: client.newSFTPClient().also { sftpClient = it }

    private fun connectedClientOrNull(): SSHClient? =
        sshClient?.takeIf { it.isConnected && it.isAuthenticated }

    private fun closeActiveResources() {
        activeForwarders.entries.toList().forEach { (forwarder, job) ->
            try {
                forwarder.close()
            } catch (_: Exception) {
            }
            job.cancel()
            activeForwarders.remove(forwarder)
        }

        try {
            sftpClient?.close()
        } catch (_: Exception) {
        }
        sftpClient = null

        try {
            sshClient?.disconnect()
        } catch (_: Exception) {
        }
        sshClient = null
    }

    private fun failure(error: SshException): AppResult.Failure =
        AppResult.Failure(AppError.Unexpected(error.message ?: "SSH operation failed", error))

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val SOCKET_TIMEOUT_MS = 30_000
        private const val FORWARD_START_TIMEOUT_MS = 1_000L

        internal fun sha256Hex(data: ByteArray): String =
            MessageDigest.getInstance("SHA-256")
                .digest(data)
                .joinToString("") { "%02x".format(it) }
    }
}
