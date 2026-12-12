#!/usr/bin/env python3
"""Build a 1920x1080 JPEG set for a TV from local wallpaper folders.

Uses Pillow, needs no network. Images are center-cropped to 16:9 and
downscaled, so a 1920x1200 wallpaper loses a little top and bottom.
True 16:9 sources are copied through the same path without meaningful crop.

Usage:
  python3 tools/wallpapers/prepare_tv_set.py \
      --from <source-folder> \
      --out media/wallpapers

Write to media/wallpapers so tools/sync.sh wallpapers can push it.

Files are named wall-<hash>.jpg, so reruns skip work already done.
"""

from __future__ import annotations

import argparse
import hashlib
import sys
from pathlib import Path

from PIL import Image, ImageOps

TARGET = (1920, 1080)
RATIO = 16 / 9
MIN_WIDTH, MIN_HEIGHT = 1920, 1080
EXTENSIONS = {".jpg", ".jpeg", ".png", ".bmp", ".gif", ".webp"}


class Fail(Exception):
    """Stops the run. The message is safe to print."""


def source_files(roots: list[Path]):
    for root in roots:
        if not root.is_dir():
            raise Fail(f"not a folder: {root}")
        for path in sorted(root.rglob("*")):
            if path.is_file() and path.suffix.lower() in EXTENSIONS:
                yield path


def shape_ok(width: int, height: int, strict: bool) -> bool:
    ratio = width / height
    if abs(ratio - RATIO) < 0.02:
        return True
    # 16:10 crops to 16:9 with about 10 percent lost top and bottom.
    return not strict and 1.58 <= ratio <= 1.86


def run(args: argparse.Namespace) -> int:
    roots = [Path(item).expanduser() for item in args.sources]
    out = Path(args.out).expanduser()
    out.mkdir(parents=True, exist_ok=True)

    seen: set[str] = set()
    done = skipped = rejected = failed = 0

    for source in source_files(roots):
        if args.max_count and done >= args.max_count:
            break
        try:
            digest = hashlib.sha256(source.read_bytes()).hexdigest()[:16]
        except OSError as err:
            print(f"skip {source}: {err}")
            failed += 1
            continue
        if digest in seen:
            skipped += 1
            continue
        seen.add(digest)
        target = out / f"wall-{digest}.jpg"
        if target.exists():
            skipped += 1
            continue
        try:
            with Image.open(source) as image:
                image = ImageOps.exif_transpose(image)
                if image.mode not in ("RGB", "L"):
                    image = image.convert("RGB")
                width, height = image.size
                if width < MIN_WIDTH or height < MIN_HEIGHT:
                    rejected += 1
                    continue
                if not shape_ok(width, height, args.strict):
                    rejected += 1
                    continue
                fitted = ImageOps.fit(
                    image, TARGET, method=Image.LANCZOS, centering=(0.5, 0.5)
                )
                fitted.save(target, "JPEG", quality=args.quality, optimize=True)
        except Exception as err:
            target.unlink(missing_ok=True)
            print(f"skip {source}: {err}")
            failed += 1
            continue
        done += 1
        if done % 50 == 0:
            print(f"  {done} written")

    print(
        f"done: {done} written, {skipped} duplicates or already present, "
        f"{rejected} wrong shape or too small, {failed} unreadable"
    )
    print(f"folder: {out}")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Build a 1920x1080 JPEG set for a TV from local folders."
    )
    parser.add_argument(
        "--from", dest="sources", action="append", required=True, metavar="DIR",
        help="source folder, repeatable",
    )
    parser.add_argument("--out", required=True, metavar="DIR", help="output folder")
    parser.add_argument(
        "--max-count", type=int, default=0,
        help="stop after this many new files (default: 0, all)",
    )
    parser.add_argument(
        "--quality", type=int, default=90, help="JPEG quality (default: 90)",
    )
    parser.add_argument(
        "--strict", action="store_true",
        help="only true 16:9, skip 16:10 that would be cropped",
    )
    args = parser.parse_args(argv)
    try:
        return run(args)
    except Fail as err:
        print(f"error: {err}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
