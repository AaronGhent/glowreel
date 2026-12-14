# Release

The debug APK is for sideloading. For Google Play, create an upload key once:

```bash
keytool -genkeypair -v -keystore upload.jks -alias upload \
    -keyalg RSA -keysize 2048 -validity 10000
```

Create `keystore.properties` in the repo root. It is ignored by git:

```
storeFile=upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Build the signed AAB:

```bash
./gradlew bundleRelease
```

AAB: `app/build/outputs/bundle/release/app-release.aab`

Play App Signing handles the distribution key. Without `keystore.properties`,
the release build is unsigned.

The manual `release` workflow uses these repository secrets:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | `base64 -w0 upload.jks` |
| `KEYSTORE_PASSWORD` | the store password |
| `KEY_ALIAS` | `upload` |
| `KEY_PASSWORD` | the key password |

The store copy, data safety answers, screenshots and release checklist are in
`docs/store-listing.md`. The privacy policy is `docs/privacy.md`. The Play
Console upload walkthrough is `docs/play-console.md`. The GitHub, IzzyOnDroid
and F-Droid release steps are in `docs/other-stores.md`. Keep `upload.jks` and
`keystore.properties` out of version control; both are ignored.
