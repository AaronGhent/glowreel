#!/usr/bin/env bash
# Rebuild the bundled default clips from the local video folder.
#
# Usage:
#   tools/encode-defaults.sh
#
# Environment:
#   SRC=media/screensaver   source MP4s
#
# Output:
#   app/src/main/assets/defaults/default_*.mp4

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
SRC="${SRC:-$PROJECT_DIR/media/screensaver}"
OUT_CLIPS="$PROJECT_DIR/app/src/main/assets/defaults"

if ! command -v ffmpeg >/dev/null 2>&1; then
    echo "error: ffmpeg is not installed" >&2
    exit 1
fi
if ! compgen -G "$SRC/*.mp4" >/dev/null; then
    echo "error: no MP4s found in $SRC" >&2
    exit 1
fi

mkdir -p "$OUT_CLIPS"
rm -f "$OUT_CLIPS"/default_*.mp4

index=1
for file in "$SRC"/*.mp4; do
    target=$(printf "%s/default_%02d.mp4" "$OUT_CLIPS" "$index")
    echo "Encoding $(basename "$file") -> $(basename "$target")"
    ffmpeg -y -nostdin -hide_banner -loglevel error -i "$file" \
        -vf "scale=1920:1080:force_original_aspect_ratio=increase:flags=lanczos,crop=1920:1080" \
        -c:v libx264 -profile:v high -level 4.1 -preset slow -crf 26 \
        -pix_fmt yuv420p -r 24 -an -map_metadata -1 \
        -colorspace bt709 -color_primaries bt709 -color_trc bt709 \
        -movflags +faststart "$target"
    index=$((index + 1))
done

echo
ls -lh "$OUT_CLIPS"
echo "Clips: $(du -sh "$OUT_CLIPS" | cut -f1)"
