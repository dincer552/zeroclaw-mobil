# Phase 1 implementation: Android foundation

## Scope and status

This phase creates the independently buildable Kotlin/Compose application shell and navigable placeholder screens. It does not connect to a server, install/configure ZeroClaw, send provider credentials, or connect to a Gateway. SSH and provider-key fields remain in transient UI state and are not persisted.

The four requested Phase 0 files are absent from this Phase 1 checkout: `docs/DYSSH_REUSE_AUDIT.md`, `docs/ZEROCLAW_COMPATIBILITY.md`, `docs/PHASE_1_TECHNICAL_BLUEPRINT.md`, and `docs/PHASE_0_FINDINGS_AND_NEXT_STEPS.md`. The two source audits were read from the separate Phase 0 branch at commit [`5aa3d28`](https://github.com/dincer552/zeroclaw-mobil/commit/5aa3d28ac5433191235351518e51f947aa432e3e): [DYSSH reuse audit](https://github.com/dincer552/zeroclaw-mobil/blob/5aa3d28ac5433191235351518e51f947aa432e3e/docs/DYSSH_REUSE_AUDIT.md) and [ZeroClaw compatibility](https://github.com/dincer552/zeroclaw-mobil/blob/5aa3d28ac5433191235351518e51f947aa432e3e/docs/ZEROCLAW_COMPATIBILITY.md). The blueprint and findings documents were not reconstructed. Phase 1 uses only these verified constraints: DYSSH has no declared license, its Gateway client targets a fixed public HTTPS endpoint rather than a user VM's local tunnel, and the ZeroClaw compatibility audit is pinned to v0.9.0 with schema/provider discovery and validation still required before service activation.

## Modules

| Module | Responsibility |
|---|---|
| `app` | Android entry point, manifest, and composition of the app navigation graph |
| `core:model` | Server, SSH authentication, host fingerprint, connection, installation, provider, session, chat, task, and Gateway domain types |
| `core:common` | Typed result and local SSH form validation |
| `core:designsystem` | Material 3 light/dark theme and reusable connection/task status components |
| `core:navigation` | Route names and primary navigation item definitions |
| `core:security` | `SecretStore` interface only; Keystore-backed storage is deferred |
| `feature:onboarding` | Welcome and SSH details form; local validation only |
| `feature:setup` | Pending server/preflight/install/configuration/Gateway steps |
| `feature:configuration` | Provider/model/API-key form placeholders without catalogue or persistence |
| `feature:chat` | Empty agent chat, disabled composer/send/stop, and sessions entry point |
| `feature:tasks` | Empty session list and task-state legend |
| `feature:server` | Server profile and version/health placeholders |

No separate SSH, installer, ZeroClaw network, or GitHub module is created in this phase. Their responsibility boundaries and requirements remain documented in `docs/ARCHITECTURE.md`; no empty modules or fake-success repositories are included.

## Navigation and screens

The app starts at Welcome → SSH details → Setup overview. The primary navigation exposes Setup, Provider, Chat, Tasks, and Server. Setup can revisit connection details or open provider configuration; Chat links to session history.

All connection, version, installation, and Gateway indicators remain pending/not connected/not detected. The SSH form validates host, port, and username locally; Continue advances only after valid input and does not attempt SSH. Provider and API-key inputs are disabled from saving. Chat send/stop controls remain disabled. No fake messages or live server metrics are shown.

## Dependency decisions

Versions are centralized in `gradle/libs.versions.toml`.

- Kotlin 2.2.21 with the Kotlin Compose compiler plugin, plus Android Gradle Plugin 8.13.2.
- Jetpack Compose Material 3 and the Compose BOM for the UI and aligned Compose versions.
- Navigation Compose for the app's route graph.
- Lifecycle ViewModel/Compose integration and Kotlin Coroutines/Flow for screen state.
- JUnit 4 and `kotlinx-coroutines-test` for unit testing.
- Minimum Android API 26; Java/Kotlin toolchain 17 and compile/target SDK 36.

The application has a distinct package ID, `com.dincer552.zeroclawmobile`, and does not use DYSSH's package, signing identity, update mechanism, or network configuration.

## Build and verification

Install JDK 17 and Android SDK platform/build tools 36, then run from the repository root:

```powershell
.\gradlew.bat check
.\gradlew.bat lint
.\gradlew.bat assembleDebug
```

GitHub Actions runs on a GitHub-hosted Ubuntu runner, installs JDK 17 and Android SDK 36, executes Gradle `check`, `lint`, and `assembleDebug`, and uploads `app/build/outputs/apk/debug/*.apk` as a 14-day artifact. This is a debug build only; no production signing or publishing is configured.

## Security and known limitations

- `SecretStore` is an abstraction, not a storage implementation. SSH passwords/private keys and provider API keys are not saved.
- No Android network permission, SSH client, shell execution, host-key pinning, preflight, installer, ZeroClaw config discovery/validation, pairing, port forward, WebSocket, or GitHub integration is implemented.
- Provider/model options are deliberately not enumerated because they must be discovered from the installed ZeroClaw version.
- No real-device or emulator test is claimed.
- Phase 0's compatibility research is pinned to ZeroClaw v0.9.0; config/schema validation remains a gate before service activation.

## Phase 2: SSH onboarding and secure connection

1. Define profile persistence through Android Keystore-backed encryption; never place credentials in plain preferences or logs.
2. Select and verify an Android-compatible SSH library against repository licensing and maintenance requirements.
3. Implement password and private-key authentication, key import/passphrase handling, timeouts, cancellation, and lifecycle-safe connection management.
4. Display the SHA-256 host-key fingerprint on first connection; pin only after explicit user approval and block unexpected changes.
5. Add repository/use-case APIs and typed connection state/errors; keep transport work outside Compose.
6. Add focused tests for input validation, storage encryption/error handling, host-key acceptance/change, authentication failures, and cancellation.
7. Implement read-only preflight only after SSH trust is established. Do not perform installation or mutate remote state as part of Phase 2.
