# ZeroClaw Mobile — SSH Installer Architecture

## Product model

Each customer supplies and owns their own Linux VM/VPS. The Android app provisions ZeroClaw onto that machine over SSH, gathers ZeroClaw configuration through native mobile screens, writes configuration safely on the VM, starts/verifies the service and then uses the installed Gateway.

This is an installer + configuration wizard + agent client, not merely a remote chat client.

## End-to-end flow

```
APK first launch
   |
   v
SSH profile entry
   |
   v
Host-key fingerprint verification
   |
   v
SSH connection test
   |
   v
Read-only server preflight
   |
   v
Installation plan + explicit user approval
   |
   v
Backup + ZeroClaw install/update
   |
   v
In-app provider/model/API credential wizard
   |
   v
Validate inputs + generate protected config on VM
   |
   v
Start/restart systemd service + health checks
   |
   v
Pair device + SSH local port-forward
   |
   v
Chat / sessions / live tool events / abort
```

## Android layers

### Phase 1 modules

- `app`: Android manifest, app entry point and feature/navigation composition.
- `core/model`: transport-independent server, SSH auth, fingerprint, preflight, installation, provider, session/chat, task and Gateway types.
- `core/common`: typed result and SSH input validation.
- `core/designsystem`: Material 3 light/dark theme and reusable connection/task status UI.
- `core/navigation`: route and primary navigation definitions.
- `core/security`: secret-storage contract only; no Keystore implementation yet.
- `feature/onboarding`: welcome and SSH input UI; local validation only.
- `feature/setup`: setup steps shown as pending.
- `feature/configuration`: provider/model/key placeholder UI; no catalogue, persistence or transmission.
- `feature/chat`: empty chat UI; Gateway, WebSocket and Stop are not connected.
- `feature/tasks`: empty session state and task status legend.
- `feature/server`: profile/version/health placeholders; no live server data.

Phase 1 modules are complete. Phase 2 implemented SSH connectivity behind the following boundaries:

- `core/ssh`: `SshClient` interface and sshj implementation; host-key fingerprint SHA-256 verification/pinning, command execution, SFTP upload/download, local port forwarding, connection lifecycle via `StateFlow`.
- `core/security`: `SecretStore` interface plus `KeystoreSecretStore` (AES-256-GCM via Android Keystore) for encrypting SSH passwords, private keys, passphrases, and host key fingerprints.
- `core/model`: `ServerProfile` extended with encrypted credential secret IDs and pinned host key fingerprint; `SshAuthenticationType`, `SshHostKey`, `SshCredentials`.
- `feature/onboarding`: SSH connection form now attempts real SSH connections, displays host key fingerprint for user approval, and persists encrypted credentials.

Future phases (not implemented in Phase 2):
- `core/installer`: OS detection, capability checks, preflight report, plan generation, install execution, progress events, backup and rollback (Phase 3).
- `feature/setup`: progress and approval UI; display exactly what is about to change (Phase 3).
- `feature/configuration`: provider/model, endpoint, API key and other schema-supported configuration (Phase 4).
- `core/zeroclaw`: installed-version discovery, config schema adapter, service management, health checks, pairing, REST and WebSocket (Phase 5).
- `feature/chat`: sessions, streaming chat, tool activity, approvals and Stop (Phase 5).

All network/SSH operations belong in repositories/use-cases, never inside Compose UI functions. Use coroutine cancellation and observable progress state. Do not keep an SSH shell open unnecessarily.

## SSH onboarding

Required fields:
- hostname/IP
- SSH port (default 22)
- Linux username
- authentication method: password or imported private key
- private-key passphrase if needed
- optional profile name

Security rules:
- Show SHA-256 host-key fingerprint on first connection and require user confirmation.
- Pin the accepted host key; if it changes, stop and show a blocking warning.
- Use encrypted Android Keystore-backed storage for credentials.
- Never log passwords, key material, passphrases, pairing codes or command output that may contain secrets.
- Do not store credentials in plain SharedPreferences, local files or backup exports.
- Avoid sending credentials to any service other than the SSH host entered by the user.

## Read-only preflight

Before installation, inspect:
- OS distribution/version and CPU architecture
- sudo/root capability
- available disk and memory
- package manager and required tools
- existing ZeroClaw executable/version
- existing config and systemd unit
- current gateway bind/port and port conflicts
- network access to the official installation source
- whether this user already has a running ZeroClaw deployment

