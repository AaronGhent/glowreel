# Play Store listing

## App identity

- App name: Glowreel
- Package: `nz.aghent.glowreel`
- Category: Entertainment (TV)
- Content rating: Everyone
- Ads: No
- In-app purchases: No
- Privacy policy: `https://github.com/AaronGhent/glowreel/blob/master/docs/privacy.md` after the repository is public. The source is `docs/privacy.md`.

## Short description (80 characters)

An ambient screensaver for Android TV with your own videos, GIFs and wallpapers.

## Full description

Glowreel turns an Android TV or projector into a calm ambient display. It plays
a shuffled mix of your own videos, GIFs and wallpapers, with a large clock and a
soft crossfade between every item.

Highlights

- Mixed playlist: videos, animated GIFs and still images in one shuffle.
- Crossfade between every item, adjustable from 0 to 3 seconds.
- A digital clock that follows the TV's 12 or 24 hour setting.
- Full-screen preview with D-pad controls.
- Optional live wallpaper for launchers that support it.
- Works offline. No accounts, no ads, no network access.
- Bundled starter clips, so a fresh install has something to show.

Add your own media through the setup screen, or copy it into the app folder with
a file manager or adb. Glowreel keeps everything local on the device.

The stock Google TV launcher does not list third-party screensavers. Open
Settings, System, Ambient Screensaver, Start now. On some TV builds the setup
screen's Set as screensaver shortcut needs a one-time adb grant, as explained in
the app.

## Data safety

- Data collected: none.
- Data shared: none.
- Data encrypted in transit: not applicable, the app has no network access.
- Data deletion request: not applicable, no data is collected.

## Graphics

- App icon: `docs/icon-512.png` (512 x 512 PNG).
- Feature graphic: `docs/feature-graphic.png` (1024 x 500 PNG).
- Phone/tablet screenshots: not applicable; this is a TV app.
- TV screenshots (1920 x 1080):
  - `screenshots/projector-screensaver.png`
  - `screenshots/projector-viewer.png`
  - `screenshots/projector-settings.png`

## Release checklist

1. Set `versionCode` and `versionName` in `app/build.gradle`.
2. Create the upload key and `keystore.properties` (see README Release).
3. Run `./gradlew assembleDebug lintDebug testDebugUnitTest`.
4. Run `./gradlew bundleRelease` and confirm the AAB is signed.
5. Install the debug build on a TV and run the device check in
   `CONTRIBUTING.md`.
6. Upload the AAB to the internal test track.
7. Confirm the public privacy policy URL opens: `https://github.com/AaronGhent/glowreel/blob/master/docs/privacy.md`.
8. Complete Data safety, content rating and TV declarations in Play Console.
9. Promote to production.
