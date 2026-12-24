---
paths:
  - "**/domain/achievements/**"
  - "**/ui/screen/achievements/**"
  - "**/ui/screen/game/components/AchievementCelebration.kt"
  - "**/ui/screen/game/GameAchievementTracker.kt"
---

# Achievements

- **Nothing is stored.** `AchievementEvaluator` derives every achievement from the saved games, as `StatisticsCalculator` does: old games count, an undone turn takes its achievement back, deleting a game removes what it earned. The unlock date is the earning game's `finishedAt` (`startedAt` while it's in progress). `Achievement` enum names are code identifiers only, so renaming one is safe.
- **Two kinds of rule** (`ruleFor`, an exhaustive `when`):
  - **Feats** are proven by one game. Per-turn and per-leg feats count in a game of any status (a 180 in an abandoned game was still thrown), so they can unlock mid-game. Whole-game feats (`completedOnly`: Never Miss, Whitewash, Untouchable, …) need the game completed. Most are scoped to one `mode`.
  - **Counters** (games finished or won, modes finished) count completed games only; `goal` > 1 shows progress while locked. "Won" means against an opponent: solo games never count as wins.
- Reuse the shared replays (`rouletteTurnContexts`, `cricketTurnEffects`, `parcheesiLegHistory`) instead of re-deriving targets, marks or knockouts.
- **Mid-game celebration** (`ActiveGameScreenModel`; the baseline and what was already celebrated live in its `GameAchievementTracker`):
  - After the game shows, it loads the players' other games and what each had unlocked, on `computeDispatcher` (Default; tests pass the test dispatcher). A resumed game's own achievements so far count as already celebrated. Nothing celebrates until that baseline is in.
  - After every dart it evaluates `withTurnInProgress(...)`: the turn in progress appended as if ended, never saved. A Classic turn that the darts left could still bust counts as busted there, so a Ton never shows on a turn that then busts. After every `endTurn` it evaluates the ended session. New unlocks queue in `celebrations`.
  - An achievement celebrates at most once per screen, even if Undo takes it back and it's earned again. Undo drops queued banners it took back.
  - On a match win, `gameAchievements` lists everything the game unlocked, for the results dialog. Dialog Undo and Undo clear it.
- `AchievementsScreen` has two entries. With a `playerId` (the Players count chip, the Statistics trophy) it shows that player, named in the top bar. Without one (Home's menu item) it shows the shared `PlayerSelector` from Statistics, starting on the first player. Home enables the item with any player, not only after a completed game, because feats count in games of any status.
- The Players list counts every player's achievements over every game, so it computes on Default (`flowOn`): its model stays in the back stack during a game started from there, and every save re-emits.
- Tapping a player opens `PlayerProfileScreen`: an achievements summary (count, the 3 newest unlocks, a way into `AchievementsScreen`) over per-mode statistics. Its Wins card uses `isWonAgainstOpponents`, the same rule as the achievements, so solo games never count; it also computes on Default.
- The banner (`AchievementCelebration`) is an overlay over the scoreboard, game screen and win dialogs, so the input never moves. It's a fixed 64 dp strip (one title line, one description line, both ellipsized) over the top app bar, so it never covers the score cards; in Scoreboard mode, which has no top bar and shows the thrower's name there, it sits at the bottom. It stays 3.5 s, or 1.8 s while more are queued.
- Win dialogs fade their scrolling body at an edge with more content (`WinDialogCard`): the achievements list often overflows, and a cut that falls between two rows otherwise looks complete.
