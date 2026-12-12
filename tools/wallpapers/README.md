# Wallpaper tools

`prepare_tv_set.py` builds a 1920x1080 JPEG set from local folders:

```bash
python3 tools/wallpapers/prepare_tv_set.py \
    --from <source-folder> \
    --out media/wallpapers
```

Write to `media/wallpapers` so `tools/sync.sh wallpapers` can push the set to
the TV.
