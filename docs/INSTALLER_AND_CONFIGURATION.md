# SSH Installer and In-App Configuration

## First-run screen sequence

1. Welcome — explain that the user must provide their own Linux VM/VPS.
2. SSH Connection — hostname/IP, port, username and password/private-key authentication.
3. Verify Host — display SHA-256 fingerprint; require explicit confirmation.
4. Connection Test — authenticate and check that the SSH session is stable.
5. Server Preflight — read-only OS, architecture, sudo, disk, memory, packages, network and existing ZeroClaw checks.
6. Install Plan — show every intended command/action, file path, service and permission change.
7. User Approval — no mutation before approval.
8. Installation Progress — structured progress, current step, logs sanitized for secrets.
9. ZeroClaw Setup — provider, model, endpoint (if required), API key and other version-supported options.
10. Configuration Validation — validate config before activation.
11. Service Health — start/restart, inspect health and test provider connection where possible.
12. Connect Agent — pairing, SSH local forward, chat.

## SSH connection data

Required:
- host
- port
- username
- authentication type

Conditional:
- password
- imported private key
- private key passphrase

The app must not upload SSH credentials to any third-party API. Credentials are used to authenticate directly to the host the user entered. Host-key pinning is mandatory. On a host-key change, block the connection and require a deliberate re-verification flow.

## Preflight result model

Each check should return:
- stable check ID
- status: PASS / WARNING / BLOCKED / INFO
- human-readable explanation
- detected value where safe
- recommended action
- whether user action is required

Blocking examples:
- unsupported Linux distribution/architecture
- insufficient disk
- no sudo and no supported unprivileged installation path
- host-key verification failed
- network cannot reach trusted install source
- incompatible existing ZeroClaw installation

Warnings:
- low memory
- existing service/config that can be adopted
- optional package absent
- non-default SSH port

Preflight is read-only. It must not run package installation, write config, enable services or change firewall rules.

## Install plan

Plan includes:
- ZeroClaw release/version and source
- checksum/signature verification method
- packages to install
- files/directories to create
- service user/group
- systemd unit changes
- gateway bind/port
- backup locations
- rollback steps

Do not display a plan that claims exact verification when upstream does not publish a checksum/signature. Explain the actual verification method. Require approval before applying.

## Provider/model configuration

The app must query or package version-matched metadata based on the installed ZeroClaw version. It must not use a stale hardcoded provider/model list as if universal.

For each provider form field define:
- key and display label
- input type (text, password, URL, select)
- required/optional
- validation rule
- supported ZeroClaw version range
- whether the value is secret
- destination config key/path

API keys are masked. Model choices are filtered by provider when authoritative metadata exists. If a model catalogue is not authoritative, allow a documented custom model field instead of fabricating choices.

## Secure config write

Preferred flow:
1. Validate values on device without logging secrets.
2. Build a structured config payload.
3. Transfer it only over the authenticated SSH channel, using SFTP to a protected temporary path or a carefully designed stdin channel.
4. Set restrictive owner and mode on temporary file.
5. Validate using the installed ZeroClaw version's official CLI/schema mechanism.
6. Back up existing config.
7. Atomically replace active config.
8. Restart service only after validation succeeds.
9. Confirm service and Gateway health.
10. Remove temporary files and clear transient secret values from app state.

Do not interpolate API keys into shell commands or process arguments. Do not print the config file to logs. Diagnostics may show provider/model names and validation status, never credential values.

## Existing installation choices

If ZeroClaw is already installed, offer separate actions:
- Connect to existing installation
- Adopt and configure
- Repair
- Upgrade
- Reinstall (advanced, warning, backup and explicit confirmation)

Never make Reinstall the default. Never destroy existing session history or workspace data as part of repair/upgrade.

## Failure handling

If a stage fails:
- stop dependent steps
- show which step failed and a sanitized explanation
- preserve SSH access for recovery
- restore changed config/service files from backup when safe
- do not remove user data or a pre-existing healthy ZeroClaw
- allow retry from the failed stage after rechecking preconditions
- provide a diagnostic export with secrets redacted

## Uninstall behavior

The app may remove only components it installed and can identify by its own manifest/marker. It must ask separately before removing ZeroClaw, config, sessions, workspace or user data. Default uninstall should remove app-managed service integration only, not erase user data.
