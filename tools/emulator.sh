#!/usr/bin/env bash
# Run the app in an Android TV emulator and capture screenshots.
#
# Usage:
#   tools/emulator.sh create       install the emulator packages and create the AVD
#   tools/emulator.sh start        boot the AVD headless
#   tools/emulator.sh wait         wait for the AVD to finish booting
#   tools/emulator.sh install      install the debug APK
#   tools/emulator.sh screenshot   capture viewer and screensaver screenshots
#   tools/emulator.sh stop         stop the AVD
#   tools/emulator.sh status       show the connected emulator
#
# Environment:
#   ANDROID_HOME   Android SDK (default: $HOME/android-sdk)
#   JAVA_HOME      JDK 17 or newer
#   EMU_HOME       AVD and user data (default: .emulator)
#   EMU_NAME       AVD name (default: glowreel-tv)
#   EMU_GPU        Emulator GPU mode (default: swiftshader_indirect)
#   API            TV system image API (default: 30)
#   EMU_SERIAL     adb serial (default: emulator-5554)

set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
EMU_HOME="${EMU_HOME:-$PROJECT_DIR/.emulator}"
EMU_NAME="${EMU_NAME:-glowreel-tv}"
EMU_GPU="${EMU_GPU:-swiftshader_indirect}"
API="${API:-30}"
EMU_SERIAL="${EMU_SERIAL:-emulator-5554}"
SYSTEM_IMAGE="system-images;android-$API;android-tv;x86"
AVD_HOME="$EMU_HOME/avd"
USER_HOME="$EMU_HOME/home"
SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
AVDMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager"
EMULATOR="$ANDROID_HOME/emulator/emulator"
ADB="${ADB:-$ANDROID_HOME/platform-tools/adb}"
APK="$PROJECT_DIR/app/build/outputs/apk/debug/app-debug.apk"
OUT="${OUT:-$PROJECT_DIR/screenshots}"

usage() {
    awk 'NR > 1 { if ($0 !~ /^#/) exit; sub(/^# ?/, ""); print }' "$0"
}

require_sdk() {
    if [ -z "$ANDROID_HOME" ] || [ ! -x "$SDKMANAGER" ]; then
        echo "error: set ANDROID_HOME to an SDK with cmdline-tools." >&2
        exit 1
    fi
    if [ -z "${JAVA_HOME:-}" ]; then
        echo "error: set JAVA_HOME to a JDK 17 or newer." >&2
        exit 1
    fi
    if [ ! -x "$ADB" ]; then
        echo "error: adb not found at $ADB" >&2
        exit 1
    fi
}

require_device() {
    if ! "$ADB" -s "$EMU_SERIAL" get-state >/dev/null 2>&1; then
        echo "error: $EMU_SERIAL is not online." >&2
        echo "Run tools/emulator.sh start and tools/emulator.sh wait." >&2
        exit 1
    fi
}

cmd_create() {
    require_sdk
    yes | "$SDKMANAGER" --licenses >/dev/null 2>&1 || true
    "$SDKMANAGER" --install "emulator" "platform-tools" "$SYSTEM_IMAGE"
    mkdir -p "$AVD_HOME" "$USER_HOME"
    if [ -f "$AVD_HOME/$EMU_NAME.ini" ]; then
        echo "AVD $EMU_NAME already exists in $AVD_HOME"
        return
    fi
    echo no | ANDROID_AVD_HOME="$AVD_HOME" ANDROID_USER_HOME="$USER_HOME" \
        "$AVDMANAGER" create avd -n "$EMU_NAME" -k "$SYSTEM_IMAGE" -d "tv_1080p"
    echo "Created $EMU_NAME"
}

