# Roadmap

## v0.2

- Per-boot history (last N runs: boot id, result, duration, parked flag).
- A hard OTA UID block that actually works with `CapBnd=0xc0` (nft/ndc or a
  dedicated firewall app), with a status row.
- Key import/export and a QR/share flow, so setup does not need `run-as`.
- A "Test ADB" action that runs `id` only (no payload) and reports auth vs
  connection failures distinctly.
- Payload hash comparison (`sha256sum`) instead of size-only skip.
- Foreground notification progress (state + attempt counter).

## v0.3

- Merge the agent panel into this app (WebView + SSE + notification actions),
  removing the separate `com.questlab.agentpanel` install.
- Panel connection health, reconnect/backoff, and a "server unreachable" row.
- Notification reply/approve actions for multi-field forms via a small form UI.

## Research

- True always-on overlay: Frida/ptrace hook into `vrshell`/compositor, or a
  bind-mounted patched library. Separate branch; never on the main root path.
- LSPosed/Vector modules require boot-time module loading, which conflicts with
  runtime-only root; document the trade-off before attempting.

## Tests

- Host: JVM tests for `SettingsStore`, status parsing, and sync message encoding.
- Device smoke script: install → generate/authorize key → provision → verify →
  reboot → assert `su`/permissive/Magisk, then capture logs.
- A fake ADB server fixture for `AdbSync` (STAT/SEND/DATA/DONE/OKAY) so payload
  provisioning can be tested without a headset.
