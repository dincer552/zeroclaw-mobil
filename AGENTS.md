# Repository Instructions for Coding Agents

Before making changes, read README.md and docs/ARCHITECTURE.md. For a full implementation task, also read docs/ZEROCLAW_IMPLEMENTATION_PROMPT.md.

## Product scope
- This is a dedicated ZeroClaw agent mobile controller, not a DYSSH fork.
- Do not add VM cost, CPU/RAM/disk dashboards, Azure resource administration or general SSH terminal features.
- Use Kotlin + Jetpack Compose for the Android client unless a documented technical blocker requires a different choice.
- Keep the application ID separate from DYSSH: com.dincer552.zeroclawmobile is the current proposed ID.

## Security
- Never commit API keys, GitHub App private keys, installation tokens, SSH private keys, passwords, pairing codes, keystores or signing credentials.
- GitHub App JWT and installation token creation belongs on the trusted backend, never in Android.
- Never expose ZeroClaw's Gateway port publicly as a shortcut.
- Verify SSH host-key fingerprints and reject unexpected host-key changes.
- Do not log authorization headers, pairing codes, tokens or secret file contents.
- Do not change the production VM, ZeroClaw config/service or Cloudflare Tunnel without an explicit owner-approved plan, backup and rollback.

## Engineering
- Inspect the current tree and preserve existing work before editing.
- Use small modules with clear boundaries: model, network, security, ssh, connect, chat, activity, github and backend control API.
- Keep network and SSH operations outside Composables; use ViewModels and observable state.
- Treat WebSocket sessions as isolated. Discard stale frames after switching sessions.
- A Stop button must call the real ZeroClaw abort API and report the confirmed result.
- Discover ZeroClaw capabilities/version at runtime; do not assume every VM runs the same Gateway version.
- Add tests for protocol parsing, session isolation, token handling, reconnect and abort behavior.

## Git and CI
- Work on a feature branch and open a pull request. Do not force-push or rewrite history.
- Run builds and Android tests on GitHub Actions hosted runners, not on the Azure VM.
- Inspect Actions logs directly through authenticated GitHub CLI/API when available.
- Never call a run successful until it is completed with conclusion=success.
- Keep README and architecture docs synchronized with implementation decisions.