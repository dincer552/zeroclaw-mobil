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
    /** Human-readable description of the server (optional). */
    val description: String? = null,
    /** Connection type: Direct SSH, Local Network SSH, or VPN-enabled (Tailscale/VPN). */
    val connectionType: ConnectionType = ConnectionType.DIRECT,
    /** True if this profile is set as the default for app startup. */
    val isDefault: Boolean = false,
    /** Timestamp of the last successful connection attempt (epoch ms). */
    val lastConnectedAt: Long? = null,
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

/**
 * Transport path used to reach the SSH host.
 * Cloudflare Access and Gateway-only are part of the architecture but are not
 * supported in v1 and must never be offered as a working connection type.
 */
enum class ConnectionType {
    DIRECT,
    LOCAL_NETWORK,
    VPN,
    /** Reserved for future: Cloudflare Access tunnelled SSH. */
    CLOUDFLARE_ACCESS,
    /** Reserved for future: direct Gateway access without SSH. */
    GATEWAY_ONLY,
}

fun ConnectionType.label(): String = when (this) {
    ConnectionType.DIRECT -> "Direct SSH"
    ConnectionType.LOCAL_NETWORK -> "Local Network SSH"
    ConnectionType.VPN -> "Tailscale / VPN"
    ConnectionType.CLOUDFLARE_ACCESS -> "Cloudflare Access"
    ConnectionType.GATEWAY_ONLY -> "Gateway-only"
}

fun ConnectionType.isSupported(): Boolean = when (this) {
    ConnectionType.DIRECT, ConnectionType.LOCAL_NETWORK, ConnectionType.VPN -> true
    ConnectionType.CLOUDFLARE_ACCESS, ConnectionType.GATEWAY_ONLY -> false
}

data class HostFingerprint(
    val algorithm: String,
    val value: String,
)
