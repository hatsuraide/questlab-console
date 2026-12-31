# Agent notes — QuestLab Console

## Mission

Maintain a real Android app for managing runtime root on a Quest 3S: auto-root,
system toggles, settings, status, logs. Keep the root flow safe and observable;
do not turn it back into a pile of hardcoded shell strings.

## Build

```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk
export PAYLOAD_SRC=/path/to/payload   # third-party payload files (gitignored)
./scripts/fetch-payload.sh
./build.sh                            # -> dist/questlab-console.apk
```

`ANDROID_SDK_ROOT` (or `ANDROID_HOME`) selects the SDK. JDK 17 is preferred;
set `JDK17_HOME` if it is not the default `javac`.

## Hard rules

- Runtime root only. No `boot`/`vbmeta`/partition writes, no Magisk direct install.
- Do not run the payload twice in one boot. If a session parks a zombie, reboot;
  do not kill/reap it.
- Never commit `app/assets/payload/*` or signing keys. Release signing uses the
  `RELEASE_KEYSTORE_*` / `RELEASE_KEY_*` GitHub secrets.
- Keep `SettingsStore` the single source of truth; the service and UI must not
  duplicate preference keys.
- Any new shell command belongs in `PayloadManager`/`post-root.sh`, not inline
  in an Activity.
- Root failures must be visible in the log and the status card, never silent.

## Architecture

See `docs/ARCHITECTURE.md`. The short version:

- `BootReceiver` → `RootService` (foreground, `dataSync`).
- `RootService` connects to `127.0.0.1:<port>` with `AdbClient`, provisions via
  `AdbSync`, warms `timer ids` twice, launches `timer caps run session.sh`
  detached, polls `su`, then runs `post-root.sh`.
- Opening the app triggers an automatic `ACTION_VERIFY`.
- `ROOTED_PARKED` and `NEEDS_REBOOT` expose a **Reboot** action instead of
  re-running the exploit.
- `StatusRepository` fans status/log updates to the dashboard and log viewer.
- `KeyManager` owns the ADB keypair; `scripts/authorize-key.sh` adds its public
  key to `adb_keys` while root is live.

## Testing

- Build must be clean with `javac --release 8`.
- On device: install, generate key, authorize, **Provision now**, then **Root
  now**, then reboot to test `BOOT_COMPLETED`.
- Disable any legacy auto-root helper before a reboot test so the two do not
  race.
- Capture `logcat -s QuestLab` and the `dist` SHA-256.
