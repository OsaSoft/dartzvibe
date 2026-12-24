package cloud.osasoft.dartzvibe.domain.game

import cloud.osasoft.dartzvibe.data.model.CheckoutPracticeState
import cloud.osasoft.dartzvibe.data.model.CricketSegments
import cloud.osasoft.dartzvibe.data.model.CricketState
import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.RouletteState
import cloud.osasoft.dartzvibe.data.model.Throw
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Result of adding a throw to the current turn.
 */
@OptIn(ExperimentalUuidApi::class)
sealed class ThrowResult {
    data class Success(val newScore: Int) : ThrowResult()

    data class Bust(val reason: String) : ThrowResult()

    data class Checkout(val winnerId: Uuid) : ThrowResult()

    data class BounceBack(val newScore: Int, val overshoot: Int) : ThrowResult()

    data class SuccessWithKnockout(
        val newScore: Int,
        val knockedOutPlayerIds: List<Uuid>,
    ) : ThrowResult()

    data class CricketMarks(
        val segment: Int,
        val marksAdded: Int,
        val totalMarks: Int,
        val pointsScored: Int,
    ) : ThrowResult()

    data class CricketWin(val winnerId: Uuid) : ThrowResult()

    data class RouletteHit(
        val segment: Int,
        val pointsScored: Int,
        val newTotalScore: Int,
    ) : ThrowResult()

    /**
     * The engine refused the dart and nothing changed: the turn already ended (bust, bounce, three darts) or won,
     * the game is no longer in progress or has no round left (Checkout Practice without targets), or the dart
     * doesn't exist on the board (triple bull).
     */
    data object Rejected : ThrowResult()
}

/**
 * Result of ending a turn.
 */
@OptIn(ExperimentalUuidApi::class)
sealed class TurnResult {
    data class NextPlayer(val playerId: Uuid) : TurnResult()

    data class LegWon(val winnerId: Uuid, val matchContinues: Boolean) : TurnResult()

    data class MatchWon(val winnerId: Uuid) : TurnResult()

    /**
     * The engine refused to end the turn and nothing changed: the game is no longer in progress, or has no round
     * left (Checkout Practice without targets).
     */
    data object Rejected : TurnResult()
}

/**
 * Core game engine that manages game state and logic.
 * This class is immutable - operations return new engine instances.
 *
 * Delegates mode-specific logic to a [ModeEngine], one implementation per [GameMode] (see [fromSession]).
 */
