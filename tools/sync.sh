#!/usr/bin/env bash
# Sync wallpapers, GIFs, WebMs and videos to the Google TV, install the APK,
# and register the DreamService.
#
# Usage:
#   tools/sync.sh install                 install/update the debug APK
#   tools/sync.sh wallpapers              push WALLS plus GIFS and WEBMS
#   tools/sync.sh screensaver [--limit N] push videos from TRIP (all by default)
#   tools/sync.sh config                  push config.properties (asks first if one exists; FORCE=1 skips the prompt)
#   tools/sync.sh screensaver-component   make the app the system screensaver
#   tools/sync.sh clock on|off            enable or disable the clock
#   tools/sync.sh all                     install + config + a test set of 10 videos + wallpapers/GIFs/WebMs
#   tools/sync.sh status                  show device, storage and app folders
#
# Environment:
#   TV=<ip>:<port>   adb serial of the TV (wireless debugging)
#   WALLS=<folder>   wallpaper source (default: media/wallpapers)
#   GIFS=<folder>    GIF source, pushed to wallpapers/gif (default: media/gif)
#   WEBMS=<folder>   WebM source, pushed to wallpapers/webm (default: media/webm)
#   TRIP=<folder>    video source (default: media/screensaver)

set -euo pipefail

TV="${TV:-}"
PKG="nz.aghent.glowreel"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
APK="$PROJECT_DIR/app/build/outputs/apk/debug/app-debug.apk"
WALLS="${WALLS:-$PROJECT_DIR/media/wallpapers}"
GIFS="${GIFS:-$PROJECT_DIR/media/gif}"
WEBMS="${WEBMS:-$PROJECT_DIR/media/webm}"
TRIP="${TRIP:-$PROJECT_DIR/media/screensaver}"
DEST="/sdcard/Android/data/$PKG/files"

adb_tv() {
    adb -s "$TV" "$@"
}

require_device() {
    if [ -z "$TV" ]; then
        echo "error: set TV=<ip>:<port> to the current wireless debugging port." >&2
        exit 1
    fi
    adb connect "$TV" >/dev/null 2>&1 || true
    local state
    state="$(adb -s "$TV" get-state 2>/dev/null || true)"
    if [ "$state" != "device" ]; then
        echo "error: $TV is not online (state: ${state:-missing})." >&2
        echo "Re-read the Wireless debugging port on the TV and set TV=ip:port." >&2
        exit 1
    fi
}

ensure_dirs() {
    adb_tv shell mkdir -p "$DEST/wallpapers" "$DEST/screensaver"
}

make_readable() {
    local dir="$1"
    # adb push writes files as shell. Some Google TV builds let the release app
    # read only world-readable files, and chown is refused on /sdcard.
    adb_tv shell "find '$dir' -type f -exec chmod 644 {} +" >/dev/null 2>&1 || true
    adb_tv shell "find '$dir' -type d -exec chmod 755 {} +" >/dev/null 2>&1 || true
}

cmd_install() {
    require_device
    if [ ! -f "$APK" ]; then
        echo "error: build the APK first: ./gradlew assembleDebug" >&2
        exit 1
    fi
    echo "Installing $(basename "$APK") on $TV"
    adb_tv install -r "$APK"
}

cmd_wallpapers() {
    require_device
    if [ ! -d "$WALLS" ]; then
        echo "error: wallpaper folder not found: $WALLS" >&2
        exit 1
    fi
    ensure_dirs
    adb_tv shell mkdir -p "$DEST/wallpapers/gif" "$DEST/wallpapers/webm"
    echo "Pushing wallpapers from $WALLS"
    adb_tv push --sync "$WALLS/." "$DEST/wallpapers/"
    if [ -d "$GIFS" ]; then
        echo "Pushing GIFs from $GIFS"
        adb_tv push --sync "$GIFS/." "$DEST/wallpapers/gif/" >/dev/null
    fi
    if [ -d "$WEBMS" ]; then
        echo "Pushing WebMs from $WEBMS"
        adb_tv push --sync "$WEBMS/." "$DEST/wallpapers/webm/" >/dev/null
    fi
    make_readable "$DEST/wallpapers"
    echo "Wallpapers on TV: $(adb_tv shell "find '$DEST/wallpapers' -type f | wc -l" | tr -d '\r')"
}

cmd_screensaver() {
    local limit=0
    while [ $# -gt 0 ]; do
        case "$1" in
            --limit) limit="${2:-0}"; shift 2 ;;
            *) echo "unknown option: $1" >&2; exit 2 ;;
        esac
    done
    require_device
    if [ ! -d "$TRIP" ]; then
        echo "error: screensaver folder not found: $TRIP" >&2
        exit 1
    fi
    ensure_dirs
    echo "Pushing videos from $TRIP (limit: ${limit:-all})"
    local count=0
    while IFS= read -r -d '' file; do
        if [ "$limit" -gt 0 ] && [ "$count" -ge "$limit" ]; then
            break
        fi
        adb_tv push --sync "$file" "$DEST/screensaver/" >/dev/null
        count=$((count + 1))
        printf '\r  %d pushed' "$count"
    done < <(find "$TRIP" -maxdepth 1 -type f \( -iname '*.mp4' -o -iname '*.webm' \) -print0 | sort -z)
    printf '\n'
    make_readable "$DEST/screensaver"
    echo "Videos on TV: $(adb_tv shell "ls '$DEST/screensaver' | wc -l" | tr -d '\r')"
}

config_exists_on_tv() {
    adb_tv shell "test -f '$DEST/config.properties' && echo yes" 2>/dev/null | tr -d '\r' | grep -qx yes
}

