# <img src="docs/icon-512.png" alt="Glowreel icon" width="32" align="top"> Glowreel

An Android TV screensaver that plays your own videos, GIFs and wallpapers, with
a clock. It also includes a full-screen viewer and an optional live wallpaper.

![Screensaver](screenshots/projector-screensaver.png)

## Download

The signed APK is attached to the latest GitHub release:

https://github.com/AaronGhent/glowreel/releases/latest/download/glowreel.apk

Sideload it with `adb install -r glowreel.apk`. There is no Play Store listing,
and this APK is the only public download until the F-Droid submission is
accepted.

## Screenshots

| Viewer | Setup |
| --- | --- |
| ![Viewer](screenshots/projector-viewer.png) | ![Setup](screenshots/projector-settings.png) |

## Features

- **Screensaver (DreamService)**: plays a shuffled playlist of videos, GIFs and
  images from both media folders. Videos loop, short clips repeat, animated
  GIFs play, and a digital clock shows when `clock.enabled` is true.
- **Viewer (MainActivity)**: full-screen preview of images, GIFs and videos
  with D-pad controls. Open it from the setup screen. The clock is optional; the
  setup overlay hides after five seconds.
- **Live wallpaper (WallpaperService, optional)**: cycles images, GIFs and
  videos from both media folders with an EGL/OpenGL crossfade. It does not draw
  a clock; use a clock widget. Launch the app once so the bundled clips are
  copied. The stock Google TV launcher ignores it.
- **Projectivy wallpaper plugin (optional)**: a second APK in this repo
  (`projectivy-plugin/`) serves Glowreel media to Projectivy Launcher's own
  wallpaper provider API on devices that do not support live wallpapers.
- **Offline**: no network, no cloud, no storage permission. The app reads only
  its own external files folder.
- **Default media**: the APK bundles four starter clips, so a fresh install
  has something to show.

## Settings

The app opens on a setup screen:

- **Add media folder** opens the Android document picker. Local folders and
  document providers such as SMB, NFS or WebDAV work; Glowreel copies supported
  media into its own `screensaver` and `wallpapers` folders. Some Android TV
  builds, including the WK08K projector, ship a stub picker
  (`com.android.tv.frameworkpackagestubs`) and the action does nothing. Use
  `tools/sync.sh` or a file manager that provides `ACTION_OPEN_DOCUMENT_TREE`
  there.
- **Show clock** writes `clock.enabled` to `config.properties`.
- **Clock style**, **Clock format**, **Clock position** and **Clock colour** theme the screensaver and viewer clock.
- **Play order** writes `media.order`: Random (default), File name or Date.
- **Wallpaper interval** writes `wallpaper.interval.seconds` for the viewer and
  the live wallpaper. **Wallpaper fade** writes `wallpaper.fade.ms` for the
  viewer crossfade; the live wallpaper does not crossfade.
- **Open preview** starts the full-screen viewer.
- **Set as screensaver** writes `screensaver_components` and turns on the dream
  triggers, so Glowreel becomes the ambient screensaver. This needs a one-time grant:
  `adb shell pm grant nz.aghent.glowreel android.permission.WRITE_SECURE_SETTINGS`.
  Without the grant the screen shows that command on TV. On phones it explains
  that Glowreel is in the system Screen saver list and offers to open it, where
  picking Glowreel needs no grant.
- **Set as live wallpaper** opens the system confirmation for the live wallpaper.
  Launchers that do not support live wallpapers ignore it.
- **Open TV settings** opens the Android TV ambient settings. On phones this row
  is **Open screen saver settings** and opens the system screen saver list.

The setup screen is the launcher activity. The viewer is no longer the app tile.
On phones it follows device rotation and puts **Set as live wallpaper** first;
the system screen saver list includes Glowreel. The footer shows the app
version, versionCode and build commit.

### Preview