cmd_start() {
    require_sdk
    if "$ADB" -s "$EMU_SERIAL" get-state >/dev/null 2>&1; then
        echo "$EMU_SERIAL is already running"
        return
    fi
    if [ ! -f "$AVD_HOME/$EMU_NAME.ini" ]; then
        echo "error: AVD $EMU_NAME is missing. Run tools/emulator.sh create." >&2
        exit 1
    fi

    export ANDROID_AVD_HOME="$AVD_HOME"
    export ANDROID_USER_HOME="$USER_HOME"
    local accel=()
    if [ -e /dev/kvm ]; then
        accel=(-accel on)
    else
        export ANDROID_I_WANT_MY_TCG=yes
        accel=(-accel off)
    fi

    mkdir -p "$EMU_HOME"
    if command -v setsid >/dev/null 2>&1; then
        setsid "$EMULATOR" -avd "$EMU_NAME" -no-window -no-audio -no-boot-anim \
            -gpu "$EMU_GPU" "${accel[@]}" -no-snapshot -netdelay none -netspeed full \
            > "$EMU_HOME/emulator.log" 2>&1 < /dev/null &
    else
        nohup "$EMULATOR" -avd "$EMU_NAME" -no-window -no-audio -no-boot-anim \
            -gpu "$EMU_GPU" "${accel[@]}" -no-snapshot -netdelay none -netspeed full \
            > "$EMU_HOME/emulator.log" 2>&1 &
    fi
    echo $! > "$EMU_HOME/emulator.pid"
    echo "Started $EMU_NAME. Log: $EMU_HOME/emulator.log"
}

cmd_wait() {
    require_sdk
    local count=0
    until "$ADB" -s "$EMU_SERIAL" get-state 2>/dev/null | grep -qE '^(device|offline)$'; do
        count=$((count + 1))
        if [ "$count" -ge 120 ]; then
            echo "error: $EMU_SERIAL did not appear" >&2
            exit 1
        fi
        sleep 5
    done
    count=0
    until [ "$("$ADB" -s "$EMU_SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
        count=$((count + 1))
        if [ "$count" -ge 120 ]; then
            echo "error: $EMU_SERIAL did not finish booting" >&2
            exit 1
        fi
        sleep 5
    done
    echo "$EMU_SERIAL booted"
}

cmd_install() {
    require_device
    if [ ! -f "$APK" ]; then
        echo "error: build the APK first: ./gradlew assembleDebug" >&2
        exit 1
    fi
    "$ADB" -s "$EMU_SERIAL" install -r "$APK"
}

cmd_screenshot() {
    require_device
    mkdir -p "$OUT"
    "$ADB" -s "$EMU_SERIAL" shell am force-stop nz.aghent.glowreel
    "$ADB" -s "$EMU_SERIAL" shell am start -n nz.aghent.glowreel/.MainActivity
    sleep 10
    "$ADB" -s "$EMU_SERIAL" exec-out screencap -p > "$OUT/viewer-emulator.png"
    "$ADB" -s "$EMU_SERIAL" shell settings put secure screensaver_components nz.aghent.glowreel/.ScreensaverService
    "$ADB" -s "$EMU_SERIAL" shell settings put secure screensaver_enabled 1
    "$ADB" -s "$EMU_SERIAL" shell settings put secure screensaver_activate_on_sleep 1
    "$ADB" -s "$EMU_SERIAL" shell am start -n com.android.systemui/.Somnambulator
    sleep 8
    "$ADB" -s "$EMU_SERIAL" exec-out screencap -p > "$OUT/screensaver-emulator.png"
    echo "Wrote $OUT/viewer-emulator.png and $OUT/screensaver-emulator.png"
}

cmd_stop() {
    "$ADB" -s "$EMU_SERIAL" emu kill >/dev/null 2>&1 || true
    if [ -f "$EMU_HOME/emulator.pid" ]; then
        kill "$(cat "$EMU_HOME/emulator.pid")" 2>/dev/null || true
        rm -f "$EMU_HOME/emulator.pid"
    fi
    echo "Stopped $EMU_NAME"
}

cmd_status() {
    "$ADB" devices -l
}

case "${1:-}" in
    create) cmd_create ;;
    start) cmd_start ;;
    wait) cmd_wait ;;
    install) cmd_install ;;
    screenshot) cmd_screenshot ;;
    stop) cmd_stop ;;
    status) cmd_status ;;
    *) usage; exit 0 ;;
esac
