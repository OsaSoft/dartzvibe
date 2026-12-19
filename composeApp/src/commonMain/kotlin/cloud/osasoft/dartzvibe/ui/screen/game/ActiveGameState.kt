package cloud.osasoft.dartzvibe.ui.screen.game

import cloud.osasoft.dartzvibe.data.model.CheckoutPracticeState
import cloud.osasoft.dartzvibe.data.model.CricketSegments
import cloud.osasoft.dartzvibe.data.model.CricketState
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.model.RouletteState
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.domain.achievements.Achievement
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
import cloud.osasoft.dartzvibe.domain.game.RouletteRules
import cloud.osasoft.dartzvibe.domain.game.ThrowResult
import cloud.osasoft.dartzvibe.domain.game.TurnResult
import cloud.osasoft.dartzvibe.domain.game.TurnRewind
import kotlinx.coroutines.flow.first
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
