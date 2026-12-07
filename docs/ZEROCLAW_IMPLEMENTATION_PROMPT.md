# ZeroClaw Mobile — Implementation Master Prompt

Use this prompt with the coding agent that has access to the user's Azure VM and GitHub account. The target repository is https://github.com/dincer552/zeroclaw-mobil.

## Mission

Build ZeroClaw Mobile: a dedicated Android application for controlling the user's existing ZeroClaw agent, with secure SSH/Cloudflare connection onboarding and GitHub App integration. The repository currently starts from a documentation-only foundation. Implement a working product in small, verifiable milestones.

Read these repository documents before changing code:
- README.md
- docs/ARCHITECTURE.md

## Product boundaries — non-negotiable

This is a separate product from DYSSH. It is not a DYSSH rebrand and must not inherit unrelated DYSSH features.

INCLUDE: ZeroClaw agent chat, persistent sessions/history, live activity/tool events, approval prompts, a real Stop button, connection profiles, SSH and Cloudflare Tunnel transports, pairing, GitHub App repository/Actions/PR/release workflows, and an optional safe remote setup wizard.

EXCLUDE: Azure VM cost, CPU/RAM/disk charts, VM resource administration, a general-purpose terminal, Hattrick features, TV remote, My App Store and unrelated system-management screens.

Use a native Android implementation with Kotlin and Jetpack Compose. Suggested application ID: com.dincer552.zeroclawmobile. Minimum SDK API 26 is the starting assumption; verify dependency compatibility in CI. Use a compact, polished dark UI, accessible typography and simple bottom navigation: Chat, Tasks, GitHub, Settings.

## Critical security requirements

1. Never put GitHub App private keys, GitHub App client secrets, installation access tokens, SSH private keys, VM passwords, pairing codes or long-lived gateway tokens in source control, APK resources, build arguments, CI logs, analytics or crash reports.
2. The existing GitHub App must be used if its configuration is already available and installed on the target repositories. Do not create a new GitHub App automatically. Inspect its actual permissions and installation scope without printing secret values.
3. GitHub App JWT signing and installation-token exchange must happen on the trusted VM backend only. Store the PEM private key in an existing secure secret location if one is already configured; otherwise propose a root/owner-controlled file with restrictive permissions (0600) and a dedicated service account. Never read the PEM into chat output or logs.
4. Android must call a narrow Mobile Control API. The backend must retain installation tokens server-side and must not return them to Android. Use a separate device-bound credential for the mobile API.
5. Do not expose ZeroClaw's Gateway port publicly. Prefer the existing Cloudflare Tunnel hostname with TLS/WSS and the owner's existing Access policy. For direct SSH mode, verify host-key fingerprint and create local port forwards to loopback-only services.
6. Do not silently modify the current ZeroClaw installation, agent/provider/model configuration, gateway bind address, systemd service, Cloudflare tunnel, firewall, SSH configuration or signing identity.
7. Every remote change requires read-only preflight, an explicit plan, backup, user approval, idempotent application, post-change verification and a rollback procedure.
8. Never claim that a feature works merely because it compiles. Add tests and report what was actually verified.

## Existing environment and disk constraints

The user has an existing Azure Ubuntu VM that already runs ZeroClaw and Cloudflare Tunnel. The VM has limited free disk space. Do not install Android Studio, Android SDK, NDK or a full Android build environment on the VM. Build Android APKs on GitHub Actions hosted runners.

Use the existing VM only for repository work, lightweight backend/control-plane deployment and read-only discovery unless the owner explicitly approves more. Avoid large temporary archives and unnecessary local clones. Check available disk before any download.

The user has an existing GitHub account/repository integration and an existing GitHub App. Verify what is accessible and what permissions are actually granted. Do not assume a GitHub 403 means that no GitHub credentials exist; inspect the authenticated username, repository permission and Actions log permission separately. Never print tokens.

## Phase 0 — repository and environment audit

1. Inspect the current repository tree, branch, README and commit history.
2. Inspect current DYSSH source only as a protocol reference, especially:
   - src/main/java/com/dincer552/dyssh/ZeroClawGatewayClient.kt
   - src/main/java/com/dincer552/dyssh/AiAgentController.kt
