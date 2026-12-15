#!/usr/bin/env bash
# Boot the API 30 phone emulator and run the instrumented E2E tests.
#
# Usage:
#   tools/e2e.sh
#
# Environment:
#   ANDROID_HOME   Android SDK (default: $HOME/android-sdk)
#   JAVA_HOME      JDK 17 or newer
#   EMU_HOME       AVD and user data (default: .emulator)
#   EMU_NAME       AVD name (default: glowreel-phone)
#   EMU_SERIAL     adb serial (default: emulator-5554)

set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
EMU_HOME="${EMU_HOME:-$PROJECT_DIR/.emulator}"
EMU_NAME="${EMU_NAME:-glowreel-phone}"
EMU_SERIAL="${EMU_SERIAL:-emulator-5554}"
ADB="${ADB:-$ANDROID_HOME/platform-tools/adb}"
PROFILE="${PROFILE:-phone}"
export ANDROID_HOME EMU_HOME EMU_NAME EMU_SERIAL PROFILE

started=0
if [ ! -f "$EMU_HOME/avd/$EMU_NAME.ini" ]; then
    "$PROJECT_DIR/tools/emulator.sh" create
fi
if ! "$ADB" -s "$EMU_SERIAL" get-state >/dev/null 2>&1; then
    "$PROJECT_DIR/tools/emulator.sh" start
    started=1
fi

cleanup() {
    if [ "$started" = 1 ]; then
        "$PROJECT_DIR/tools/emulator.sh" stop >/dev/null || true
    fi
}
trap cleanup EXIT

"$PROJECT_DIR/tools/emulator.sh" wait
# A release-signed install on the AVD blocks the debug test APK.
"$ADB" -s "$EMU_SERIAL" uninstall nz.aghent.glowreel >/dev/null 2>&1 || true
ANDROID_SERIAL="$EMU_SERIAL" "$PROJECT_DIR/gradlew" -p "$PROJECT_DIR" connectedDebugAndroidTest
