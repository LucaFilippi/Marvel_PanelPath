# PanelPath v0.5.1 — Data Portability & Metadata Fixes

## New Features

- Complete JSON backup and restoration, with Merge Data and Restore Backup modes.
- UTF-8 CSV exports for reading data and reading statistics.
- Repair Library Metadata tool with progress and results.
- Data & Backup settings with Android file selection and sharing.

## Bug Fixes

- Series now use official Metron titles instead of internal IDs.
- Missing comic titles and publication metadata can be recovered by ID.
- Recovered titles persist locally for offline access.

## Improvements

- Restore validates data and writes a safety copy before replacing rows. Library data and preferences restore in one transaction.
- Metron credentials stay on the device and are excluded from exports.
- Room migration 4 to 5 keeps existing reading progress, ratings, favorites, and saga membership.

Download the attached APK for Android 8 or later. It uses the same debug signing certificate as the previous downloadable APK for in-place updates.
