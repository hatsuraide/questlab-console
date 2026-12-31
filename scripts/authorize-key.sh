#!/usr/bin/env bash
# Authorize the app's generated ADB key using the current root shell.
set -euo pipefail

ADB_SERIAL="${ADB_SERIAL:-}"
PKG="${PKG:-com.questlab.console}"

adb_cmd() {
  if [[ -n "$ADB_SERIAL" ]]; then adb -s "$ADB_SERIAL" "$@"; else adb "$@"; fi
}

echo "reading app public key from $PKG..."
KEY=$(adb_cmd shell run-as "$PKG" cat files/adbkey.adb 2>/dev/null | tr -d '\r\n')
if [[ -z "$KEY" ]]; then
  echo "no key found. Open the app once (Settings -> ADB key -> Generate), then retry." >&2
  exit 1
fi

echo "key: ${KEY:0:24}…"
# adb_keys is system:shell 0640; the rooted shell has no CAP_DAC_OVERRIDE.
# uid 1000 (system) is the owner and can append.
adb_cmd shell "su 1000 -c 'mkdir -p /data/misc/adb; test -f /data/misc/adb/adb_keys || touch /data/misc/adb/adb_keys; grep -qF \"$KEY\" /data/misc/adb/adb_keys || echo \"$KEY\" >> /data/misc/adb/adb_keys; chmod 640 /data/misc/adb/adb_keys'"
COUNT=$(adb_cmd shell "su 1000 -c 'grep -cF \"$KEY\" /data/misc/adb/adb_keys'" 2>/dev/null | tr -d '\r\n')
if [[ "${COUNT:-0}" -lt 1 ]]; then
  echo "key append failed (count=${COUNT:-0}); is root still live?" >&2
  exit 1
fi
echo "verified: key present in /data/misc/adb/adb_keys"
adb_cmd shell "su 0 -c 'setprop ctl.restart adbd'" 2>/dev/null || true
echo "authorized. adbd restarted; wait for the device to come back before continuing."
