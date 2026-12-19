package cloud.osasoft.dartzvibe.ui.screen.game

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cloud.osasoft.dartzvibe.data.model.CheckoutPracticeState
import cloud.osasoft.dartzvibe.data.model.CricketSegments
import cloud.osasoft.dartzvibe.data.model.CricketState
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.model.RouletteState
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.data.repository.AppSettingsRepository
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.Achievement
import cloud.osasoft.dartzvibe.domain.achievements.AchievementEvaluator
import cloud.osasoft.dartzvibe.domain.game.CheckoutCalculator
import cloud.osasoft.dartzvibe.domain.game.CheckoutPath
import cloud.osasoft.dartzvibe.domain.game.CricketRules
import cloud.osasoft.dartzvibe.domain.game.CricketTurnSummary
import cloud.osasoft.dartzvibe.domain.game.GameEngine
import cloud.osasoft.dartzvibe.domain.game.GameEngineHelper
import cloud.osasoft.dartzvibe.domain.game.KnockoutCalculator
import cloud.osasoft.dartzvibe.domain.game.KnockoutRoute
import cloud.osasoft.dartzvibe.domain.game.LastTurn
import cloud.osasoft.dartzvibe.domain.game.ParcheesiRules
import cloud.osasoft.dartzvibe.domain.game.RewindResult
import cloud.osasoft.dartzvibe.domain.game.RouletteRules
import cloud.osasoft.dartzvibe.domain.game.ThrowResult
import cloud.osasoft.dartzvibe.domain.game.TurnResult
import cloud.osasoft.dartzvibe.domain.game.TurnRewind
import cloud.osasoft.dartzvibe.ui.screen.launchToCompletion
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** [playerId] unlocked [achievement] in this game. */
@OptIn(ExperimentalUuidApi::class)
data class AchievementUnlock(
    val playerId: Uuid,
    val achievement: Achievement,
)

/** The content of the checkout slot: a checkout route, or (Parcheesi) a knockout suggestion. */
sealed interface CheckoutSlotHint {
    data class Checkout(
        val options: List<CheckoutPath>,
    ) : CheckoutSlotHint

    data class Knockout(
        val routes: List<KnockoutRoute>,
    ) : CheckoutSlotHint
}

/**
 * A save that failed while the game stays on screen. [id] tells two failures with the same [message] apart, so the
 * UI shows the second one too (a Retry that fails the same way).
 */
data class SaveFailure(
    val id: Int,
    val message: String,
)