From the setup screen, choose Open preview. It cycles images, GIFs and
videos from both media trees. The setup overlay hides after five seconds; any
D-pad key shows it again. On phones, tap the right or left half of the screen to
move forward or back. Set `clock.enabled=false` to hide the clock. Clips keep
their aspect ratio and are center-cropped, so a 16:9 video on a portrait phone
shows the middle of the frame. On a TV landscape screen, videos, images and GIFs scale to fill the screen height: narrower media gets side bars, wider media crops a little at the sides. Phones keep center-crop.

### How it works

- The screensaver, viewer and live wallpaper build one playlist from videos,
  GIFs and images in the order from `media.order`: random by default, or sorted
  by file name or date. Each item crossfades over the one before it, with
`screensaver.fade.ms` setting the length.
- Short clips loop in whole multiples, at least twice. Clips longer than the
  target hold play once.
- Animated GIFs use `Movie`; stills and GIFs hold for the target duration.
  GIFs over 8 MB, wider than 1 megapixel, or over 60 million pixel-frames
  (width times height times frames) are left out because decoding and drawing
  them stalls TV hardware.
- Video and image layers center-crop to fill the screen.
- Decoder selection checks the codec's real capabilities (size, frame rate,
  profile and level). `auto` prefers software up to 1080p, then falls back to a
  supported decoder. A decode error retries once with the other decoder.
- Unsupported codecs are skipped instead of stopping the dream. A clip that fails
  decoding after its first frame releases its player and advances instead of
  holding a black screen.
- The viewer gives every video a watchdog at its duration plus five seconds, so
  a stalled player cannot freeze the preview.
- The clock uses the system 12 or 24 hour setting.

## Compatibility

| Item | Value |
| --- | --- |
| Minimum Android | API 23, Android 6.0 |
| Target Android | API 37, Android 17 |
| Compile SDK | 37 |
| Language | Java 17 source and target |
| ABIs | All. The APK has no native libraries. |
| Form factor | Android TV / Google TV, landscape, touchscreen optional |
| App version | 1.2.6 (versionCode 9) |

The APK installs on Android 6.0 and later. The screensaver uses `DreamService`,
which needs API 17 or newer. The live wallpaper uses `WallpaperService`, so
whether it appears depends on the launcher.

The app targets API 37 (Android 17), above the Android TV Play minimum
(API 34). The SDK has API 37.2 as the latest stable platform and API 38 in beta.
The build uses AGP 9.5.3 and Gradle 9.9.3. The target 37 build and lint pass.

Tested on a 32-bit Google TV projector (WK08K, Android 14): the viewer preview,
the screensaver and the clock toggle ran there, and the default media copied.
The app targets API 37 and runs on Android 14. The API 37 build and lint pass.
The app also launched on an API 37 phone emulator, where the live wallpaper
picker opened. The live wallpaper was not tested on the projector because the
stock Google TV launcher ignores live wallpapers. Other Android TV versions,
phones, tablets and launchers are not device-tested.

## Requirements

- JDK 17 or newer
- Android SDK with platform 37, build-tools 37, platform-tools and cmdline-tools
- `ffmpeg` for `tools/encode-defaults.sh`
- Python 3.13 with Pillow for the wallpaper tools (`mise run setup`)
- Optional: `mise` for the pinned environment

## Environment

`mise.toml` pins Java 21 and Python 3.13, sets `ANDROID_HOME`, adds the Android
SDK tools to `PATH`, and defines the common tasks:

```bash
mise install
mise run setup
mise run sdk
```

`ANDROID_HOME` defaults to `~/android-sdk`. Change it in `mise.toml` or override
it in `mise.local.toml` if your SDK lives elsewhere.

| Task | What it does |
| --- | --- |
| `mise run sdk` | Install platform 37 and build-tools 37 |
| `mise run build` | Build the debug APK |
| `mise run lint` | Run Android lint |
| `mise run test` | Run the unit tests |
| `mise run defaults` | Rebuild the bundled default clips |
| `mise run emulator -- create` | Install and create the TV emulator |
| `mise run check` | Print the tool versions |

Without mise, set `JAVA_HOME` and `ANDROID_HOME` and run the Gradle commands
below.

## Build

