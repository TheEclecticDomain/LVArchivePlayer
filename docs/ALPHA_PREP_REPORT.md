# Alpha0.0.0 Preparation Report

Prepared from the supplied `LVArchivePlayer_0_35_stable.zip` on 2026-08-14. The original archive was not modified.

## Release identity applied

- Version name: `Alpha0.0.0`
- Version code: `1`
- Application ID: `theeclecticdomain.lvarchiveplayer`
- Android namespace: `theeclecticdomain.lvarchiveplayer`
- Display name: `LV Archive Player`

All Kotlin source/test packages and source directory paths were migrated from `com.example.lvarchiveplayer` to the new namespace. Manifest-relative activity/service names remain valid under the new namespace. Internal playback/TTS action strings were migrated as part of the package replacement.

## Release cleanup applied

- Removed the Premium/debug feature entitlement system from active code.
- Downloads, My Library, and local file/folder imports are unrestricted alpha features.
- Removed Premium/upgrade UI and the debug Premium Settings switch.
- Consolidated audiobook cache behavior to the former full-access 20 GB cache cap.
- Removed Premium-dependent auto-download-next behavior.
- Removed the non-Premium end-session cache deletion branch.
- Removed the duplicate `My Library` drawer entry.
- Updated all hard-coded LV Archive Player HTTP User-Agent strings to derive the version from `BuildConfig.VERSION_NAME`.
- Updated in-app About, storage, feedback, and backup wording to the current product identity.
- Removed Room's destructive migration fallback. Future schema changes must provide deliberate migrations rather than silently wiping user data.

## Repository cleanup applied

Removed from the prepared tree:

- `.idea/`
- `.gradle/`
- `.kotlin/`
- `app/build/`
- `local.properties`
- stale `LibraryBrowseContent.txt`
- `_write_test.txt`
- obsolete `catalog.json`
- false `catalog.db.NOT_INCLUDED.txt`
- stale packaged asset documentation

Added:

- root `.gitignore`
- root `.gitattributes`
- current `README.md`
- `CHANGELOG.md`
- required-asset documentation
- data snapshot documentation
- alpha GitHub release checklist
- ready-to-paste GitHub release notes
- historical internal patch notes under `docs/history/`

The two production catalog databases are ignored by normal Git history and are packaged separately as release data assets.

## Validation performed

### Source structure

- Kotlin files inspected: **89**
- XML files parsed: **9**
- Package/path mismatches: **0**
- Kotlin delimiter/lexical-balance findings: **0**
- Active references to old `com.example.lvarchiveplayer` namespace: **0**
- Active Premium/debug scaffolding references: **0**
- Active hard-coded old version (`0.1` / `0.30`) references: **0**
- Active old display-name (`Archive Media`) references: **0**
- Drawer `My Library` entries: **1**

### Production databases

`catalog.db`

- Size: 115,240,960 bytes
- SHA-256: `ff602bde450882683b57ed1a976cdea180996257959ef159ab92d850619e4d8b`
- `PRAGMA quick_check`: `ok`
- Snapshot: `2026-03-05T22:09:08Z`
- Books: 21,249
- Audio-source rows: 509,480

`book_text.db`

- Size: 86,876,160 bytes
- SHA-256: `98ce80a206b873824a5f940cc2409411a0e4f87502f97124e3a01fca0f32d9d6`
- `PRAGMA quick_check`: `ok`
- Snapshot: `2026-03-05T20:32:05Z`
- Books: 77,896

Both database hashes are unchanged from the supplied original ZIP.

### SQLite AAR

`sqlite-android-3530200.aar`

- Size: 3,638,962 bytes
- SHA-256: `9b7d209ed4d5e2df624e347aa5eb0db138bb776ba442d9fe575a2990e0dac09b`
- Native ABIs found: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`

## Build-certification limitation

A fresh Gradle/Android build was **not** run in the preparation environment because no Android SDK/platform installation is available here. Therefore the final release gate remains a build and smoke test in Android Studio on your machine.

The supplied original archive did contain evidence of a successful pre-change debug build; however, that old APK has the previous identity and must **not** be distributed as Alpha0.0.0.

## Final manual release gates

1. Open the prepared local-build tree in Android Studio and allow Gradle sync.
2. Run unit tests and assemble a debug build.
3. Perform the smoke test in `docs/ALPHA_RELEASE_CHECKLIST.md`.
4. Generate a permanent release signing key on your trusted machine if you do not already have one.
5. Generate a signed release APK using that key.
6. Publish the GitHub-source tree and attach the signed APK plus data-assets ZIP to the `Alpha0.0.0` GitHub prerelease.