@OptIn(ExperimentalUuidApi::class)
data class ActiveGameState(
    val session: GameSession? = null,
    val players: Map<Uuid, Player> = emptyMap(),
    val engine: GameEngine? = null,
    val selectedMultiplier: Multiplier = Multiplier.SINGLE,
    val lastThrowResult: ThrowResult? = null,
    val lastTurnResult: TurnResult? = null,
    val isLoading: Boolean = true,
    /** A load failure: the screen shows only this. A failed save is [saveFailure], and the game stays up. */
    val error: String? = null,
    /** The latest save failed and nothing has been saved since; null again once a save succeeds or it's dismissed. */
    val saveFailure: SaveFailure? = null,
    val showGameCompleteDialog: Boolean = false,
    val showLegWonDialog: Boolean = false,
    val showKnockoutDialog: Boolean = false,
    val knockedOutPlayerIds: List<Uuid> = emptyList(),
    /**
     * The engine after the winning `endTurn` (next leg, or the finished match) while a win dialog shows. [engine]
     * stays the one before it, so the screen behind the dialog shows the leg as it ended.
     */
    val pendingWinEngine: GameEngine? = null,
    /**
     * Scoreboard mode only: the player tapped the scoreboard view to enter their darts, so the normal game screen
     * shows. Cleared whenever the turn passes on, which brings the scoreboard back for the next thrower.
     */
    val isScoringOpen: Boolean = false,
    /** Achievements unlocked mid-game, waiting to be shown one at a time; the first is on screen. */
    val celebrations: List<AchievementUnlock> = emptyList(),
    /** What the finished game unlocked, for the final results dialog. Empty until the match is won. */
    val gameAchievements: List<AchievementUnlock> = emptyList(),
) {
    /** Whether the scoreboard view covers the game: Scoreboard mode is on and nobody is entering darts. */
    fun showsScoreboard(scoreboardMode: Boolean): Boolean =
        scoreboardMode && !isScoringOpen && !isLoading && error == null && engine != null

    val currentPlayerId: Uuid?
        get() = engine?.getCurrentPlayerId()

    val currentPlayerScore: Int
        get() = engine?.getCurrentPlayerScore() ?: 0

    val currentTurnThrows: List<Throw>
        get() = engine?.getCurrentTurnThrows() ?: emptyList()

    val currentRoundNumber: Int
        get() = session?.let { GameEngineHelper.getRoundNumber(it) } ?: 1

    val throwsRemaining: Int
        get() = 3 - currentTurnThrows.size

    val isBusted: Boolean
        get() = lastThrowResult is ThrowResult.Bust

    val isBounced: Boolean
        get() = lastThrowResult is ThrowResult.BounceBack

    /** A reopened winning turn (after a dialog Undo) takes no more darts: End Turn wins again, Undo removes it. */
    val isWinningDartThrown: Boolean
        get() = lastThrowResult is ThrowResult.Checkout || lastThrowResult is ThrowResult.CricketWin

    val isTurnEnded: Boolean
        get() = isBusted || isBounced || isWinningDartThrown

    val canThrow: Boolean
        get() = throwsRemaining > 0 && !isTurnEnded

    /** Darts in the current turn, or an earlier turn in this leg to go back to. Never into a finished leg. */
    // Lazy: a rewind check replays the leg, so compute it at most once per state
    val canUndo: Boolean by lazy { engine?.let { TurnRewind.canUndo(it) } == true }

    /** Whether the win dialogs offer Undo: false when the stored leg can't be replayed. */
    val canUndoWin: Boolean by lazy { pendingWinEngine?.let { TurnRewind.canUndoWin(it) } == true }

    /** A win dialog is up, or its win is still pending: darts, End Turn and the normal Undo do nothing. */
    val isWinDialogUp: Boolean
        get() = pendingWinEngine != null || showLegWonDialog || showGameCompleteDialog

    /** Continue swapped the next leg in under the Leg Won dialog; the UI closes it once that leg is drawn. */
    val isLegWonDialogClosing: Boolean
        get() = showLegWonDialog && pendingWinEngine == null

    /** The state after the win, for the results dialogs (final scores, round results); this state otherwise. */
    val resultState: ActiveGameState by lazy {
        pendingWinEngine?.let { copy(engine = it, session = it.toGameSession(), pendingWinEngine = null) } ?: this
    }

    val isGameComplete: Boolean
        get() = session?.status == GameStatus.COMPLETED

    val isCountUp: Boolean
        get() = session?.config?.isCountUp == true

    val isCricket: Boolean
        get() = session?.config?.isCricket == true

    val targetScore: Int
        get() = session?.config?.targetScore ?: 501

    val cricketState: CricketState?
        get() = engine?.getCricketState()

    /**
     * Marks and points of the current Cricket turn's darts so far, or null outside Cricket. Replayed from the
     * leg's committed state (the turn start), so it follows undo and never depends on the last dart alone.
     */
    val cricketTurnSummary: CricketTurnSummary? by lazy {
        val engine = engine ?: return@lazy null
        val config = engine.config
        if (!config.isCricket) return@lazy null
        CricketRules.turnSummary(
            turnStartState = engine.toGameSession().currentLeg.cricketState
                ?: CricketState(segments = config.cricketSegments ?: CricketSegments.standard()),
            throws = engine.getCurrentTurnThrows(),
            playerId = engine.getCurrentPlayerId(),
            playerIds = config.playerIds,
        )
    }

    val isCheckoutPractice: Boolean
        get() = session?.config?.isCheckoutPractice == true

    val checkoutPracticeState: CheckoutPracticeState?
        get() = engine?.getCheckoutPracticeState()

    val currentCheckoutTarget: Int?
        get() = checkoutPracticeState?.let { state ->
            if (state.isComplete) null else state.currentTarget
        }

    /**
     * The Practice header's "Remaining" line, or null while it is hidden: before the first scoring dart (it would
     * repeat the target) and at 0 (the checkout's darts row already says OUT!, live or reopened by Undo).
     */
    val checkoutPracticeRemaining: Int?
        get() = currentPlayerScore.takeIf { isCheckoutPractice && it != currentCheckoutTarget && it != 0 }

    val checkoutRoundNumber: Int
        get() = (checkoutPracticeState?.currentRoundIndex ?: 0) + 1

    val checkoutTotalRounds: Int
        get() = checkoutPracticeState?.totalRounds ?: 0

    val isRoulette: Boolean
        get() = session?.config?.isRoulette == true

    val rouletteState: RouletteState?
        get() = engine?.getRouletteState()

    /**
     * Current Roulette target, or null outside Roulette. Mirrors `RouletteModeEngine`: a missing or empty
     * target list falls back to 1 and a missing state to the first round, so the input pad always renders.
     */
    val currentRouletteTarget: Int?
        get() {
            if (!isRoulette) return null
            val roundIndex = rouletteState?.currentRoundIndex ?: 0
            return RouletteRules.targetFor(session?.config?.rouletteTargetSegments, roundIndex)
        }

    /**
     * Points the current player has scored so far this turn in Roulette, or null outside Roulette.
     * Taken from the engine (pending score minus committed score), so it always matches the score cards.
     */
    val rouletteTurnPoints: Int?
        get() {
            if (!isRoulette) return null
            val playerId = currentPlayerId ?: return 0
            return currentPlayerScore - getPlayerScore(playerId)
        }

    /**
     * Points the current Parcheesi turn has scored so far, or null outside Parcheesi: the running score minus the
     * committed one, so a dart that doesn't count (exact target without the double-out double) adds nothing.
     */
    val parcheesiTurnPoints: Int?
        get() {
            if (session?.config?.gameMode != GameMode.PARCHEESI) return null
            val playerId = currentPlayerId ?: return 0
            return currentPlayerScore - getPlayerScore(playerId)
        }

    /**
     * Points the current Classic turn has scored so far, or null outside Classic: what it took off the committed
     * score, so darts thrown before doubling in under double-in add nothing.
     */
    val classicTurnPoints: Int?
        get() {
            if (session?.config?.gameMode != GameMode.CLASSIC) return null
            val playerId = currentPlayerId ?: return 0
            return getPlayerScore(playerId) - currentPlayerScore
        }

    /**
     * Parcheesi only: for each dart of the current turn, whether it didn't count (it hit the target exactly without
     * the double that double-out needs), so the turn row can mark it. Empty in other modes and between turns.
     */
    val parcheesiNonCountingDarts: List<Boolean> by lazy {
        val engine = engine ?: return@lazy emptyList()
        val config = engine.config
        val throws = engine.getCurrentTurnThrows()
        if (config.gameMode != GameMode.PARCHEESI || throws.isEmpty()) return@lazy emptyList()
        val playerId = engine.getCurrentPlayerId()
        ParcheesiRules.nonCountingDarts(
            startScore = engine.getPlayerScore(playerId),
            darts = throws,
            config = config,
            doubledIn = ParcheesiRules.hasDoubledIn(engine.toGameSession().currentLeg.turns, playerId),
        )
    }

    /** The last dart didn't count ([parcheesiNonCountingDarts]): the turn row says NO DOUBLE. */
    val isLastDartNotCounted: Boolean
        get() = parcheesiNonCountingDarts.lastOrNull() == true

    val rouletteRoundNumber: Int
        get() = (rouletteState?.currentRoundIndex ?: 0) + 1

    val rouletteTotalRounds: Int?
        get() = session?.config?.rouletteRounds

    val rouletteTargetScore: Int?
        get() = session?.config?.rouletteTargetScore

    /** Whether the mode can have a checkout, so the screen reserves the checkout slot (Classic, Parcheesi, Practice). */
    val hasCheckoutSlot: Boolean
        get() = when (session?.config?.gameMode) {
            GameMode.CLASSIC, GameMode.PARCHEESI, GameMode.CHECKOUT_PRACTICE -> true
            GameMode.CRICKET, GameMode.ROULETTE, null -> false
        }

    // Lazy: recomposition reads it often, and the 3-dart search loops over every dart
    val checkoutOptions: List<CheckoutPath>? by lazy {
        // No checkout hints for Cricket or Roulette, nor once the turn has ended: after a bust or bounce the
        // score is back at the turn start (or the bounced score), which this turn can no longer finish
        if (!hasCheckoutSlot || isTurnEnded) return@lazy null

        val doubleOut = session?.config?.doubleOut ?: true
        // For Parcheesi, calculate remaining to target
        val remaining = if (isCountUp) {
            targetScore - currentPlayerScore
        } else {
            currentPlayerScore
        }
        // Up to 170 with double-out, up to 180 (and 1) without it; the calculator rejects the rest
        if (remaining in 1..180) {
            CheckoutCalculator.getCheckoutOptions(remaining, doubleOut, maxDarts = throwsRemaining)
        } else {
            null
        }
    }

    /**
     * The route the checkout slot shows: [checkoutOptions], or null when "Show Checkout Hints" is off. The slot
     * itself stays reserved either way ([hasCheckoutSlot]), so turning hints off never moves the input.
     */
    fun visibleCheckoutOptions(showCheckoutHints: Boolean): List<CheckoutPath>? =
        checkoutOptions.takeIf { showCheckoutHints }

    /**
     * Parcheesi only: up to two knockouts the current player can reach with the darts left (fewest darts, then the
     * leader), from the running score. Empty in other modes, once the turn has ended, between turns, and under
     * double-in until the player has doubled in.
     */
    // Lazy: recomposition reads it often, and the route search loops over every dart
    val knockoutRoutes: List<KnockoutRoute> by lazy {
        val config = session?.config
        val playerId = currentPlayerId
        if (config?.gameMode != GameMode.PARCHEESI || playerId == null || !canThrow) return@lazy emptyList()
        // Under double-in nothing scores (or knocks anyone out) until the player hits a double, so no route would work
        if (config.doubleIn && engine?.hasDoubledIn() != true) return@lazy emptyList()
        KnockoutCalculator.getKnockoutOptions(
            currentScore = currentPlayerScore,
            targetScore = targetScore,
            opponentScores = config.playerIds.filter { it != playerId }.map { it to getPlayerScore(it) },
            dartsLeft = throwsRemaining,
        )
    }

    /**
     * What the checkout slot shows: the checkout route when hints are on and the turn can finish, otherwise (with
     * "Show Knockout Hints" on) the Parcheesi knockouts, otherwise nothing. The slot stays reserved either way.
     */
    fun checkoutSlotHint(
        showCheckoutHints: Boolean,
        showKnockoutHints: Boolean,
    ): CheckoutSlotHint? = visibleCheckoutOptions(showCheckoutHints)?.let { CheckoutSlotHint.Checkout(it) }
        ?: knockoutRoutes.takeIf { showKnockoutHints && it.isNotEmpty() }?.let { CheckoutSlotHint.Knockout(it) }

    fun getPlayerScore(playerId: Uuid): Int = engine?.getPlayerScore(playerId) ?: session?.config?.startingScore ?: 0

    fun getLegsWon(playerId: Uuid): Int = engine?.getLegsWon(playerId) ?: 0

    fun getPlayer(playerId: Uuid): Player? = players[playerId]

    /**
     * [playerId]'s "Last:" line. A Parcheesi bounce ends the turn on the dart, so the throwing player's card reads
     * BOUNCE right away (like the turn total slot) instead of the previous turn until End Turn saves it (#38).
     */
    fun getLastTurn(playerId: Uuid): LastTurn = LastTurn.Bounce.takeIf { isBounced && playerId == currentPlayerId }
        ?: session?.currentLeg?.let { leg ->
            LastTurn.of(leg = leg, playerId = playerId, config = session.config)
        }
        ?: LastTurn.None
}

