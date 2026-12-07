package com.dincer552.zeroclawmobile.core.model

data class ServerProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    val authenticationType: SshAuthenticationType,
    /** Reference to the encrypted password secret in Keystore (password auth only). */
    val passwordSecretId: String? = null,
    /** Reference to the encrypted private key secret in Keystore (private key auth only). */
    val privateKeySecretId: String? = null,
    /** Reference to the encrypted private key passphrase secret in Keystore. */
    val passphraseSecretId: String? = null,
    /** SHA-256 fingerprint of the pinned host key, if trusted. */
    val hostKeyFingerprint: String? = null,
) {
    init {
        require(id.isNotBlank())
        require(name.isNotBlank())
        require(host.isNotBlank())
        require(port in 1..65_535)
        require(username.isNotBlank())
    }
}

enum class SshAuthenticationType {
    PASSWORD,
    PRIVATE_KEY,
}

data class HostFingerprint(
    val algorithm: String,
    val value: String,
)
