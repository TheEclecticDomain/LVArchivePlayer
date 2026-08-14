# LV Archive Player — Alpha0.0.0

LV Archive Player is an Android application for discovering, listening to, reading, downloading, and organizing public-domain books and audiobooks. The current alpha combines a bundled LibriVox audiobook catalog with a bundled Project Gutenberg book catalog and supports local audiobook/eBook imports.

## Release identity

- **Version:** `Alpha0.0.0`
- **Version code:** `1`
- **Application ID / namespace:** `theeclecticdomain.lvarchiveplayer`
- **Display name:** `LV Archive Player`
- **Minimum Android:** Android 6.0 / API 23
- **Target Android SDK:** API 35
- **Compile SDK:** API 36
- **Supported native ABIs:** `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`

This alpha resets the old internal patch-number lineage (0.34–0.44) into a public-facing alpha version. Historical patch notes are retained under `docs/history/`.

## Current capabilities

### Public-domain catalog

- LibriVox audiobook browsing and search
- Project Gutenberg book browsing and search
- Unified title/author discovery across book and audiobook records
- Browse by genre, language, and reader
- Paired LibriVox ↔ Gutenberg navigation when linkage exists
- Offline prebuilt catalog databases for fast local lookup

### Audiobook playback

- Stream LibriVox/Internet Archive audio
- MP3 chapter and multipart M4B handling
- Background playback and MediaSession controls
- Playback-position persistence and resume
- Chapter navigation
- Playback speed and pitch controls
- Volume boost
- Silence-skip preference
- Sleep timer
- Configurable rewind-on-resume

### Reading and text-to-speech

- EPUB reading through Readium
- Plain-text reading
- Project Gutenberg source handling
- Text-to-speech playback
- Reading and TTS progress persistence

### Offline and local media

- Audiobook downloads
- Download status/storage management
- Local M4B/MP3 import
- Local EPUB/TXT import
- Folder import through Android's Storage Access Framework
- Display-only rename for local library items without renaming source files

### Library organization

- Saved items
- Queue
- Collections
- Collection rename/removal/editing
- Hidden items
- Recently added
- Notes attached to works
- Unattached notes
- Rich note formatting controls
- Bookmarks
- My Library search/sorting and local media management

### Interface

- Persistent cover-art mosaic background with disk-backed cache
- Theme/UI customization
- Background, color, transparency, icon-shape, and progress-style controls
- Older/lower-end Android compatibility work through API 23 and four native ABIs

## Alpha policy

There is **no freemium or Premium feature gate in Alpha0.0.0**. Downloads, My Library, and local imports are normal application features.

Some implemented maintenance/developer screens (including backup/restore, diagnostics, and DB information) remain hidden from the standard drawer while they are treated as incomplete UI surfaces.

The separate legacy `BOOKS` application-mode architecture remains in the codebase, but the current root application intentionally starts in the unified/audiobook shell. Project Gutenberg reading is available through the active unified interface; do not document a user-selectable Books/Audiobooks mode for this alpha.

## Bundled data snapshot

The full local-build package for this alpha contains:

| Database | Snapshot | Records |
|---|---|---:|
| `catalog.db` | 2026-03-05 22:09 UTC | 21,249 LibriVox books; 509,480 audio-source rows |
| `book_text.db` | 2026-03-05 20:32 UTC | 77,896 Project Gutenberg books |

Both production databases passed SQLite `PRAGMA quick_check` during the Alpha0.0.0 preparation audit.

These are **snapshot catalogs**, not live mirrors. New works published after the snapshot are not included until the databases are regenerated.

## Required local build artifacts

The app requires three local artifacts:

1. `app/libs/sqlite-android-3530200.aar`
2. `app/src/main/assets/catalog.db`
3. `app/src/main/assets/book_text.db`

The SQLite AAR is small enough to keep with the source. The two production database files are intentionally ignored by Git and should be restored from the separately distributed Alpha0.0.0 data-assets archive before building.

See `docs/REQUIRED_ASSETS.md`.

## Building

Use Android Studio with JDK 17 and the checked-in Gradle wrapper.

Before building, restore the two production database assets to `app/src/main/assets/`. The Gradle `verifyRequiredLocalArtifacts` task checks that the SQLite AAR and databases exist and have valid container headers before normal builds/checks continue.

Typical command-line checks:

```bash
./gradlew verifyRequiredLocalArtifacts
./gradlew test
./gradlew assembleDebug
```

For a public release, generate and protect a permanent Android signing key, then build a signed release APK/AAB. **Do not distribute a debug-signed APK if you expect later public builds to update the same installation.**

## Repository hygiene

The repository `.gitignore` excludes:

- Android Studio/Gradle machine state
- generated build output
- `local.properties`
- APK/AAB files
- signing keys/properties
- the two large production databases

Do not use the old 0.35 working-directory ZIP as the Git repository root; it contains build output and machine-local state that this alpha source tree intentionally removes.

## Data/source attribution

- Audiobook recordings are provided by LibriVox volunteers.
- Audiobook media is commonly hosted by the Internet Archive.
- eBook catalog/text sources are from Project Gutenberg.
- LV Archive Player is an independent application and is not an official application of LibriVox, Internet Archive, or Project Gutenberg.

Public-domain status applies to the media/catalog sources where applicable; it does **not automatically assign a license to this application's source code**.

## Source-code license

No source-code license has been selected in this alpha preparation. If this repository is made public, visitors may view the source but should not be told it is "open source" until a license is deliberately chosen and added.

## Release checklist

See `docs/ALPHA_RELEASE_CHECKLIST.md` for the short path from this source tree to the first GitHub alpha.
