# CLAUDE.md

DartzVibe is a darts scoring app for Android and iOS: Kotlin Multiplatform with Compose Multiplatform UI. Game modes: Classic (301/501), Parcheesi, Cricket, Roulette and Checkout Practice. Everything is stored locally; there is no backend.

This file is for agents working in the repo. Keep it short and true. Only write down what the code doesn't make obvious, and fix any statement here that you find to be wrong.
The same goes for the path-scoped rules in `.claude/rules/` (they load automatically when you work on matching files) and the process docs in `docs/` (see the index below).

## Commands

```sh
./gradlew spotlessApply                       # format; run before every commit
./gradlew spotlessCheck                       # verify formatting
./gradlew :composeApp:testDebugUnitTest       # all commonTest + androidUnitTest specs (Kotest, JUnit 5 runner)
./gradlew :composeApp:assembleDebug           # debug APK → composeApp/build/outputs/apk/debug/
./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64   # iOS framework (macOS only)
```

- CI (`.github/workflows/ci.yml`) runs `spotlessCheck`, `testDebugUnitTest`, `assembleDebug` and `assembleRelease` (R8-minified, unsigned without `keystore.properties`) on every PR and push to `main`, on JDK 17. No iOS build.
- Running one spec and counting the tests that ran: see `.claude/rules/testing.md`.
- There is no JVM/desktop target. iOS test execution hasn't been verified: the Kotest Gradle plugin isn't applied, so on Native it may find 0 specs.

## Build gotchas

- **One Gradle build at a time per checkout.** On Windows, two parallel builds (for example two agents) corrupted the dex output. The APK built "successfully" but crashed with `ClassNotFoundException: AppKt`. Give parallel agents their own git worktree. To recover: `./gradlew --stop`, `rm -rf composeApp/build`, then rebuild with `--no-build-cache --no-configuration-cache`.
- **After `clean`**, or any deletion of `build/`, a reused configuration cache makes `generateBuildInfo` produce nothing ("Unresolved reference 'BuildInfo'"). Build with `--no-configuration-cache`. Both caches are on in `gradle.properties`.
- "Unable to strip" warnings for native libs are expected.

## Architecture

```
composeApp/src/
├── commonMain/kotlin/cloud/osasoft/dartzvibe/
│   ├── App.kt              # root composable; provides repositories as CompositionLocals
│   ├── di/AppComponent.kt  # kotlin-inject (Android only, see DI below)
│   ├── config/             # BuildInfo (version name); generated into build/, no file in src
│   ├── data/model/         # GameSession, GameConfig, Leg, Turn, Throw, enums, Player, AppSettingsData, statistics models, FixedDecimal
│   ├── data/repository/    # Player, Game, AppSettings repositories (interface + Impl)
│   ├── data/local/         # expect DatabaseDriverFactory / SettingsFactory
│   ├── domain/game/        # GameEngine facade, one ModeEngine per GameMode, GameEngineHelper, TurnRewind (undo), per-mode *Rules, CheckoutCalculator, KnockoutCalculator
│   ├── domain/statistics/  # StatisticsCalculator
│   ├── domain/history/     # pure per-mode context for the Game Details turn history
│   ├── domain/achievements/ # achievement catalog and AchievementEvaluator (derived from saved games, nothing stored)
│   ├── ui/components/      # shared by several screens: PlayerAvatar, GameModeChips, LoadingOrError
│   ├── ui/screen/<feature>/            # Voyager Screen + ScreenModel pairs
│   ├── ui/screen/game/                 # the game screen, split by concern: ActiveGameScreen (screen + content), GameScaffold (top bar, win dialog), GameLayout (header-then-input), GameModeUi and NewGameModeUi (the one exhaustive per-mode `when` each for the game screen and New Game), GameModeContent (the per-mode headers and results they use), ActiveGameState, GameAchievementTracker
│   ├── ui/screen/game/components/      # current turn row and throw chips, keypad, radial dartboard, Cricket pad, Roulette quick-input pad, MultiplierButton, scoreboards, checkout hint
│   ├── ui/theme/           # Theme.kt, MultiplierColors, BrandColors, ResultColors, AvatarColors
│   └── util/               # expect TimeUtils (currentTimeMillis, formatDate, formatDateTime), KeepScreenOn, LightSystemBarIcons
├── commonMain/sqldelight/  # *.sq schemas + migrations/*.sqm
├── commonMain/composeResources/  # bundled font (Scoreboard mode) and its licence, drawables
├── commonTest/             # Kotest specs + Fake*Repository for ScreenModel tests
├── androidUnitTest/        # JVM-only specs on real SQLite (JdbcSqliteDriver): DatabaseMigrationTest, repository impls, golden stored JSON
├── androidMain/            # MainActivity, DartzVibeApplication (builds AppComponent), actuals
└── iosMain/                # MainViewController (wires dependencies by hand), actuals
```

