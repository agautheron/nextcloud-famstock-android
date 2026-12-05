# FamStock for Android

Android client for [FamStock](https://github.com/agautheron/nextcloud-famstock), the family
equipment inventory app for Nextcloud (shoes, bikes, skis, ski boots and any category the
administrator adds).

*Version française plus bas.*

- **Offline first**: the inventory is stored on the device; changes made without network are queued
  and sent automatically when the connection is back.
- **Conflicts**: every item has a revision; if someone else changed it meanwhile, the app shows both
  versions and you choose.
- **Several accounts** (Nextcloud Login Flow v2, app password encrypted with the Android Keystore).
- **Photos** from the camera or the gallery (resized to 1600 px on the device).
- **QR labels**: scan a label printed from Nextcloud or from the app to open the item; share or print
  a label from an item.
- English and French; no Google services, no tracking.

Requirements: Android 8.0+, and the FamStock app (1.1 or later) enabled on the Nextcloud server.

## Build

```bash
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew -PcoreOnly :core:test       # sync engine only: any JVM, no Android SDK needed
```

Against a real server with FamStock installed (end-to-end test of the sync engine):

```bash
FAMSTOCK_TEST_SERVER=http://localhost:8080 FAMSTOCK_TEST_USER=admin FAMSTOCK_TEST_PASSWORD=admin \
  ./gradlew -PcoreOnly :core:test --tests '*ServerIntegrationTest*'
```

## Layout

| Module | Content |
|---|---|
| `core` | Plain Kotlin/JVM: OCS API client, Login Flow v2, offline store, sync engine (push queue, conflicts, incremental pull, thumbnails). Unit-tested with a fake server and MockWebServer. |
| `app` | Android: Jetpack Compose UI, accounts, Keystore encryption, WorkManager background sync, camera/gallery, QR scan (zxing-android-embedded), labels. |

Texts are in `tools/strings.py` (English + French); run `python3 tools/strings.py` after editing it.

### How sync works

1. Each change on the device updates the local copy at once and adds an operation to a queue
   (`create`, `update` with the revision it was based on, `delete`, `setPhoto`, `removePhoto`).
2. Sync sends the queue in order. Items created offline get their server id (screens still
   find them through an alias). A `409` means someone else changed the item: the server version is
   shown and yours is kept in a *conflict* until you choose. A refused change is reported.
3. Then the app asks for what changed since its last sync (`GET items?since=`), including deletions.
4. Thumbnails of new pictures are downloaded so the inventory looks the same offline.

## CI

`.github/workflows/ci.yml`: string table check, JVM tests of the sync engine, Android build + lint +
unit tests (debug APK uploaded as an artifact), and an end-to-end job that installs Nextcloud with the
FamStock server app and runs the sync engine against it. Runs on every push and weekly; Dependabot
updates Gradle dependencies and actions.

## Publishing on F-Droid

F-Droid builds the app from source and signs it. Once this repository is public:

1. Push a tag matching `versionName` (`git tag v1.0.0 && git push origin v1.0.0`);
   `.github/workflows/release.yml` also attaches an APK to a GitHub release.
2. Fork [fdroiddata](https://gitlab.com/fdroid/fdroiddata), copy
   `fdroid/io.github.agautheron.famstock.yml` to `metadata/`, check it with
   `fdroid readmeta && fdroid lint io.github.agautheron.famstock && fdroid build -v -l io.github.agautheron.famstock`
   (or let the merge-request pipeline do it) and open a merge request.
3. Later versions: bump `versionCode` and `versionName` in `app/build.gradle.kts`, add
   `fastlane/metadata/android/*/changelogs/<versionCode>.txt`, tag. F-Droid picks up new tags
   automatically (`UpdateCheckMode: Tags`).

Store texts and icon are in `fastlane/metadata/android/` (screenshots go in
`images/phoneScreenshots/`).

---

## En français

Application Android de [FamStock](https://github.com/agautheron/nextcloud-famstock), l'inventaire
d'équipement familial pour Nextcloud. Elle fonctionne **hors ligne** (les modifications sont envoyées
au retour du réseau, avec gestion des conflits), gère **plusieurs comptes Nextcloud**, les **photos**
et les **étiquettes QR** (scan, partage, impression). Il faut l'application FamStock (1.1 ou plus) sur
le serveur Nextcloud.

Compilation : `./gradlew :app:assembleDebug`. Publication sur F-Droid : voir la section
« Publishing on F-Droid » ci-dessus (tag, puis merge request sur fdroiddata avec le fichier
`fdroid/io.github.agautheron.famstock.yml`).

## License

GPL-3.0-or-later
