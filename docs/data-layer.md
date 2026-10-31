# Data layer

The shared module stores Qur'an text in a **SQLDelight** SQLite database and exposes it through
`QuranRepository`. The apps talk to it via the `MushafSdk` facade.

## Pieces
| File | Role |
|---|---|
| `shared/.../sqldelight/com/mushaf/shared/db/Quran.sq` | Schema (`surah`, `ayah`) + typed queries |
| `data/DatabaseDriverFactory.kt` (+ `.android.kt` / `.apple.kt`) | `expect/actual` SQLite driver (AndroidSqliteDriver / NativeSqliteDriver) |
| `data/SqlDelightQuranRepository.kt` | Reads the DB; seeds it on first run |
| `data/TanzilParser.kt` | Parses the Tanzil `surah\|ayah\|text` format → `List<Ayah>` (unit-tested) |
| `data/QuranSeed.kt` | **Placeholder** verses, used only until the real corpus is ingested |
| `MushafSdk(driverFactory, seedText?)` | Entry point; pass the Warsh text to seed from it |

## Seeding
On first launch `SqlDelightQuranRepository` checks `countAyahs()`. If empty it seeds:
1. from `seedText` (a Tanzil-format Warsh file) when provided, else
2. from `QuranSeed` (placeholder) so the UI still renders.

```kotlin
// once the real file is available:
MushafSdk(DatabaseDriverFactory(context), seedText = warshTxt)   // Android
MushafSdk(driverFactory: DatabaseDriverFactory(), seedText: warshTxt)  // Swift
```

## Loading the real Warsh corpus — WIRED ✅
The full Warsh corpus (6214 āyāt, 114 sūrahs) now loads on first launch:
- Source: extracted locally from the KFGQPC `quran.db` (`arabic_text` table, Warsh rasm + Warsh
  numbering) → exported to Tanzil line format as `quran-warsh.txt` + `quran-surahs.txt`.
- These files are **git-ignored** (KFGQPC-derived, local dev only — see `content-sourcing.md`),
  bundled in `androidApp/src/main/assets/` and `iosApp/Resources/`, read via `ResourceReader`
  (`expect/actual`: Android assets / `NSBundle`) and passed to `MushafSdk(... , ayat, surahs)`.
- Apple note: 8 SQLite symbols absent from macOS system `libsqlite3` (load-extension/debug/win32,
  referenced by `sqliter` but never called) are satisfied by `iosApp/Shared/sqlite_stubs.c`.
- To ship publicly, swap the git-ignored source for a cleanly-licensed Warsh text (e.g. Tanzil if it
  adds Warsh, or the KFGQPC file once permission lands) — no code change, same `.txt` format.

### Original note — authoritative file requirement
The accurate Warsh text is **not hand-typed** — it must come from an authoritative file:
1. **Tanzil** (CC BY 3.0): on https://tanzil.net/download/ choose the **Warsh** narration,
   *verse-by-verse* output; save as `quran-warsh.txt` (lines `surah|ayah|text`). Keep the Tanzil
   attribution notice the download includes.
   *(Or use the KFGQPC Warsh text locally per `content-sourcing.md` while permission is pending.)*
2. Make it readable at runtime. Pick one:
   - **Resource bundling** (todo): add an `expect/actual` resource reader (Android assets /
     `NSBundle`), read `quran-warsh.txt`, pass as `seedText`. This is the next wiring task.
   - **Prebuilt DB** (alt): build `mushaf.db` offline from the text and ship it, opened read-only.
3. First launch seeds the full mushaf; subsequent launches read from SQLite.

## Notes
- `INTEGER` columns map to `Long` in generated code; the repository converts to `Int` at the edge.
- Narration is stored per row (`WARSH`), so Hafs can be added later without a schema change.
- Attribution obligations (Tanzil, and any KFGQPC permission terms) must ship in the app's
  credits screen — see `content-sourcing.md`.
