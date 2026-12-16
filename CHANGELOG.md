# Changelog

## 1.2 (versionCode 3)

- Playback: GIF and image decoding and playlist scanning run off the main
  thread, so large GIFs no longer freeze the screensaver, viewer or live
  wallpaper. GIFs over 20 MB are skipped.
- Dream: a video that fails decoding after its first frame releases its player
  and advances instead of holding a black screen.
- Crossfade: default wallpaper and screensaver fade is 2 seconds.
- Projectivy: added the Glowreel Wallpapers provider plugin (separate APK) and
  a read-only MediaProvider that serves Glowreel media to it.
- Docs: Projectivy plugin, emulator, test and troubleshooting notes.

## 1.1 (versionCode 2)

- Phone support: the setup screen follows device rotation, uses phone wording
  and row order, and pads for system bars on edge-to-edge Android 15 and newer.
  The viewer supports left and right touch taps and shows a touch hint.
- Screen saver: phones list Glowreel in the system Screen saver picker; Set as
  screensaver opens that picker when the adb grant is missing.
- Playback: videos and images center-crop to fill the screen on portrait phones.
- Play order: `media.order` and a Play order row (random default, file name,
  date) for the screensaver, viewer and live wallpaper.
- Settings: Wallpaper interval and fade pickers; the live wallpaper rereads the
  interval without resetting.
- Tests: instrumentation E2E suite, `tools/e2e.sh` and `mise run e2e`; phone
  profile, media and wallpaper helpers in `tools/emulator.sh`.
- Setup screen: shows the app version, versionCode and build commit in the footer.
- Sync: pushed media is made world-readable for Google TV builds that need it.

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
