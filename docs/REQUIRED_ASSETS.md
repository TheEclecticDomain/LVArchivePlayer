# Required Local Build Assets

LV Archive Player uses large prebuilt SQLite catalogs so the application can search its core catalog locally without constructing the index on first launch.

## Required files

### `app/src/main/assets/catalog.db`

Production LibriVox/Internet Archive catalog database.

Alpha0.0.0 audited copy:

- Size: 115,240,960 bytes
- Snapshot: `2026-03-05T22:09:08Z`
- LibriVox books: 21,249
- Audio-source rows: 509,480
- `PRAGMA quick_check`: `ok`

### `app/src/main/assets/book_text.db`

Production Project Gutenberg catalog database.

Alpha0.0.0 audited copy:

- Size: 86,876,160 bytes
- Snapshot: `2026-03-05T20:32:05Z`
- Books: 77,896
- `PRAGMA quick_check`: `ok`

### `app/libs/sqlite-android-3530200.aar`

SQLite Android runtime dependency. The audited AAR contains native libraries for:

- `armeabi-v7a`
- `arm64-v8a`
- `x86`
- `x86_64`

## GitHub handling

The production databases are deliberately ignored by normal Git history. `catalog.db` is larger than GitHub's normal 100 MiB single-file Git-object limit, and both databases are large enough that normal source history is the wrong distribution mechanism.

For Alpha0.0.0:

1. Keep the two DBs in the local build tree.
2. Publish them together as a GitHub Release data asset (or replace this with a future automated catalog-download/build process).
3. Keep them out of normal commits.
4. Anyone building from a fresh clone must copy both files back into `app/src/main/assets/` before running Gradle.

The Gradle `verifyRequiredLocalArtifacts` task fails early if the required files are missing or invalid.
