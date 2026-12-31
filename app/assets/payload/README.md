# Payload assets

This directory is populated by `scripts/fetch-payload.sh` and is not committed.

It contains the versioned Quest 3S payload for build `4183210021300610`:

- `timer` — rebuilt Lantern payload (CVE-2026-98260)
- `session.sh` — Rootbeer session (Magisk bootstrap + su mirror)
- `singularity_magisk.sh`, `singularity-Magisk.apk`
- `submount`, `asuid`, `fixdir`, `rb_daemon`, `rb_su`
- `post-root.sh`, `ota-block.sh` — this repo's scripts
- `VERSION` — provenance and SHA-256 hashes

Running `./build.sh` without this directory populated fails with a clear error.
