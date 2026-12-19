package cloud.osasoft.dartzvibe.domain.game

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.Leg
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * A player's last finished turn in the current leg, as the score card's "Last:" line shows it. A caller may show an
 * open turn that a Parcheesi bounce already ended as [Bounce] before End Turn saves it.
 */
sealed interface LastTurn {
    /** No turn yet in this leg. */
    data object None : LastTurn

    /** The last turn busted. */
    data object Bust : LastTurn

    /** The last turn bounced off the Parcheesi target (overshot it). */
    data object Bounce : LastTurn

    /** The last turn scored [points]. */
    data class Score(val points: Int) : LastTurn

    companion object {
        /**
         * [playerId]'s last real turn in [leg]. Parcheesi knockout phantoms are skipped ([Leg.playerTurns]), so a
         * knocked-out player keeps their own last turn. A Parcheesi bounce reads [Bounce]. The points are the ones the
         * turn scored under [config]'s mode ([scoredTurns]), not the darts' total: darts before doubling in, Roulette
         * darts off the target and Cricket darts that only mark score nothing.
         */
        @OptIn(ExperimentalUuidApi::class)
        fun of(
            leg: Leg,
            playerId: Uuid,
            config: GameConfig,
        ): LastTurn {
            val scored = scoredTurns(leg, config).lastOrNull { it.turn.playerId == playerId } ?: return None
            return when {
                scored.turn.isBust -> Bust
                scored.turn.isBounce -> Bounce
                else -> Score(scored.points)
            }
        }
    }
}

/** The "Last:" line: a plain number counting down, "+N" counting up, "BUST", "BOUNCE", or an en dash before the first turn. */
fun LastTurn.label(isCountUp: Boolean): String = when (this) {
    LastTurn.None -> "Last: \u2013"
    LastTurn.Bust -> "Last: BUST"
    LastTurn.Bounce -> "Last: BOUNCE"
    is LastTurn.Score -> if (isCountUp) "Last: +$points" else "Last: $points"
}