@OptIn(ExperimentalUuidApi::class)
class GameEngine private constructor(
    private val modeEngine: ModeEngine,
) {

    companion object {
        private const val MAX_DARTS_PER_TURN = 3
        private const val BULL = 25

        fun fromSession(session: GameSession): GameEngine {
            val engine = when (session.config.gameMode) {
                GameMode.CLASSIC -> ClassicModeEngine(session)

                GameMode.PARCHEESI -> ParcheesiModeEngine(session)

                GameMode.CRICKET -> {
                    val initialCricketState = session.currentLeg.cricketState ?: CricketState(
                        segments = session.config.cricketSegments ?: CricketSegments.standard(),
                    )
                    CricketModeEngine(session, pendingCricketState = initialCricketState)
                }

                GameMode.CHECKOUT_PRACTICE -> {
                    val targets = session.config.checkoutPracticeTargets ?: emptyList()
                    val initialState = session.currentLeg.checkoutPracticeState
                        ?: CheckoutPracticeState(targets = targets)
                    CheckoutPracticeModeEngine(
                        session = session,
                        pendingCheckoutPracticeState = initialState,
                    )
                }

                GameMode.ROULETTE -> {
                    val initialState = session.currentLeg.rouletteState ?: RouletteState()
                    RouletteModeEngine(
                        session = session,
                        pendingRouletteState = initialState,
                    )
                }
            }
            return GameEngine(engine)
        }
    }

    val config: GameConfig get() = modeEngine.session.config
    val status: GameStatus get() = modeEngine.session.status

    fun getCurrentPlayerId(): Uuid =
        GameEngineHelper.getCurrentPlayerId(config, modeEngine.session)

    fun getPlayerScore(playerId: Uuid): Int =
        GameEngineHelper.getPlayerScore(config, modeEngine.session, playerId)

    fun getCurrentPlayerScore(): Int = modeEngine.getCurrentPlayerScore()

    fun getCurrentTurnThrows(): List<Throw> = modeEngine.currentTurnThrows

    fun getLegsWon(playerId: Uuid): Int =
        GameEngineHelper.getLegsWon(modeEngine.session, playerId)

    fun isTurnEnded(): Boolean = modeEngine.isTurnEnded()

    /**
     * Adds a dart to the current turn. Refused with [ThrowResult.Rejected] (nothing changes) when the game is not
     * in progress, the turn has ended (bust, bounce, three darts) or already won, or the dart is a triple bull; a
     * mode can refuse too (Checkout Practice with no round left). The engine enforces this itself, so no caller can
     * turn a winning turn into a bust or add to a finished game.
     */
    fun addThrow(segment: Int, multiplier: Multiplier): Pair<GameEngine, ThrowResult> {
        val isRefused = status != GameStatus.IN_PROGRESS ||
            modeEngine.isTurnEnded() ||
            modeEngine.isWinPending() ||
            modeEngine.currentTurnThrows.size >= MAX_DARTS_PER_TURN ||
            // Only this one: other odd segments must still replay (old saves may hold 50 for the bullseye)
            (segment == BULL && multiplier == Multiplier.TRIPLE)
        if (isRefused) return this to ThrowResult.Rejected

        if (config.doubleIn && !hasDoubledIn() && multiplier != Multiplier.DOUBLE) {
            val throwObj = Throw(segment, multiplier)
            val newModeEngine = modeEngine.withNonScoringThrow(throwObj)
            return GameEngine(newModeEngine) to ThrowResult.Success(getPlayerScore(getCurrentPlayerId()))
        }

        val throwObj = Throw(segment, multiplier)
        val (newModeEngine, result) = modeEngine.addThrow(throwObj)
        return GameEngine(newModeEngine) to result
    }

    /** Ends the current turn. Refused with [TurnResult.Rejected] (nothing changes) when the game is not in progress. */
    fun endTurn(): Pair<GameEngine, TurnResult> {
        if (status != GameStatus.IN_PROGRESS) return this to TurnResult.Rejected
        val (newModeEngine, result) = modeEngine.endTurn()
        return GameEngine(newModeEngine) to result
    }

    /** Removes the last dart of the current turn (see [TurnRewind]); null when the turn has no darts. */
    fun undoLastThrow(): GameEngine? = TurnRewind.undoLastThrow(this)?.engine

    fun getCricketState(): CricketState? =
        (modeEngine as? CricketModeEngine)?.getCricketState()
            ?: modeEngine.session.currentLeg.cricketState

    fun getCheckoutPracticeState(): CheckoutPracticeState? =
        (modeEngine as? CheckoutPracticeModeEngine)?.getCheckoutPracticeState()
            ?: modeEngine.session.currentLeg.checkoutPracticeState

    fun getRouletteState(): RouletteState? =
        (modeEngine as? RouletteModeEngine)?.getRouletteState()
            ?: modeEngine.session.currentLeg.rouletteState

    fun toGameSession(): GameSession = modeEngine.session

    /** Whether the current player has hit a double this leg, so their darts score under double-in. */
    fun hasDoubledIn(): Boolean {
        val currentPlayerId = getCurrentPlayerId()
        val currentLeg = modeEngine.session.currentLeg

        val hasDoubleInPreviousTurn = currentLeg.turns.any { turn ->
            turn.playerId == currentPlayerId && turn.throws.any { it.multiplier == Multiplier.DOUBLE }
        }
        if (hasDoubleInPreviousTurn) return true

        return modeEngine.currentTurnThrows.any { it.multiplier == Multiplier.DOUBLE }
    }
}
