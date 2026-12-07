# ZeroClaw Mobile — Architecture Decisions

This document turns the product plan in the repository README into implementation boundaries. It is intentionally version-aware: ZeroClaw's gateway protocol evolves, so the app must discover and validate capabilities instead of assuming that one observed VM version is universal.

## 1. System context

    Android (Kotlin / Compose)
      |-- ConnectionRepository
      |     |-- Cloudflare HTTPS/WSS transport
      |     `-- SSH + local port-forward transport
      |
      |-- ZeroClawGatewayClient
      |     |-- pairing + bearer token
      |     |-- REST session/history
      |     `-- WebSocket chat/events/approval/abort
      |
      `-- MobileControlClient
            `-- GitHub App broker API on the user's VM
                    |-- app identity + installation lookup
                    |-- short-lived installation tokens
                    `-- allowlisted GitHub operations

ZeroClaw Gateway is the agent runtime. Mobile Control API is a small separate broker for device pairing and GitHub App operations. Do not put GitHub App private-key functionality inside the Android process or expose the key to ZeroClaw tools.

## 2. Android modules and ownership

| Module | Owns | Must not own |
|---|---|---|
| app | Compose navigation, app lifecycle, DI, theme | Gateway protocol details |
| core:model | Connection, agent, session, event, repository DTO/domain models | Android UI |
| core:network | HTTP/WSS clients, JSON codecs, retries, API version discovery | Private credentials in logs |
| core:security | Keystore-backed token storage, SSH key reference, host-key pins | GitHub App private key |
| core:ssh | SSH auth, fingerprint verification, local forwards, disconnect lifecycle | Publicly exposed gateway |
| feature:connect | First-run setup, profiles, preflight and pairing UI | Silent server changes |
| feature:chat | Session list, messages, streaming UI, Stop | Direct socket creation in Composables |
| feature:activity | Tool events, approvals, activity timeline | Trusting/rendering tool output as HTML |
| feature:github | Repositories, diff, PR, Actions and release UI | Holding installation access tokens long-term |
| backend/mobile-control-api | GitHub App JWT, installation token exchange, device pairing, audit | Arbitrary unrestricted shell execution |
| deploy | Preflight, install, systemd/secret template, backup and rollback | Overwriting existing ZeroClaw configuration |

Suggested package namespace: com.dincer552.zeroclawmobile. Confirm namespace availability before the first Android release; do not reuse DYSSH's application ID or signing identity.

## 3. Connection model

Represent a server as a ConnectionProfile with:

- id, displayName, mode (CLOUDFLARE or SSH_TUNNEL)
- gatewayBaseUrl / tunnel hostname when applicable
- sshHost, sshPort, sshUsername and an encrypted key/password reference when SSH is selected
- pinnedHostKeyFingerprint
- gatewayAgentAlias
- pairedDeviceId and encrypted pairing token reference
- optional Mobile Control API base URL

### Cloudflare mode

Use HTTPS/WSS through the existing Cloudflare Tunnel hostname. Prefer the owner's existing Cloudflare Access authentication flow. Never embed a service token, client secret or long-lived Cloudflare credential in the APK. Keep ZeroClaw bound to loopback unless the owner explicitly approves a reviewed network change.

### Direct SSH mode

Connect to the SSH host, verify the pinned host key, and forward only the required loopback services. The Android app should address the local forwarded gateway as a loopback URL. Do not open a new public ZeroClaw port as an installation shortcut.

### Connection state machine

DISCONNECTED → CONNECTING → HOST_KEY_CHECK (SSH first connection only) → AUTHENTICATING → DISCOVERING → PAIRING (if no valid token) → READY. Failures transition to a visible recoverable error state. Disconnecting the app must close socket and SSH forward resources. Reconnect uses bounded exponential backoff with jitter and is session-aware.

## 4. ZeroClaw Gateway compatibility

Before implementing protocol code, read the deployed ZeroClaw version and query its health and OpenAPI/documentation endpoints where available. Store a capability snapshot per profile. Never infer that all endpoints/event frames are present just because they exist in a newer source checkout.

Known protocol references to validate against the target server:

- Health discovery: GET /health.
- Pairing: CLI command zeroclaw gateway get-paircode --new --json, then POST /pair with X-Pairing-Code. Persist the returned bearer token using Android Keystore-backed encryption only when response indicates paired=true and persisted=true.
- Chat WebSocket: /ws/chat with a stable session_id and configured agent alias. Current upstream browser client negotiates subprotocol zeroclaw.v1 and carries the bearer token as a bearer.<token> WebSocket subprotocol. The server may also accept an Authorization: Bearer header; test the installed build rather than assuming.
- Session history/list: use the installed server's documented /api/sessions endpoints and retain the server's canonical session_key when provided.
- Abort: POST /api/sessions/{id}/abort. Treat status=aborted and status=no_active_response as distinct outcomes.
- API authentication: HTTP requests use Authorization: Bearer <device pairing token>; avoid placing secrets in URLs.

Compatibility adapter responsibilities:

1. Read server version/capabilities and normalize differences behind ZeroClawGatewayClient.
2. Use stable IDs per conversation. A socket is bound to one session and one agent alias.
3. On session switch, close the old socket, invalidate callbacks/generation IDs and load the newly selected conversation.
4. Parse unknown event types safely and preserve raw event metadata for diagnostics without leaking secrets.
5. Support message chunks, thinking, tool activity, approval requests, completion and error events when the server advertises/sends them.
6. Never claim Stop succeeded when only the local UI state changed. Wait for the gateway abort response and subsequent event/state confirmation.

## 5. GitHub App broker

### Trust boundary

GitHub App authentication exists only on the trusted backend. Android calls a narrow Mobile Control API authenticated with a device-bound token. The backend:

1. Loads the existing GitHub App ID and PEM private key from a protected server-side secret location.
2. Creates short-lived App JWTs and exchanges them for installation access tokens.
3. Restricts every operation to repositories returned by the selected installation and an explicit allowlist.
4. Keeps installation tokens server-side; do not return them to Android.
5. Audits operation type, repository, ref, result and requesting device, while redacting credentials and file contents marked secret.
6. Requires explicit app-side confirmation for commit, push, PR mutation, workflow rerun and release publication.

### Initial repository permissions

- Metadata: read.
- Contents: read/write (required for file and release operations).
- Actions: read initially; add write only if workflow reruns are enabled.
- Pull requests: read/write when PR workflow is enabled.
- Checks: read for commit/check status.

Validate the existing GitHub App's actual permissions and installation scope at runtime. Do not silently create another GitHub App or assume the app is installed on this repository.

### Broker API contract (proposed; implement and document)

| Method | Route | Purpose |
|---|---|---|
| GET | /mobile/v1/github/identity | App/installation readiness, no secret material |
| GET | /mobile/v1/github/repositories | Repositories visible to the installation |
| GET | /mobile/v1/github/repos/{owner}/{repo}/tree | Branch/tree metadata |
| GET | /mobile/v1/github/repos/{owner}/{repo}/file | Read a path at a ref |
| POST | /mobile/v1/github/repos/{owner}/{repo}/changes | Prepare a change set; return preview/diff |
| POST | /mobile/v1/github/repos/{owner}/{repo}/commit | Commit/push an approved change set |
| GET | /mobile/v1/github/repos/{owner}/{repo}/actions/runs | Workflow runs |
| GET | /mobile/v1/github/repos/{owner}/{repo}/actions/runs/{runId}/logs | Redacted job logs |
| POST | /mobile/v1/github/repos/{owner}/{repo}/actions/runs/{runId}/rerun | Rerun after confirmation; only with Actions: write |
| GET | /mobile/v1/github/repos/{owner}/{repo}/releases | Release list and assets |

All route inputs are validated. Repository path traversal, arbitrary API proxying and arbitrary shell command execution are out of scope.

## 6. Pairing and device identity

- Pairing code is short-lived, one-time and rate-limited by the ZeroClaw gateway.
- The device exchanges the code over the selected protected transport and stores the resulting bearer token encrypted with Android Keystore.
- The backend issues a separate device-bound credential for Mobile Control API; do not reuse a GitHub installation token as a device credential.
- Store device label, created_at, last_seen and revoked_at server-side. Provide per-device revocation.
- Never log pairing codes, bearer tokens, private key material, SSH passwords or Authorization headers.

## 7. Safe remote installation

Installation must be idempotent and staged:

1. READ-ONLY PREFLIGHT: detect OS/architecture, current ZeroClaw binary/version, service/unit, gateway bind/port, config paths, Cloudflare tunnel and existing broker state.
2. PLAN: show exact files, directories, services, ports and permissions that would change.
3. BACKUP: copy existing files with timestamps and record hashes before edits.
4. APPROVAL: require explicit user approval for each class of change (broker install, service registration, tunnel route, GitHub App secret path).
5. APPLY: use least privilege, dedicated service user where practical, loopback binding and restrictive file modes.
6. VERIFY: health, pairing, gateway connection, GitHub App identity and repository scope.
7. ROLLBACK: restore the prior files/service state if verification fails.

Never replace the current ZeroClaw binary/config, change its agent/model/provider settings, rotate its pairing key, or overwrite Cloudflare tunnel configuration unless the owner explicitly approves a separate migration.

## 8. Reliability requirements

- WebSocket ping/heartbeat, bounded reconnect with jitter and explicit disconnected state.
- Per-session socket isolation; stale frames from a previous session must be discarded.
- Idempotency keys for write operations that might be retried.
- Pagination and bounded log output.
- Clear loading, empty, error, offline and success states on every screen.
- Unit tests for protocol codecs, session isolation, token storage wrappers, GitHub permission gates and Stop state machine.
- Integration tests against a disposable/local ZeroClaw fixture; do not run destructive tests against the owner's production VM.

## 9. First implementation milestones

1. Android skeleton + CI + package identity + navigation.
2. Connection profiles + secure storage + SSH host-key/forwarding adapter.
3. Cloudflare transport adapter + ZeroClaw discovery and pairing.
4. WebSocket chat + session list/history + event timeline + true abort.
5. Mobile Control API + GitHub App installation auth + repository read + Actions read.
6. Diff preview and user-approved commit/PR/rerun/release actions.
7. Read-only preflight and optional approved installer/rollback.
8. Real-device test matrix, signing and release.

## 10. Non-goals and release blockers

- No VM metrics, cost dashboard, Azure resource manager, general-purpose terminal or DYSSH feature port.
- No GitHub App private key or long-lived GitHub token in Android or Git.
- No unauthenticated public ZeroClaw Gateway.
- No silent remote configuration changes.
- No unsigned APK or claim of production readiness before physical-device tests.