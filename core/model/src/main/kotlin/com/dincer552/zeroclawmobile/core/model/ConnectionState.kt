package com.dincer552.zeroclawmobile.core.model

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class AwaitingHostKeyConfirmation(val fingerprint: HostFingerprint) : ConnectionState
    data object Connected : ConnectionState
    data class Failed(val reason: String) : ConnectionState
}

enum class GatewayConnectionState {
    UNKNOWN,
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FAILED,
}
