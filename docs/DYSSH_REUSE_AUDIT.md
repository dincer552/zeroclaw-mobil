# DYSSH Source Audit and Reuse Plan

Audit snapshot: 2026-12-07

This is a source-level audit of the public `dincer552/dyssh` repository, not a
review of a running installation. The audited `main` revision is
[`4b8a1c9`](https://github.com/dincer552/dyssh/commit/4b8a1c9318b75d2c98c6ba27878127fac7608f49).
The repository is a technical reference only; ZeroClaw Mobile remains an
installer and configuration wizard for a VM supplied by the user.

The target repository baseline inspected for this phase is
[`608a829`](https://github.com/dincer552/zeroclaw-mobil/commit/608a829f844a5a25ebe59eabb5c485555670a652).
Its recent history is documentation and roadmap work; its README states that
there is not yet a working Android APK or installation engine. No Android
application code was added during this audit.

## Executive decision

Reuse DYSSH to understand demonstrated behaviors and wire formats, not as a
source-code dependency or product template. GitHub reports no license for
DYSSH and its repository tree has no `LICENSE` file. Until its copyright
holder clarifies reuse rights, independently implement the required behavior
and do not copy source or assets.

The most useful discoveries are its JSch-based SSH connection flow,
Keystore-backed encrypted storage, and the ZeroClaw Gateway client. None is a
drop-in implementation for this product: the Gateway client points to a fixed
public HTTPS service instead of establishing the required per-user SSH local
port forward, and the app does not expose the installer/preflight/configuration
workflow.

## Audited source map

| Concern | DYSSH source | Observed behavior |
|---|---|---|
| SSH connection and command execution | [`SshConnectionManager.kt`](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/src/main/java/com/dincer552/dyssh/ssh/SshConnectionManager.kt) | Uses `com.github.mwiede:jsch:2.28.8`; creates a persistent SSH session and PTY, then uses short-lived `exec` channels for commands. Command strings are passed directly to JSch; the new installer must use validated operations/templates rather than expose arbitrary command construction. |
| SSH profiles | [`SshServerProfile.kt`](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/src/main/java/com/dincer552/dyssh/ssh/SshServerProfile.kt) | Stores profile fields, including the password in the serialized profile payload, through encrypted app-private storage. |
| Secrets and pinned hosts | [`SecureKeyStorage.kt`](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/src/main/java/com/dincer552/dyssh/security/SecureKeyStorage.kt) | Uses an AES-256-GCM key held by Android Keystore (StrongBox when available) to encrypt private keys, known-hosts data, Gateway tokens, and profile data. This is a useful design reference, not a reusable module. In this implementation, load failures become `null`, and its rename fallback deletes the old file before retrying; new storage must surface errors and preserve the prior value on failed replacement. |
| Private-key import | [`SshKeyImportManager.kt`](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/src/main/java/com/dincer552/dyssh/security/SshKeyImportManager.kt) | Reads an Android document URI, bounds the input to 1 MiB, checks PEM-like delimiters, encrypts it, and clears the read byte array. Parsing/encryption still need robust, tested error paths in a new implementation. |
| Gateway HTTP and WebSocket | [`ZeroClawGatewayClient.kt`](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/src/main/java/com/dincer552/dyssh/ZeroClawGatewayClient.kt) | Implements pairing, bearer-token use, chat, history, image upload, approval response, session deletion, and abort. The base URL is hard-coded to `https://zeroclaw.dinceryuksek.com`; this is not the required user-hosted Gateway transport. |
| Chat state and events | [`AiAgentController.kt`](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/src/main/java/com/dincer552/dyssh/AiAgentController.kt) | Maintains chat/session state, serializes some remote operations, filters stale socket callbacks by selected session, and interprets Gateway frames. It also mixes transport, state, and UI-facing concerns; retain the behavioral lessons, not this boundary. |
| Dependencies and app shape | [`build.gradle.kts`](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/build.gradle.kts) | Single Android application module; includes Compose, JSch, OkHttp, and terminal/Azure dependencies. Only the SSH and HTTP dependencies are candidates for evaluation; recheck current versions, API-26 compatibility, host-key APIs, license notices, and maintenance before selection. |

## Observed SSH and host-key behavior

`SshConnectionManager.connect` loads encrypted `known_hosts`, configures
`StrictHostKeyChecking` as `ask` for an unknown host and `yes` once host data
exists, and delegates JSch's verification prompt to a callback. After
connection, it persists JSch's host-key repository. This demonstrates host-key
acceptance and pinning, but the inspected path does not calculate and render a
SHA-256 fingerprint as a distinct confirmation value.

The repository's SSH manager also does not establish a local port-forward in
the inspected Gateway path. The new implementation must explicitly build and
test a `127.0.0.1:<local> -> <remote-loopback-gateway>:<port>` forward, stop it
when the profile/session closes, and reject a changed pinned host key before
any remote operation.

## Gateway protocol observed in DYSSH

`ZeroClawGatewayClient` does the following:

1. Runs `$HOME/.cargo/bin/zeroclaw gateway get-paircode --new --json` through
   the authenticated SSH session and reads `pairing_code` from JSON.
2. Sends a `POST /pair` request with `X-Pairing-Code` to its fixed HTTPS base
   URL, then stores the returned token only when `paired` and `persisted` are
   true.
3. Opens `/ws/chat?session_id=<id>&agent=ops` with
   `Authorization: Bearer <token>` and subprotocol `zeroclaw.v1`.
4. Sends JSON frames with `type=connect`, `type=message`, and
   `type=approval_response`.
5. Uses REST for message history, session deletion, image upload, and
   `POST /api/sessions/{id}/abort`.

The controller handles `session_start`, `connected`, `chunk`, `thinking`,
`tool_call`, `tool_result`, `message`/`done`, `error`, and `aborted` frames.
These are observed against the audited DYSSH revision; version compatibility
must be checked against the selected ZeroClaw release (see
[ZeroClaw compatibility](ZEROCLAW_COMPATIBILITY.md)).

**Important transport mismatch:** all of those HTTP/WebSocket requests use the
fixed public `BASE_URL`; they do not use an SSH local forward to the
user-supplied VM. Do not copy this URL, `agent=ops` assumption, or deployment
arrangement into ZeroClaw Mobile.

## Reuse decisions

| Area | Decision |
|---|---|
| SSH library | Evaluate JSch's maintained fork alongside alternatives. Choose only after verifying Android API support, key formats, host-key fingerprint access, SFTP, port forwarding, cancellation, and dependency licensing. |
| SSH session and command logic | Implement in `core/ssh` behind typed operations. Keep shell commands out of UI/domain models; do not pass arbitrary strings into the execution layer. |
| Host-key UX | Implement explicit SHA-256 fingerprint display and confirmation on first contact; persist a host-and-port-scoped pin; block changed keys. JSch's prompt callback alone is insufficient evidence of this UX. |
| Secret storage | Use Android Keystore-backed encryption for SSH credentials and pairing tokens, with typed errors and tested atomic replacement. Keep secret values out of logs, preferences, backups, and diagnostics. |
| Gateway client | Reimplement as a version-aware adapter over the SSH local forward. Preserve only wire behavior confirmed against the pinned ZeroClaw version. |
| Chat/UI | Build native Compose screens around ViewModels and use cases. Do not import DYSSH terminal, Cloudflare, VM-status, Azure, updater, or product navigation code. |
| Installer/configuration | Implement as new, separate layers; DYSSH does not contain the required guided install, read-only preflight, plan approval, backup/rollback, or version-aware provider wizard. |
| Source reuse | No code/assets copied. Revisit only after explicit license/permission is available and reviewed. |

## Recommended implementation sequence

1. **Foundation:** create the Android/Kotlin/Compose project and layer
   boundaries; decide the app license and SSH library before depending on
   either.
2. **Secure SSH onboarding:** profile model/store, password and key
   authentication, explicit fingerprint confirmation/pinning, command
   cancellation, SFTP, and local port forwarding. Add unit tests for host-key
   mismatch, encryption failure, cancellation, and resource cleanup.
3. **Read-only preflight:** report OS/release, architecture, privileges,
   resources, network, existing binary/config/service, and port/bind state.
   Assert that the preflight code makes no remote mutations.
4. **Approved install:** constrain the first tested target, produce a
   human-readable action plan, require approval, back up only affected
   app-managed files, verify release assets, install idempotently, verify
   health, and offer safe rollback. Never overwrite a healthy existing
   installation automatically.
5. **In-app configuration:** discover the installed version and use
   version-matched schema/catalog data; prove a supported validation and
   secret-write path before implementing the UI. Do not pass keys in command
   arguments or shell history.
6. **Gateway and chat:** pair using the installed CLI, open the SSH local
   forward, implement authenticated REST/WebSocket operations, session
   isolation, streaming, approvals if supported, and the actual abort endpoint.
7. **Acceptance:** run destructive installer cases only on a disposable Linux
   VM, then verify the complete flow on Android CI and physical/emulated
   devices. WSL is an early development environment, not the final VPS
   acceptance environment.

The detailed release-specific contract and unresolved gates are in
[`ZEROCLAW_COMPATIBILITY.md`](ZEROCLAW_COMPATIBILITY.md).
