package com.dincer552.zeroclawmobile.core.ssh

/**
 * An SSH host key with its SHA-256 fingerprint, used for host-key pinning.
 */
data class SshHostKey(
    /** Host name or IP address the key was observed from. */
    val host: String,
    /** SSH port the key was observed on. */
    val port: Int,
    /** Host key algorithm (e.g. "ssh-rsa", "ssh-ed25519", "ecdsa-sha2-nistp256"). */
    val algorithm: String,
    /** Base64-encoded raw host key bytes. */
    val keyData: ByteArray,
    /** Lowercase hex SHA-256 fingerprint of the raw key bytes. */
    val fingerprintSha256: String,
) {
    fun fingerprintDisplay(): String =
        fingerprintSha256.chunked(2).joinToString(":") { it.uppercase() }
}