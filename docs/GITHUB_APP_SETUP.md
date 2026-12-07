# GitHub App Setup for ZeroClaw Mobile

This guide uses the user's existing GitHub App. It does not create a new App and does not store secrets in the Android client or repository.

## 1. Verify the existing App and installation

Before deployment, record these non-secret identifiers in the backend's protected configuration:

- GitHub App ID
- Installation ID for the user's account or organization
- GitHub App slug/name
- Exact repositories the installation is allowed to access
- Effective repository permissions

Do not copy the PEM private key, client secret or installation access token into this document, README, an issue, a chat message or a commit.

Confirm that the existing App is installed on every repository that ZeroClaw Mobile should manage, including this repository if it is part of the workflow. A repository that is not included in the App installation must not appear as writable in the mobile UI.

## 2. Least-privilege repository permissions

| Permission | Configure | Used for |
|---|---|---|
| Metadata | Read (required) | Repository identity and installation scope |
| Contents | Read & write | Browse/read files, create branches/commits and publish release assets |
| Actions | Read | Workflow run, job, step and log inspection |
| Pull requests | Read & write (when enabled) | Review, create and update pull requests |
| Checks | Read (when enabled) | Check-run/status display |

Keep Actions write disabled initially. Enable it only if mobile workflow reruns are implemented and the owner explicitly approves the extra permission. Do not request administration, secrets, variables, deployments or organization-wide permissions unless a separately documented feature truly requires them.

Changing GitHub App permissions may require an owner to approve an updated installation permission request. Verify the installed permission state after any change; do not assume saving the App configuration immediately updates every installation.

## 3. Backend-only secret configuration

Use the existing secure secret store if one is already configured on the VM. Otherwise, create a dedicated protected directory and service-owned secret file, outside the repository and outside the Android app directory.

Suggested non-secret environment variable names:

- GITHUB_APP_ID
- GITHUB_APP_INSTALLATION_ID
- GITHUB_APP_PRIVATE_KEY_PATH
- GITHUB_APP_ALLOWED_REPOSITORIES

Suggested private key path example:

    /etc/zeroclaw-mobile/github-app.pem

Apply restrictive ownership and permissions (service user owns the file; mode 0600). Do not echo file contents. Do not pass the PEM value as a command-line argument, commit it, put it in app assets or include it in CI variables for Android builds.

The backend creates a short-lived App JWT using the private key, then requests an installation access token. Cache the installation token only server-side for its remaining lifetime and refresh it as needed. Never send it to Android.

## 4. Mobile Control API security

- Require a device-bound mobile credential distinct from GitHub installation tokens.
- Enforce an allowlist of installation repositories on every request; do not trust an owner/repo supplied by the client without checking installation scope.
- Use narrow API methods rather than a generic GitHub proxy.
- Validate branch names, paths, file sizes, refs and workflow run IDs.
- Require a confirmation token/approval record for commit, push, PR mutation, workflow rerun and release publication.
- Use idempotency keys to avoid duplicate writes on network retry.
- Audit device ID, operation, repository, ref, timestamp and outcome; redact tokens and sensitive file contents.
- Do not permit arbitrary shell execution through the GitHub broker.

## 5. Recommended user experience

1. Setup screen reports whether the GitHub App is configured on the VM, without displaying secrets.
2. A repository picker shows only repositories visible to the installation.
3. The GitHub screen displays the App's name, installation scope and permissions in human-readable form.
4. If a permission is missing, show the exact missing permission (for example Actions: write) and disable only the affected action.
5. Before any write, show repository, branch/ref, files changed and a diff preview. Require explicit confirmation.

## 6. Acceptance checks

- [ ] Backend confirms App ID and installation ID without outputting credentials.
- [ ] App private key is outside Git and APK; file ownership/mode are verified.
- [ ] Backend can mint an App JWT and exchange it for an installation token.
- [ ] Repository list contains only repositories in the selected installation.
- [ ] Installation token is never returned to the Android app.
- [ ] Contents read works for an allowed repository.
- [ ] Actions read returns run/job/log information for an allowed repository.
- [ ] A non-installed repository is rejected even if the client asks for it.
- [ ] Write operations require an approval record and are audited.
- [ ] Revoking the device credential blocks further Mobile Control API access.

## 7. Setup blockers

If the existing GitHub App has no installation on the intended repositories, ask the owner to install it or add those repositories. If the private key is unavailable on the VM, ask the owner to place it in the secure backend secret location using the approved out-of-band process. Never request that the owner paste the PEM or any token into a chat.