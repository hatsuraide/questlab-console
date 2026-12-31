# Architecture

## Components

| Component | Responsibility |
|---|---|
| `App` | process-wide repository initialization |
| `SettingsStore` | typed SharedPreferences access; one source of truth |
| `StatusRepository` | current `RootStatus`, listener fan-out, ring log + file log |
| `RootStatus` | immutable status snapshot |
| `BootReceiver` | starts `RootService` on `BOOT_COMPLETED` if enabled |
| `RunReceiver` | `com.questlab.console.RUN` for scripted/manual starts |
| `RootService` | foreground state machine; owns ADB, payload, exploit, verify |
| `AdbClient` | connect/auth + `shell:` command execution |
| `AdbSync` | `sync:` file push (payload provisioning) |
| `KeyManager` | generate/load ADB keypair, ADB public key string, su authorize |
| `PayloadManager` | push assets to `/data/local/tmp`, write `questlab.conf`, chmod |
| `Notifications` | foreground + alert channels, content intents |
| `MainActivity` | dashboard, quick toggles, actions, auto-verify on open |
| `SettingsActivity` | settings GUI, key management, diagnostics |
| `LogActivity` | log viewer, share, clear |

## Root state machine

```
PRECHECK          `VERIFY_CMD` over a fresh ADB connection
  ├─ UID 0, no parked timer      → ROOTED
  ├─ UID 0, timer pid present    → ROOTED_PARKED
  ├─ UID != 0 + Permissive/su    → NEEDS_REBOOT  (half-dead session)
  └─ clean unrooted              → PROVISIONING
PROVISIONING      sync payload if size differs; chmod; write questlab.conf
  └─ ok
CALIBRATING       `timer ids` twice (cold trace pipeline needs a warm-up)
  └─ ok
ROOTING           launch detached: nohup timer caps run session.sh
                  output → questlab-root.out, rc → questlab-root.rc
                  poll `su` every 2 s (up to 180 s)
  ├─ su 0 + rc file              → ROOTED
  ├─ su 0 + no rc / timer pid    → ROOTED_PARKED  (do not retry)
  └─ exit non-zero / timeout     → FAILED
VERIFYING         post-root settings: OTA block, Horizon Worlds, keep awake
ROOTED / ROOTED_PARKED / NEEDS_REBOOT
```

`last_attempt_boot` is stored in SharedPreferences. An automatic boot run is
one-shot per boot. Opening the app triggers `ACTION_VERIFY` (throttled), so the
dashboard reflects live state. `ROOTED_PARKED` and `NEEDS_REBOOT` show a
**Reboot** action; `ACTION_REBOOT` asks adbd to reboot through the `reboot:`
service. A dead root session (SELinux Permissive or the `su` mirror present, but
`su` not answering) is never re-exploited; it requires a reboot.

## Payload provisioning

The app ships no third-party binaries in git. `scripts/fetch-payload.sh` copies
the versioned payload into `app/assets/payload/` at build time:

- `timer` (rebuilt Lantern Quest 3S payload for build `4183210021300610`)
- `session.sh`, `singularity_magisk.sh`, `singularity-Magisk.apk`
- `submount`, `asuid`, `fixdir`, `rb_daemon`, `rb_su`
- our `post-root.sh` and `ota-block.sh`

At runtime `PayloadManager` compares asset size with `stat -c %s` on
`/data/local/tmp/<name>` and only pushes changed files through `sync:`. Push uses
sync v1 `SEND <path>,<mode>` with chunks sized to the peer’s `maxData - 8`; the
vendored AdbLib drains queued data after a stream closes. It then sets
`chmod 755` on executables, `chmod 666` on logs, and `chmod 777` on
`/data/local/tmp` (the root child has no `CAP_DAC_OVERRIDE`).

`questlab.conf` is written by the app and read by `post-root.sh`:

```
BLOCK_OTA=1
DISABLE_HORIZON=1
KEEP_AWAKE=1
```

## ADB key model

`KeyManager` generates a 2048-bit RSA keypair on first use and stores:

- `files/adbkey` — PKCS#8 DER private key (AdbLib format)
- `files/adbkey.pub` — X.509 DER public key
- `files/adbkey.adb` — ADB public key string for `adb_keys`

`scripts/authorize-key.sh` reads `adbkey.adb` via `run-as` and appends it to
`/data/misc/adb/adb_keys` as uid `1000` (system), because `adb_keys` is
`system:shell 0640` and the rooted shell has no `CAP_DAC_OVERRIDE`. It then
restarts adbd as uid 0. The app can also attempt the same from Settings.

## Build

No Gradle. `build.sh` uses `aapt2` (compile/link resources), `javac`, `d8`,
`zipalign`, and `apksigner` from build-tools 34.0.0. This keeps the build
reproducible without an AGP/Gradle dependency.

## Non-goals

- Persistent root across a full wipe or Meta patch.
- Patching `boot`/`vbmeta` or any partition.
- A compositor-level overlay. That is a separate research project; this app
  manages root and the existing 2D panel.