```bash
mise run build
# or
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

The Projectivy plugin is a separate module and APK:

```bash
./gradlew :projectivy-plugin:assembleDebug
# projectivy-plugin/build/outputs/apk/debug/projectivy-plugin-debug.apk
```

## Release

Signing key setup, the signed AAB build, the workflow secrets and the store
links are in `docs/release.md`.

## Install on a TV

### Wireless adb

The connect port changes whenever wireless debugging restarts. The pairing port
and the connect port are different.

1. On the TV, open Settings, System, Developer options, Wireless debugging.
2. Pair with the code and port under "Pair device with pairing code":
   `adb pair <ip>:<pair-port>`
3. Read the IP and port under "IP address & Port" and connect:
   `adb connect <ip>:<connect-port>`. Accept the prompt on the TV.
4. `adb devices -l` should show `device`, not `unauthorized`.

If `adb connect` says connection refused, the port is probably the pairing port.
Pair first. `ping` only checks reachability, not adb. If `adb connect` hangs,
use `timeout 20 adb connect <ip>:<port>`.

When done: `adb disconnect <ip>:<port>`.

### Check the device

```bash
TV=<ip>:<port>
adb -s "$TV" shell getprop ro.product.model
adb -s "$TV" shell getprop ro.build.version.release
adb -s "$TV" shell getprop ro.product.cpu.abilist
adb -s "$TV" shell pm has-feature android.software.leanback   # expect true
adb -s "$TV" shell pm list packages nz.aghent.glowreel        # existing install?
```

`ro.product.cpu.abilist` lists the ABIs. Glowreel has no native libraries, so
the same APK runs on 32-bit and 64-bit devices. If you add a native dependency,
build for the device ABI, for example `armeabi-v7a` on the 32-bit projector.

### Build and install

```bash
mise run build

TV=<ip>:<port> tools/sync.sh install
TV=<ip>:<port> tools/sync.sh config
TV=<ip>:<port> tools/sync.sh screensaver --limit 10
TV=<ip>:<port> tools/sync.sh wallpapers
```

`tools/sync.sh install` runs `adb install -r`. If it fails with a signature
mismatch or `INSTALL_FAILED_VERSION_DOWNGRADE`, stop. The installed app is a
debug build with a different key and a higher version code, so the release APK
cannot replace it. Uninstalling removes the app's external files, including
synced media, so ask before doing it. Do not run `pm clear`, reboot or
`adb root` as part of a routine install.

### Register the screensaver

On the setup screen, choose **Set as screensaver**. The app writes the secure
setting for you after a one-time grant:

```bash
TV=<ip>:<port>
adb -s "$TV" shell pm grant nz.aghent.glowreel android.permission.WRITE_SECURE_SETTINGS
```

Without the grant, the screen shows that command. You can also register the
dream by hand:

```bash
adb -s "$TV" shell settings put secure screensaver_components nz.aghent.glowreel/.ScreensaverService
adb -s "$TV" shell settings put secure screensaver_enabled 1
adb -s "$TV" shell settings put secure screensaver_activate_on_sleep 1
```

Check it:

```bash
adb -s "$TV" shell settings get secure screensaver_components
```

Start it from Settings, System, Ambient mode, Start now, or let the TV idle.
Google's Ambient settings can rewrite `screensaver_components`; reapply the
command if the stock Backdrop returns.

Restore the stock screensaver:

```bash
adb -s "$TV" shell settings put secure screensaver_components com.google.android.apps.tv.dreamx/.service.Backdrop
```

## Projectivy wallpaper plugin

Projectivy Launcher does not use Android live wallpapers. It has its own
wallpaper provider API instead, and this repo includes a second app for it:

| Module | Application ID | Purpose |
| --- | --- | --- |
| `:app` | `nz.aghent.glowreel` | Glowreel screensaver, viewer, live wallpaper and setup |
| `:projectivy-plugin` | `tv.projectivy.plugin.wallpaperprovider.glowreel` | Glowreel Wallpapers provider for Projectivy |

How it works:

1. Glowreel's `MediaProvider` exposes a read-only list at
   `content://nz.aghent.glowreel.media/items` and the files under
   `content://nz.aghent.glowreel.media/file/...`. The list comes from
   `MediaLibrary.allMedia`, so `media.order` and the GIF size and
   pixel-frame limits apply.
   Paths are restricted to Glowreel's own media folder.
