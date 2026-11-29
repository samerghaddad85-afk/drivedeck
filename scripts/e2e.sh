#!/usr/bin/env bash
# Runs inside the emulator job: install the debug APK, then run the UI cases.
set -u
adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk
mkdir -p artifacts
python3 scripts/ui.py 2>&1 | tee artifacts/results.txt
status=${PIPESTATUS[0]}

# Print a few screenshots into the log as base64, so they can be read without downloading artifacts.
for f in F01-H1 F04-H1 F05-H1; do
  img="artifacts/$f.png"
  [ -f "$img" ] || continue
  if command -v convert >/dev/null 2>&1; then convert "$img" -resize 50% "artifacts/$f-small.png" && img="artifacts/$f-small.png"; fi
  echo "IMG-BEGIN $f"
  base64 -w 200 "$img"
  echo "IMG-END $f"
done
exit "$status"
