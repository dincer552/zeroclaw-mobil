# ZeroClaw Mobile — SSH Installation and Configuration Master Prompt

Target repository: https://github.com/dincer552/zeroclaw-mobil

## Core mission — follow this product definition exactly

Build an Android application that installs and configures ZeroClaw on the user's own virtual server (VM/VPS) through SSH. The user downloads and installs the APK, opens it, enters SSH details, and the app performs a guided installation on that remote machine. After installation, the app asks for ZeroClaw's required setup values through native screens (provider, model, API key and other settings actually required by the installed ZeroClaw version), writes the configuration securely on the VM, starts the service and connects the user to their agent.

The app is NOT simply a chat client for a ZeroClaw instance that already exists. Remote installation and in-app configuration are the core product.

Read README.md, docs/ARCHITECTURE.md and this prompt before coding.

## User journey

1. User installs APK and opens it for the first time.
2. A setup wizard starts automatically.
3. User enters VM/VPS SSH hostname/IP, port, Linux username and chooses password or private-key authentication. Optional key passphrase is supported.
4. App connects over SSH, displays and pins the server host-key fingerprint, and tests authentication.
5. App performs read-only preflight: OS, architecture, sudo access, disk/RAM, package manager, network/download access, existing ZeroClaw version/service/config and port conflicts.
6. App displays a clear install plan, exact changes, paths, commands and service impact. User explicitly approves.
7. App backs up relevant files and installs ZeroClaw from the official/trusted upstream method for that OS/architecture. The install is idempotent and produces visible progress.
8. After installation, the app opens its ZeroClaw configuration wizard. It discovers the installed version's supported providers, models and config schema. User enters provider/model, API endpoint if needed, API key and other required options through the app UI.
9. App sends the config securely over SSH, validates it on the VM, backs up old config, writes atomically with restrictive permissions, restarts ZeroClaw and verifies health/provider connectivity.
10. App pairs with Gateway, creates an SSH local port-forward to the loopback Gateway and opens the chat.
11. User can chat, see sessions/history and live tool activity, approve tools when supported, and stop a running turn using the actual Gateway abort mechanism.
12. Settings allow reconnect, reconfigure provider/model, repair, upgrade, uninstall only app-managed components and disconnect.

## Product boundaries

IN SCOPE:
- SSH onboarding and connection profiles.
- SSH host-key verification/pinning.
- Remote OS/architecture/sudo/disk preflight.
- Safe ZeroClaw install, update/repair, service setup and rollback.
- In-app provider/model/API credential configuration based on the installed ZeroClaw version.
- Secure config write/validation and service restart.
- Gateway pairing and SSH port-forward.
- Agent chat, sessions, live events, approvals and real Stop.
- Server installation/health status.

NOT THE CORE PRODUCT:
- GitHub App integration, repo browser, Actions dashboard, PR management. Do not implement these before the SSH installer/configuration/chat vertical slice works. A GitHub integration may be considered later as an optional feature.
- VM provisioning, cloud billing or Azure resource management. The user supplies the VM.
- General-purpose terminal UI, VM CPU/RAM dashboards, TV remote, Hattrick or DYSSH feature cloning.
- Public exposure of the ZeroClaw Gateway.

## Technical direction

- Native Android, Kotlin, Jetpack Compose, Material 3.
- Separate package identity: com.dincer552.zeroclawmobile (verify availability).
- Android API 26 is a starting minimum; verify dependency compatibility.
- SSH library must support the required Android API levels, modern algorithms, host-key verification, SFTP and local port forwarding.
- Coroutines/Flow and ViewModels for progress/state. No network or SSH operations inside Composables.
- Android Keystore-backed encrypted persistence for SSH credentials, pinned host keys and Gateway pairing token.
- ZeroClaw integration must be version-aware. Discover installed version and official config schema; do not guess provider names, model lists, config keys or CLI flags.
- Build Android APK on GitHub Actions hosted runners. Do not install Android Studio/SDK/NDK on the user's VM.

## Security requirements

- SSH host-key fingerprint must be shown on first connect and explicitly accepted. Unexpected host-key changes block connection.
- Do not store passwords, SSH private keys, passphrases or Gateway tokens in plain preferences/files.
- Never log SSH credentials, provider API keys, pairing codes, bearer tokens or secret-bearing command output.
- Never place provider API keys in command-line arguments, shell history, APK resources, Git, CI logs, analytics or crash reports.
- Prefer SFTP upload to a protected temporary config file or stdin-based secret transfer. Use atomic rename, restrictive file permissions and correct service ownership.
- Use strict command templates/allowlists; never interpolate arbitrary user text into shell commands. Validate paths, package names, refs and configuration fields.
- Gateway binds to loopback by default. Connect through SSH local port forwarding. Do not open firewall ports or expose Gateway publicly.
- Do not change existing files/services without a displayed plan, explicit approval and backup.
- Existing healthy ZeroClaw installations must be detected and adopted; never overwrite automatically.
- Rollback must preserve pre-existing data and must not delete a healthy pre-existing deployment.

## Phase 0 — audit upstream and repo