2. The plugin's `WallpaperProviderService` implements Projectivy's
   `IWallpaperProviderService` AIDL API v1. On `Event.TimeElapsed` it queries
   the provider and returns `Wallpaper` entries: videos as `TYPE_VIDEO`, GIFs
   and images as `TYPE_IMAGE`, with crop display mode and Glowreel as author
   and source.
3. Projectivy caches the list for 30 minutes (`itemsCacheDurationMillis`) and
   picks wallpapers using its own update frequency and transition settings.
   The plugin holds no state; its settings screen only explains where to change
   media.

Install both APKs:

```bash
./gradlew :app:assembleDebug :projectivy-plugin:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r projectivy-plugin/build/outputs/apk/debug/projectivy-plugin-debug.apk
```

On the TV, open Glowreel once so media exists, then in Projectivy open Settings,
Appearance, Wallpaper, Launcher wallpaper and pick Glowreel Wallpapers. Restart
Projectivy after installing the plugin if the entry is not listed yet. Some
Projectivy builds show provider plugins only with Premium. The GitHub release
also carries the signed plugin APK as `glowreel-projectivy-plugin.apk`.

Projectivy controls how provider wallpapers change: its Image transition
setting (Fade, Zoom, slides) and Update frequency. The plugin API has no
transition or fade duration field, so a 2 second crossfade cannot be set from
the plugin; Projectivy uses its own fixed fade animation.

Limits seen on the WK08K projector: Projectivy's video wallpaper path fails on
the MediaTek OMX H.264 decoder (even for a 720p Main profile transcode), so
video wallpapers show a still frame. GIFs are sent as `IMAGE` and also show as
a still image in Projectivy. The plugin is a separate APK, not part of the
Glowreel release download; build it from source. The AIDL files come from the
Apache 2.0 Projectivy wallpaper provider template
(`spocky/projectivy-plugin-wallpaper-provider`).

## Media

### On-device folders

```
/sdcard/Android/data/nz.aghent.glowreel/files/screensaver/
/sdcard/Android/data/nz.aghent.glowreel/files/wallpapers/
/sdcard/Android/data/nz.aghent.glowreel/files/config.properties
```

The screensaver, the viewer and the live wallpaper all read media from both
trees, including `wallpapers/gif/` and `wallpapers/webm/`. The live wallpaper reads images, GIFs and videos
from both trees.

`tools/sync.sh wallpapers` writes GIFs to `wallpapers/gif/` and WebMs to
`wallpapers/webm/`. The app scans those subfolders too.

### Repo media

- `media/screensaver/`: source videos for the screensaver and the bundled defaults.
- `media/wallpapers/`: source images for the viewer and live wallpaper.
- `media/gif/`: GIFs, pushed to `wallpapers/gif/`.
- `media/webm/`: WebM videos, pushed to `wallpapers/webm/`.

All four folders are local and ignored by git. The bundled clips live in
`app/src/main/assets/defaults`.

`tools/sync.sh` pushes all four by default. Override `WALLS`, `GIFS`, `WEBMS`
and `TRIP` for other folders.

### Default media

The APK bundles four starter MP4 clips in `app/src/main/assets/defaults`. The
first time the setup screen, the viewer or the screensaver starts, the clips are
copied into an empty screensaver folder. A version marker stops them coming
back after the user deletes them. The copy runs on a background thread. The
clips add about 23 MB to the APK. They are original work by the project owner,
licensed under Apache-2.0; see `ASSETS.md`.

The WebM, GIF and wallpaper files used by the file-type tests live in
`app/src/test/resources/type-fixtures`. They are not packaged in the APK and
are not copied to the device.

Rebuild the bundled clips with `tools/encode-defaults.sh` after replacing the
source videos in `media/screensaver`. The source media is not committed; the
encoded clips are.

