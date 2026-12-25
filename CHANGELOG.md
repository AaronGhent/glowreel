# Changelog

## 1.2.6 (versionCode 9)

- TV layout: videos, images and GIFs scale to fill the screen height.
  Narrower clips (square, 4:3, portrait) get side bars; wider clips crop
  slightly at the sides. Phones keep center-crop.

## 1.2.5 (versionCode 8)

- TV layout: tall portrait images and GIFs on a landscape screen now fit with
  black side bars, matching the tall-video behavior. Phones keep center-crop.

## 1.2.4 (versionCode 7)

- Live wallpaper: images, GIFs and videos now crossfade with an EGL/OpenGL
  compositor using `wallpaper.fade.ms` (2 seconds by default), instead of hard
  cuts. Video frames render through SurfaceTexture and ExoPlayer; images and
  GIFs upload as textures and blend in the shader.

## 1.2.3 (versionCode 6)

- Video crop: portrait/tall videos on a landscape screen now fit with black
  side bars instead of cropping the top and bottom. Landscape clips still
  center-crop, and portrait phones keep center-crop for landscape clips.

## 1.2.2 (versionCode 5)

- GIFs: buffered stream parser and an 8 MB size cap with the 1 megapixel and
  60 million pixel-frame limits; dream startup drops from ~37 s to ~1.5 s.
- Video: `auto` uses hardware only for safe H.264 (even, 8-pixel aligned,
  Baseline/Main, 1080p, level 4.2). WebM is skipped on Android TV because the
  VP8/VP9 hardware decoders fail and the software VP8 decoder crashes.
- Dream: `screensaver.max.loops` (default 3) caps short clip repeats.
- Clock: matches Projectivy's 24-hour dim grey style by default, with settings
  for style, format, position and colour.
- Audio: video audio is muted by default; new Play audio toggle writes
  `audio.enabled`.
- Tests: expanded unit tests and 12 E2E tests covering the provider, GIF
  limits, audio and clock settings.

## 1.2.1 (versionCode 4)

- GIFs: skip files over 20 MB, wider than 1 megapixel, or over 60 million
  pixel-frames so large GIFs no longer stall the projector or spike memory.
- Decoding: `auto` prefers hardware for even 8-pixel aligned H.264
  Baseline/Main up to 1080p level 4.2 and for VP8/VP9 up to 1080p and 60 fps,
  falling back to software. This avoids the software VP8 decoder crash and
  cuts CPU use on the projector.
- Dream: `screensaver.max.loops` (default 3) caps how many times a clip
  shorter than the hold repeats; set 1 to play once.
- Tests: unit coverage for the GIF budget and loop cap; E2E coverage for
  MediaProvider listing and streaming, GIF filtering, and 2 second defaults.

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
