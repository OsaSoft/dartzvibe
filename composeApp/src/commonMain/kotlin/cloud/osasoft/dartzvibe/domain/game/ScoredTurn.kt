package cloud.osasoft.dartzvibe.domain.game

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Turn
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A stored turn with the [points] it actually scored, which is not always the sum of its darts. */
data class ScoredTurn(
    val turn: Turn,
    val points: Int,
)

/**
 * The leg's [Leg.playerTurns], each with the points it scored under the rules of its mode. Use this instead of
 * [Turn.totalScore], which adds up the darts as thrown: a dart that scored nothing still sits in the turn with its
 * face value (darts before doubling in under double-in, Roulette darts off the target, Cricket darts that only mark).
 *
 * The points come from the scores stored on the turns, so nothing is replayed and old saves work:
 * - Classic and Checkout Practice count down, so a turn scored what it took off the score (0 for a bust);
 * - Roulette counts up by what the turn added;
 * - Parcheesi follows [ParcheesiRules.turnPoints] (a bounce takes the score back down);
 * - Cricket stores the player's running points on each turn, so a turn scored the difference to their previous one.
 */
@OptIn(ExperimentalUuidApi::class)
fun scoredTurns(
    leg: Leg,
    config: GameConfig,
): List<ScoredTurn> = when (config.gameMode) {
    GameMode.CLASSIC, GameMode.CHECKOUT_PRACTICE ->
        leg.playerTurns.map { ScoredTurn(turn = it, points = it.scoreBeforeTurn - it.scoreAfterTurn) }

    GameMode.ROULETTE ->
        leg.playerTurns.map { ScoredTurn(turn = it, points = it.scoreAfterTurn - it.scoreBeforeTurn) }

    GameMode.PARCHEESI ->
        leg.playerTurns.map { ScoredTurn(turn = it, points = ParcheesiRules.turnPoints(it, config)) }

    GameMode.CRICKET ->
        leg.playerTurns
            .fold(emptyMap<Uuid, Int>() to emptyList<ScoredTurn>()) { (pointsSoFar, scored), turn ->
                val before = pointsSoFar[turn.playerId] ?: 0
                val points = turn.scoreAfterTurn - before
                pointsSoFar + (turn.playerId to turn.scoreAfterTurn) to
                    scored + ScoredTurn(turn = turn, points = points)
            }
            .second
}
