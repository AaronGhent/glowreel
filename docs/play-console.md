# Play Console upload guide

This is the step after the signed AAB is built.

## What you need

- AAB: `app/build/outputs/bundle/release/app-release.aab`
- Upload key: `upload.jks` and `keystore.properties` (keep both out of git)
- App icon: `docs/icon-512.png`
- Feature graphic: `docs/feature-graphic.png`
- TV screenshots: `screenshots/projector-screensaver.png`,
  `screenshots/projector-viewer.png`, `screenshots/projector-settings.png`
- Privacy policy text: `docs/privacy.md`, public URL `https://github.com/AaronGhent/glowreel/blob/master/docs/privacy.md`
- Store copy: `docs/store-listing.md`

## 1. Create the app

1. Open Play Console and choose Create app.
2. App name: Glowreel. Default language: English.
3. App or game: App. Free or paid: Free.
4. Accept the developer program policies and the US export declaration.

## 2. Complete App content

Open App content and fill every section:

- Privacy policy: paste `https://github.com/AaronGhent/glowreel/blob/master/docs/privacy.md` after the repository is public.
- Ads: No ads.
- App access: All functionality is available without special access.
- Content rating: complete the questionnaire. The expected rating is Everyone.
- Target audience: 13+ or 18+ as appropriate for an ambient display. Do not
  select children.
- Data safety: no data collected, no data shared, no network access.
- Government apps: No.
- Financial features: No.
- Health: No.
- TV: declare the app as a TV app. The APK has the leanback launcher category
  and a 320 x 180 banner.

## 3. Store listing

- App name: Glowreel
- Short description: use the 80 character line in `docs/store-listing.md`.
- Full description: use the full description in `docs/store-listing.md`.
- App icon: `docs/icon-512.png`
- Feature graphic: `docs/feature-graphic.png`
- Screenshots: the three TV screenshots at 1920 x 1080.
- Category: Entertainment. Tags: screensaver, ambient, TV, wallpaper.
- Contact email: aaron@ghent.net.nz

## 4. Upload the AAB

Run `./gradlew testDebugUnitTest` and confirm it passes before uploading.

### Signing keys

This project lets Google generate and hold the app signing key. `upload.jks` is
the upload key only. Play App Signing holds the key that signs the APKs users
receive. `upload.jks` signs the AAB you upload, and Google can reset it if you
lose it. See [Use Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756).

Decide who holds the app signing key before a release reaches open testing or
production. After that, Google offers only a key upgrade.

- Google generates it. This is the default. To ship the same APK to another
  store, download the signed universal APK from Play Console (Test and release,
  Latest releases and bundles, the Downloads tab).
- You generate it and give Google a copy (Play app signing page, Change key).
  You can then sign APKs for other stores yourself, and they update over Play
  installs. Google cannot reset a key you manage, so keep two backups.

Android refuses an update signed with a different key, and uninstalling deletes
`Android/data/nz.aghent.glowreel/files`, including synced media. F-Droid signs
its own build with its own key, so F-Droid installs cannot update over a Play or
GitHub build, and the reverse.

### Internal test

1. Open Testing, Internal testing, Create new release.
2. Upload `app/build/outputs/bundle/release/app-release.aab`.
3. Release name: `1.0 (1)`.
4. Release notes: copy the 1.0 section from `CHANGELOG.md`.
5. Add testers by email list, then Start rollout to Internal testing.

Install from the internal test link on the TV and run the device check in
`CONTRIBUTING.md`. Confirm the screensaver, viewer, clock, crossfade and a
clean skip of an unsupported clip.

## 5. Closed test (personal accounts created after 13 November 2023)

Google requires a closed test before a personal account created after that date
can publish to production. Google words the rule for personal accounts only, so
an older personal account or an organization account is not covered. See
[App testing requirements for new personal developer accounts](https://support.google.com/googleplay/android-developer/answer/14151465).

1. Finish sections 1 to 3. Closed testing opens only after app setup is complete.
2. Open Testing, Closed testing, Create track and release, and upload the same
   AAB.
3. Add at least 12 testers by email list or Google Group, and send them the
   opt-in link.
4. Ask each tester to install the app and try the screensaver, the preview and
   the setup screen. The production application asks whether testers used all
   features.
5. Testers must stay opted in for 14 days in a row. A tester who leaves and
   rejoins restarts the count.
6. Keep a note of the feedback you get and what you changed. The application
   asks for both.
7. When both conditions are met, open the Dashboard, choose Apply for
   production, and answer the three sections: your closed test, your app, and
   production readiness.

Review usually takes 7 days or less. Google can ask you to keep testing if there
are fewer than 12 testers or too little engagement. Production stays disabled
until the application is approved.

## 6. Promote to production

1. Open Production, Create new release, and choose the tested bundle.
2. Complete the countries and pricing page.
3. Review the warnings. The optional `WRITE_SECURE_SETTINGS` permission is used
   only by the adb screensaver shortcut; normal users set Glowreel in TV
   Settings. The privacy policy explains this.
4. Start rollout to production.

## 7. After the first upload

- Keep `upload.jks` backed up. Every future update must use the same upload key.
- Store the four release workflow secrets in the repository:
  `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Increment `versionCode` and `versionName` for every upload.
- Rebuild the AAB with `./gradlew lintRelease bundleRelease` and verify it with
  `jarsigner -verify app/build/outputs/bundle/release/app-release.aab`.
- For the GitHub, IzzyOnDroid and F-Droid releases, follow `docs/other-stores.md`.
