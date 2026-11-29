#!/usr/bin/env bash
# Runs inside the emulator job: install the debug APK, then run the UI cases.
set -u
adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk
mkdir -p artifacts
python3 scripts/ui.py 2>&1 | tee artifacts/results.txt
exit "${PIPESTATUS[0]}"
