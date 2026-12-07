# ZeroClaw Compatibility Contract

Audit snapshot: 2026-12-07

## Source and release boundary

The user-provided upstream URL `https://github.com/zeroclaw-labs/zer` does not
resolve to a repository. The canonical repository is
[`zeroclaw-labs/zeroclaw`](https://github.com/zeroclaw-labs/zeroclaw), whose
default branch is `master`.

This audit distinguishes the moving source branch from the latest published
release:

| Reference | Revision |
|---|---|
| ZeroClaw `master` source inspected | [`f6cb3d1`](https://github.com/zeroclaw-labs/zeroclaw/commit/f6cb3d17627bd567185f45815908a60a6a8a4cda) |
| Latest release observed | [`v0.9.0`](https://github.com/zeroclaw-labs/zeroclaw/releases/tag/v0.9.0), published 2026-11-12 |
| Release source commit | [`6c78ba5`](https://github.com/zeroclaw-labs/zeroclaw/commit/6c78ba59bce6a3d5079cf0c0310488770e264ad4) |
| DYSSH reference revision | [`4b8a1c9`](https://github.com/dincer552/dyssh/commit/4b8a1c9318b75d2c98c6ba27878127fac7608f49) |

Use an explicit ZeroClaw version/release in each install plan. Do not treat
`master` behavior as a guarantee for `v0.9.0`, nor a release tag as a guarantee
for a future release. The product should maintain fixtures and compatibility
checks against the exact supported release.

## Installation and service facts

- The current `master` README's Unix fast path is
  `curl -fsSL https://raw.githubusercontent.com/zeroclaw-labs/zeroclaw/master/install.sh | sh`,
  followed by `zeroclaw quickstart`. The installer can use a prebuilt archive
  or fall back to a source build; it may bootstrap Rust when needed.
- The installer downloads `SHA256SUMS` for release assets and verifies a
  selected prebuilt archive with `sha256sum` or `shasum`. If the checksum
  manifest/tool is unavailable, the script can fall back to a source build.
  The evidence reviewed establishes checksum verification for that prebuilt
  path, not a signed release attestation for every install path.
- The v0.9.0 release publishes a `SHA256SUMS` asset and Linux builds including
  `x86_64-unknown-linux-gnu` and `aarch64-unknown-linux-gnu`. This is not a
  tested distribution-support matrix. Start with one explicitly supported
  disposable-VM target (proposed: Ubuntu 24.04 x86_64), then expand only after
  installer tests pass.
- The README documents `zeroclaw service install` and `zeroclaw service
  start`. The actual unit contents, account/permissions, upgrade behavior,
  and idempotence must be discovered and tested before the mobile installer
  applies them.
- Configuration is documented at `~/.zeroclaw/config.toml`. The current
  upstream README identifies `schema_version = 4` as the current on-disk
  schema version. The provider configuration uses
  `[providers.models.<type>.<alias>]`; a static app-side provider/model list is
  not a valid compatibility strategy.
- The audited `master` README says Quickstart stores credentials in
  ZeroClaw's secrets store by default. That behavior was not confirmed for
  v0.9.0; verify the selected release's secret-store write/read behavior
  rather than assuming every API key belongs inline in TOML.

The app must not blindly pipe a moving installer script into a shell on the
user's VM. The install plan must identify the exact release/source, checksum
verification performed, files/packages/services affected, and rollback
limits, then wait for explicit user approval.

## Configuration discovery and validation

The v0.9.0 Gateway documents a live schema surface:

- `OPTIONS /api/config` returns JSON Schema for the whole configuration.
- `OPTIONS /api/config/prop?path=<dotted-path>` returns a schema fragment.
- `GET /api/config/prop?path=...` and `GET /api/config/list` read configured
  values; secret fields return population state rather than their value.
- `PUT /api/config/prop` writes a property; secret fields return only
  `{path, populated: true}`. `DELETE` resets a property.
- The source registers `/api/config/catalog` and
  `/api/config/catalog/models`, but the app must capture and validate the
  response shapes against the exact supported release before building choices
  from them.

These are runtime Gateway surfaces, not proof that a generic `zeroclaw config
validate` CLI command exists. This audit did not confirm such a CLI command.
The release also registers `/api/quickstart/validate`, but its request,
authentication, dependencies, and suitability for the native mobile wizard
must be verified before relying on it.

**Sequencing gate:** the product asks for provider/model setup before
activating the service. A live Gateway schema endpoint cannot be assumed
available at that point. The Gateway API source also applies bearer-token
authentication to `/api/*` routes when pairing is required. Before
implementing the wizard, prove one supported way to get schema/catalog
metadata and validate a config before activation: for example, release-matched
schema export, a documented CLI mechanism, or a carefully constrained
loopback-only setup process. Record captured fixtures and secret handling for
that exact method.

Provider secrets must travel only over the authenticated SSH channel (for
example, protected SFTP or stdin), never in command-line arguments or shell
history. Do not print a full config, secret-bearing command output, or API
response to logs. Back up the current config before replacement, validate
before restart, and use an atomic write with restrictive ownership/mode.

## Gateway protocol confirmed in v0.9.0 source

The following protocol was checked against the published `v0.9.0` source,
not inferred from DYSSH:

### Pairing

- The Gateway CLI documents `zeroclaw gateway get-paircode`; DYSSH invokes
  `zeroclaw gateway get-paircode --new --json` over SSH and expects JSON field
  `pairing_code`.
- The legacy `POST /pair` flow accepts the one-time pairing code in
  `X-Pairing-Code`; the CLI's printed guidance documents that header. Pairing
  returns a bearer token. Confirm exact response fields and persistence
  semantics with a v0.9.0 integration fixture before shipping the client.
- The newer `POST /api/pair` route is a distinct API: its body contains
  `code`, with optional `device_name` and `device_type`. Do not accidentally
  send the legacy header-only request to this route.

### WebSocket chat

- Upgrade route: `GET /ws/chat`.
- Query parameters include `agent=<configured-agent-alias>` and optional
  `session_id=<id>`. A configured agent is required; the alias `ops` is not a
  universal default.
- Authenticated clients use `Authorization: Bearer <token>`. The WebSocket
  subprotocol is `zeroclaw.v1`.
- Client JSON frames include `{"type":"connect"}` and
  `{"type":"message","content":"..."}`. An approval response is
  `{"type":"approval_response","request_id":"...","decision":"approve|deny|always"}`.
- Source emits frames including `session_start`, `connected`, `chunk`,
  `thinking`, `tool_call`, `tool_result`, `approval_request`, `done`, `error`,
  and `aborted`. Preserve unknown frame types as structured events rather than
  treating them as success.

### Session REST and Stop

- `GET /api/sessions` lists sessions; `GET /api/sessions/running` lists active
  sessions.
- `GET /api/sessions/{id}/messages` loads persisted chat history.
- `POST /api/sessions/{id}/abort` is the actual session abort operation; the
  source returns `{"status":"aborted"}` when it cancels an active run.
- `DELETE /api/sessions/{id}` deletes a session. This is destructive and must
  not be wired to an unconfirmed UI action.
- Treat the `session_key` returned by the API as the canonical identifier for
  operations that accept session identifiers. Do not strip or synthesize
  prefixes based on punctuation.

The v0.9.0 Gateway source defines a `/health` route. The app must still confirm
the expected bind address and health response on its test target. Product
policy remains loopback-only Gateway access through SSH local port forwarding;
do not open firewall ports or expose the Gateway publicly.

## Evidence links

- [Unix installer behavior](https://github.com/zeroclaw-labs/zeroclaw/blob/v0.9.0/install.sh)
- [Provider configuration](https://github.com/zeroclaw-labs/zeroclaw/blob/v0.9.0/docs/book/src/providers/configuration.md)
- [Gateway API guide](https://github.com/zeroclaw-labs/zeroclaw/blob/v0.9.0/docs/book/src/gateway/api.md)
- [Gateway routes and pairing help](https://github.com/zeroclaw-labs/zeroclaw/blob/v0.9.0/crates/zeroclaw-gateway/src/lib.rs)
- [Pairing implementation](https://github.com/zeroclaw-labs/zeroclaw/blob/v0.9.0/crates/zeroclaw-gateway/src/api_pairing.rs)
- [WebSocket implementation](https://github.com/zeroclaw-labs/zeroclaw/blob/v0.9.0/crates/zeroclaw-gateway/src/ws.rs)
- [Session REST and abort implementation](https://github.com/zeroclaw-labs/zeroclaw/blob/v0.9.0/crates/zeroclaw-gateway/src/api.rs)
- [DYSSH Gateway client](https://github.com/dincer552/dyssh/blob/4b8a1c9318b75d2c98c6ba27878127fac7608f49/src/main/java/com/dincer552/dyssh/ZeroClawGatewayClient.kt)

## Compatibility fixture and test gates

Before claiming v0.9.0 support, capture sanitized fixtures from a disposable
v0.9.0 instance for:

1. Pair-code CLI JSON, successful/failed `/pair` requests, and token response
   shape (never persist the actual token in fixtures).
2. Whole-config and per-property schema responses, provider/model catalog
   responses, validation result, and secret population behavior.
3. Session-list/history response shapes and exact session identifiers.
4. WebSocket connect, text response, streamed chunks, tool events, approval,
   error, completion, and abort frames.
5. `/health` response and actual listen address.
6. Install archive checksum verification, service unit behavior, re-run
   idempotence, interruption, backup, and rollback on the supported Linux VM.

Do not treat this source audit as a successful install or device test: no VM
was modified and no ZeroClaw integration was run during this documentation
phase.