cmd_config() {
    require_device
    ensure_dirs
    if config_exists_on_tv && [ "${FORCE:-0}" != 1 ]; then
        if [ ! -t 0 ]; then
            echo "error: config.properties already exists on the TV. Rerun with FORCE=1 to overwrite it." >&2
            exit 1
        fi
        local answer
        read -r -p "config.properties already exists on the TV. Overwrite it? [y/N] " answer
        case "$answer" in
            y|Y|yes) ;;
            *) echo "Kept the existing config.properties"; return 0 ;;
        esac
    fi
    local tmp
    tmp="$(mktemp)"
    cat > "$tmp" <<'EOF'
# Glowreel runtime configuration.
# wallpaper.interval.seconds: how long each wallpaper stays (viewer + live wallpaper).
# screensaver.video.seconds: target hold; short clips loop up to screensaver.max.loops times.
# screensaver.max.loops: repeat cap for clips shorter than the hold.
# screensaver.fade.ms: crossfade between screensaver items, 0 to 3000 ms.
# wallpaper.fade.ms: crossfade between viewer items, 0 to 3000 ms.
# screensaver.min.shortside: minimum of video width/height; 0 = all resolutions, 1080 = HD only.
# screensaver.decoder: auto (hardware for safe H.264, software otherwise), software, or hardware.
# clock.enabled: show the clock on the screensaver and viewer.
# clock.style: projectivy, classic, or minimal. clock.format: 24 or 12.
# clock.position: top_right, top_left, bottom_right, or bottom_left. clock.color: default, white, grey, amber, or cyan.
# audio.enabled: play video audio (off by default).
# media.order: random (default), name, or date.
wallpaper.interval.seconds=30
wallpaper.fade.ms=2000
screensaver.video.seconds=30
screensaver.max.loops=3
screensaver.fade.ms=2000
screensaver.min.shortside=0
screensaver.decoder=auto
clock.enabled=true
clock.style=projectivy
clock.format=24
clock.position=top_right
clock.color=default
audio.enabled=false
media.order=random
EOF
    adb_tv push "$tmp" "$DEST/config.properties" >/dev/null
    rm -f "$tmp"
    adb_tv shell "chmod 644 '$DEST/config.properties'" >/dev/null 2>&1 || true
    echo "Pushed config.properties"
}

cmd_clock() {
    local value
    case "${1:-}" in
        on|true|1) value=true ;;
        off|false|0) value=false ;;
        *)
            echo "usage: tools/sync.sh clock on|off" >&2
            exit 2
            ;;
    esac
    require_device
    ensure_dirs
    local tmp
    tmp="$(mktemp)"
    if ! adb_tv pull "$DEST/config.properties" "$tmp" >/dev/null 2>&1; then
        cat > "$tmp" <<EOF
# Glowreel runtime configuration.
wallpaper.interval.seconds=30
wallpaper.fade.ms=2000
screensaver.video.seconds=30
screensaver.max.loops=3
screensaver.fade.ms=2000
screensaver.min.shortside=0
screensaver.decoder=auto
clock.enabled=$value
clock.style=projectivy
clock.format=24
clock.position=top_right
clock.color=default
audio.enabled=false
media.order=random
EOF
    elif grep -q '^clock.enabled=' "$tmp"; then
        sed -i "s/^clock.enabled=.*/clock.enabled=$value/" "$tmp"
    else
        printf '\nclock.enabled=%s\n' "$value" >> "$tmp"
    fi
    adb_tv push "$tmp" "$DEST/config.properties" >/dev/null
    rm -f "$tmp"
    adb_tv shell "chmod 644 '$DEST/config.properties'" >/dev/null 2>&1 || true
    echo "clock.enabled=$value"
}

cmd_screensaver_component() {
    require_device
    adb_tv shell settings put secure screensaver_components "$PKG/.ScreensaverService"
    echo -n "screensaver_components = "
    adb_tv shell settings get secure screensaver_components
    echo "Enable triggers:"
    adb_tv shell settings put secure screensaver_enabled 1
    adb_tv shell settings put secure screensaver_activate_on_sleep 1
}

cmd_status() {
    require_device
    echo "== device"
    adb_tv shell getprop ro.product.model
    adb_tv shell getprop ro.build.version.release
    adb_tv shell getprop ro.product.cpu.abilist
    adb_tv shell pm has-feature android.software.leanback || true
    echo "== app"
    adb_tv shell pm list packages "$PKG" || true
    echo "== storage"
    adb_tv shell df -h /data /storage/emulated
    echo "== app folders"
    adb_tv shell "du -sh '$DEST/wallpapers' '$DEST/screensaver' 2>/dev/null || true"
    adb_tv shell "find '$DEST/wallpapers' -type f 2>/dev/null | wc -l; find '$DEST/screensaver' -type f 2>/dev/null | wc -l"
    echo "== screensaver"
    adb_tv shell settings get secure screensaver_components
}

cmd_all() {
    cmd_install
    if config_exists_on_tv; then
        echo "Keeping the existing config.properties (run 'tools/sync.sh config' to replace it)"
    else
        cmd_config
    fi
    cmd_screensaver --limit 10
    cmd_wallpapers
    cmd_screensaver_component
}

case "${1:-}" in
    install) cmd_install ;;
    wallpapers) cmd_wallpapers ;;
    screensaver) shift; cmd_screensaver "$@" ;;
    config) cmd_config ;;
    screensaver-component) cmd_screensaver_component ;;
    clock) shift; cmd_clock "$@" ;;
    status) cmd_status ;;
    all) cmd_all ;;
    *)
        awk 'NR > 1 { if ($0 !~ /^#/) exit; sub(/^# ?/, ""); print }' "$0"
        exit 0
        ;;
esac
