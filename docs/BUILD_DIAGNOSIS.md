# Build diagnosis — previous Gradle run (PID 7470)

## What happened

- A previous Gradle process (PID 7470, `GradleWrapperMain :app:assembleDebug`) was started in this workspace.
- It exited without producing a debug APK.
- Its captured output stopped at task `:app:mergeDebugGlobalSynthetics`.
- The captured `/tmp` build log is no longer available; it cannot be used as evidence.
- Per the task instructions, this run is **not** marked successful and must not be assumed to have produced a working build.

## Likely causes (unverified without the original log)

- `:app:mergeDebugGlobalSynthetics` is an AGP 8.13.2 synthetic-resources merge step; a failure there is often a transient environment/resource issue (OOM, daemon crash, disk space, or interrupted wrapper) rather than a source error.
- `gradle.properties` sets `org.gradle.jvmargs=-Xmx3g` and `org.gradle.parallel=true`; on a constrained VM the daemon may have been killed mid-build.
- No compile error was observed before the stop point, so the source tree may still build; the build simply did not complete.

## Low-memory build configuration

- This VM has only 2 CPU cores and ~887MB RAM. `gradle.properties` previously set `-Xmx3g` with `parallel=true`, causing heavy swap thrashing: the clean build stalled in `:app:compileDebugKotlin` for ~50 minutes with negligible CPU progress.
- Changed `gradle.properties`: `-Xmx768m`, `parallel=false`, `workers.max=1`, `kotlin.daemon.jvmargs=-Xmx512m`. No committed user work was touched (user's uncommitted changes remain only in `app/build.gradle.kts` and `gradlew`).

## SDK environment finding

- `/opt/android-sdk` exists but its `platforms/android-36` is incomplete (only `.installer/` marker, no `android.jar`/`package.xml`), and `sdkmanager` cannot finish installing it there ("Warning: Failed to read or create install properties file").
- A complete SDK exists at `/home/azureuser/android-sdk` with `platforms/android-36` (includes `android.jar`) and `build-tools/36.0.0`.
- The local (gitignored) `local.properties` now points Gradle at `/home/azureuser/android-sdk`. No change to committed files; `buildToolsVersion = "36.0.0"` from the user's existing `app/build.gradle.kts` change matches the installed build tools.

## Required action

Do not assume the old result. Run a fresh clean build:

```
./gradlew clean :app:assembleDebug
```

with `ANDROID_HOME=/opt/android-sdk` (or `local.properties` with `sdk.dir=/opt/android-sdk`, which is gitignored and already present locally). Any real error from that run must be fixed from its actual output before later stages proceed.
