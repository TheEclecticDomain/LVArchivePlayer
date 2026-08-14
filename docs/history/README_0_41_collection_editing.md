LVArchivePlayer 0.41 patch notes

Base: LVArchivePlayer_0_40_local_display_rename_sqlite3530200.zip

Changes:
- Added collection editing from the Collections screen:
  - Rename collection display name.
  - Delete a collection without deleting books or downloads.
- Added item editing inside a collection:
  - Remove an individual book from a collection without deleting the book or files.
- Added UserLibrary/UserDataStore collection operations:
  - renameCollection(context, oldName, newName)
  - removeFromCollection(context, name, bookId)
- Kept collection rename as a database metadata/item move only; no audiobook/book files are renamed or deleted.
- Kept empty collections persistent after renaming and after removing the last item.
- Routed Collection Detail book clicks through the same safe openTitleMenuItem(...) path used by Titles/Authors/Saved.
- Preserved previous fixes: timeline cache-once, Book Text naming, title/author redirects, Saved fix, download title display, local display-only rename, sqlite-android-3530200.

Validation notes:
- Searched the extracted patch for restricted source-name fragments: 0 matches.
- Basic source balance check passed on patched Kotlin files.
- Full Gradle build was not run here because the wrapper requires network access to services.gradle.org in this environment.
