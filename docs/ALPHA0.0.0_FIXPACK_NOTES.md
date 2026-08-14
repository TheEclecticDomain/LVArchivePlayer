# Alpha0.0.0 Fix Pack Notes

This pack applies the post-signoff fixes requested after the first Alpha0.0.0 prep pass.

## Included changes

- Replaced the black-square launcher icon with the new LV Archive Player logo.
- Hid the empty top-level Readers destination from the main drawer and removed the Readers shortcut chip from the home search area.
- Kept the reader filter visible only when reader facet data exists or a reader filter is already active.
- Exposed a **Support** page in the main drawer.
- Upgraded the old Donate screen into a **Support** screen with:
  - Send feedback action
  - Project website button
  - Public-domain ecosystem links
  - Optional Cash App support hook via `SupportConfig.kt`
- Improved the About screen feedback button so it can:
  - open a feedback URL if set,
  - email a support address if set,
  - otherwise fall back to a share-sheet with prefilled diagnostics.
- Added `SupportConfig.kt` so release-contact values can be filled in from one place.

## Before wider release (recommended)

Edit:

`app/src/main/java/theeclecticdomain/lvarchiveplayer/core/SupportConfig.kt`

Set any values you want to use:

- `FEEDBACK_EMAIL`
- `FEEDBACK_LINK_URL`
- `CASH_APP_CASHTAG`

Current default behavior works without them, but filling them in creates a cleaner public support path.

## Compile correction

- Removed an invalid direct call to suspend `CatalogDb.getMetaMainSafe()` from the Support composable. The Support screen no longer performs that database metadata lookup; GitHub Issues is the configured feedback destination.
