#!/usr/bin/env bash
# Installs DriveDeck over ADB and grants the permissions the app asks for.
# Usage: ./setup-adb.sh IP:PORT path/to/app-debug.apk
# Needs wireless or USB ADB enabled on the head unit. Changes only DriveDeck's own permissions.
# Accessibility is deliberately not granted: DriveDeck does not use it.
set -eu
PKG=com.drivedeck
DEVICE="${1:?usage: setup-adb.sh IP:PORT APK}"
APK="${2:?usage: setup-adb.sh IP:PORT APK}"

adb connect "$DEVICE"
adb install -r "$APK"
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO || true
adb shell pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION || true
adb shell pm grant "$PKG" android.permission.ACCESS_COARSE_LOCATION || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb shell cmd notification allow_listener "$PKG/$PKG.media.MusicListener" || true
adb shell dumpsys deviceidle whitelist "+$PKG" || true
adb shell am start -n "$PKG/$PKG.ui.MainActivity"
echo "Done. Check the screen. Permissions the car refuses are listed by scripts/car_diag.sh."