3. Do not copy DYSSH screens, package identity, signing material or unrelated modules.
4. Inspect the target VM read-only: ZeroClaw executable/version, service unit, gateway listen address and port, existing public hostname/tunnel route, current ZeroClaw config path and existing broker/bridge processes.
5. Check GitHub CLI authentication on the VM with `gh auth status`, repository read/write permission, Actions run/log read permission and workflow rerun permission. Do not reveal token values.
6. Inspect the existing GitHub App configuration securely: verify app identity, installation, repositories and permissions without outputting PEM/private-key contents.
7. Record findings in docs/ENVIRONMENT_AUDIT.md with secrets redacted. Do not change production configuration in this phase.

## Phase 1 — Android project foundation

Create a maintainable Gradle project:
- Kotlin + Jetpack Compose + Material 3.
- Clear package namespace com.dincer552.zeroclawmobile.
- Version catalog, dependency locking/verification where practical.
- Navigation, theme, light/dark handling and responsive phone layout.
- Modules/packages matching docs/ARCHITECTURE.md boundaries.
- Repository interfaces and fake/test implementations so UI can be tested without the production VM.
- StateFlow/ViewModel state; do not call network clients directly from Composables.
- Build, lint and unit-test GitHub Actions workflow using hosted runners.
- .gitignore must protect local.properties, .env, PEM, SSH keys, JKS, signing files, tokens and build outputs.

Do not create fake screens that imply an actual connection. Mark not-yet-implemented functions clearly as disabled/coming later.

## Phase 2 — secure connection onboarding

Implement connection profiles and first-run wizard:
- Mode A: Cloudflare Tunnel hostname using HTTPS/WSS; preserve existing Cloudflare Access login/authorization.
- Mode B: direct SSH to host/port/user with password or imported SSH key; use Android Keystore-backed encrypted persistence and SSH host-key pinning.
- For SSH mode, create a local port-forward to the existing loopback Gateway and Mobile Control API only.
- Add Test Connection and actionable errors.
- Detect whether a profile has a valid pairing token. Never request a new pairing code on every app launch.
- Handle offline, tunnel authentication required, host-key mismatch, invalid credentials, timeout and unsupported server version.

## Phase 3 — ZeroClaw discovery and pairing

Discover capabilities at runtime. Query health and the installed Gateway's OpenAPI/documentation endpoint if available. Do not hardcode the user's current VM version as the only supported version.

Pairing workflow:
1. Over the already-authenticated SSH channel, execute the verified pairing command: `zeroclaw gateway get-paircode --new --json` (or the actual supported path returned by the installed binary).
2. Parse pairing_code without logging or displaying it in diagnostics.
3. Exchange it with POST /pair using the X-Pairing-Code header over the selected protected HTTPS/WSS/SSH-forwarded transport.
4. Require paired=true and persisted=true before saving the returned token.
5. Store the bearer token with Android Keystore-backed encryption; add device revocation/forget-device flow.

Gateway compatibility:
- Use the stable /ws/chat WebSocket route with a stable session_id and configured agent alias.
- Negotiate the `zeroclaw.v1` subprotocol.
- Current upstream browser client carries bearer authentication as the `bearer.<token>` WebSocket subprotocol. The server may also accept Authorization: Bearer during WebSocket handshake. Test against the target installed version and select a supported secure mode; never put the bearer token into the URL query string.
- Use authenticated REST endpoints for session listing/history and POST /api/sessions/{id}/abort where supported.
- Prefer /api/openapi.json or discovered server schema for endpoint compatibility. Add a version/capability adapter rather than scattering version checks across UI code.

## Phase 4 — Agent Chat and task control

Implement the first complete vertical slice:
1. List sessions and select/create a stable session ID.
2. Load the selected session's history.
3. Connect one WebSocket per active selected session and agent alias.
4. Send a message and stream response chunks.
5. Render thinking, tool-call start/result, approval request, completion and error activity as compact entries in the same conversation.
6. Provide Stop while a turn is active. Stop must call the real authenticated abort endpoint for that session. Show stopping, stopped, no-active-response and failure states accurately.
7. Prevent stale frames and callbacks from an old session from mutating the newly selected session. On switching, close old socket and invalidate connection generation IDs.
8. Implement reconnect with bounded exponential backoff, jitter, heartbeat and foreground/background lifecycle handling.
9. Restore chat history after app restart.
10. Tool arguments/output are untrusted text: escape/render as plain text, never as HTML or executable markup.

Add unit and integration tests for session switching, stale frame rejection, chunk aggregation, reconnect, abort success/failure and history restoration.

## Phase 5 — GitHub App Mobile Control API

Implement the smallest practical backend service on the VM (choose a lightweight, well-maintained stack and explain the choice). Bind it to loopback. Expose it only through the existing Cloudflare Tunnel or SSH local-forward.

