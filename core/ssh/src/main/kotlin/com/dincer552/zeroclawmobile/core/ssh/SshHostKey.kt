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

    // ByteArray fields compare by reference in generated equals/hashCode; compare by content instead.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SshHostKey) return false
        return host == other.host &&
            port == other.port &&
            algorithm == other.algorithm &&
            keyData.contentEquals(other.keyData) &&
            fingerprintSha256 == other.fingerprintSha256
    }

    override fun hashCode(): Int {
        var result = host.hashCode()
        result = 31 * result + port
        result = 31 * result + algorithm.hashCode()
        result = 31 * result + keyData.contentHashCode()
        result = 31 * result + fingerprintSha256.hashCode()
        return result
    }
}