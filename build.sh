#!/usr/bin/env bash
# Build QuestLab Console without Gradle.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"
OUT="$ROOT/build"
KS="$ROOT/keystore/debug.keystore"
PAYLOAD="$APP/assets/payload"

# JDK 17 is preferred: d8 8.2.2 can choke on javac 27 output for anonymous classes.
JAVAC="${JAVAC:-javac}"
KEYTOOL="${KEYTOOL:-keytool}"
if [[ -n "${JDK17_HOME:-}" && -x "$JDK17_HOME/bin/javac" ]]; then
  JAVAC="$JDK17_HOME/bin/javac"
  KEYTOOL="$JDK17_HOME/bin/keytool"
fi

if [[ -z "$SDK" ]]; then
  echo "set ANDROID_SDK_ROOT (or ANDROID_HOME) to an Android SDK with build-tools 34.0.0 and platform 34" >&2
  exit 1
fi

for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLATFORM"; do
  [[ -e "$f" ]] || { echo "missing $f" >&2; exit 1; }
done
[[ -f "$PAYLOAD/timer" ]] || { echo "payload missing; run ./scripts/fetch-payload.sh" >&2; exit 1; }

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen" "$ROOT/dist"

echo "[1/6] compile resources"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"

echo "[2/6] link resources"
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest "$APP/AndroidManifest.xml" \
  -A "$APP/assets" \
  --java "$OUT/gen" \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code 1 --version-name 0.1.0 \
  "$OUT/res.zip"

echo "[3/6] javac"
"$JAVAC" --release 8 -g:none -Xlint:-options \
  -classpath "$PLATFORM" \
  -d "$OUT/classes" \
  $(find "$APP/src" "$ROOT/vendor/AdbLib/src" "$OUT/gen" -name '*.java')

echo "[4/6] d8"
"$BT/d8" --lib "$PLATFORM" --min-api 29 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "[5/6] package"
( cd "$OUT" && zip -q -j base.apk dex/classes.dex )
"$BT/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "[6/6] sign"
if [[ -n "${RELEASE_KEYSTORE:-}" ]]; then
  [[ -f "$RELEASE_KEYSTORE" ]] || { echo "missing RELEASE_KEYSTORE: $RELEASE_KEYSTORE" >&2; exit 1; }
  ALIAS="${RELEASE_KEY_ALIAS:-questlab}"
  "$BT/apksigner" sign --ks "$RELEASE_KEYSTORE" --ks-key-alias "$ALIAS" \
    --ks-pass env:RELEASE_KEYSTORE_PASS --key-pass env:RELEASE_KEY_PASS \
    --out "$OUT/questlab-console.apk" "$OUT/aligned.apk"
else
  if [[ ! -f "$KS" ]]; then
    mkdir -p "$(dirname "$KS")"
    "$KEYTOOL" -genkeypair -keystore "$KS" -alias questlab \
      -storepass questlab -keypass questlab -keyalg RSA -keysize 2048 \
      -validity 10000 -dname "CN=QuestLab Console,O=QuestLab,C=US" >/dev/null 2>&1
  fi
  "$BT/apksigner" sign --ks "$KS" --ks-pass pass:questlab --key-pass pass:questlab \
    --out "$OUT/questlab-console.apk" "$OUT/aligned.apk"
fi
"$BT/apksigner" verify --print-certs "$OUT/questlab-console.apk" | head -3

cp "$OUT/questlab-console.apk" "$ROOT/dist/questlab-console.apk"
echo
ls -lh "$OUT/questlab-console.apk"
sha256sum "$OUT/questlab-console.apk"