### Configuration

`config.properties` is read when the dream or viewer starts:

| Key | Default | Meaning |
| --- | --- | --- |
| `screensaver.video.seconds` | 30 | Target hold. Short clips loop up to `screensaver.max.loops` times; longer clips play once. |
| `screensaver.max.loops` | 3 | Cap on repeats for a clip shorter than the target hold. 1 plays each clip once. |
| `screensaver.fade.ms` | 2000 | Crossfade between screensaver items, images, GIFs and videos alike. 0 to 3000; 0 cuts instantly. |
| `screensaver.min.shortside` | 0 | Minimum video short side. 0 plays all resolutions; 1080 limits to HD. |
| `screensaver.decoder` | auto | `auto` prefers hardware for even 8-pixel aligned H.264 Baseline/Main up to level 4.2 and 1080p, and software otherwise (odd sizes and High profile turn green on the MStar decoder). A codec failure retries the other decoder. `software` and `hardware` force the preference; an unsupported file is skipped. On Android TV, WebM files are skipped: the projector VP8/VP9 hardware decoders fail and the software VP8 decoder crashes. |
| `wallpaper.interval.seconds` | 30 | Viewer and live wallpaper interval. Minimum 3. |
| `wallpaper.fade.ms` | 2000 | Crossfade between viewer items and live wallpaper slides. 0 to 3000; 0 cuts instantly. |
| `clock.enabled` | true | Clock on the screensaver and viewer. |
| `clock.style` | projectivy | Clock look: `projectivy` (dim, no pill, 24-hour without colon), `classic` (white on a dark pill), or `minimal` (white, no pill). |
| `clock.format` | 24 | `24` or `12` hour. |
| `clock.position` | top_right | `top_right`, `top_left`, `bottom_right` or `bottom_left`. |
| `clock.color` | default | `default`, `white`, `grey`, `amber` or `cyan`. |
| `audio.enabled` | false | Play video audio in the screensaver, viewer and live wallpaper. Off by default. |
| `media.order` | random | Playlist order for the screensaver, viewer and live wallpaper. `random` shuffles and reshuffles on wrap; `name` sorts by file name (A to Z); `date` sorts by modified time, oldest first. |

`tools/sync.sh config` writes the default file. If one already exists on the TV,
it asks before overwriting; `FORCE=1` skips the prompt. `tools/sync.sh all` keeps
an existing file.

### Sync commands

```bash
TV=<ip>:<port> tools/sync.sh install
TV=<ip>:<port> tools/sync.sh config
TV=<ip>:<port> tools/sync.sh screensaver --limit 10   # test set
TV=<ip>:<port> tools/sync.sh screensaver              # all videos
TV=<ip>:<port> tools/sync.sh wallpapers               # viewer and wallpaper media
TV=<ip>:<port> tools/sync.sh screensaver-component
TV=<ip>:<port> tools/sync.sh clock on                 # or clock off
TV=<ip>:<port> tools/sync.sh status
```

`--limit N` pushes the first N videos only.

## Emulator

`tools/emulator.sh create` installs the Android TV emulator packages and creates
a 1080p API 30 AVD in `.emulator/`. Then:

```bash
tools/emulator.sh start
tools/emulator.sh wait
tools/emulator.sh install
tools/emulator.sh screenshot
```

The script uses TCG when `/dev/kvm` is absent, so the first boot is slow.
`screenshot` writes `screenshots/viewer-emulator.png` and
`screensaver-emulator.png` at 1920x1080. The emulator renders the
viewer and the clock; the video layer can stay black under software rendering.
Use the projector for final video checks.

Use the phone profile to test the live wallpaper:

```bash
export PROFILE=phone
tools/emulator.sh create
tools/emulator.sh start
tools/emulator.sh wait
tools/emulator.sh install
tools/emulator.sh media
tools/emulator.sh wallpaper
```

