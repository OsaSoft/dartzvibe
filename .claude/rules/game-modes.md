---
paths:
  - "**/data/model/GameModels.kt"
  - "**/domain/game/GameEngine.kt"
  - "**/domain/game/*ModeEngine.kt"
  - "**/ui/screen/game/NewGameScreen*.kt"
---

# Adding a game mode

- **New game mode.** The compiler flags the exhaustive `when (gameMode)` sites:
  - a `GameMode` value (plus `GameType` values if needed) and `GameConfig.startingScore`;
  - a `<Mode>ModeEngine` and its branch in `GameEngine.fromSession`;
  - the mode description in `NewGameScreen`;
  - `ActiveGameState.hasCheckoutSlot`, the score-card target suffix (`components/ScoreCardTarget.kt`) and the `when (mode)`s in `components/ScoreboardView.kt`;
  - a `ModeStatistics` subtype, its `StatisticsCalculator` branch and its `StatisticsScreen` content;
  - the leg content in `GameDetailScreen` (derive per-dart context in `domain/history/`);
  - the badge colour in `GamesListScreen` (`modeColor`).
- **It does not flag these** (flags, `else` branches and `if` chains), so check each by hand:
  - `GameModels.kt`: the `GameConfig` flags (`isCountUp`, `isCricket`, `isCheckoutPractice`, `isRoulette`, `describesInOutRules`) and `displayDescription`; per-mode state is a nullable field on `Leg` (like `rouletteState`), with its getter in `GameEngine` (`getRouletteState()`);
  - `GameEngineHelper.getPlayerScore` (Checkout Practice reads its state, every other mode the last turn's `scoreAfterTurn`), and whether the engine can use `handleLegWon` (see `.claude/rules/game-engine.md`);
  - `TurnRewind.reopenedDarts` (what a reopened winning turn is replayed with) and `LastTurn.of` (what the "Last:" line counts);
  - `NewGameScreen`/`NewGameScreenModel`: the config options (`showDoubleOptions`, `showLegsOption`, the `isX` sections), `maxPlayers` (`else -> 4`) and `setGameMode`;
  - the game screen: the `if (state.isX)` chains for the header, the input pad, the round number and the End Turn label (`GameModeContent.kt`), the top bar title and the win dialog (`GameScaffold.kt`), plus the `ActiveGameState` getters behind them;
  - `ScoreboardView`: the `mode == GameMode.X` checks outside its `when`s;
  - head-to-head: `comparisonRows` in `HeadToHeadScreen` (an `if (m1 is … && m2 is …)` chain), and for a solo mode `H2H_MODES` and `StatisticsCalculator.calculateHeadToHeadStatistics`, which name `CHECKOUT_PRACTICE`;
  - the mode's achievements: an `AchievementCategory` and its rules in `AchievementEvaluator` (see `.claude/rules/achievements.md`). Explorer's goal is `GameMode.entries.size`, so a new mode locks it again for everyone until they finish a game in it; `canStillBust` covers Classic only;
  - any config columns, with a migration (see `.claude/rules/persistence.md`);
  - engine tests.