@OptIn(ExperimentalUuidApi::class)
class ActiveGameScreenModel(
    private val gameRepository: GameRepository,
    private val playerRepository: PlayerRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val sessionId: Uuid,
    /** Where the achievement baseline (every saved game, evaluated per player) is computed, off the main thread. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ScreenModel {

    private val log = Logger.withTag("ActiveGameScreenModel")

    private val _state = MutableStateFlow(ActiveGameState())
    val state: StateFlow<ActiveGameState> = _state.asStateFlow()

    // Declared before init: loadGame() may run synchronously on an immediate dispatcher
    private val saveMutex = Mutex()
    private var pendingSave: GameSession? = null
    private var lastSaveRequested: GameSession? = null
    private var saveFailureCount = 0

    // Achievements: the players' other games and what each had unlocked before this game (null until loaded; nothing
    // celebrates before that), and what this game has already celebrated (kept after an undo, so a re-earned
    // achievement doesn't celebrate twice)
    private var achievementBaseline: AchievementBaseline? = null
    private var celebrated: Map<Uuid, Set<Achievement>> = emptyMap()

    private class AchievementBaseline(
        val history: List<GameSession>,
        val unlockedBeforeGame: Map<Uuid, Set<Achievement>>,
    )

    init {
        log.d { "Created for session $sessionId" }
        loadGame()
    }

    override fun onDispose() {
        log.d { "Disposed for session $sessionId" }
    }

    private fun loadGame() {
        screenModelScope.launch {
            try {
                _state.update { it.copy(isLoading = true) }

                // Load game session
                val session = gameRepository.getGameSessionById(sessionId).first()
                if (session == null) {
                    _state.update { it.copy(isLoading = false, error = "Game not found") }
                    return@launch
                }

                // Load players
                val allPlayers = playerRepository.getAllPlayers().first()
                val playersMap = allPlayers.associateBy { it.id }

                lastSaveRequested = session

                // A game that is no longer in progress (the process died with the Game Over dialog up and the
                // screen stack was restored) never comes back playable
                when (session.status) {
                    GameStatus.IN_PROGRESS -> {}

                    GameStatus.COMPLETED -> {
                        // The Game Over dialog again, over the final scores. No Undo: that needs the engine from
                        // before the winning End Turn (pendingWinEngine), which is gone
                        _state.update {
                            it.copy(
                                session = session,
                                players = playersMap,
                                engine = GameEngine.fromSession(session),
                                isLoading = false,
                                showGameCompleteDialog = true,
                                lastTurnResult = session.winnerId?.let { winnerId -> TurnResult.MatchWon(winnerId) },
                            )
                        }
                        return@launch
                    }

                    GameStatus.ABANDONED -> {
                        // No engine: nothing to play, and the message replaces the game (and the scoreboard view)
                        _state.update {
                            it.copy(
                                session = session,
                                players = playersMap,
                                isLoading = false,
                                error = "This game was abandoned",
                            )
                        }
                        return@launch
                    }
                }

                // Create game engine
                val engine = GameEngine.fromSession(session)

                _state.update {
                    it.copy(
                        session = session,
                        players = playersMap,
                        engine = engine,
                        isLoading = false,
                    )
                }

                log.d { "Loaded game session: ${session.id}" }
                // After the game shows: a long history must not hold up the game screen
                loadAchievementBaseline(session)
            } catch (e: Exception) {
                log.e(e) { "Error loading game" }
                _state.update { it.copy(isLoading = false, error = e.message ?: "Couldn't load the game") }
            }
        }
    }

    /**
     * Loads what each player had unlocked before this game. A resumed game's own achievements so far count as
     * celebrated, so they don't show again on the next dart.
     */
    private fun loadAchievementBaseline(session: GameSession) {
        screenModelScope.launch {
            try {
                val players = session.config.playerIds
                val (baseline, alreadyEarned) = withContext(computeDispatcher) {
                    val history = gameRepository.getAllGameSessions().first().filter { it.id != session.id }
                    val unlocked = players.associateWith { AchievementEvaluator.unlocked(it, history) }
                    val earned = players.associateWith { playerId ->
                        AchievementEvaluator.newlyUnlocked(
                            playerId = playerId,
                            history = history,
                            live = session,
                            alreadyUnlocked = unlocked[playerId].orEmpty(),
                        ).toSet()
                    }
                    AchievementBaseline(history, unlocked) to earned
                }
                achievementBaseline = baseline
                celebrated = alreadyEarned
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Achievements are a bonus: a failure here must never stop the game
                log.e(e) { "Error loading achievements" }
            }
        }
    }

    /** Queues a celebration for every achievement [live] unlocks that hasn't been shown yet. */
    private fun celebrateNewAchievements(live: GameSession) {
        val baseline = achievementBaseline ?: return
        val unlocks = live.config.playerIds.flatMap { playerId ->
            AchievementEvaluator.newlyUnlocked(
                playerId = playerId,
                history = baseline.history,
                live = live,
                alreadyUnlocked = baseline.unlockedBeforeGame[playerId].orEmpty() + celebrated[playerId].orEmpty(),
            ).map { AchievementUnlock(playerId, it) }
        }
        if (unlocks.isEmpty()) return
        celebrated = celebrated + unlocks.groupBy { it.playerId }.mapValues { (playerId, new) ->
            celebrated[playerId].orEmpty() + new.map { it.achievement }
        }
        _state.update { it.copy(celebrations = it.celebrations + unlocks) }
    }

    /** Everything the finished game [finished] unlocked, whether or not it was celebrated mid-game. */
    private fun achievementsOfGame(finished: GameSession): List<AchievementUnlock> {
        val baseline = achievementBaseline ?: return emptyList()
        return finished.config.playerIds.flatMap { playerId ->
            AchievementEvaluator.newlyUnlocked(
                playerId = playerId,
                history = baseline.history,
                live = finished,
                alreadyUnlocked = baseline.unlockedBeforeGame[playerId].orEmpty(),
            ).map { AchievementUnlock(playerId, it) }
        }
    }

    /**
     * After an undo: drops queued celebrations the rewound game no longer earns, so a banner never announces
     * something just taken back. They stay celebrated, as an achievement shows at most once per game.
     */
    private fun dropRevokedCelebrations(live: GameSession) {
        val baseline = achievementBaseline ?: return
        val queued = _state.value.celebrations
        if (queued.isEmpty()) return
        val stillEarned = queued.map { it.playerId }.distinct().associateWith { playerId ->
            AchievementEvaluator.newlyUnlocked(
                playerId = playerId,
                history = baseline.history,
                live = live,
                alreadyUnlocked = baseline.unlockedBeforeGame[playerId].orEmpty(),
            ).toSet()
        }
        _state.update { state ->
            state.copy(
                celebrations = state.celebrations.filter {
                    it.achievement in stillEarned[it.playerId].orEmpty()
                },
            )
        }
    }

    /** [engine]'s session with the turn in progress appended, for evaluating achievements (never saved). */
    private fun liveSession(engine: GameEngine, isBust: Boolean = false): GameSession {
        val playerId = engine.getCurrentPlayerId()
        return AchievementEvaluator.withTurnInProgress(
            session = engine.toGameSession(),
            playerId = playerId,
            throws = engine.getCurrentTurnThrows(),
            scoreBeforeTurn = engine.getPlayerScore(playerId),
            scoreAfterTurn = engine.getCurrentPlayerScore(),
            isBust = isBust,
        )
    }

    /** The celebration on screen has had its time (or was tapped away): show the next one. */
    fun dismissCelebration() {
        _state.update { it.copy(celebrations = it.celebrations.drop(1)) }
    }

    /** Scoreboard mode: the player tapped the scoreboard view; show the game screen to enter their darts. */
    fun openScoring() {
        _state.update { it.copy(isScoringOpen = true) }
    }

    /**
     * The top bar's Scoreboard mode toggle. Turning it on shows the scoreboard straight away; turning it off keeps the
     * game screen. The choice is saved, so the next game starts the same way.
     */
    fun setScoreboardMode(enabled: Boolean) {
        _state.update { it.copy(isScoringOpen = !enabled) }
        launchToCompletion {
            appSettingsRepository.setScoreboardMode(enabled)
        }
    }

    fun setMultiplier(multiplier: Multiplier) {
        _state.update { it.copy(selectedMultiplier = multiplier) }
    }

    fun onMiss() {
        submitThrow(0, Multiplier.SINGLE)
    }

    fun onScoreSelect(segment: Int, multiplier: Multiplier) {
        // Validate: no triple bull
        if (segment == 25 && multiplier == Multiplier.TRIPLE) {
            return
        }
        submitThrow(segment, multiplier)
    }

    private fun submitThrow(segment: Int, multiplier: Multiplier) {
        // The keypad is hidden then; also guards a reopened winning turn against a late tap
        if (!_state.value.canThrow || _state.value.isWinDialogUp) return
        val engine = _state.value.engine ?: return

        val (newEngine, result) = engine.addThrow(segment, multiplier)
        // The engine refused the dart: keep the state (and the last dart's result) as it is
        if (result is ThrowResult.Rejected) return

        // Check for knockout in throw result (Parcheesi mode)
        val knockedOutIds = if (result is ThrowResult.SuccessWithKnockout) {
            result.knockedOutPlayerIds
        } else {
            emptyList()
        }

        _state.update {
            it.copy(
                engine = newEngine,
                session = newEngine.toGameSession(),
                selectedMultiplier = Multiplier.SINGLE,
                lastThrowResult = result,
                showKnockoutDialog = knockedOutIds.isNotEmpty(),
                knockedOutPlayerIds = knockedOutIds,
            )
        }

        celebrateNewAchievements(liveSession(newEngine, isBust = result is ThrowResult.Bust))

        // Auto-end turn on checkout (leg won) or Cricket win
        when (result) {
            is ThrowResult.Checkout -> endTurn()
            is ThrowResult.CricketWin -> endTurn()
            else -> {}
        }
    }

    /**
     * Removes the last dart or, with no darts thrown, reopens the previous player's turn in this leg
     * with all their darts. Never crosses into a finished leg.
     */
    fun undo() {
        if (_state.value.isWinDialogUp) return
        val engine = _state.value.engine ?: return
        val rewind = TurnRewind.undo(engine) ?: return
        applyRewind(rewind)
    }

    /**
     * Undo from the leg-won / game-over dialogs: closes the dialog, reverts the leg (and match) win and reopens
     * the winning turn with its last dart in place (a Checkout Practice checkout: without its checkout dart).
     */
    fun undoWin() {
        val current = _state.value
        // Only while the win is pending: not after a second tap, nor once Continue swapped in the next leg
        if (current.pendingWinEngine == null || !current.canUndoWin) return
        val engine = current.engine ?: return
        // Practice checkout: the reopened round loses its checkout dart and is live again, as TurnRewind.rewindTurn
        // reopens it. A missed final round keeps all its darts, like any reopened round
        if (current.isCheckoutPractice && current.lastThrowResult is ThrowResult.Checkout) {
            TurnRewind.undoLastThrow(engine)?.let { rewind ->
                applyRewind(rewind)
                return
            }
        }
        // The screen already shows the engine before the winning End Turn, which is what rewinding the win
        // produces (TurnRewindTest): keep it, so nothing moves when the dialog closes
        _state.update {
            it.copy(
                lastTurnResult = null,
                showGameCompleteDialog = false,
                showLegWonDialog = false,
                pendingWinEngine = null,
                gameAchievements = emptyList(),
            )
        }
        // In-progress darts are never saved: persist the state at the start of the reopened turn
        val turnStart = TurnRewind.turnStartSession(engine.toGameSession())
        if (turnStart != lastSaveRequested) saveGame(turnStart)
    }

    private fun applyRewind(rewind: RewindResult) {
        val newEngine = rewind.engine
        _state.update {
            it.copy(
                engine = newEngine,
                session = newEngine.toGameSession(),
                selectedMultiplier = Multiplier.SINGLE,
                lastThrowResult = rewind.lastThrowResult,
                lastTurnResult = null,
                showGameCompleteDialog = false,
                showLegWonDialog = false,
                showKnockoutDialog = false,
                knockedOutPlayerIds = emptyList(),
                pendingWinEngine = null,
                gameAchievements = emptyList(),
            )
        }
        dropRevokedCelebrations(liveSession(newEngine, isBust = rewind.lastThrowResult is ThrowResult.Bust))
        // In-progress darts are never saved: persist the state at the start of the reopened turn
        val turnStart = TurnRewind.turnStartSession(newEngine.toGameSession())
        if (turnStart != lastSaveRequested) saveGame(turnStart)
    }

    fun endTurn() {
        if (_state.value.isWinDialogUp) return
        val engine = _state.value.engine ?: return

        val (newEngine, result) = engine.endTurn()
        if (result is TurnResult.Rejected) return

        val isWin = result is TurnResult.LegWon || result is TurnResult.MatchWon

        _state.update {
            if (isWin) {
                // Freeze the screen on the leg as it ended behind the dialog; Continue swaps in the next leg
                it.copy(
                    pendingWinEngine = newEngine,
                    lastTurnResult = result,
                    showGameCompleteDialog = result is TurnResult.MatchWon,
                    showLegWonDialog = result is TurnResult.LegWon,
                    selectedMultiplier = Multiplier.SINGLE,
                )
            } else {
                it.copy(
                    engine = newEngine,
                    session = newEngine.toGameSession(),
                    lastTurnResult = result,
                    showKnockoutDialog = false,
                    knockedOutPlayerIds = emptyList(),
                    selectedMultiplier = Multiplier.SINGLE,
                    lastThrowResult = null,
                    // The turn passed on: Scoreboard mode shows the next thrower
                    isScoringOpen = false,
                )
            }
        }

        val endedSession = newEngine.toGameSession()
        celebrateNewAchievements(endedSession)
        if (result is TurnResult.MatchWon) {
            _state.update { it.copy(gameAchievements = achievementsOfGame(endedSession)) }
        }

        // Save game state
        saveGame(endedSession)
    }

    /**
     * Saves are serialized and latest-wins: each launch writes whatever session is newest when it gets the lock,
     * so a slow earlier save (e.g. the COMPLETED one before a dialog Undo) can never land after a newer one.
     */
    private fun saveGame(session: GameSession) {
        pendingSave = session
        lastSaveRequested = session
        // Abandon, Finish and Back pop right after a save is requested, which disposes this model
        launchToCompletion {
            saveMutex.withLock {
                val toSave = pendingSave ?: return@withLock
                pendingSave = null
                try {
                    gameRepository.updateGameSession(toSave)
                    // Each save holds the whole game, so this one also stored what a failed one before it didn't
                    _state.update { if (it.saveFailure == null) it else it.copy(saveFailure = null) }
                    log.d { "Saved game session: ${toSave.id}" }
                } catch (e: Exception) {
                    // Not the full-screen error: the game is only in the engine now, so it has to stay playable
                    log.e(e) { "Error saving game" }
                    // A fixed text: the exception's own message (SQLite's, or none at all) is no use to a player
                    val failure = SaveFailure(++saveFailureCount, "Couldn't save the game")
                    _state.update { it.copy(saveFailure = failure) }
                }
            }
        }
    }

    /** Retry on the failed-save message: saves the latest session again. */
    fun retrySave() {
        if (_state.value.saveFailure == null) return
        lastSaveRequested?.let(::saveGame)
    }

    /** The failed-save message was closed without Retry; the next turn's save stores everything anyway. */
    fun dismissSaveFailure() {
        _state.update { it.copy(saveFailure = null) }
    }

    /**
     * Continue, step 1: swaps the next leg in while the Leg Won dialog stays up, so the ended leg is never seen
     * without the dialog. The UI calls [closeLegWonDialog] once a frame of the new leg is drawn. A repeated tap
     * does nothing.
     */
    fun continueToNextLeg() {
        _state.update {
            if (!it.showLegWonDialog) return@update it
            val next = it.pendingWinEngine ?: return@update it
            it.copy(
                engine = next,
                session = next.toGameSession(),
                lastThrowResult = null,
                pendingWinEngine = null,
            )
        }
    }

    /** Continue, step 2: closes the Leg Won dialog over the next leg; nothing while the win is still pending. */
    fun closeLegWonDialog() {
        _state.update {
            if (!it.isLegWonDialogClosing) return@update it
            // The next leg starts with the scoreboard (Scoreboard mode), as after any turn
            it.copy(showLegWonDialog = false, lastTurnResult = null, isScoringOpen = false)
        }
    }

    // Finish has no ScreenModel call: the screen pops with the Game Over dialog still up, so the ended game is
    // never seen without it

    fun dismissKnockoutDialog() {
        _state.update { it.copy(showKnockoutDialog = false, knockedOutPlayerIds = emptyList()) }
    }

    fun abandonGame() {
        val session = _state.value.engine?.toGameSession() ?: return
        // Without the in-progress turn, so a knockout phantom it caused isn't saved without its causing turn
        val abandonedSession = TurnRewind.turnStartSession(session).copy(status = GameStatus.ABANDONED)
        _state.update { it.copy(session = abandonedSession) }
        saveGame(abandonedSession)
    }
}
