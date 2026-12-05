# Changelog

## [1.0.0] - unreleased

First release.

- Login to one or more Nextcloud accounts with Login Flow v2 (two-factor authentication works);
  app passwords encrypted with the Android Keystore.
- Offline copy of the inventory; changes made offline are queued and sent automatically
  (WorkManager), with conflict detection and a choice between your version and the server's.
- Categories managed on the server (icons, size labels and hints).
- Photos from the camera or the gallery, resized on the device; thumbnails kept for offline use.
- QR labels: scan to open an item, share or print a label.
- English and French.
