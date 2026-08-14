# 0.43 Mosaic resilience update

Changes:
- Mosaic cover thumbnails now live in persistent app files storage under `filesDir/mosaic_art/` instead of volatile `cacheDir`.
- Existing old cache tiles are migrated forward from the previous cache location when the mosaic code runs.
- Thumbnail writes are now temp-file + replace, with image validation before accepting the tile.
- Mosaic image writes are also temp-file + replace.
- A mutex now serializes thumbnail cache writes and mosaic rebuilds so parallel cover caching cannot race and delete/write over each other.
- The remembered tile cap was raised from 80 to 240 covers so the mosaic keeps a deeper history and churns less.
- If thumbnails are unexpectedly missing but a previously built mosaic image still exists, the app preserves the last good mosaic instead of blanking it immediately.
- The mosaic grid selection now refuses to place the same cover in any touching neighboring slot, including diagonal/corner contact. If the user has too few distinct covers to fill every slot without touching duplicates, the app leaves conflicting cells blank instead of violating the rule.

Previous 0.42 additions are preserved.
