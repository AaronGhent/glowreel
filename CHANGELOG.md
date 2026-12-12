# Changelog

## 1.1 (versionCode 2)

- Defaults: the APK now bundles only the four original MP4 clips, about 23 MB.
  No default wallpapers, WebMs or GIFs are copied to a device.
- Tests: unit tests cover media type detection with tiny generated GIF, JPEG and
  WebM fixtures.
- Screenshots: projector captures are the store set; duplicate viewer and
  wallpaper images are removed.
- Playback: decoder selection now reads the video track and checks the codec's
  real capabilities (size, frame rate, profile and level) before choosing
  software or hardware. A decode error retries once with the other decoder.
- Viewer: every video gets a watchdog at its duration plus five seconds, so a
  stalled player cannot freeze the preview.
- Playback: 1080p60 clips now use the hardware decoder instead of a software
  decoder that reported `Format exceeds selected codec's capabilities`.
- Branding: adaptive launcher icon generated from `docs/icon-512.png`, including
  round and legacy densities.
- Setup screen: opening the app now copies the bundled clips. Before, only the
  viewer and the screensaver did, so the live wallpaper could start with none.
- Docs: privacy policy, Play Store listing, release checklist and asset
  licensing.
- Release: signed AAB build verified with the upload key.

## 1.0 (versionCode 1)

- First release: screensaver, viewer, live wallpaper, clock, crossfade, mixed
  video/GIF/image playlist, bundled defaults and setup screen.