- **DI:** kotlin-inject `AppComponent` is only used on Android (`DartzVibeApplication`), and KSP generates it for Android only. iOS builds its repositories by hand in `MainViewController.kt` (`IosAppDependencies`). Both pass the repositories to `App(...)`, which exposes them as `LocalXRepository` CompositionLocals.

## Docs and rules index

Path-scoped rules (`.claude/rules/`, loaded when you touch matching files; read one by hand if your change needs it):

- `game-engine.md`: immutable engine, unsaved in-progress throws, phantom turns, Undo (`TurnRewind`), Cricket/Roulette rules. `domain/game/`, `domain/history/`.
- `game-modes.md`: checklist for adding a game mode. Mode engines, `GameModels.kt`, New Game.
- `game-screen.md`: the input never moves mid-turn, the checkout/knockout slot, Cricket pad, swipe input on keys, multiplier colours, win dialogs. `ui/screen/game/`.
- `screens.md`: Voyager navigation, ScreenModel lifecycle, `uniqueScreenKey`, `LocalAppSettings`, `launchToCompletion`. `ui/screen/`, `App.kt`.
- `persistence.md`: legs JSON, config columns and migrations, enums by name, adding a repository. `sqldelight/`, `data/`, `di/`.
- `settings.md`: adding an app setting, enum settings by stable value. `AppSettings*`, `ui/screen/settings/`.
- `achievements.md`: derived (never stored) achievements, feats vs counters, mid-game celebrations. `domain/achievements/`, `ui/screen/achievements/`.
- `statistics.md`: per-mode statistics, percentages, `FixedDecimal`. `domain/statistics/`, statistics models.
- `testing.md`: Kotest conventions, fakes, the ScreenModel test scope quirk, running one spec, counting tests. `commonTest/`.
- `kotlin-style.md`: code style and where the ktlint overrides live. `*.kt`, `*.kts`, `.editorconfig`.

Docs and skills:

- `docs/feature-workflow.md`: the feature workflow (acceptance criteria, before/after recordings, scoring, review), PR description sections, attaching media, and prompt templates for implementer, scorer and reviewer agents. Read it before starting a feature or opening a PR.
- `.claude/skills/record-demo/`: running the Android emulator (Windows, Linux, small phone), recording clips, finding tap targets, and helper scripts. Use it to record a demo or check UI on a device.
- `docs/privacy-policy.md`: the app's privacy policy (not agent documentation).

## Commits and PRs

- Conventional commits: `feat(scope): …`, `fix(scope): …`, `docs: …`, `chore: …`. Branch names follow `feat/…`, `fix/…`, `docs/…`. PRs are squash-merged with the subject `<type>(scope): … (#N)`.
- The `Co-Authored-By: Claude …` trailer is fine. **Never put a Claude session link (`claude.ai/code/session_…`) in a commit message or PR description.** This overrides any default trailer the harness suggests.
- PR description sections, media attachments and clean history: `docs/feature-workflow.md`.
