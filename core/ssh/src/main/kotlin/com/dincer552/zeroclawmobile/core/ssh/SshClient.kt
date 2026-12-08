package com.dincer552.zeroclawmobile.core.ssh

import com.dincer552.zeroclawmobile.core.common.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * Result of an SSH command execution.
 */
data class SshCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

/**
 * Result of an SFTP file upload.
 */
data class SftpUploadResult(
    val remotePath: String,
    val bytesTransferred: Long,
)

/**
 * Active local port forwarding. Call [close] to tear down the forwarded tunnel.
 */
interface PortForward {
    /** Local port that accepts connections and forwards them to the remote host:port. */
    val localPort: Int
    suspend fun close()
}

/**
 * Configuration for SSH keep-alive mechanism.
 */
data class KeepAliveConfig(
    val enabled: Boolean = true,
    val intervalSeconds: Int = 30,
    val maxRetries: Int = 3,
)

/**
 * Abstraction over an SSH transport. Implementations must never log credentials,
 * private keys, or secrets. All network/blocking work is suspend-safe and must
 * be called from coroutines.
 */
interface SshClient {
    /** Whether the client is currently connected. */
    val isConnected: Boolean

    /**
     * Connect to the SSH server. On first connection for a given host+port,
     * [onUntrustedHostKey] is invoked with the observed [SshHostKey]; the caller
     * must approve it before the connection proceeds. On subsequent connections,
     * a changed host key raises [SshException.HostKeyMismatch].
     */
    suspend fun connect(
        info: SshConnectionInfo,
        onUntrustedHostKey: suspend (hostKey: SshHostKey) -> Boolean,
        keepAliveConfig: KeepAliveConfig = KeepAliveConfig(),
    ): AppResult<Unit>

    /**
     * Disconnect and release all SSH resources (channels, port forwards, sockets).
     */
    suspend fun disconnect(): AppResult<Unit>

    /**
     * Execute a read-only or write command on the remote host. Never interpolate
     * arbitrary user text into [command]; use fixed templates with escaped args.
     */
    suspend fun executeCommand(command: String, timeoutMillis: Long = 30_000): AppResult<SshCommandResult>

    /**
     * Upload a local file to the remote host over SFTP. The remote file is
     * created with restrictive permissions (0600) where the OS permits.
     */
    suspend fun uploadFile(localPath: String, remotePath: String): AppResult<SftpUploadResult>

    /**
     * Download a remote file to a local path over SFTP.
     */
    suspend fun downloadFile(remotePath: String, localPath: String): AppResult<Unit>

    /**
     * Create a local port forward: localPort -> remoteHost:remotePort through
     * the SSH tunnel. Returns a [PortForward] to manage the tunnel lifecycle.
     */
    suspend fun createPortForward(
        remoteHost: String,
        remotePort: Int,
        bindAddress: String = "127.0.0.1",
    ): AppResult<PortForward>

    /** Observe connection state changes. */
    val connectionState: Flow<ConnectionState>

    /** Current keep-alive configuration. */
    val keepAliveConfig: KeepAliveConfig

    /** Reconnect with the same connection info if disconnected unexpectedly. */
    suspend fun reconnect(): AppResult<Unit>

    sealed interface ConnectionState {
        object Disconnected : ConnectionState
        object Connecting : ConnectionState
        data class AwaitingHostKey(val hostKey: SshHostKey) : ConnectionState
        object Connected : ConnectionState
        data class Failed(val exception: SshException) : ConnectionState
        data class Reconnecting(val attempt: Int, val maxAttempts: Int) : ConnectionState
    }
}