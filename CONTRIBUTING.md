# Contributing

## Build

Run `mise install`, `mise run setup` and `mise run sdk`, then:

```bash
mise run build
mise run lint
mise run test
```

Without mise, set `JAVA_HOME` and `ANDROID_HOME` and run `./gradlew
assembleDebug`, `./gradlew lintDebug` and `./gradlew testDebugUnitTest`.

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`.

## Media

Put source videos in `media/screensaver`, WebMs in `media/webm`, GIFs in
`media/gif` and wallpapers in `media/wallpapers`. All four folders are ignored
by git. The bundled clips live in `app/src/main/assets/defaults`.
File-type test fixtures live in `app/src/test/resources/type-fixtures` and
are not packaged in the APK.

## Device check

A build is not a device pass. If you change the screensaver, the live
wallpaper or the viewer, check the change on a TV:

1. `export TV=<ip>:<port>`, then `tools/sync.sh install`.
2. Open Glowreel, register the screensaver as the README describes, then start
   it. On a fresh install the bundled clips play.
3. `adb -s "$TV" logcat -s GlowreelScreensaver` shows a `Showing` line for each
   item and no crash.
4. The clock sits in the top right corner and the media fills the screen.
5. In Open preview, Right or OK shows the next item, Left goes back and Back
   exits.
6. For decoder changes, also play an odd-sized H.264 clip and a 1080p clip and
   check for green frames.
7. For live wallpaper changes, use a launcher that supports live wallpapers.
   Set it from the setup screen and check that images, GIFs and videos switch
   after `wallpaper.interval.seconds`.

## Emulator

`tools/emulator.sh create` installs the TV emulator and creates a 1080p API 30
AVD. Then run `start`, `wait`, `install` and `screenshot`. The video layer can
stay black in the emulator; use the projector for final video checks.

## Style

- `.editorconfig` sets the defaults.
- No em dashes, no dead controls and no invented test results.
- Keep the README and the D-pad hints in sync with the code.

## Pull requests

Include what changed and what you ran. If the device check did not run, say so.
