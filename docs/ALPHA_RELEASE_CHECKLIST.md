# Alpha0.0.0 GitHub Release Checklist

This is the short, practical path to a first public alpha.

## 1. Create the repository

- Use the prepared **GitHub source** package, not the old working-directory ZIP.
- Confirm `.gitignore` is present before the first commit.
- Confirm `local.properties`, `.idea/`, `.gradle/`, `.kotlin/`, `app/build/`, APK/AAB files, signing material, `catalog.db`, and `book_text.db` are not staged.
- Commit the Alpha0.0.0 source.

## 2. Decide source-code licensing

A license has not been chosen automatically. The repository can be published without one, but do not describe it as open source until you deliberately add a license.

This does not affect the public-domain status of the media sources used by the app.

## 3. Establish permanent Android signing

Before distributing the first APK that you expect users to update later:

- Generate a dedicated release keystore on your own trusted machine.
- Back it up securely in more than one location.
- Never commit the keystore or its passwords.
- Build Alpha0.0.0 with that same release signing identity you intend to use for later updates.

## 4. Restore data assets and build

Copy the separately packaged Alpha0.0.0 data assets into:

- `app/src/main/assets/catalog.db`
- `app/src/main/assets/book_text.db`

Then run the verification/tests/build from Android Studio or the Gradle wrapper.

Minimum checks:

```bash
./gradlew verifyRequiredLocalArtifacts
./gradlew test
./gradlew assembleDebug
```

Then generate the signed release APK from Android Studio using your permanent release key.

## 5. Fresh-install smoke test

Test the signed build on a real Android device as a clean install:

- Launch and complete catalog preparation.
- Search for a LibriVox title and play audio.
- Verify background playback/media controls.
- Change speed and pitch.
- Search for a Project Gutenberg title and open/read it.
- Start text-to-speech.
- Save an item.
- Add/remove an item in a collection.
- Create an attached note and an unattached note.
- Import a local M4B/MP3 file.
- Import a local EPUB/TXT file.
- Download an audiobook and verify offline playback.
- Restart the app and confirm progress/library state persists.
- Open the drawer and verify `My Library` appears once.
- Open Settings and verify there is no Premium/debug toggle.

## 6. Create the GitHub release

Recommended tag/title:

`Alpha0.0.0`

Recommended release assets:

- signed `LVArchivePlayer-Alpha0.0.0.apk`
- `LVArchivePlayer_Alpha0.0.0_DataAssets.zip`

State clearly that this is alpha software, list the Android minimum (API 23 / Android 6.0), and note that the bundled catalog snapshot is dated 2026-03-05.

## 7. Immediate post-release priorities

- Regenerate both catalogs from current LibriVox/Project Gutenberg data.
- Add CI once the build is arranged to obtain test/catalog assets without committing the production DBs.
- Add explicit Room migrations before incrementing the user-data schema beyond version 1.
- Decide whether hidden backup/diagnostics/DB-info screens should become supported user-facing features.
- Decide whether the dormant separate Books-mode architecture should be removed or fully exposed.
