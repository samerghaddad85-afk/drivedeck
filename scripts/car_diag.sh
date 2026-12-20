#!/usr/bin/env bash
# Read-only diagnostics for the BYD head unit (DiLink 3). Changes nothing on the car.
# Usage: ./car_diag.sh > car_diag_$(date +%Y%m%d_%H%M).txt
# Needs adb with USB debugging enabled on the head unit.
set -u
run() { echo "===== $*"; adb shell "$@" 2>&1; echo; }

run getprop ro.build.fingerprint
run getprop ro.product.model
run getprop ro.build.version.release
run wm size
run wm density
run pm list features
run pm list packages -f -3      # third party apps only
run pm list packages -s         # system apps
run pm list packages -d         # disabled apps
run dumpsys media_session       # run this WHILE music is playing
run cmd notification allowed_listeners
# Which BYD permissions exist and how they are protected (look for "protectionLevel").
# signature or privileged means a normal app cannot be granted it, so DriveDeck cannot use it.
run 'pm list permissions -f | grep -i -A3 byd'
run 'pm list packages | grep -i -E "byd|aircon|climate|hvac"'
run settings list secure        # read only, no changes
run dumpsys window windows | grep -E "mCurrentFocus|mFocusedApp" | head -5
