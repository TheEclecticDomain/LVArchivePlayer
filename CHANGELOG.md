# Changelog

## Alpha0.0.0 — 2026-08-14

First public-alpha version identity.

### Release alignment

- Reset public version name to `Alpha0.0.0` with version code `1`.
- Changed Android namespace/application ID to `theeclecticdomain.lvarchiveplayer`.
- Changed display name to `LV Archive Player`.
- Download HTTP User-Agent now derives its version from `BuildConfig.VERSION_NAME` instead of a stale hard-coded `0.30` string.

### Feature-access cleanup

- Removed the old Premium/debug entitlement system.
- Downloads, My Library, and local file/folder imports are available normally.
- Removed the Premium toggle and upgrade lock UI.
- Unified the audiobook cache policy at the former full-access 20 GB cap.
- Auto-download-next no longer depends on an entitlement flag.
- Ending playback no longer deletes cached book parts solely because a user is non-Premium.

### UI/reliability cleanup

- Removed the duplicated `My Library` drawer entry.
- Updated the in-app About copy to describe both LibriVox and Project Gutenberg capabilities.
- Removed Room's destructive-migration fallback so a future schema mismatch cannot silently erase the user database; future schema versions must provide deliberate migrations.

### Repository/documentation cleanup

- Added a repository-wide `.gitignore` and `.gitattributes`.
- Removed machine-local/build-state content from the prepared alpha source tree.
- Removed stale development-only files and false "database not included" asset notices.
- Replaced the obsolete 0.40 root README with current Alpha0.0.0 documentation.
- Moved historical internal patch notes into `docs/history/`.
- Documented required large database assets and GitHub release steps.

### Historical implementation lineage retained in this build

The audited code also contains the functionality previously documented internally as 0.34 and 0.41–0.44, including durable title/author detail loading, collection editing, unattached notes, mosaic resilience, and expanded Android/ABI compatibility.
