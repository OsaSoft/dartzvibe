---
paths:
  - "**/domain/statistics/**"
  - "**/data/model/StatisticsModels.kt"
  - "**/data/model/FixedDecimal.kt"
  - "**/ui/screen/statistics/**"
  - "**/ui/screen/leaderboard/**"
---

# Statistics

- **Statistics are per mode:**
  - `PlayerStatistics` holds the fields every mode shares; rates such as `winRate` are **percentages**. It also holds `modeStats: ModeStatistics?`, which is sealed with one subtype per mode. Each subtype's `primaryMetric` is the leaderboard sort axis.
  - `StatisticsCalculator` dispatches with an exhaustive `when`, and computes everything live from stored throws.
  - Use `FixedDecimal` rather than `Double` for decimals, so JVM and Native produce identical output.
- **A turn's points are not the sum of its darts.** Never use `Turn.totalScore` for them; `scoredTurns(leg, config)` (`domain/game/ScoredTurn.kt`) gives every mode's (Parcheesi and Roulette code that already reads `ParcheesiRules.turnPoints` or the stored score difference gets the same value): darts before doubling in, Roulette darts off the target and Cricket darts that only mark are stored with their face value but score nothing. The "Last:" line, Game Details and the achievements use the same helper; the live Classic turn total (`ActiveGameState.classicTurnPoints`) is the score the open turn has moved, for the same reason. Don't "fix" this by changing what is stored: Undo replays turns and compares them exactly.
- **A win needs an opponent.** The engine names the only player of a solo game its winner, so count wins with `GameSession.isWonAgainstOpponents` and measure rates over `PlayerStatistics.gamesWithOpponents`, not `gamesPlayed`: solo games are in neither the numerator nor the denominator of a win rate, and `legsPlayed`/`legsWon` leave solo legs out too. A player with no such games shows "-" (`winRateDisplay`, Parcheesi's `primaryMetricDisplay`), ranks last on the win metrics and gets a note instead of a 0/0 record. Modes that are always solo (`GameMode.isSoloOnly`, Checkout Practice) offer no win metrics on the leaderboard (the metric chips are hidden). Achievements differ on purpose: solo games count for feats there (see `achievements.md`).
- **Cricket marks and hits come from `cricketTurnEffects`**, the replay through `CricketRules`: marks are capped at three per number, marks beyond that count only while they score, and a number closed by everyone gives no mark and no hit.
- **Head-to-head with three or more players:** a game a third player won counts for neither side. `HeadToHeadStatistics.otherWins` makes the record add up to `gamesPlayed`, and `H2HGameSummary.winnerLabel` names the real winner.
