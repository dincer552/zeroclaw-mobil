package com.dincer552.zeroclawmobile.core.ssh

/**
 * Base exception for all SSH client errors.
 */
sealed class SshException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    data class ConnectionFailed(val message: String, cause: Throwable? = null) :
        SshException(message, cause)
    data class AuthenticationFailed(val message: String, cause: Throwable? = null) :
        SshException(message, cause)
    data class HostKeyMismatch(
        val savedFingerprint: String,
        val receivedFingerprint: String,
        cause: Throwable? = null,
    ) : SshException(
        "Host key changed: saved $savedFingerprint, received $receivedFingerprint",
        cause,
    )
    data class HostKeyNotTrusted(
        val fingerprint: String,
    ) : SshException("Host key not trusted: $fingerprint")
    data class CommandExecutionFailed(
        val exitCode: Int?,
        val stderr: String,
        cause: Throwable? = null,
    ) : SshException("Command failed (exit=$exitCode): $stderr", cause)
    data class SftpFailed(val message: String, cause: Throwable? = null) :
        SshException(message, cause)
    data class PortForwardFailed(val message: String, cause: Throwable? = null) :
        SshException(message, cause)
    data class Timeout(val message: String, cause: Throwable? = null) :
        SshException(message, cause)
    data class NotConnected(val message: String = "SSH client is not connected") :
        SshException(message)
    data class InvalidKeyFormat(val message: String) : SshException(message)
    data class Unexpected(val message: String, cause: Throwable? = null) :
        SshException(message, cause)
}