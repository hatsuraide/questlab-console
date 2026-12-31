#!/usr/bin/env bash
# Install the built APK and grant notification permission.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ADB_SERIAL="${ADB_SERIAL:-}"
APK="$ROOT/dist/questlab-console.apk"

adb_cmd() {
  if [[ -n "$ADB_SERIAL" ]]; then adb -s "$ADB_SERIAL" "$@"; else adb "$@"; fi
}

[[ -f "$APK" ]] || { echo "missing $APK; run ./build.sh" >&2; exit 1; }
adb_cmd install -r "$APK"
adb_cmd shell pm grant com.questlab.console android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb_cmd shell am start -n com.questlab.console/.MainActivity
echo "installed. First run: Settings -> ADB key -> Generate, then scripts/authorize-key.sh."
