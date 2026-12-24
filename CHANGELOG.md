# Changelog

## [1.2.0] - 2026-12-24

### Added
- Administrators can change the lists of choices and the other extra fields of a category from the
  app: pencil button in the category tab (Stock 1.4 on the server, needs a connection). With Stock
  1.4, books have a "Type" list: novel, paperback, graphic novel…

## [1.1.0] - 2026-12-08

### Added
- List view next to the cards, and sorting by name, owner, size, category, location, condition,
  purchase date, price or last change, ascending or descending; remembered on the device.
- "List of choices" extra fields (Stock 1.3 or later): picked from a menu in the item form,
  offered when creating a category, and shown as filters in the category tab.

## [1.0.1] - 2026-12-06

- The app is now called **Nextcloud Stock**, and the server app it works with is called **Stock**
  (both were FamStock). The package name does not change: updates install over 1.0.0.

## [1.0.0] - 2026-12-05

First release.

- Login to one or more Nextcloud accounts with Login Flow v2 (two-factor authentication works);
  app passwords encrypted with the Android Keystore.
- Offline copy of the inventory; changes made offline are queued and sent automatically
  (WorkManager), with conflict detection and a choice between your version and the server's.
- Categories managed on the server (icons, size labels and hints).
- Photos from the camera or the gallery, resized on the device; thumbnails kept for offline use.
- QR labels: scan to open an item, share or print a label.
- Create categories with extra fields (text, number, date, yes/no) and fill them in on each item
  (Stock 1.2 on the server).
- Loans: lend or borrow an item, return it, change the due date, history, filters (lent, borrowed,
  overdue, given back), name suggestions; local notification when a loan is overdue.
- English and French.
