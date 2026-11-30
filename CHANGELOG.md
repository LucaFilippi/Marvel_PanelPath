# Changelog

## 0.5.1 — Data Portability & Metadata Fixes

### New Features

- Complete JSON backup, merge, and restoration with a safety copy before replacement.
- Reading data and reading statistics exports in UTF-8 CSV.
- Data & Backup settings with Android file pickers and sharing.
- Repair Library Metadata with progress and a summary.

### Bug Fixes

- Fixed series showing internal IDs by mapping the official detail response title.
- Recovered missing comic metadata and stored volume and publication date when available.
- Skipped repeat repair requests for unchanged records during the session.

### Improvements

- Restored data and preferences in a single database transaction.
- Kept backup and restore available offline. Metron credentials are excluded from backups.
- Added non-destructive Room migration 4 to 5 for metadata and preferences.