1. Inspect the repository and its commit history.
2. Read official ZeroClaw installation instructions for supported Linux distributions and architectures.
3. Inspect official configuration reference/schema and provider/model configuration.
4. Inspect Gateway pairing, REST, WebSocket, session and abort protocol.
5. Confirm current official release/checksum verification approach.
6. Record source links and supported version range in docs/ZEROCLAW_COMPATIBILITY.md.
7. Review DYSSH source only for SSH/gateway protocol lessons; do not copy DYSSH product UI or unrelated features.
8. Do not touch the user's production VM during research. Use a disposable test VM for installer development.

## Phase 1 — Android foundation

- Create Gradle/Kotlin/Compose project, navigation, theme, DI, version catalog and test structure.
- Build screens: Welcome, SSH connection, host-key confirmation, preflight, install plan, installation progress, provider/model setup, validation, success, Chat, Sessions, Server Settings.
- Implement connection profile/domain models and repository interfaces.
- Implement Keystore-backed credential storage abstraction.
- Add GitHub Actions hosted-runner workflow for build, lint and unit tests.
- Add .gitignore protections for local.properties, .env, PEM, SSH keys, JKS and secrets.
- UI must have honest loading/error/success states; do not display fake installation success.

## Phase 2 — SSH connection

- Implement password and private-key authentication.
- Implement SSH host-key fingerprint display and pinning.
- Implement connection test, command execution, SFTP and local port forwarding.
- Handle timeouts, interrupted connection, reconnect and cancellation.
- Keep secrets out of logs and command strings.
- Unit-test host-key mismatch, auth failures, reconnect and resource cleanup.

## Phase 3 — Installer and preflight

- Implement read-only preflight first.
- Support a clearly documented initial Linux distribution/architecture matrix; do not claim universal Linux support.
- Detect existing ZeroClaw before installing.
- Build a structured plan with commands, packages, files, permissions and services.
- Require explicit user approval before any mutation.
- Backup affected files and preserve existing configuration.
- Use official/trusted upstream install procedure with checksum/signature verification where upstream supports it.
- Implement idempotent install, progress events, verification and rollback.
- Avoid unnecessary dependencies and large temporary files on small VMs.
- Do not install Android build tooling on the VM.

## Phase 4 — in-app ZeroClaw configuration

This is a core milestone, not a later optional feature.

- Discover the installed ZeroClaw version and configuration schema.
- Load supported provider/model choices from authoritative version-matched metadata. If no reliable dynamic model catalogue exists, present validated provider choices and allow model entry as documented by upstream.
- Ask only for settings required or supported by that version.
- Mask API key inputs and never echo secret values.
- Validate required values before submission.
- Transfer secrets over the authenticated SSH channel without command-line arguments or shell history.
- Back up current config; write a new config atomically with restrictive permissions.
- Run the official config validation command/schema check if available.
- Restart only after successful validation.
- Verify service health and provider connectivity when supported.
- Provide edit/reconfigure flow later without reinstalling ZeroClaw.

## Phase 5 — Gateway and agent UX

- Pair using the installed version's official pairing procedure.
- Keep Gateway bound to loopback and use SSH local port-forward.
- Implement REST session/history and WebSocket streaming with version-aware protocol adapter.
- Display messages and tool activity in a readable compact timeline.
- Handle approval request events if supported by the installed version.
- Stop must call the actual abort endpoint and show confirmed result.
- Prevent stale WebSocket frames from updating another selected session.
- Support app background/foreground and SSH tunnel reconnect.
- Store pairing token encrypted with Keystore.

## Phase 6 — test matrix

Use a disposable Linux VM; never test destructive installation paths on the user's production VM.

Test:
- clean Ubuntu VM install
- supported alternate architecture
- no sudo
- insufficient disk
- package download failure
- SSH interrupted mid-install
- host-key changed
- existing healthy ZeroClaw detection/adoption
- malformed provider configuration
- invalid API key
- service startup failure
- backup and rollback
- idempotent second install
- provider reconfiguration without reinstall
- SSH tunnel reconnect
- chat history, streaming and abort
- Android lifecycle and real device behavior

## GitHub workflow and delivery

- Work in small logical commits on feature branches and open PRs; no force push.
- Build/test APK on GitHub Actions hosted runners, not on the VM.
- Inspect Actions logs directly through authenticated GitHub CLI/API when possible.
- Never claim success from a queued workflow; verify completed conclusion, artifact and signature.
- Use a separate signing identity for this app; never reuse DYSSH signing keys.
- Do not claim device-tested unless installed and tested on an actual Android device/emulator.
- Keep README, architecture and compatibility docs synchronized.
- GitHub App functionality is not an MVP blocker and must not distract from SSH install/configure.

## Required milestone report

For every milestone report:
- implemented files/features
- branch, commit SHA and PR
- exact tests executed and results
- GitHub Actions run and final status
- supported OS/architecture and ZeroClaw versions
- what was changed on any VM (paths/services), whether it was a disposable or production VM, and rollback
- any user input/permission still needed (names only, never secret values)
- whether APK was installed and tested on a real device

## MVP is complete only when

A new user can install the APK, enter SSH details, verify the host key, pass preflight, approve a plan, install ZeroClaw on their own VM, configure provider/model/API key entirely through the app UI, verify the service, connect through an SSH tunnel without public Gateway exposure, chat with the agent, restore session history and stop an active run. The process must be tested on disposable Linux VM(s), Android CI must be green, and a signed APK must be verified.
