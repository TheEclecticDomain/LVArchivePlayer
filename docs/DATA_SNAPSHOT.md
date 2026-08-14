# Alpha0.0.0 Data Snapshot

The Alpha0.0.0 source audit validated both bundled production SQLite databases with `PRAGMA quick_check`.

| Asset | Updated UTC | Primary record count | Additional count | Status |
|---|---|---:|---:|---|
| `catalog.db` | 2026-03-05T22:09:08Z | 21,249 books | 509,480 audio sources | `ok` |
| `book_text.db` | 2026-03-05T20:32:05Z | 77,896 books | — | `ok` |

The catalogs are static snapshots. The application can still retrieve referenced remote media/text resources, but newly cataloged works will not become searchable until these databases are regenerated.
