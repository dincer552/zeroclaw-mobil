package com.dincer552.zeroclawmobile.core.common

data class SshConnectionInputErrors(
    val host: String? = null,
    val port: String? = null,
    val username: String? = null,
) {
    val isValid: Boolean
        get() = host == null && port == null && username == null
}

object SshConnectionInputValidator {
    fun validate(host: String, portText: String, username: String): SshConnectionInputErrors {
        val port = portText.toIntOrNull()
        return SshConnectionInputErrors(
            host = if (host.isBlank()) "Enter a host or IP address." else null,
            port = when {
                port == null -> "Enter a numeric SSH port."
                port !in 1..65_535 -> "Port must be between 1 and 65535."
                else -> null
            },
            username = if (username.isBlank()) "Enter a Linux username." else null,
        )
    }
}
