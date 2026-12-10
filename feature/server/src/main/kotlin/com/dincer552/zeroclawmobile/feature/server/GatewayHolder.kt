package com.dincer552.zeroclawmobile.feature.server

import com.dincer552.zeroclawmobile.core.gateway.GatewayClient
import com.dincer552.zeroclawmobile.core.ssh.SshAppContainer

/**
 * Holds the GatewayClient instance for access from other modules.
 * The server agent creates and initializes this holder.
 */
object GatewayHolder {
    @Volatile
    var client: GatewayClient? = null
}