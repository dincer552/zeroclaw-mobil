package com.dincer552.zeroclawmobile.core.ssh

/**
 * All information needed to establish an SSH connection to a remote server.
 */
data class SshConnectionInfo(
    val host: String,
    val port: Int,
    val username: String,
    val credentials: SshCredentials,
)