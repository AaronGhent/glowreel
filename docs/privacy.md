# Glowreel privacy policy

Effective date: 8 December 2026

Public URL: https://github.com/AaronGhent/glowreel/blob/master/docs/privacy.md

Glowreel is an Android TV ambient app made by Aaron Ghent
(aaron@ghent.net.nz). This policy covers the Glowreel app
(`nz.aghent.glowreel`).

## What Glowreel collects

Nothing. Glowreel has no accounts, no analytics, no advertising, no crash
reporting and no network access. The app does not send any data off the device.

## Media and files

Glowreel reads videos, GIFs and images from its own app-specific external files
folder (`Android/data/nz.aghent.glowreel/files`). The optional Add media folder
action copies files the user selects into that folder. Files are never uploaded
or shared.

The app asks for no storage permission. It uses the app-specific folder that
Android assigns to it.

## Permissions

- `android.permission.WRITE_SECURE_SETTINGS` is optional and cannot be granted
  from the Play Store. It is used only by the Set as screensaver action to write
  the `screensaver_components` secure setting. Grant it once with adb if you
  want that shortcut:
  `adb shell pm grant nz.aghent.glowreel android.permission.WRITE_SECURE_SETTINGS`
- `android.permission.ACCESS_NETWORK_STATE` comes from the Media3 library
  (`androidx.media3:media3-common`). ExoPlayer reads the device's connectivity
  state.
- `android.permission.WAKE_LOCK` comes from Media3 ExoPlayer
  (`androidx.media3:media3-exoplayer`). It keeps the CPU awake while a clip is
  playing.
- `android.permission.BIND_DREAM_SERVICE` and
  `android.permission.BIND_WALLPAPER` are service bind permissions declared so
  Android can start the screensaver and live wallpaper.

The app declares no `INTERNET` permission, so neither permission grants network
access.

## Children

Glowreel is not directed at children and collects no personal data from anyone.

## Changes

If this policy changes, the new version will be published with the app. The
current version is always available in the app repository.

## Contact

Questions: aaron@ghent.net.nz
