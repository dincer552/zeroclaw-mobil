# GitHub App Integration — Technical Design

## Goal
Add GitHub as a user-authorized capability after SSH installation, ZeroClaw configuration and native agent chat work reliably.

## Credential boundary
The Android APK must never contain a GitHub App private key or client secret. The App ID and Client ID displayed in GitHub settings are identifiers, not substitutes for private credentials. The private key belongs on the user's VM or a dedicated trusted backend and must be readable only by the service identity. Never commit it or place it in Actions logs.

## User journey
1. User taps Connect GitHub in the app.
2. App opens GitHub App installation/authorization flow.
3. User installs the App on their own account/organization and chooses selected repositories.
4. App receives a short-lived, signed completion result through a backend callback or a secure app handoff.
5. VM-side ZeroClaw service stores installation/account identifiers, not long-lived installation tokens.
6. Server creates short-lived installation access tokens when needed and refreshes them safely.
7. App displays only repositories the installation can access.
8. User selects repository and branch before assigning a coding task.
9. Agent works on a feature branch, runs tests, shows diff and asks before PR or other sensitive actions.

## GitHub App registration checklist
- Confirm App owner and public homepage.
- Choose callback URL only after implementing the HTTPS callback endpoint and state/PKCE protections.
- Choose Setup URL only if an actual post-install setup page exists.
- Keep webhook inactive for a polling-first design. If webhooks are later enabled, verify X-Hub-Signature-256 and deduplicate delivery IDs.
- Repository access: selected repositories.
- Metadata: read-only (mandatory).
- Contents: read-only for browse-only stage; read/write only when feature-branch commits are implemented.
- Pull requests: read-only for viewing; read/write when creating/updating PRs.
- Actions: read-only only if showing workflow runs/logs.
- Issues, Checks, Workflows, Administration and other scopes: No access until a concrete feature requires them.
- Review user authorization permissions separately from repository permissions.
- Install the App on the user's account and test with a dedicated test repository before enabling production repositories.

## Token lifecycle
- Sign a short-lived App JWT on server only.
- Exchange JWT for installation access token.
- Keep token in memory where possible; if persistence is necessary, encrypt it and honor expiry.
- Handle revoked installation, removed repository, changed permissions, expired token and rate-limit responses.
- Never send App private key to Android.

## Agent safety
- Default to a dedicated feature branch, never main.
- Show repository, branch, files and intended operations before write.
- Use least-privilege permissions.
- Show diff and test output.
- Explicit confirmation before creating PR, merging, publishing releases, triggering privileged workflows or deleting files/branches.
- No force push.
- Every task must be scoped to one selected repository and branch.