`PROFILE=phone` creates a `glowreel-phone` AVD from `medium_phone`; the default
is `glowreel-tv`. `media` runs adb as root, pushes the local media as the app
uid and applies the app's SELinux label, which the stock image needs. `wallpaper`
opens the system live wallpaper picker, sets Glowreel and writes
`screenshots/wallpaper-emulator.png`. Video clips can fail to decode on the
emulator; the wallpaper skips them and keeps cycling the images and GIFs.

## Troubleshooting

### The first build looked broken

The first install appeared to do nothing. "Start now" returned to the previous
screen and the dream never started. The app was crashing in `onCreate`:
`DreamService.setContentView` was called before the dream window existed, which
throws an NPE. The system then reported a slow connection and gave up.

The fix attaches the view in `onDreamingStarted` and checks `getWindow()` for
null. The current `ScreensaverService` does this.

Portrait and square clips were left-aligned with black on the right. The player
uses scale-to-fit-with-cropping, so every clip fills the 16:9 frame.

### Wireless adb drops on sleep

Do not use `adb shell input keyevent KEYCODE_SLEEP` to test the dream over
wireless adb. The projector drops adb when it sleeps. Use the idle timer or the
on-screen Start now action.

### Pushed media is invisible to the app

`adb push` writes files as the `shell` user. Some Google TV builds read the
external folder as the app's own uid, so pushed files stay invisible: the setup
screen counts zero and the screensaver says "No media found". `chown` is refused
on `/sdcard`, so set the mode instead:

```bash
TV=<ip>:<port>
adb -s "$TV" shell "find /sdcard/Android/data/nz.aghent.glowreel/files -type f -exec chmod 644 {} +"
adb -s "$TV" shell "find /sdcard/Android/data/nz.aghent.glowreel/files -type d -exec chmod 755 {} +"
```

`tools/sync.sh` runs this after every push.

### Remote input

Each `input keyevent` can move focus out of the app. Announce the press before
sending it. If the app loses the foreground, recover with:

```bash
TV=<ip>:<port>
adb -s "$TV" shell am start -n nz.aghent.glowreel/.MainActivity
```

### The stock launcher ignores live wallpapers

The setup screen has a **Set as live wallpaper** action that opens the system
confirmation. The stock Google TV launcher ignores `WallpaperService` live
wallpapers. The viewer and screensaver still work. Use a launcher that supports
live wallpapers if you need the Home background.

## Development

### Wallpaper tools

`tools/wallpapers/prepare_tv_set.py` builds a 1920x1080 JPEG set from local
folders. Write to `media/wallpapers` so `tools/sync.sh wallpapers` can push it.

### Tests

Unit tests cover media type detection from file headers and extensions and the
playback order sorting. Run them with `./gradlew testDebugUnitTest`.

Instrumented E2E tests in `app/src/androidTest` cover the settings Play order
dialog, the viewer in name and date order with touch navigation, and the
screensaver in name order. Run them on the API 30 phone emulator with
`mise run e2e` (`tools/e2e.sh`): it boots the AVD, runs
`connectedDebugAndroidTest` and stops the emulator it started. The tests skip
on non-emulator devices because they swap the app media folder and restore it.

The gate is `mise run build`, `mise run lint`, `mise run test`, `mise run e2e`,
and the device check in `CONTRIBUTING.md`. The emulator can check layout and
D-pad handling but cannot reproduce the projector's 32-bit ABI, decoder set or
Google TV screensaver picker.

## Contributing

Read `CONTRIBUTING.md`. CI runs `assembleDebug` and `lintDebug` on every push
and pull request. The manual `release` workflow builds a signed AAB when the
signing secrets are set.

## Credits and license

Glowreel is made by Aaron Ghent <aaron@ghent.net.nz>.

- License: Apache-2.0, see `LICENSE`, `NOTICE` and `ASSETS.md`. The code, artwork
  and bundled clips are all Apache-2.0.
- Privacy: https://github.com/AaronGhent/glowreel/blob/master/docs/privacy.md.
  The app declares no `INTERNET` permission, so it cannot open network
  connections.
- Security: https://github.com/AaronGhent/glowreel/blob/master/SECURITY.md.
