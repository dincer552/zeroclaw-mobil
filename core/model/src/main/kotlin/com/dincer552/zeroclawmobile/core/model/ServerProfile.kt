package com.dincer552.zeroclawmobile.core.model

data class ServerProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    val authenticationType: SshAuthenticationType,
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
