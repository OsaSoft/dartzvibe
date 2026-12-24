---
paths:
  - "**/data/model/GameModels.kt"
  - "**/ui/screen/game/*ModeUi.kt"
  - "**/domain/game/GameEngine.kt"
  - "**/domain/game/*ModeEngine.kt"
  - "**/ui/screen/game/NewGameScreen*.kt"
---

# Adding a game mode

- **New game mode.** The compiler flags the exhaustive `when (gameMode)` sites:
  - a `GameMode` value (plus `GameType` values if needed), `GameMode.maxPlayers` and `GameConfig.startingScore`;
  - a `<Mode>ModeEngine` and its branch in `GameEngine.fromSession`;
  - the game screen's description, a `GameModeUi` object and its branch in `gameModeUi` (`ui/screen/game/GameModeUi.kt`): top bar title, header, input pad, End Turn label, results card and the layout flags. No member has a default, so each one is a decision;
  - New Game's description, its branch in `newGameModeUi` (`NewGameModeUi.kt`): the mode's description line and which Game Options rows it shows;
  - `ActiveGameState.hasCheckoutSlot`, the score-card target suffix (`components/ScoreCardTarget.kt`) and the `when (mode)`s in `components/ScoreboardView.kt`;
  - a `ModeStatistics` subtype, its `StatisticsCalculator` branch, its `StatisticsScreen` content and its Head-to-Head rows (`modeComparisonRows` in `HeadToHeadScreen`);
  - the leg content in `GameDetailScreen` (derive per-dart context in `domain/history/`);
  - the badge colour in `GamesListScreen` (`modeColor`).
- **It does not flag these** (flags, `else` branches and `if` chains), so check each by hand:
  - `GameModels.kt`: the `GameConfig` flags (`isCountUp`, `isCricket`, `isCheckoutPractice`, `isRoulette`, `describesInOutRules`) and `displayDescription`; per-mode state is a nullable field on `Leg` (like `rouletteState`), with its getter in `GameEngine` (`getRouletteState()`);
  - `GameEngineHelper.getPlayerScore` (Checkout Practice reads its state, every other mode the last turn's `scoreAfterTurn`), and whether the engine can use `handleLegWon` (see `.claude/rules/game-engine.md`);
  - `TurnRewind.reopenedDarts` (what a reopened winning turn is replayed with) and `LastTurn.of` (what the "Last:" line counts);
  - `NewGameScreenModel.startGame`: the `isX` checks that build the `GameConfig` (which options apply, the generated targets);
  - `ActiveGameState`: the per-mode getters the game screen reads (`cricketTurnSummary`, `rouletteTurnPoints`, `parcheesiTurnPoints`, `classicTurnPoints`, …), which are null or empty outside their mode, and `ActiveGameScreenModel.undoWin` (Checkout Practice takes back the checkout dart);
  - `ScoreboardView`: the `mode == GameMode.X` checks outside its `when`s;
  - head-to-head for a solo mode: `H2H_MODES` leaves out every `isSoloOnly` mode by itself, but `StatisticsCalculator.calculateHeadToHeadStatistics` names `CHECKOUT_PRACTICE`;
  - the mode's achievements: an `AchievementCategory` and its rules in `AchievementEvaluator` (see `.claude/rules/achievements.md`). Explorer's goal is `GameMode.entries.size`, so a new mode locks it again for everyone until they finish a game in it; `canStillBust` covers Classic only;
  - any config columns, with a migration (see `.claude/rules/persistence.md`);
  - engine tests.
