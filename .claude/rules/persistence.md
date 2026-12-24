---
paths:
  - "**/sqldelight/**"
  - "**/data/**"
  - "**/di/**"
  - "**/iosMain/**/MainViewController.kt"
---

# Persistence

- **Migrations are checked by `DatabaseMigrationTest`** (`androidUnitTest`), which builds each historical schema on a real SQLite database, migrates it and compares it with `Schema.create`. A new `N.sqm` means adding the previous schema (version N) to its `HISTORICAL_SCHEMAS`. SQLDelight's `verifySqlDelightMigration` task can't help: there are no `.db` schema files in the repo, so on Linux and macOS it fails with "requires a database file" (it's turned off on Windows), and so does `check`, which depends on it. `assembleDebug` and `testDebugUnitTest` don't run it.
- **Schema version = highest `N.sqm` + 1**, and `N.sqm` runs when the device's version is ≤ N. Version 2 never existed: `2.sqm` took databases from 1 straight to 3.
- **`1.sqm` must stay idempotent** (`CREATE TABLE IF NOT EXISTS`). It only runs on v1 databases, which already have both tables.
- **Legs:** a `GameSession` row stores its legs as JSON (`legsJson`, read with `ignoreUnknownKeys`). New fields on `Leg`/`Turn`/`Throw` need **default values** but no SQL migration. **Still never change an existing default.** `GameRepositoryImpl` now writes with `encodeDefaults = true`, so a row saved since then spells out every field. But rows saved by earlier builds and not saved again since left out each field that equalled its default, and they would silently read back with the new one. The same goes for the state classes inside a leg (`CricketState`, `RouletteState`, `CheckoutPracticeState`) and for `CricketSegments`, which the `cricketSegments` column stores as JSON through the same `Json` (an old standard Cricket game stores `{}`).
- **The stored format is frozen in `GameRepositoryImplTest`** (`androidUnitTest`, real SQLite; fixtures in `StoredGameFixtures.kt`): one golden `legsJson` per game mode in both forms, without defaults (what earlier builds wrote) and with them. The repository must decode both and write exactly the second, so renaming a field or an enum constant, or changing what a field holds, fails there. A new field or mode: add it to the fixture with a non-default value, and add the new golden text beside the old ones rather than replacing them (old rows stay on devices).
- **A row that can't be read is skipped, not thrown:** list queries log it with Kermit and leave it out (`toGameSessionOrNull`), `getGameSessionById` returns null, `getInProgressGame` takes the newest readable one. A throw there would end every screen's flow for good. `getCompletedGameCount` counts in SQL and so includes unreadable rows.
- **Decoding runs off the main thread:** `mapToList(Dispatchers.IO)` only moves the query, so every `GameRepositoryImpl` flow that decodes ends with `flowOn(decodeDispatcher)` (`Dispatchers.Default`, injectable). ScreenModels that also compute over the history keep their own `flowOn(computeDispatcher)`. Home only needs a count and the game in progress: it uses `getCompletedGameCount()` and `getInProgressGame()`, never `getAllGameSessions()`, because it stays subscribed under the game screen.
- **Config:** `GameConfig` fields are separate **columns**. A new one needs:
  - the column in `GameSession.sq`;
  - a new `migrations/N.sqm`;
  - the `insert` query;
  - the row mapping in `GameRepositoryImpl`.

  The `update` query only writes legs, leg index, status, finish time and winner, so config can't change after a game starts.
- **Enums** (`GameType`, `GameMode`, `GameStatus`, and `Multiplier` inside the JSON) are stored by **name**. Renaming a constant breaks every saved game.

## New repository

- **New repository:** interface + `@Inject` impl, a `@Provides` in `AppComponent`, the iOS `IosAppDependencies`, a CompositionLocal in `App.kt`, and a `Fake*Repository` in commonTest.
