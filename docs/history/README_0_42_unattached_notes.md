# 0.42 - Unattached notes + richer note editor

Built from 0.41 edit-collections patch.

Changes:
- Added a Notes-screen "New note" action that creates a note not attached to any audiobook, local import, or Book Text item.
- Stores unattached notes in the existing notes table with a reserved internal work id, avoiding a user-data database migration.
- Existing attached notes, playback note creation, note editing, and note deletion remain compatible.
- Added a richer note editor toolbar for portable plain-text formatting:
  - Bold
  - Italic
  - Heading
  - Bullet
  - Numbered
  - Checkbox
  - Quote
  - Code
- Unattached notes hide timestamp/jump/open actions because they are not linked to playback.
- Notes search and sorting include unattached notes.

Validation notes:
- Gradle compile could not run in this environment because the wrapper attempts to reach services.gradle.org and network access is unavailable.
- Zip contents were scanned for restricted source-name fragments: no matches.
