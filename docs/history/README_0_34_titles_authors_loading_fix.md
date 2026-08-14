# 0.34 Titles/Authors loading fix

This patch fixes the infinite `Loading…` screen that could happen after selecting an item from the audiobook Titles page, Authors page, Author Books page, Saved page, or My Library.

## Cause

The browse route used a `rememberCoroutineScope()` owned by the browse composable. The click handler set `selectedId` / `selectedBookId` first, which immediately navigated away from the browse screen. That removed the browse composable from composition and cancelled its coroutine scope before the SQLite detail lookup could finish.

Result: `selectedId` was non-null, but `details` stayed null, so `AppRootAudiobookDetailsContent` rendered `Loading…` forever.

## Fix

- Added root-level durable `LaunchedEffect` loaders for `selectedId` and `selectedBookId` in `AppRoot.kt`.
- Moved Titles/Authors/Saved/My Library row opening to just set the route id; the root loader resolves details from SQLite.
- Made Book Text loading state route-aware by checking `selectedBookId`, not only `selectedBookDetails`.
- Back handling now works while a Book Text detail is still loading.
- Lookup failures clear the selected id and show a status instead of leaving a permanent loading screen.