Preflight must not modify the machine. If an existing installation is detected, default to inspect/adopt rather than overwrite. Unsupported OS, insufficient disk, missing privileges or inaccessible download sources must stop the process with actionable guidance.

## Installer engine

Installer stages:
1. Resolve the official ZeroClaw installation procedure for the target OS/architecture and pin/verify the selected release or checksum where upstream supports it.
2. Present exact commands, packages, target paths, services and config changes as a human-readable plan.
3. Obtain explicit approval.
4. Create timestamped backups of files that will be modified.
5. Install only required packages and ZeroClaw using official/trusted upstream sources.
6. Use a dedicated unprivileged service account where supported and appropriate.
7. Create systemd unit/config directories with restrictive ownership and permissions.
8. Keep Gateway bound to loopback by default. Do not open firewall ports or modify Cloudflare/DNS.
9. Verify binary version, service status and local health.
10. On failure, stop the partial deployment and offer rollback. Never delete a pre-existing healthy deployment as an automatic rollback action.

Commands must be generated from validated templates and known operations, not interpolated from arbitrary user text. Avoid shell injection. Prefer fixed scripts uploaded through SFTP and executed with strict arguments, or carefully escaped commands with a reviewed allowlist. Every step must emit structured progress and a sanitized result.

The installer must be idempotent. Re-running it must detect healthy state and avoid reinstalling/replacing files unnecessarily.

## Configuration wizard

Do not invent a static list of providers or config keys. Inspect the installed ZeroClaw version's official configuration schema/reference and supported providers/models. The app should present only fields supported by that installed version.

Typical fields may include:
- provider
- model
- base URL / endpoint when required
- API key or provider credential
- agent alias/name
- workspace path
- gateway settings supported by the installed version
- optional tools/integrations

Configuration sequence:
1. User chooses provider.
2. App displays compatible model choices from verified provider metadata/schema.
3. User enters secret credential in a masked field.
4. Client validates required fields and format without logging the value.
5. Secret is sent only over the authenticated SSH connection.
6. On the VM, write/update config with restrictive permissions and atomic replacement.
7. Back up prior config before modification.
8. Validate config using ZeroClaw's supported validation mechanism (CLI/schema) before activation.
9. Restart service only after successful validation.
10. Run gateway health and provider/model connectivity checks where supported.
11. Clear transient secret values from UI state after successful save where practical.

Never put provider API keys in APK assets, Git, crash reports, analytics, terminal history or ordinary logs. Do not echo secrets in command output. Prefer SFTP upload to a protected temporary file or stdin-based input over command-line arguments. Use atomic rename and restrictive permissions.

## Gateway connection after install

- Gateway listens on loopback by default.
- Android creates an SSH local port-forward to the Gateway port discovered from the installed config/service.
- Pairing follows the installed ZeroClaw version's documented pairing flow.
- Bearer token is stored encrypted using Android Keystore.
- REST calls and WebSocket chat use the forwarded localhost endpoint.
- Keep one WebSocket per selected session; close it on session switch/disconnect.
- Stop must call the installed Gateway's real abort operation and confirm the result.
- Do not require a public Gateway port or separate cloud backend for the basic product.

Cloudflare Tunnel can be a later optional connection transport, but it is not a prerequisite for first-run installation.

## Existing installations and upgrades

If ZeroClaw already exists:
- show version, service, config path, health and detected provider without revealing secret values
- offer Connect to existing, Repair, Upgrade or Reconfigure as separate explicit actions
- back up before repair/upgrade/reconfiguration
- never overwrite a working configuration without confirmation
- support rollback to the previous binary/config where technically possible

## Testing

Use disposable Linux VMs for destructive installer tests, never the owner's production server.

Required cases:
- clean supported Ubuntu install
- supported alternate architecture
- no sudo privileges
- insufficient disk
- network/download failure
- interrupted SSH connection
- SSH host-key changed
- existing healthy ZeroClaw
- malformed provider config
- invalid API key
- service fails to start
- rollback after partial install
- reinstall/idempotency
- SSH tunnel reconnect and app background/foreground
- chat history, WebSocket streaming and real abort

## Non-goals

- No Azure resource creation/billing or cloud VM provisioning. User supplies a reachable VM.
- No general-purpose SSH terminal as the primary screen.
- No public Gateway exposure.
- No mandatory GitHub App broker for basic installation/chat.
- No automatic destructive changes to an existing server.
