package com.dincer552.zeroclawmobile.core.installer

import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class InstallerOps(
    private val ssh: SshClient,
    private val profile: ServerProfile,
) {

    suspend fun downloadBinary(version: String, url: String, checksum: String): AppResult<String> = withContext(Dispatchers.Default) {
        val path = "/tmp/zeroclaw-$version"
        val r = ssh.executeCommand("curl -fL -o $path '$url' && chmod +x $path")
        if (r is AppResult.Failure) return@withContext AppResult.Failure(AppError.Unexpected("Download failed: ${r.error}"))
        if (checksum.isNotBlank()) {
            val c = ssh.executeCommand("sha256sum $path | awk '{print \$1}'")
            if (c is AppResult.Success && c.value.stdout.trim().lowercase() != checksum.lowercase()) {
                ssh.executeCommand("rm -f $path")
                return@withContext AppResult.Failure(AppError.Unexpected("Checksum mismatch"))
            }
        }
        val t = ssh.executeCommand("$path --version")
        if (t !is AppResult.Success || t.value.stdout.trim().isBlank()) {
            ssh.executeCommand("rm -f $path")
            return@withContext AppResult.Failure(AppError.Unexpected("Binary test failed"))
        }
        AppResult.Success(path)
    }

    suspend fun installBinary(path: String, version: String): AppResult<Unit> = withContext(Dispatchers.Default) {
        val r = ssh.executeCommand("sudo mv $path /usr/local/bin/zeroclaw && sudo chmod 755 /usr/local/bin/zeroclaw")
        if (r is AppResult.Failure) return@withContext AppResult.Failure(AppError.Unexpected("Install failed: ${r.error}"))
        val v = ssh.executeCommand("zeroclaw --version")
        if (v !is AppResult.Success || !v.value.stdout.contains(version)) return@withContext AppResult.Failure(AppError.Unexpected("Version verify failed"))
        AppResult.Success(Unit)
    }

    suspend fun configService(version: String): AppResult<Unit> = withContext(Dispatchers.Default) {
        val port = getGatewayPort()
        val svc = """
            [Unit]
            Description=ZeroClaw Agent
            After=network.target
            [Service]
            Type=simple
            User=${profile.username}
            WorkingDirectory=/home/${profile.username}
            ExecStart=/usr/local/bin/zeroclaw serve --gateway-port $port
            Restart=on-failure
            RestartSec=5
            StandardOutput=journal
            StandardError=journal
            [Install]
            WantedBy=multi-user.target
        """.trimIndent()
        val w = ssh.executeCommand("echo '${vc(svc)}' | sudo tee /etc/systemd/system/zeroclaw.service > /dev/null")
        if (w is AppResult.Failure) return@withContext AppResult.Failure(AppError.Unexpected("Service write failed: ${w.error}"))
        val r = ssh.executeCommand("sudo systemctl daemon-reload")
        if (r is AppResult.Failure) return@withContext AppResult.Failure(AppError.Unexpected("Daemon reload failed: ${r.error}"))
        val e = ssh.executeCommand("sudo systemctl enable zeroclaw")
        if (e is AppResult.Failure) return@withContext AppResult.Failure(AppError.Unexpected("Enable failed: ${e.error}"))
        AppResult.Success(Unit)
    }

    private fun vc(s: String): String = s.replace("'", "'\\''")

    suspend fun getGatewayPort(): Int = withContext(Dispatchers.Default) {
        val r = ssh.executeCommand("cat ~/.config/zeroclaw/config.toml 2>/dev/null | grep gateway_port | cut -d= -f2 | tr -d ' '")
        if (r is AppResult.Success) {
            val p = r.value.stdout.trim().toIntOrNull()
            if (p != null && p in 1..65535) return@withContext p
        }
        return@withContext 42617
    }

    suspend fun startService(): AppResult<Unit> = withContext(Dispatchers.Default) {
        val r = ssh.executeCommand("sudo systemctl start zeroclaw")
        if (r is AppResult.Failure) return@withContext AppResult.Failure(AppError.Unexpected("Start failed: ${r.error}"))
        var active = false
        repeat(10) {
            kotlinx.coroutines.delay(1000)
            val s = ssh.executeCommand("systemctl is-active zeroclaw")
            if (s is AppResult.Success && s.value.stdout.trim() == "active") active = true
        }
        if (active) AppResult.Success(Unit) else AppResult.Failure(AppError.Unexpected("Service not active in time"))
    }

    suspend fun verifyInstall(version: String): AppResult<Unit> = withContext(Dispatchers.Default) {
        val s = ssh.executeCommand("systemctl is-active zeroclaw")
        if (s !is AppResult.Success || s.value.stdout.trim() != "active") return@withContext AppResult.Failure(AppError.Unexpected("Service not active"))
        val v = ssh.executeCommand("zeroclaw --version")
        if (v !is AppResult.Success || !v.value.stdout.contains(version)) return@withContext AppResult.Failure(AppError.Unexpected("Version mismatch"))
        val p = getGatewayPort()
        val g = ssh.executeCommand("ss -tlnp | grep :$p")
        if (g !is AppResult.Success || g.value.stdout.trim().isBlank()) return@withContext AppResult.Failure(AppError.Unexpected("Gateway not on port $p"))
        AppResult.Success(Unit)
    }
}