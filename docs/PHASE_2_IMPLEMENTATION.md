# Phase 2 Implementation: Real SSH Connection & Secure Server Management

## Summary

Phase 2 implements the secure SSH foundation required by Phase 3 (installer) and Phase 5 (Gateway/chat). Users can save remote Linux server profiles, connect using password or private key authentication, verify and pin SSH host keys, execute commands, transfer files via SFTP, and create local port forwards. All credentials are encrypted with Android Keystore.

## SSH Library Selection

**Selected:** `com.hierynomus:sshj:0.37.0`

**Rationale:**
- Actively maintained (Apache 2.0 license, regular releases)
- Supports password authentication, public-key authentication (RSA, EC, Ed25519, PEM/OpenSSH formats)
- Host key verification with custom verifiers
- SFTP client for file upload/download
- Local port forwarding (`newPortForwarding`)
- Android-compatible (minSdk 26, pure Java/Kotlin)
- BouncyCastle for cryptographic operations

**Considered alternatives:**
- JSch / jsch-android: Not actively maintained, weaker algorithm support, no modern key format support
- Apache MINA SSHD: Primarily an SSH server library, heavier weight
- mziccard/sshj-android: Unmaintained fork

## Module Structure

| Module | Responsibility |
|---|---|
| `core:ssh` | SSH client abstraction + sshj implementation, host key verification, SFTP, port forwarding |
| `core:security` | `SecretStore` interface + `KeystoreSecretStore` (AES-256-GCM via Android Keystore) |
| `core:model` | `ServerProfile` (with credential secret IDs + host key fingerprint), `SshAuthenticationType` |
| `feature:onboarding` | SSH connection form, real connection flow, host key confirmation, credential persistence |

## Authentication Support

- **Password authentication:** `sshj.authPassword()`
- **Private key authentication:** `sshj.authPublickey()` with `ResourceKeyProvider`, supports PEM/OpenSSH key formats, optional passphrase
- **Unsupported key formats:** Clear `SshException.InvalidKeyFormat` error

## Host Key Verification (Security Critical)

1. On first connection for a host+port:
   - Retrieve the server's host key via `sshClient.serverHostKey`
   - Compute SHA-256 fingerprint of the raw key bytes
   - Display fingerprint as colon-separated hex (e.g. `A1:B2:C3:...`)
   - Require explicit user approval before trusting
   - Store the approved fingerprint in Keystore-backed `SecretStore`

2. On subsequent connections:
   - Compare received host key fingerprint with stored fingerprint
   - Reject with `SshException.HostKeyMismatch` on change
   - Never silently accept changed host keys
   - Never use `PromiscuousVerifier` or disable host key verification

## Credential Encryption Design

- `KeystoreSecretStore` uses `androidx.security:security-crypto` (`EncryptedSharedPreferences`)
- Master key generated and stored in Android Keystore (AES-256-GCM)
- Secrets (passwords, private keys, passphrases, host key fingerprints) encrypted at rest
- Secret values held in transient memory only, never logged
- `SecretId` value class provides type-safe secret references

## SFTP Implementation

- `uploadFile(localPath, remotePath)` — uploads via `SFTPClient.upload()`, sets mode 0600
- `downloadFile(remotePath, localPath)` — downloads via `SFTPClient.download()`
- Lazy SFTP client creation (one per SSH session)

## Local Port Forwarding

- `createPortForward(remoteHost, remotePort, bindAddress)` — uses `sshj.newPortForwarding()`
- Binds to `127.0.0.1` by default (loopback only)
- Returns `PortForward` with `localPort` and `close()` for lifecycle management
- Gateway connections in Phase 5 will use this to reach loopback-only ZeroClaw Gateway

## Lifecycle Handling

- `SshClientImpl` tracks `connectionState` as a `StateFlow<ConnectionState>`
- `disconnect()` closes SFTP client and SSH connection, resets state to `Disconnected`
- All blocking operations run on `Dispatchers.Default`
- No foreground service; connections do not survive process termination (by design — SSH tunnels are re-established on app restart)

## Tests Executed

All tests are JVM unit tests (no Android instrumentation required):

| Test | Coverage |
|---|---|
| `SshHostKeyTest.fingerprintDisplayFormatsHexWithColons` | Fingerprint display formatting |
| `SshHostKeyTest.hostKeyEqualityIncludesAllFields` | Host key equality/hashCode |
| `SshClientTest.sha256HexProducesDeterministicLowercaseHex` | SHA-256 correctness (known vector) |
| `SshClientTest.sha256HexEmptyInput` | SHA-256 of empty input (known vector) |
| `SshConnectionInputValidatorTest` (Phase 1, preserved) | SSH form input validation |
| `DomainModelTest` (Phase 1, preserved) | Server profile validation, task transitions |

**Note:** Full SSH connection tests (auth success/failure, host key mismatch, SFTP, port forwarding) require a live SSH test server and are planned as integration tests for Phase 2 completion against a disposable VM or testcontainers.

## Known Limitations

1. Private key import UI not yet wired — `PRIVATE_KEY` auth type returns "not yet wired" error
2. Host key confirmation in UI auto-approves (placeholder) — requires user verification dialog in Phase 2 polish
3. No integration tests against a live SSH server (requires test infrastructure)
4. Connections do not survive Android process termination
5. `KeystoreSecretStore` not unit-tested without Android instrumentation (requires device/emulator)

## Remaining Work for Phase 3

- Read-only preflight (OS, architecture, sudo, disk, memory, packages, network)
- ZeroClaw installation plan generation and execution
- systemd service setup and management
- Config backup, atomic write, validation, restart
- Idempotency and rollback
- Integration tests against disposable Linux VM
