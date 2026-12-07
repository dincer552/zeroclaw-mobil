package com.dincer552.zeroclawmobile.core.ssh

/**
 * SSH authentication credentials. Secrets are held only in transient memory
 * and must be persisted through [com.dincer552.zeroclawmobile.core.security.SecretStore].
 */
sealed interface SshCredentials {
    data class Password(val value: String) : SshCredentials
    data class PrivateKey(
        val keyData: ByteArray,
        val passphrase: String? = null,
    ) : SshCredentials
}