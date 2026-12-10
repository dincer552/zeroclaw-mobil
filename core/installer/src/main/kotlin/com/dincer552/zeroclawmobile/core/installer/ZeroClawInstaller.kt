package com.dincer552.zeroclawmobile.core.installer

import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.model.InstallationState
import com.dincer552.zeroclawmobile.core.model.PreflightCheck
import com.dincer552.zeroclawmobile.core.model.PreflightReport
import com.dincer552.zeroclawmobile.core.model.PreflightStatus
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ZeroClaw installer that performs the complete installation process on a remote server.
 * Discovers server environment, downloads and verifies ZeroClaw binary, installs it,
 * configures systemd service, and starts the Gateway.
 */
class ZeroClawInstaller(
    private val sshClient: SshClient,
    private val serverProfile: ServerProfile,
) {

    /** Current installation state for UI updates. */
    var onStateChange: ((InstallationState, String?) -> Unit)? = null

    /** ZeroClaw GitHub repository for releases. */
    private val githubRepo = "zeroclaw/zeroclaw"

    private val ops = InstallerOps(sshClient, serverProfile)

    /** Install ZeroClaw on the remote server. */
    suspend fun install(): AppResult<Unit> = withContext(Dispatchers.Default) {
        updateState(InstallationState.RUNNING, "Starting preflight checks...")

        val preflightResult = runPreflightChecks()
        if (preflightResult is AppResult.Failure) {
            updateState(InstallationState.FAILED, "Preflight checks failed")
            return@withContext preflightResult
        }
        val preflightReport = (preflightResult as AppResult.Success).value
        if (preflightReport.checks.any { it.status == PreflightStatus.BLOCKED }) {
            val blocked = preflightReport.checks.filter { it.status == PreflightStatus.BLOCKED }
            updateState(InstallationState.FAILED, "Blocked: ${blocked.joinToString { it.summary }}")
            return@withContext AppResult.Failure(AppError.Unexpected("Preflight blocked: ${blocked.joinToString { it.summary }}"))
        }

        updateState(InstallationState.RUNNING, "Detecting ZeroClaw version...")

        val existingVersion = detectExistingVersion()
        updateState(InstallationState.RUNNING, "Existing version: ${existingVersion ?: "none"}")

        val releaseInfo = fetchLatestRelease()
        if (releaseInfo is AppResult.Failure) {
            updateState(InstallationState.FAILED, "Failed to fetch release info")
            return@withContext releaseInfo
        }
        val (version, downloadUrl, checksum) = (releaseInfo as AppResult.Success).value

        updateState(InstallationState.RUNNING, "Downloading ZeroClaw $version...")

        val binaryPath = ops.downloadBinary(version, downloadUrl, checksum)
        if (binaryPath is AppResult.Failure) {
            updateState(InstallationState.FAILED, "Binary download/verification failed")
            return@withContext binaryPath
        }

        updateState(InstallationState.RUNNING, "Installing ZeroClaw binary...")

        val installResult = ops.installBinary((binaryPath as AppResult.Success).value, version)
        if (installResult is AppResult.Failure) {
            updateState(InstallationState.FAILED, "Binary installation failed")
            return@withContext installResult
        }

        updateState(InstallationState.RUNNING, "Configuring systemd service...")

        val configResult = ops.configService(version)
        if (configResult is AppResult.Failure) {
            updateState(InstallationState.FAILED, "Service configuration failed")
            return@withContext configResult
        }

        updateState(InstallationState.RUNNING, "Starting ZeroClaw service...")

        val startResult = ops.startService()
        if (startResult is AppResult.Failure) {
            updateState(InstallationState.FAILED, "Service start failed")
            return@withContext startResult
        }

        updateState(InstallationState.RUNNING, "Verifying installation...")

        val verifyResult = ops.verifyInstall(version)
        if (verifyResult is AppResult.Failure) {
            updateState(InstallationState.FAILED, "Installation verification failed")
            return@withContext verifyResult
        }

        updateState(InstallationState.SUCCEEDED, "ZeroClaw $version installed and running")
        AppResult.Success(Unit)
    }

    /** Rollback installation on failure. */
    suspend fun rollback(): AppResult<Unit> = withContext(Dispatchers.Default) {
        try {
            sshClient.executeCommand("sudo systemctl stop zeroclaw 2>/dev/null || true")
            sshClient.executeCommand("sudo rm -f /usr/local/bin/zeroclaw")
            sshClient.executeCommand("sudo rm -f /etc/systemd/system/zeroclaw.service")
            sshClient.executeCommand("sudo systemctl daemon-reload")
            updateState(InstallationState.FAILED, "Rollback completed")
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("Rollback failed: ${e.message}", e))
        }
    }

    private fun updateState(state: InstallationState, message: String?) {
        onStateChange?.invoke(state, message)
    }

    private suspend fun runPreflightChecks(): AppResult<PreflightReport> = withContext(Dispatchers.Default) {
        val checks = mutableListOf<PreflightCheck>()

        val osResult = sshClient.executeCommand("cat /etc/os-release | grep ^ID= | cut -d= -f2 | tr -d '\"'")
        if (osResult is AppResult.Success) {
            val os = osResult.value.stdout.trim()
            if (os in listOf("ubuntu", "debian", "fedora", "centos", "rhel", "almalinux", "rocky")) {
                checks.add(PreflightCheck("os", PreflightStatus.PASS, "Supported OS: $os"))
            } else {
                checks.add(PreflightCheck("os", PreflightStatus.WARNING, "Untested OS: $os (may work)"))
            }
        } else {
            checks.add(PreflightCheck("os", PreflightStatus.BLOCKED, "Cannot detect OS"))
        }

        val archResult = sshClient.executeCommand("uname -m")
        if (archResult is AppResult.Success) {
            val arch = archResult.value.stdout.trim()
            if (arch in listOf("x86_64", "aarch64", "arm64")) {
                checks.add(PreflightCheck("arch", PreflightStatus.PASS, "Supported architecture: $arch"))
            } else {
                checks.add(PreflightCheck("arch", PreflightStatus.BLOCKED, "Unsupported architecture: $arch"))
            }
        } else {
            checks.add(PreflightCheck("arch", PreflightStatus.BLOCKED, "Cannot detect architecture"))
        }

        val cpuResult = sshClient.executeCommand("nproc")
        if (cpuResult is AppResult.Success) {
            val cores = cpuResult.value.stdout.trim().toIntOrNull() ?: 0
            if (cores >= 2) {
                checks.add(PreflightCheck("cpu", PreflightStatus.PASS, "CPU cores: $cores"))
            } else {
                checks.add(PreflightCheck("cpu", PreflightStatus.WARNING, "Only $cores CPU core(s), 2+ recommended"))
            }
        } else {
            checks.add(PreflightCheck("cpu", PreflightStatus.WARNING, "Cannot detect CPU cores"))
        }

        val ramResult = sshClient.executeCommand("free -m | awk '/^Mem:/{print $2}'")
        if (ramResult is AppResult.Success) {
            val ramMb = ramResult.value.stdout.trim().toIntOrNull() ?: 0
            if (ramMb >= 2048) {
                checks.add(PreflightCheck("ram", PreflightStatus.PASS, "RAM: ${ramMb}MB"))
            } else if (ramMb >= 1024) {
                checks.add(PreflightCheck("ram", PreflightStatus.WARNING, "RAM: ${ramMb}MB (2GB+ recommended)"))
            } else {
                checks.add(PreflightCheck("ram", PreflightStatus.BLOCKED, "RAM: ${ramMb}MB (insufficient)"))
            }
        } else {
            checks.add(PreflightCheck("ram", PreflightStatus.WARNING, "Cannot detect RAM"))
        }

        val diskResult = sshClient.executeCommand("df -BM / | awk 'NR==2 {print $4}' | sed 's/M//'")
        if (diskResult is AppResult.Success) {
            val diskMb = diskResult.value.stdout.trim().toIntOrNull() ?: 0
            if (diskMb >= 2048) {
                checks.add(PreflightCheck("disk", PreflightStatus.PASS, "Free disk: ${diskMb}MB"))
            } else if (diskMb >= 1024) {
                checks.add(PreflightCheck("disk", PreflightStatus.WARNING, "Free disk: ${diskMb}MB (2GB+ recommended)"))
            } else {
                checks.add(PreflightCheck("disk", PreflightStatus.BLOCKED, "Free disk: ${diskMb}MB (insufficient)"))
            }
        } else {
            checks.add(PreflightCheck("disk", PreflightStatus.WARNING, "Cannot detect disk space"))
        }

        val sudoResult = sshClient.executeCommand("sudo -n true 2>&1")
        if (sudoResult is AppResult.Success) {
            checks.add(PreflightCheck("sudo", PreflightStatus.PASS, "Passwordless sudo available"))
        } else {
            checks.add(PreflightCheck("sudo", PreflightStatus.BLOCKED, "Passwordless sudo not configured"))
        }

        val pkgResult = sshClient.executeCommand("which curl tar systemctl sha256sum")
        if (pkgResult is AppResult.Success) {
            checks.add(PreflightCheck("packages", PreflightStatus.PASS, "Required tools available"))
        } else {
            checks.add(PreflightCheck("packages", PreflightStatus.WARNING, "Some tools missing"))
        }

        AppResult.Success(PreflightReport(checks))
    }

    private suspend fun detectExistingVersion(): String? = withContext(Dispatchers.Default) {
        val result = sshClient.executeCommand("zeroclaw --version 2>/dev/null || echo 'not found'")
        if (result is AppResult.Success) {
            val output = result.value.stdout.trim()
            if (output != "not found" && output.isNotBlank()) {
                return@withContext output
            }
        }
        return@withContext null
    }

    private suspend fun fetchLatestRelease(): AppResult<Triple<String, String, String>> = withContext(Dispatchers.Default) {
        try {
            val result = sshClient.executeCommand(
                "curl -sL https://api.github.com/repos/$githubRepo/releases/latest | " +
                "grep -E '\"tag_name\"|browser_download_url.*linux.*(x86_64|aarch64|arm64)\"' | head -2"
            )

            if (result is AppResult.Failure) return@withContext AppResult.Failure(result.error)

            val output = (result as AppResult.Success).value.stdout.trim()
            if (output.isBlank()) return@withContext AppResult.Failure(AppError.Unexpected("No release found"))

            val lines = output.lines()
            val version = lines.firstOrNull { it.contains("tag_name") }?.let { it.split("\"")[3].removePrefix("v") }
                ?: return@withContext AppResult.Failure(AppError.Unexpected("Cannot parse version"))
            val downloadUrl = lines.firstOrNull { it.contains("browser_download_url") }?.let { it.split("\"")[3] }
                ?: return@withContext AppResult.Failure(AppError.Unexpected("Cannot parse download URL"))

            AppResult.Success(Triple(version, downloadUrl, ""))
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unexpected("Failed to fetch release: ${e.message}", e))
        }
    }
}
