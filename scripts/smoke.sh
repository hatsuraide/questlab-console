#!/usr/bin/env bash
# End-to-end smoke test on a connected, already-rooted headset.
# Set ADB_SERIAL if more than one device is attached.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ADB_SERIAL="${ADB_SERIAL:-}"
APK="$ROOT/dist/questlab-console.apk"
PKG=com.questlab.console

adb_cmd() {
  if [[ -n "$ADB_SERIAL" ]]; then adb -s "$ADB_SERIAL" "$@"; else adb "$@"; fi
}

say() { printf '\n== %s ==\n' "$*"; }

say "device"
if [[ -n "$ADB_SERIAL" ]]; then adb connect "$ADB_SERIAL" >/dev/null 2>&1 || true; fi
adb_cmd get-state

say "install"
adb_cmd install -r "$APK"
adb_cmd shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true

say "generate key + open settings"
adb_cmd shell am force-stop "$PKG"
adb_cmd shell am start -n "$PKG/.MainActivity" \
  --ez generate_key true --ez open_settings true
sleep 2
adb_cmd shell run-as "$PKG" ls -l files

say "authorize key"
"$ROOT/scripts/authorize-key.sh"

say "wait for adbd"
for i in $(seq 1 45); do
  if [[ -n "$ADB_SERIAL" ]]; then adb connect "$ADB_SERIAL" >/dev/null 2>&1 || true; fi
  state=$(adb_cmd get-state 2>/dev/null || true)
  [[ "$state" == "device" ]] && break
  sleep 1
done
adb_cmd wait-for-device

say "provision (tests AdbSync)"
adb_cmd shell am force-stop "$PKG"
adb_cmd shell am start -n "$PKG/.MainActivity" --ez provision true
sleep 10
adb_cmd logcat -d -s QuestLab | tail -30

say "root now (app connects with its own key, should skip or root)"
adb_cmd shell am start -n "$PKG/.MainActivity" --ez root_now true
sleep 35
adb_cmd logcat -d -s QuestLab | tail -40
adb_cmd shell 'su -c id -u; getenforce; pidof magiskd'

say "app log"
adb_cmd shell run-as "$PKG" cat files/questlab.log 2>/dev/null | tail -40 || true
