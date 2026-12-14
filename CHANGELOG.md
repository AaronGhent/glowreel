# Changelog

## 1.0 (versionCode 1)

- First release: screensaver, viewer, live wallpaper, clock, crossfade, mixed
  video/GIF/image playlist, bundled defaults and setup screen.
- Defaults: the APK bundles four MP4 clips, about 23 MB. No default wallpapers,
  WebMs or GIFs are copied to a device.
- Tests: unit tests cover media type detection with tiny generated GIF, JPEG and
  WebM fixtures.
- Screenshots: projector captures are the store set.
- Playback: decoder selection reads the video track and checks the codec's
  capabilities (size, frame rate, profile and level) before choosing software or
  hardware. A decode error retries once with the other decoder.
- Viewer: every video gets a watchdog at its duration plus five seconds, so a
  stalled player cannot freeze the preview.
- Playback: 1080p60 clips use the hardware decoder.
- Branding: adaptive launcher icon generated from `docs/icon-512.png`, including
  round and legacy densities.
- Setup screen: opening the app copies the bundled clips, so the live wallpaper
  does not start with none.
- Docs: privacy policy, Play Store listing, release checklist and asset
  licensing.
- Release: signed AAB build verified with the upload key.
