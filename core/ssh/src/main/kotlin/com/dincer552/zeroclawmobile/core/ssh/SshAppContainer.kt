package com.dincer552.zeroclawmobile.core.ssh

import android.content.Context
import com.dincer552.zeroclawmobile.core.security.KeystoreSecretStore
import com.dincer552.zeroclawmobile.core.security.SecretStore

/**
 * Holds long-lived SSH dependencies (SecretStore, SshClient) initialized once
 * from the Android Context. Lives in core:ssh so feature modules can access
 * it without depending on the app module.
 */
object SshAppContainer {
    private var _secretStore: SecretStore? = null
    private var _sshClient: SshClient? = null

    fun initialize(context: Context) {
        if (_secretStore == null) {
            _secretStore = KeystoreSecretStore(context.applicationContext)
        }
        if (_sshClient == null) {
            _sshClient = SshClientImpl(_secretStore!!)
        }
    }

    val secretStore: SecretStore
        get() = _secretStore ?: error("SshAppContainer not initialized. Call initialize(Context) first.")

    val sshClient: SshClient
        get() = _sshClient ?: error("SshAppContainer not initialized. Call initialize(Context) first.")
}