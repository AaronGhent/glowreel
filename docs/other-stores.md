# Other stores and GitHub releases

After the AAB is on Play, the GitHub and IzzyOnDroid channels use the signed
universal APK from Play Console. F-Droid builds from source and signs its own
APK.

## 1. Download the signed universal APK

1. Play Console, Test and release, Latest releases and bundles. Select the
   bundle and open the Downloads tab. The steps are in the
   [Play Console help](https://support.google.com/googleplay/android-developer/answer/9842756).
2. Download the signed universal APK and rename it `glowreel.apk`. Keep the name
   so this URL always works:
   `https://github.com/AaronGhent/glowreel/releases/latest/download/glowreel.apk`
3. Check the package, versionCode and versionName:

```bash
$HOME/android-sdk/build-tools/37.0.0/apksigner verify --print-certs glowreel.apk
$HOME/android-sdk/build-tools/37.0.0/aapt2 dump badging glowreel.apk
```

Google may use quantum-ready hybrid signing, so `apksigner` can print several
certificates. Record every SHA-256 and check each against the Play app signing
page. If one is missing there, stop and report it.

## 2. GitHub Release

Tag the release commit and create the release with the APK attached:

```bash
git tag v1 <release-commit>
git push origin v1
gh release create v1 glowreel.apk --repo AaronGhent/glowreel \
  --title "Glowreel 1.0" --notes-file CHANGELOG.md
```

## 3. Downloader (AFTVnews), one time

Create a short code for the URL at the
[AFTVnews URL shortener](https://go.aftvnews.com), linked from the
[Downloader page](https://www.aftvnews.com/downloader/). Do not use an invented
code. The code is fixed after it is created.

## 4. IzzyOnDroid, one time

After the first GitHub Release, open an inclusion request in the
[IzzyOnDroid tracker](https://codeberg.org/IzzyOnDroid/repodata). Read the
[App Inclusion Policy](https://izzyondroid.org/docs/general/AppInclusionPolicy/)
first. The policy reserves up to 30 MB per app and does not accept a single APK
over 30 MB. The bundled starter clips add about 23 MB, so check each build
against that limit. The policy also restricts generative-AI-created apps; review
that section.

## 5. F-Droid, one time

Open a merge request to [fdroiddata](https://gitlab.com/fdroid/fdroiddata) adding
`metadata/nz.aghent.glowreel.yml`. The build uses the `v1` tag, which must
exist first. F-Droid builds from source and signs with its own key. The fields
follow the [Build Metadata Reference](https://f-droid.org/docs/Build_Metadata_Reference/)
and the [Inclusion How-To](https://f-droid.org/docs/Inclusion_How-To/). The
fastlane tree supplies the summary, description, icon and screenshots.

Draft, not linted. Run `fdroid lint` in F-Droid's build container.

```yaml
Categories:
  - Multimedia
License: Apache-2.0
AuthorName: Aaron Ghent
AuthorEmail: aaron@ghent.net.nz
WebSite: https://github.com/AaronGhent/glowreel
SourceCode: https://github.com/AaronGhent/glowreel
IssueTracker: https://github.com/AaronGhent/glowreel/issues
Changelog: https://github.com/AaronGhent/glowreel/blob/master/CHANGELOG.md

AutoName: Glowreel
RepoType: git
Repo: https://github.com/AaronGhent/glowreel.git

Builds:
  - versionName: '1.0'
    versionCode: 1
    commit: v1
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: '1.0'
CurrentVersionCode: 1
```

The reference asks for the full commit hash. Replace `v1` with
`git rev-parse v1` if the reviewers require it.

## 6. Which key each channel carries

| Channel | Signing key |
| --- | --- |
| Play | Google app signing key |
| GitHub | Google app signing key, from the Play universal APK |
| IzzyOnDroid | Google app signing key, same APK |
| F-Droid | F-Droid's key |

Android refuses an update signed with a different key. Uninstalling deletes
`Android/data/nz.aghent.glowreel/files`, including synced media.

## 7. Android developer verification

Register the package name and the SHA-256 of the key F-Droid signs with. The
F-Droid key is published after the first build. Follow the
[open-source app registration guide](https://developer.android.com/developer-verification/guides/open-source-app-registration).
