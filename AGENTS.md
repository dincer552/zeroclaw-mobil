# Repository Instructions

Read README.md, docs/ARCHITECTURE.md and docs/ZEROCLAW_IMPLEMENTATION_PROMPT.md before implementation.

## Product definition
- This app installs ZeroClaw on the user's own VM/VPS over SSH.
- First-run flow is SSH credentials → host-key verification → read-only preflight → user-approved install → in-app provider/model/API-key setup → config validation → service start/health check → SSH tunnel → agent chat.
- The installer and configuration wizard are core MVP features. Do not treat them as optional.
- The user supplies the VM. Do not implement cloud VM provisioning.
- GitHub App/repository management is optional future scope, not the first milestone.
- Do not turn this into a DYSSH clone, generic SSH terminal, VM monitoring dashboard or Azure cost manager.

## Security
- Verify and pin SSH host keys. Block unexpected changes.
- Store SSH credentials and Gateway pairing token using Android Keystore-backed encryption.
- Never commit/log credentials, provider API keys, pairing codes, PEMs, SSH private keys or signing keys.
- Transfer provider secrets over authenticated SSH without command-line args or shell history.
- Gateway binds to loopback; use SSH local port forwarding.
- Never modify existing server state without a visible plan, approval and backup.
- Detect/adopt existing ZeroClaw; never overwrite a healthy install automatically.
- Installer must be idempotent and have a safe rollback.

## Engineering
- Kotlin + Jetpack Compose.
- SSH, installer, config, Gateway and UI are separate layers.
- No network/SSH work inside Composables.
- Discover ZeroClaw version and config schema; do not invent provider/model options.
- Test destructive installation only on disposable VMs.
- Build Android on GitHub Actions hosted runners, not on the user's VM.
- A Stop button must call the real ZeroClaw abort mechanism.
