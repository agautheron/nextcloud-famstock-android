# Nextcloud Stock (Android)

Android client for [Stock](https://github.com/agautheron/nextcloud-famstock) (formerly FamStock), the family
equipment inventory app for Nextcloud (shoes, bikes, skis, ski boots and any category you add).

*Version française plus bas.*

- **Offline first**: the inventory is stored on the device; changes made without network are queued
  and sent automatically when the connection is back.
- **Conflicts**: every item has a revision; if someone else changed it meanwhile, the app shows both
  versions and you choose.
- **Several accounts** (Nextcloud Login Flow v2, app password encrypted with the Android Keystore).
- **Photos** from the camera or the gallery (resized to 1600 px on the device).
- **QR labels**: scan a label printed from Nextcloud or from the app to open the item; share or print
  a label from an item.
- **Cards or a compact list**, sorted by name, owner, size, category, location, condition, purchase
  date, price or last change (ascending or descending, remembered).
- **Your own categories** with **extra fields** (text, number, date, yes/no, list of choices — the
  lists become filters in the category tab), created from the app
  (needs a connection: the server assigns the category key). With Stock 1.4, administrators can also
  **edit these lists and fields** from the app (pencil button in the category tab).
- **Loans**: lend an item or record one you borrowed (who, contact, return date), filter lent,
  borrowed, overdue or given-back items, keep the history; a **notification** reminds the person who
  recorded the loan when the return date has passed (computed on the device, so it also works offline).
- English and French; no Google services, no tracking.

Requirements: Android 8.0+, and the Stock app (1.1 or later) enabled on the Nextcloud server.
Categories created from the app, extra fields and loans need Stock 1.2; with an older server they
are simply not shown.

## Build

```bash
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew -PcoreOnly :core:test       # sync engine only: any JVM, no Android SDK needed
```

Against a real server with Stock installed (end-to-end test of the sync engine):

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
Stock server app and runs the sync engine against it. Runs on every push and weekly; Dependabot
updates Gradle dependencies and actions.

## Publishing on F-Droid (hosted on GitHub)

Everything stays on GitHub: each release also updates **your own F-Droid repository**, published on
GitHub Pages: `.github/workflows/release.yml` calls `.github/workflows/fdroid-repo.yml`, which rebuilds
the index from the APKs of all GitHub releases and pushes it to the `gh-pages` branch.

One-time setup:

1. Create a signing key (keep the file and passwords safe: every update must be signed with it):
   ```bash
   keytool -genkeypair -v -keystore famstock.jks -alias famstock -keyalg RSA -keysize 4096 -validity 10000
   base64 -w0 famstock.jks   # value of the KEYSTORE_BASE64 secret
   ```
2. In *Settings → Secrets and variables → Actions*: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`,
   `KEY_ALIAS` (`famstock`), `KEY_PASSWORD`.
3. Run *Actions → F-Droid repository → Run workflow* once (or push a tag): it creates the `gh-pages`
   branch. Then *Settings → Pages → Build and deployment → Source: Deploy from a branch*, branch
   `gh-pages`, folder `/ (root)` (Pages needs the repository to be public on a free plan).

Each release: bump `versionCode` / `versionName` in `app/build.gradle.kts`, add
`fastlane/metadata/android/*/changelogs/<versionCode>.txt`, then `git tag vX.Y.Z && git push origin vX.Y.Z`.
The workflow builds and signs the APK, attaches it to a GitHub release and refreshes the F-Droid index.

On the phone, in the F-Droid app: *Settings → Repositories → +* and enter
`https://agautheron.github.io/nextcloud-famstock-android/repo`. Nextcloud Stock then installs and updates like
any F-Droid app. The F-Droid repository can be republished at any time with *Actions → F-Droid
repository → Run workflow*.

Store texts and icon come from `fastlane/metadata/android/` (screenshots go in
`images/phoneScreenshots/`).

### Optional: the main F-Droid catalogue

To be listed in the official catalogue as well (built and signed by F-Droid), the only way is a merge
request on [fdroiddata](https://gitlab.com/fdroid/fdroiddata), which is hosted on GitLab: copy
`fdroid/io.github.agautheron.famstock.yml` to its `metadata/` folder. This is not required for the
GitHub-hosted repository above.

---

## En français

**Nextcloud Stock** est l'application Android de [Stock](https://github.com/agautheron/nextcloud-famstock) (anciennement FamStock), l'inventaire
d'équipement familial pour Nextcloud. Elle fonctionne **hors ligne** (les modifications sont envoyées
au retour du réseau, avec gestion des conflits), gère **plusieurs comptes Nextcloud**, les **photos**
et les **étiquettes QR** (scan, partage, impression), la **création de catégories** avec leurs
**champs supplémentaires** (dont les **listes de choix**, utilisables comme filtres), l'affichage en
**cartes ou en liste triable**, et les **prêts / emprunts** (historique, filtres, notification de retard
calculée sur l'appareil). Il faut l'application Stock (1.1 ou plus, 1.2 pour les catégories, les
champs et les prêts, 1.3 pour les listes de choix, 1.4 pour qu'un administrateur les **modifie depuis
l'application**, avec le crayon dans l'onglet d'une catégorie) sur le serveur Nextcloud.

Compilation : `./gradlew :app:assembleDebug`. Publication : tout reste sur GitHub. À chaque tag,
la CI publie l'APK signé dans une release GitHub et met à jour un dépôt F-Droid hébergé sur GitHub Pages.
Dans l'app F-Droid, il suffit d'ajouter une fois le dépôt
`https://agautheron.github.io/nextcloud-famstock-android/repo`. Mise en place (clé de signature,
secrets, Pages) : voir « Publishing on F-Droid » ci-dessus. Le catalogue officiel F-Droid (sur GitLab)
reste possible, mais il est facultatif.

## License

GPL-3.0-or-later
