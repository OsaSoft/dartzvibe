package cloud.osasoft.dartzvibe.domain.game

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Multiplier.DOUBLE
import cloud.osasoft.dartzvibe.data.model.Multiplier.SINGLE
import cloud.osasoft.dartzvibe.data.model.Multiplier.TRIPLE
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.data.model.Turn
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * The guards [GameEngine] applies itself, in every mode, whatever the screen does: no dart after a win, nothing on a
 * session that is no longer in progress, no triple bull.
 */
@OptIn(ExperimentalUuidApi::class)
class GameEngineGuardsTest : FreeSpec({

    val p1 = Uuid.parse("00000000-0000-0000-0000-000000000001")
    val p2 = Uuid.parse("00000000-0000-0000-0000-000000000002")
    val sessionId = Uuid.parse("00000000-0000-0000-0000-000000000100")

    fun t(segment: Int, multiplier: Multiplier = SINGLE) = Throw(segment, multiplier)

    fun session(config: GameConfig) = GameSession(id = sessionId, config = config, startedAt = 0L)

    fun GameEngine.play(throws: List<Throw>): GameEngine =
        throws.fold(this) { engine, throwObj -> engine.addThrow(throwObj.segment, throwObj.multiplier).first }

    fun GameEngine.playTurns(turns: List<List<Throw>>): GameEngine =
        turns.fold(this) { engine, throws -> engine.play(throws).endTurn().first }

    val classicConfig = GameConfig(
        gameType = GameType.CLASSIC_301,
        gameMode = GameMode.CLASSIC,
        doubleOut = true,
        playerIds = listOf(p1, p2),
    )
    val parcheesiConfig = GameConfig(
        gameType = GameType.CLASSIC_301,
        gameMode = GameMode.PARCHEESI,
        doubleOut = false,
        playerIds = listOf(p1, p2),
    )
    val cricketConfig = GameConfig(
        gameType = GameType.CRICKET_REGULAR,
        gameMode = GameMode.CRICKET,
        doubleOut = false,
        playerIds = listOf(p1),
    )
    val practiceConfig = GameConfig(
        gameType = GameType.CHECKOUT_EASY,
        gameMode = GameMode.CHECKOUT_PRACTICE,
        doubleOut = true,
        playerIds = listOf(p1),
        checkoutPracticeTargets = listOf(40),
    )
    val rouletteConfig = GameConfig(
        gameType = GameType.ROULETTE_ROUNDS,
        gameMode = GameMode.ROULETTE,
        doubleOut = false,
        playerIds = listOf(p1, p2),
        rouletteTargetSegments = listOf(20),
        rouletteRounds = 1,
    )

    data class ModeCase(
        val name: String,
        val config: GameConfig,
    )

    val everyMode = listOf(
        ModeCase("Classic", classicConfig),
        ModeCase("Parcheesi", parcheesiConfig),
        ModeCase("Cricket", cricketConfig),
        ModeCase("Checkout Practice", practiceConfig),
        ModeCase("Roulette", rouletteConfig),
    )

    /** A turn that ends on its winning dart with darts to spare, and the turns that lead to it. */
    data class WinCase(
        val name: String,
        val config: GameConfig,
        val earlierTurns: List<List<Throw>>,
        val winningTurn: List<Throw>,
        val isWinningDart: (ThrowResult) -> Boolean,
        val scoreAtWin: Int,
    )

    val winCases = listOf(
        WinCase(
            name = "Classic: a miss after the checkout must not bust the winning turn",
            config = classicConfig,
            earlierTurns = listOf(
                listOf(t(20, TRIPLE), t(20, TRIPLE), t(20, TRIPLE)),
                listOf(t(0)),
                listOf(t(20, TRIPLE), t(1), t(20)),
                listOf(t(0)),
            ),
            winningTurn = listOf(t(20, DOUBLE)),
            isWinningDart = { it is ThrowResult.Checkout },
            scoreAtWin = 0,
        ),
        WinCase(
            name = "Parcheesi: a dart after reaching the target must not bounce",
            config = parcheesiConfig,
            earlierTurns = listOf(
                listOf(t(20, TRIPLE), t(20, TRIPLE), t(20, TRIPLE)),
                listOf(t(0)),
                listOf(t(20, TRIPLE), t(20, DOUBLE), t(1)),
                listOf(t(0)),
            ),
            winningTurn = listOf(t(20)),
            isWinningDart = { it is ThrowResult.Checkout },
            scoreAtWin = 301,
        ),
        WinCase(
            name = "Cricket: no dart after the winning one",
            config = cricketConfig,
            earlierTurns = listOf(
                listOf(t(20, TRIPLE), t(19, TRIPLE), t(18, TRIPLE)),
                listOf(t(17, TRIPLE), t(16, TRIPLE), t(15, TRIPLE)),
            ),
            winningTurn = listOf(t(25, DOUBLE), t(25)),
            isWinningDart = { it is ThrowResult.CricketWin },
            scoreAtWin = 0,
        ),
        WinCase(
            name = "Checkout Practice: a miss after the checkout must not bust the round",
            config = practiceConfig,
            earlierTurns = emptyList(),
            winningTurn = listOf(t(20, DOUBLE)),
            isWinningDart = { it is ThrowResult.Checkout },
            scoreAtWin = 0,
        ),
    )

    "Darts after a win" - {
        "Should refuse a dart once the turn has won" - {
            withData(nameFn = { it.name }, winCases) { case ->
                // GIVEN a turn whose last dart won, with darts to spare
                val start = GameEngine.fromSession(session(case.config)).playTurns(case.earlierTurns)
                val (won, winResult) = case.winningTurn.fold(start to null as ThrowResult?) { (engine, _), dart ->
                    engine.addThrow(dart.segment, dart.multiplier)
                }
                case.isWinningDart(winResult!!) shouldBe true

                // WHEN another dart is thrown (a miss, and a scoring one)
                listOf(t(0), t(1)).forEach { dart ->
                    val (after, result) = won.addThrow(dart.segment, dart.multiplier)

                    // THEN it is refused and the winning turn stays as it was
                    result shouldBe ThrowResult.Rejected
                    after.getCurrentTurnThrows() shouldBe case.winningTurn
                    after.getCurrentPlayerScore() shouldBe case.scoreAtWin
                    after.isTurnEnded() shouldBe false
                    after.toGameSession() shouldBe won.toGameSession()

                    // AND End Turn still wins
                    val (_, turnResult) = after.endTurn()
                    (turnResult is TurnResult.MatchWon || turnResult is TurnResult.LegWon) shouldBe true
                }
            }
        }

        "Should refuse a fourth dart and a dart after a bust, without calling it a bust" {
            // GIVEN a Classic turn with three darts
            val full = GameEngine.fromSession(session(classicConfig)).play(listOf(t(1), t(1), t(1)))

            // WHEN a fourth dart is thrown
            val (afterFourth, fourth) = full.addThrow(20, SINGLE)

            // THEN it is refused: no bust, nothing changes
            fourth shouldBe ThrowResult.Rejected
            afterFourth.getCurrentTurnThrows() shouldBe listOf(t(1), t(1), t(1))
            afterFourth.isTurnEnded() shouldBe false

            // GIVEN a turn that bust on its first dart (1 left under double-out)
            val bust = GameEngine.fromSession(session(classicConfig))
                .playTurns(
                    listOf(
                        listOf(t(20, TRIPLE), t(20, TRIPLE), t(20, TRIPLE)),
                        listOf(t(0)),
                        listOf(t(20, TRIPLE), t(19, TRIPLE)),
                        listOf(t(0)),
                    ),
                ).play(listOf(t(3)))
            bust.isTurnEnded() shouldBe true

            // WHEN another dart is thrown
            val (afterBust, result) = bust.addThrow(20, SINGLE)

            // THEN it is refused and the bust turn keeps its one dart
            result shouldBe ThrowResult.Rejected
            afterBust.getCurrentTurnThrows() shouldBe listOf(t(3))
        }
    }

    "Sessions that are not in progress" - {
        "Should refuse darts and End Turn" - {
            val cases = everyMode.flatMap { mode ->
                listOf(GameStatus.COMPLETED, GameStatus.ABANDONED).map { mode to it }
            }
            withData(nameFn = { (mode, status) -> "${mode.name}, $status" }, cases) { (mode, status) ->
                // GIVEN a session that is no longer in progress
                val finished = session(mode.config).copy(status = status)
                val engine = GameEngine.fromSession(finished)

                // WHEN a dart is thrown
                val (afterThrow, throwResult) = engine.addThrow(20, SINGLE)

                // THEN it is refused
                throwResult shouldBe ThrowResult.Rejected
                afterThrow.getCurrentTurnThrows().shouldBeEmpty()
                afterThrow.toGameSession() shouldBe finished

                // WHEN the turn is ended
                val (afterEnd, turnResult) = afterThrow.endTurn()

                // THEN nothing is added to the session
                turnResult shouldBe TurnResult.Rejected
                afterEnd.toGameSession() shouldBe finished
            }
        }

        "Should refuse to play on after a Roulette game ended at the round boundary" {
            // GIVEN a one-round Roulette game P1 won 1:0
            val (ended, result) = GameEngine.fromSession(session(rouletteConfig))
                .playTurns(listOf(listOf(t(20))))
                .play(listOf(t(0)))
                .endTurn()
            result.shouldBeInstanceOf<TurnResult.MatchWon>()
            val finished = ended.toGameSession()
            finished.status shouldBe GameStatus.COMPLETED

            // WHEN a dart is thrown and the turn ended
            val (afterThrow, throwResult) = ended.addThrow(20, TRIPLE)
            val (afterEnd, turnResult) = afterThrow.endTurn()

            // THEN the finished game is untouched
            throwResult shouldBe ThrowResult.Rejected
            turnResult shouldBe TurnResult.Rejected
            afterEnd.toGameSession() shouldBe finished
        }
    }

    "Triple bull" - {
        "Should refuse a dart that doesn't exist on the board" - {
            withData(nameFn = { it.name }, everyMode) { mode ->
                // GIVEN a new game
                val engine = GameEngine.fromSession(session(mode.config))

                // WHEN a triple bull is thrown
                val (after, result) = engine.addThrow(25, TRIPLE)

                // THEN it is refused
                result shouldBe ThrowResult.Rejected
                after.getCurrentTurnThrows().shouldBeEmpty()

                // AND the bull and the bullseye still count as darts
                engine.play(listOf(t(25), t(25, DOUBLE))).getCurrentTurnThrows() shouldBe
                    listOf(t(25), t(25, DOUBLE))
            }
        }
    }

    "Undo over a stored turn the engine refuses" - {
        // P1's stored turn holds a fourth dart, which no engine accepts
        val fourDarts = Turn(
            playerId = p1,
            throws = listOf(t(1), t(1), t(1), t(1)),
            scoreBeforeTurn = 301,
            scoreAfterTurn = 297,
        )

        "Should refuse to reopen it rather than bring it back with fewer darts" {
            // GIVEN that turn is the last one of the leg
            val stored = session(classicConfig).copy(legs = listOf(Leg(turns = listOf(fourDarts))))

            // WHEN a rewind is attempted
            // THEN it refuses, and Undo reads as unavailable
            TurnRewind.rewindTurn(stored, crossLegBoundary = false).shouldBeNull()
            TurnRewind.canUndo(GameEngine.fromSession(stored)) shouldBe false
        }

        "Should refuse to rewind past it" {
            // GIVEN a later turn after it
            val later = Turn(playerId = p2, throws = listOf(t(5)), scoreBeforeTurn = 301, scoreAfterTurn = 296)
            val stored = session(classicConfig).copy(legs = listOf(Leg(turns = listOf(fourDarts, later))))

            // WHEN a rewind is attempted
            // THEN it refuses
            TurnRewind.rewindTurn(stored, crossLegBoundary = false).shouldBeNull()
        }
    }
})
