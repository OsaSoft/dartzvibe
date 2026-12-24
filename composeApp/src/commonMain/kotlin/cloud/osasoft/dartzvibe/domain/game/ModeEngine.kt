package cloud.osasoft.dartzvibe.domain.game

import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.Throw
import kotlin.uuid.ExperimentalUuidApi

@OptIn(ExperimentalUuidApi::class)
internal sealed interface ModeEngine {
    val session: GameSession
    val currentTurnThrows: List<Throw>

    fun addThrow(throwObj: Throw): Pair<ModeEngine, ThrowResult>
    fun endTurn(): Pair<ModeEngine, TurnResult>
    fun isTurnEnded(): Boolean

    /** Whether a dart of the current turn has won the leg: the turn takes no more darts, and End Turn wins. */
    fun isWinPending(): Boolean
    fun getCurrentPlayerScore(): Int
    fun withNonScoringThrow(throwObj: Throw): ModeEngine
}
