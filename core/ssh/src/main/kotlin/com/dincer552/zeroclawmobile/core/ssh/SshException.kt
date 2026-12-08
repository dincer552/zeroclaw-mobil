package com.dincer552.zeroclawmobile.core.ssh

/**
 * Base exception for all SSH client errors.
 */
sealed class SshException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class ConnectionFailed(message: String, cause: Throwable? = null) :
        SshException(message, cause)

    class AuthenticationFailed(message: String, cause: Throwable? = null) :
        SshException(message, cause)

    class HostKeyMismatch(
        val savedFingerprint: String,
        val receivedFingerprint: String,
        cause: Throwable? = null,
    ) : SshException(
        "Host key changed: saved $savedFingerprint, received $receivedFingerprint",
        cause,
    )

    class HostKeyNotTrusted(val fingerprint: String) :
        SshException("Host key not trusted: $fingerprint")

    class CommandExecutionFailed(
        val exitCode: Int?,
        val stderr: String,
        cause: Throwable? = null,
    ) : SshException("Command failed (exit=$exitCode): $stderr", cause)

    class SftpFailed(message: String, cause: Throwable? = null) : SshException(message, cause)

    class PortForwardFailed(message: String, cause: Throwable? = null) : SshException(message, cause)

    class Timeout(message: String, cause: Throwable? = null) : SshException(message, cause)

    class NotConnected(message: String = "SSH client is not connected") : SshException(message)

    class InvalidKeyFormat(message: String) : SshException(message)

    class Unexpected(message: String, cause: Throwable? = null) : SshException(message, cause)
}
