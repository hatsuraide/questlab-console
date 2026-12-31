# QuestLab Console

An Android app for managing runtime root on a Meta Quest 3S: on-device
auto-root, system toggles, a settings GUI, live status, and logs. It replaces a
"one service plus a hardcoded shell string" helper with a small, testable
architecture.

The app is intentionally **not** a bundle of random scripts. The shell payload is
treated as versioned build input; the app owns the state machine, settings,
retries, notifications, and diagnostics.

## What it does

- **Auto-root on boot**: `BOOT_COMPLETED` → foreground service → local adbd
  (`127.0.0.1:5555`) → payload sync → `timer ids` warm-up → `timer caps run
  session.sh` → `su` verification.
- **Manual root now** and **verify** actions.
- **Settings GUI** for boot behavior, delays/retries, OTA blocking, Horizon
  Worlds disable, keep-awake, ADB port, panel URL/pairing, ADB key management,
  diagnostics.
- **Live status card**: root state, SELinux, Magisk daemon, boot ID, last run.
- **Log viewer** with share/clear.
- **Agent panel launcher**: opens the companion `com.questlab.agentpanel` app
  with the configured server URL/pair code.
- **Safety guards**: one automatic attempt per boot; no retry after a parked
  zombie; explicit confirmation for manual root; no partition writes.

## Root model

Root is **runtime-only**. The app restores it on every boot by running the
CVE-2026-98260 payload from `/data/local/tmp` over a local ADB connection. A
successful root session can leave a parked zombie after one missed plant; do
not kill or reap it. Reboot clears it; the app re-roots.

## Build

Requirements: Linux, Android SDK with build-tools 34.0.0 and platform 34, a JDK
(17 recommended because d8 8.2.2 dislikes some javac 27 output), `zip`.

Third-party payload binaries are not committed to this repository. Put them in
a directory (see `app/assets/payload/README.md`) and point `PAYLOAD_SRC` at it:

```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk
export PAYLOAD_SRC=/path/to/payload
./scripts/fetch-payload.sh
./build.sh
# -> dist/questlab-console.apk
```

`ANDROID_SDK_ROOT` (or `ANDROID_HOME`) selects the SDK. If JDK 17 is installed
outside the default `PATH`, set `JDK17_HOME`.

Release builds are signed with a stable keystore from repository secrets:
`RELEASE_KEYSTORE_BASE64` (base64 PKCS#12), `RELEASE_KEYSTORE_PASS`,
`RELEASE_KEY_PASS`, and `RELEASE_KEY_ALIAS`. Local builds without
`RELEASE_KEYSTORE` fall back to a generated debug keystore.

## Install and first run

```bash
./scripts/install.sh
```

Set `ADB_SERIAL` if more than one device is attached.

The app generates its own ADB key on first launch. Authorize it while root is
live (the host's current ADB shell can run `su`; the key is appended as uid
`1000` because `adb_keys` is owned by `system`):

```bash
./scripts/authorize-key.sh
```

If a legacy auto-root helper is installed, disable it so the two do not race on
boot.

Open **QuestLab Console**, check the status card, set the panel URL, and use
**Root now** once to verify. On the next reboot the app should auto-root.

## Automation extras

For scripted setup and smoke tests, `MainActivity` accepts:

```bash
adb shell am start -n com.questlab.console/.MainActivity \
  --ez generate_key true --ez open_settings true
adb shell am start -n com.questlab.console/.MainActivity --ez provision true
adb shell am start -n com.questlab.console/.MainActivity --ez root_now true
adb shell am start -n com.questlab.console/.MainActivity --ez reboot true
adb shell am broadcast -a com.questlab.console.RUN
```

`scripts/smoke.sh` runs the whole sequence.

## Root flow notes

- Opening the app triggers an automatic verify, so the dashboard reflects the
  real device state without pressing Verify.
- The exploit is launched detached (`nohup`, output in
  `/data/local/tmp/questlab-root.out`, exit code in `questlab-root.rc`) and the
  service polls `su`. A parked zombie therefore no longer keeps the UI stuck at
  “Rooting…”.
- **Parked root**: root is live, but `timer` is parked and must not be killed.
  The status shows **Rooted**; the detail line notes the parked zombie and the
  primary button becomes **Reboot**.
- **Reboot required**: SELinux is Permissive or the `su` mirror exists, but `su`
  is not answering (a half-dead session). The app refuses to re-run the exploit
  and offers **Reboot**, which uses adbd's `reboot:` service.
- File push uses ADB sync v1 (`SEND <path>,<mode>`) with chunks sized to the
  peer’s `maxData - 8`; AdbLib drains queued data after a stream closes.

## Settings

| Section | Settings |
|---|---|
| Boot | auto-root, startup delay, max retries |
| System | block OTA, disable Horizon Worlds, keep awake |
| ADB | port, key fingerprint, generate/copy/authorize key |
| Agent panel | server URL, pair code, open/pair-and-open |
| Diagnostics | export log, copy diagnostics, reset settings |

## Safety

- No partition writes, no boot image patching, no Magisk direct install.
- The root session may panic; long-press power recovers. Do not retry after a
  parked zombie.
- SELinux is permissive while rooted; treat the headset as untrusted on shared
  networks.
- System partitions remain read-only. `/system/bin/su` is a tmpfs mirror that
  disappears on reboot.

## Layout

```
app/src/com/questlab/console/   app code
app/res/                        layouts, strings, theme
payload/                        our post-root scripts (tracked)
scripts/fetch-payload.sh        copies third-party payload into assets
scripts/authorize-key.sh        adds the app key to adb_keys via su
scripts/install.sh              install + grant notifications
vendor/AdbLib/                  vendored ADB protocol library (Apache-2.0)
docs/ARCHITECTURE.md            components and state machine
```
