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
    private var secretStore: SecretStore? = null
    private var sshClient: SshClient? = null

    fun initialize(context: Context) {
        if (secretStore == null) {
            secretStore = KeystoreSecretStore(context.applicationContext)
        }
        if (sshClient == null) {
            sshClient = SshClientImpl(secretStore!!)
        }
    }

    val secretStore: SecretStore
        get() = secretStore ?: error("SshAppContainer not initialized. Call initialize(Context) first.")

    val sshClient: SshClient
        get() = sshClient ?: error("SshAppContainer not initialized. Call initialize(Context) first.")
}