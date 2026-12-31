#!/usr/bin/env bash
# Copy the versioned Quest 3S payload into app assets.
# Third-party binaries are intentionally not committed to the repo.
#
# Set PAYLOAD_SRC to a directory containing:
#   timer  session.sh  singularity_magisk.sh  singularity-Magisk.apk
#   submount  asuid  fixdir  rb_daemon  rb_su
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="${PAYLOAD_SRC:-}"
DST="$ROOT/app/assets/payload"

if [[ -z "$SRC" ]]; then
  echo "set PAYLOAD_SRC to the directory containing the third-party payload files" >&2
  exit 1
fi

for f in timer session.sh singularity_magisk.sh singularity-Magisk.apk \
         submount asuid fixdir rb_daemon rb_su; do
  [[ -e "$SRC/$f" ]] || { echo "missing: $SRC/$f" >&2; exit 1; }
done

mkdir -p "$DST"
install -m 0755 "$SRC/timer" "$DST/timer"
install -m 0755 "$SRC/session.sh" "$DST/session.sh"
install -m 0644 "$SRC/singularity_magisk.sh" "$DST/singularity_magisk.sh"
install -m 0644 "$SRC/singularity-Magisk.apk" "$DST/singularity-Magisk.apk"
for f in submount asuid fixdir rb_daemon rb_su; do
  install -m 0755 "$SRC/$f" "$DST/$f"
done
install -m 0755 "$ROOT/payload/post-root.sh" "$DST/post-root.sh"
install -m 0755 "$ROOT/payload/ota-block.sh" "$DST/ota-block.sh"

{
  echo "payload=quest-3s-4183210021300610"
  echo "fetched=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "source=external"
  sha256sum "$DST"/* | sed "s#$DST/##"
} > "$DST/VERSION"

echo "payload ready: $DST"
ls -lh "$DST" | tail -14