Backend responsibilities:
- Load existing GitHub App ID, private key and installation metadata securely.
- Generate App JWT server-side.
- Exchange App JWT for installation access tokens with the least repository scope needed.
- Keep installation access tokens in short-lived server memory/cache only; never return them to Android.
- Report App identity, installation readiness, installed repo names and effective permission set, never secrets.
- Restrict requests to the installation's accessible repositories and an explicit allowlist.
- Provide safe APIs for repository metadata/tree/file reads, prepared diffs, approved commits, PR operations, Actions runs/jobs/logs, release list and optional release publishing.
- Redact credentials and sensitive log values.
- Audit writes with device ID, repo, ref, operation, timestamp, approval and outcome.
- Use idempotency keys for commit/rerun/release requests and protect against duplicate submission.

Initial App permissions should be minimal: Metadata read, Contents read/write, Actions read, Pull requests read/write if used, Checks read if needed. Ask for Actions write only if the owner enables workflow reruns. Verify the existing App's actual permission set before changing anything.

Android GitHub UX:
- Show the repositories installed for the App; never let the client request arbitrary repositories.
- Show branch and file browsing, code read, diff preview and change summary.
- Commit/push, PR mutations, workflow rerun and release publication require a clear confirmation step.
- Show Actions jobs and redacted logs with search/copy.
- If permissions are missing, show the exact missing permission and stop safely; do not request a PAT fallback by default.

## Phase 6 — safe remote setup and installer

Only after the read-only discovery and main chat path work, implement optional setup:
- Preflight and dry-run by default.
- Discover existing ZeroClaw service, config, tunnel, gateway and installed version.
- If ZeroClaw is absent, show the install plan and wait for owner approval.
- If ZeroClaw exists, integrate without overwriting it.
- Back up before changing files.
- Use a dedicated unprivileged service account for Mobile Control API when practical.
- Use systemd with hardened settings, restrictive environment/secret files, loopback bind and clear restart/rollback instructions.
- Do not create new Cloudflare tunnels or change DNS/firewall without explicit approval.
- Add a command to uninstall only the Mobile Control API, leaving ZeroClaw and Cloudflare untouched.

## CI, release and quality gate

1. GitHub Actions hosted runners must run Gradle unit tests, Android lint, debug APK build, release APK build validation and package metadata checks.
2. Do not install Android SDK/NDK on the Azure VM.
3. Do not reuse DYSSH package ID, keystore, signing certificate, JKS or signer profile. This is a separate app identity.
4. Use a separately provisioned signing identity for ZeroClaw Mobile only after the app owner approves the release configuration. Keep private signing keys out of GitHub.
5. Publish only after build, tests, signing and signature verification succeed.
6. Do not call a build 'device-tested' unless it was installed and exercised on a real Android device or an available emulator.
7. Maintain a release checklist and attach the APK, checksums and changelog.

## Work style and GitHub operations

- Do actual implementation; do not return only recommendations.
- Work in small logical commits on a feature branch and open a pull request for review. Do not force-push or rewrite history.
- Before editing, inspect current files and preserve existing work.
- After each milestone, run relevant tests, commit, push and monitor GitHub Actions using `gh`.
- You have GitHub access through the VM: use `gh run view <id> --log` to inspect failures directly. Do not ask the owner to copy logs if your authenticated CLI/API can read them.
- If GitHub permissions truly block an operation, identify the exact missing permission (Contents, Actions, Pull requests, etc.) and continue with work that does not require it.
- Never report success based only on an initiated workflow. Verify completed status, test results, APK artifact, signing verification and release URL.
- Do not add unrelated dependencies or a full backend framework for one endpoint.
- Keep docs accurate as implementation changes; update README, ARCHITECTURE and this prompt's checklist when decisions change.

## Required final report for each milestone

Report:
- What was implemented and what remains.
- Branch, commit SHA and PR URL.
- Files added/changed.
- Tests actually executed and exact outcomes.
- GitHub Actions run URL and final conclusion.
- Any secrets/permissions still required, by name only (never values).
- Whether the Azure VM was changed; list each changed path/service and rollback method.
- Whether a real Android install/device test was performed.

## Definition of MVP complete

MVP is complete only when a fresh Android install can securely connect using both supported connection modes, pair with the existing ZeroClaw without replacing it, chat and restore history, show live tool activity, cancel a running turn through the real abort endpoint, list the installed GitHub App repositories, read a GitHub Actions failure log, and safely perform an explicitly approved repository write. CI must be green, the APK must be correctly signed with its own app identity, and physical-device tests must be documented.