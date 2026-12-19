package cloud.osasoft.dartzvibe.ui.screen.game

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.data.repository.FakeAppSettingsRepository
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import cloud.osasoft.dartzvibe.domain.game.GameEngine
import cloud.osasoft.dartzvibe.domain.game.ParcheesiRules
import cloud.osasoft.dartzvibe.domain.game.ThrowResult
import cloud.osasoft.dartzvibe.domain.game.TurnResult
import cloud.osasoft.dartzvibe.domain.game.TurnRewind
import cloud.osasoft.dartzvibe.domain.game.label
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalUuidApi::class)
class ActiveGameScreenModelTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    val rouletteSessionId = Uuid.parse("00000000-0000-0000-0000-000000000098")
    val roulettePlayer1Id = Uuid.parse("00000000-0000-0000-0000-000000000011")
    val roulettePlayer2Id = Uuid.parse("00000000-0000-0000-0000-000000000012")

    // Builds a loaded ScreenModel for a two-player Roulette game whose first round targets [targets].first()
    suspend fun TestScope.rouletteScreenModel(
        targets: List<Int>?,
        gameType: GameType = GameType.ROULETTE_ROUNDS,
    ): ActiveGameScreenModel {
        val playerRepository = FakePlayerRepository()
        playerRepository.insertPlayer(Player(id = roulettePlayer1Id, name = "Player 1", createdAt = 0L))
        playerRepository.insertPlayer(Player(id = roulettePlayer2Id, name = "Player 2", createdAt = 0L))

        val session = GameSession(
            id = rouletteSessionId,
            config = GameConfig(
                gameType = gameType,
                gameMode = GameMode.ROULETTE,
                doubleIn = false,
                doubleOut = false,
                playerIds = listOf(roulettePlayer1Id, roulettePlayer2Id),
                legsToWin = 1,
                rouletteTargetSegments = targets,
                rouletteRounds = 5,
                rouletteTargetScore = 20,
            ),
            legs = listOf(Leg()),
            currentLegIndex = 0,
            status = GameStatus.IN_PROGRESS,
            startedAt = 0L,
        )
        val gameRepository = FakeGameRepository()
        gameRepository.insertSession(session)

        val screenModel = ActiveGameScreenModel(
            gameRepository = gameRepository,
            playerRepository = playerRepository,
            appSettingsRepository = FakeAppSettingsRepository(),
            sessionId = session.id,
            // Not Dispatchers.Default: it could resume on Dispatchers.Main after this spec has reset it
            computeDispatcher = testDispatcher,
        )
        advanceUntilIdle()
        return screenModel
    }

    "Roulette quick input" - {
        "Should score the multiplier value for a Double on the target" - {
            withData(GameType.ROULETTE_ROUNDS, GameType.ROULETTE_SCORE) { gameType ->
                runTest {
                    // GIVEN a Roulette game on target 7
                    val screenModel = rouletteScreenModel(targets = listOf(7, 12), gameType = gameType)

                    // WHEN the player taps Double (D7)
                    screenModel.onScoreSelect(7, Multiplier.DOUBLE)
                    advanceUntilIdle()
                    val state = screenModel.state.first()

                    // THEN the dart scores 2 points
                    val result = state.lastThrowResult.shouldBeInstanceOf<ThrowResult.RouletteHit>()
                    result.pointsScored shouldBe 2
                    // AND the turn total and the score show it
                    state.rouletteTurnPoints shouldBe 2
                    state.currentPlayerScore shouldBe 2
                }
            }
        }

        "Should ignore a triple bull" {
            runTest {
                // GIVEN a Roulette game on the bull
                val screenModel = rouletteScreenModel(targets = listOf(25))

                // WHEN a triple bull is submitted
                screenModel.onScoreSelect(25, Multiplier.TRIPLE)
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN no dart is recorded
                state.currentTurnThrows shouldBe emptyList()
                state.lastThrowResult shouldBe null
                state.rouletteTurnPoints shouldBe 0
            }
        }

        "Should record a miss with 0 points" {
            runTest {
                // GIVEN a Roulette game on target 7
                val screenModel = rouletteScreenModel(targets = listOf(7))

                // WHEN the player taps Miss
                screenModel.onMiss()
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN a miss is recorded
                state.currentTurnThrows.single().segment shouldBe 0
                // AND it scores nothing
                val result = state.lastThrowResult.shouldBeInstanceOf<ThrowResult.RouletteHit>()
                result.pointsScored shouldBe 0
                state.rouletteTurnPoints shouldBe 0
            }
        }

        "Should show the whole turn's points, not just the last dart's" {
            runTest {
                // GIVEN a Roulette game on target 7
                val screenModel = rouletteScreenModel(targets = listOf(7))

                // WHEN the player throws T7, a miss and S7
                screenModel.onScoreSelect(7, Multiplier.TRIPLE)
                screenModel.onMiss()
                screenModel.onScoreSelect(7, Multiplier.SINGLE)
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN the last dart alone scored 1
                (state.lastThrowResult as ThrowResult.RouletteHit).pointsScored shouldBe 1
                // AND the turn total is 4, matching the score
                state.rouletteTurnPoints shouldBe 4
                state.currentPlayerScore shouldBe 4
                // AND the pad is replaced by End Turn
                state.canThrow shouldBe false
            }
        }

        "Should fall back to target 1 when the target list is missing or empty" - {
            withData<List<Int>?>(nameFn = { "targets = $it" }, null, emptyList()) { targets ->
                runTest {
                    // GIVEN a Roulette game without stored targets
                    val screenModel = rouletteScreenModel(targets = targets)

                    // WHEN the state is read
                    val state = screenModel.state.first()

                    // THEN the target falls back to 1, like RouletteModeEngine, so the input pad still renders
                    state.currentRouletteTarget shouldBe 1
                }
            }
        }
    }

    "Parcheesi BounceBack" - {
        "Should not auto-advance player after BounceBack in Parcheesi mode" {
            runTest {
                // GIVEN two players
                val player1Id = Uuid.parse("00000000-0000-0000-0000-000000000001")
                val player2Id = Uuid.parse("00000000-0000-0000-0000-000000000002")
                val player1 = Player(id = player1Id, name = "Player 1", createdAt = 0L)
                val player2 = Player(id = player2Id, name = "Player 2", createdAt = 0L)

                val playerRepository = FakePlayerRepository()
                playerRepository.insertPlayer(player1)
                playerRepository.insertPlayer(player2)

                // AND a Parcheesi 301 game session
                val config = GameConfig(
                    gameType = GameType.CLASSIC_301,
                    gameMode = GameMode.PARCHEESI,
                    doubleIn = false,
                    doubleOut = false,
                    playerIds = listOf(player1Id, player2Id),
                    legsToWin = 1,
                )
                val session = GameSession(
                    id = Uuid.parse("00000000-0000-0000-0000-000000000099"),
                    config = config,
                    legs = listOf(Leg()),
                    currentLegIndex = 0,
                    status = GameStatus.IN_PROGRESS,
                    startedAt = 0L,
                )

                val gameRepository = FakeGameRepository()
                gameRepository.insertSession(session)

                val screenModel = ActiveGameScreenModel(
                    gameRepository = gameRepository,
                    playerRepository = playerRepository,
                    appSettingsRepository = FakeAppSettingsRepository(),
                    sessionId = session.id,
                    // Not Dispatchers.Default: it could resume on Dispatchers.Main after this spec has reset it
                    computeDispatcher = testDispatcher,
                )
                advanceUntilIdle()

                // WHEN player1 builds up score close to 301 via multiple turns
                // Each turn: throw T20 (60 points), then end turn
                // After 5 full rounds (player1 throws 5 × T20 = 300 total)
                (1..5).forEach { _ ->
                    // Player 1 throws T20
                    screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                    screenModel.endTurn()
                    advanceUntilIdle()

                    // Player 2 throws a miss to cycle back
                    screenModel.onMiss()
                    screenModel.endTurn()
                    advanceUntilIdle()
                }

                // THEN player1 should be current player with score 300
                val preState = screenModel.state.first()
                preState.currentPlayerId shouldBe player1Id
                preState.currentPlayerScore shouldBe 300

                // WHEN player1 throws S20 (20 points → total 320 > 301 target) → BounceBack
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN lastThrowResult should be BounceBack (not cleared by auto-endTurn)
                state.lastThrowResult.shouldBeInstanceOf<ThrowResult.BounceBack>()

                // AND isBounced should be true
                state.isBounced shouldBe true

                // AND current player should still be player1 (turn not auto-ended)
                state.currentPlayerId shouldBe player1Id
            }
        }
    }

    val undoSessionId = Uuid.parse("00000000-0000-0000-0000-000000000097")
    val undoPlayer1Id = Uuid.parse("00000000-0000-0000-0000-000000000021")
    val undoPlayer2Id = Uuid.parse("00000000-0000-0000-0000-000000000022")

    // Builds a loaded ScreenModel for [config], or for a stored [session] when given, plus its repository
    suspend fun TestScope.configScreenModel(
        config: GameConfig,
        session: GameSession = GameSession(id = undoSessionId, config = config, startedAt = 0L),
        appSettingsRepository: FakeAppSettingsRepository = FakeAppSettingsRepository(),
    ): Pair<ActiveGameScreenModel, FakeGameRepository> {
        val playerRepository = FakePlayerRepository()
        playerRepository.insertPlayer(Player(id = undoPlayer1Id, name = "Player 1", createdAt = 0L))
        playerRepository.insertPlayer(Player(id = undoPlayer2Id, name = "Player 2", createdAt = 0L))
        val gameRepository = FakeGameRepository()
        gameRepository.insertSession(session)
        val screenModel = ActiveGameScreenModel(
            gameRepository = gameRepository,
            playerRepository = playerRepository,
            appSettingsRepository = appSettingsRepository,
            sessionId = session.id,
            // Not Dispatchers.Default: it could resume on Dispatchers.Main after this spec has reset it
            computeDispatcher = testDispatcher,
        )
        advanceUntilIdle()
        return screenModel to gameRepository
    }

    // Builds a loaded ScreenModel for a two-player game in [mode] (301, no double-out) plus its repository
    suspend fun TestScope.undoScreenModel(
        mode: GameMode,
        legsToWin: Int = 1,
        doubleIn: Boolean = false,
    ): Pair<ActiveGameScreenModel, FakeGameRepository> = configScreenModel(
        GameConfig(
            gameType = if (mode == GameMode.CRICKET) GameType.CRICKET_REGULAR else GameType.CLASSIC_301,
            gameMode = mode,
            doubleIn = doubleIn,
            doubleOut = false,
            playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
            legsToWin = legsToWin,
        ),
    )

    suspend fun FakeGameRepository.saved(): GameSession = getGameSessionById(undoSessionId).first()!!

    // Classic 301: P1 T20 x3 (121 left), P2 a miss, P1 T20 T20 (1 left), P2 a miss; P1 to throw
    fun ActiveGameScreenModel.playClassicToOneLeft() {
        repeat(3) { onScoreSelect(20, Multiplier.TRIPLE) }
        endTurn()
        onMiss()
        endTurn()
        onScoreSelect(20, Multiplier.TRIPLE)
        onScoreSelect(20, Multiplier.TRIPLE)
        endTurn()
        onMiss()
        endTurn()
    }

    "Parcheesi Last line and turn total" - {
        "Should read Last: BOUNCE after a bounce and +N after a normal turn" {
            runTest {
                // GIVEN a Parcheesi 301 game with P1 on 300 after five T20 turns
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CLASSIC_301,
                        gameMode = GameMode.PARCHEESI,
                        doubleOut = false,
                        playerIds = listOf(roulettePlayer1Id, roulettePlayer2Id),
                    ),
                )
                repeat(5) {
                    screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                    screenModel.endTurn()
                    screenModel.onMiss()
                    screenModel.endTurn()
                }
                advanceUntilIdle()
                screenModel.state.value.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: +60"

                // WHEN P1 bounces with S20 and ends the turn
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN P1's card reads BOUNCE, and P2's miss still reads +0: BOUNCE doesn't move to P2, now throwing
                val state = screenModel.state.value
                state.currentPlayerId shouldBe roulettePlayer2Id
                state.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: BOUNCE"
                state.getLastTurn(roulettePlayer2Id).label(isCountUp = true) shouldBe "Last: +0"
            }
        }

        "Should read Last: BOUNCE as soon as the bounce ends the turn, before End Turn (#38)" - {
            // GIVEN a Parcheesi 301 game with P1 on 300 after five T20 turns, P2 on 0 with misses
            suspend fun TestScope.bounceGame(): ActiveGameScreenModel {
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CLASSIC_301,
                        gameMode = GameMode.PARCHEESI,
                        doubleOut = false,
                        playerIds = listOf(roulettePlayer1Id, roulettePlayer2Id),
                    ),
                )
                repeat(5) {
                    screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                    screenModel.endTurn()
                    screenModel.onMiss()
                    screenModel.endTurn()
                }
                advanceUntilIdle()
                return screenModel
            }

            "Should show BOUNCE on the bouncing player's card while End Turn is pending" {
                runTest {
                    val screenModel = bounceGame()

                    // WHEN P1 bounces with S20 and hasn't ended the turn yet
                    screenModel.onScoreSelect(20, Multiplier.SINGLE)

                    // THEN P1's card already reads BOUNCE, and P2's card is unchanged
                    val state = screenModel.state.value
                    state.isBounced shouldBe true
                    state.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: BOUNCE"
                    state.getLastTurn(roulettePlayer2Id).label(isCountUp = true) shouldBe "Last: +0"
                }
            }

            "Should keep the previous turn while the turn is still open without a bounce" {
                runTest {
                    val screenModel = bounceGame()

                    // WHEN P1 throws a miss that doesn't end the turn
                    screenModel.onMiss()

                    // THEN P1's card still shows the previous turn
                    screenModel.state.value.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: +60"
                }
            }

            "Should go back to the previous turn when the bouncing dart is undone" {
                runTest {
                    val screenModel = bounceGame()
                    screenModel.onScoreSelect(20, Multiplier.SINGLE)

                    // WHEN the bouncing dart is undone
                    screenModel.undo()

                    // THEN P1's card shows the previous turn again
                    screenModel.state.value.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: +60"
                }
            }

            "Should show BOUNCE again when Undo reopens the ended bounce turn" {
                runTest {
                    val screenModel = bounceGame()
                    screenModel.onScoreSelect(20, Multiplier.SINGLE)
                    screenModel.endTurn()
                    advanceUntilIdle()

                    // WHEN Undo reopens P1's bounce turn with its darts
                    screenModel.undo()
                    advanceUntilIdle()

                    // THEN the reopened turn shows BOUNCE, like the turn total slot
                    val state = screenModel.state.value
                    state.currentPlayerId shouldBe roulettePlayer1Id
                    state.isBounced shouldBe true
                    state.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: BOUNCE"
                }
            }
        }

        "Should show BOUNCE only on the thrower's card when a knockout and a bounce share the turn" {
            runTest {
                // GIVEN a Parcheesi 301 game: P1 on 240 (180, then 60), P2 on 250 (177, then 73)
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CLASSIC_301,
                        gameMode = GameMode.PARCHEESI,
                        doubleOut = false,
                        playerIds = listOf(roulettePlayer1Id, roulettePlayer2Id),
                    ),
                )
                repeat(3) { screenModel.onScoreSelect(20, Multiplier.TRIPLE) }
                screenModel.endTurn()
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(19, Multiplier.TRIPLE)
                screenModel.endTurn()
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.endTurn()
                screenModel.onScoreSelect(19, Multiplier.TRIPLE)
                screenModel.onScoreSelect(16, Multiplier.SINGLE)
                screenModel.endTurn()
                advanceUntilIdle()

                // WHEN P1 knocks P2 out with D5 (250) and then bounces with T20
                screenModel.onScoreSelect(5, Multiplier.DOUBLE)
                screenModel.dismissKnockoutDialog()
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)

                // THEN P1, still throwing, reads BOUNCE, and P2 keeps their own last real turn, not the phantom
                val state = screenModel.state.value
                state.isBounced shouldBe true
                state.currentPlayerId shouldBe roulettePlayer1Id
                state.getPlayerScore(roulettePlayer2Id) shouldBe 0
                state.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: BOUNCE"
                state.getLastTurn(roulettePlayer2Id).label(isCountUp = true) shouldBe "Last: +73"
            }
        }

        "Should count Classic darts before doubling in as 0 in the live turn total" {
            runTest {
                // GIVEN a Classic 301 double-in game
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CLASSIC_301,
                        gameMode = GameMode.CLASSIC,
                        doubleIn = true,
                        doubleOut = false,
                        playerIds = listOf(roulettePlayer1Id, roulettePlayer2Id),
                    ),
                )

                // WHEN P1 throws T20 without having doubled in
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)

                // THEN the live turn total is 0, matching the unchanged score
                screenModel.state.value.currentPlayerScore shouldBe 301
                screenModel.state.value.classicTurnPoints shouldBe 0

                // WHEN P1 doubles in with D20 and adds a T20
                screenModel.onScoreSelect(20, Multiplier.DOUBLE)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)

                // THEN only the darts from the double onwards count
                screenModel.state.value.classicTurnPoints shouldBe 100

                // WHEN the turn ends
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN the "Last:" line agrees, and the next player's turn starts at 0
                val state = screenModel.state.value
                state.getLastTurn(roulettePlayer1Id).label(isCountUp = false) shouldBe "Last: 100"
                state.classicTurnPoints shouldBe 0
                state.parcheesiTurnPoints shouldBe null
            }
        }

        "Should count darts before doubling in as 0 under double-in" {
            runTest {
                // GIVEN a Parcheesi 301 double-in game
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CLASSIC_301,
                        gameMode = GameMode.PARCHEESI,
                        doubleIn = true,
                        doubleOut = false,
                        playerIds = listOf(roulettePlayer1Id, roulettePlayer2Id),
                    ),
                )

                // WHEN P1 throws T20 and S5 without a double
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(5, Multiplier.SINGLE)

                // THEN the live turn total is 0, matching the unchanged score
                val midTurn = screenModel.state.value
                midTurn.currentPlayerScore shouldBe 0
                midTurn.parcheesiTurnPoints shouldBe 0
                // AND those darts aren't marked as NO DOUBLE (they never reached the target)
                midTurn.parcheesiNonCountingDarts shouldBe listOf(false, false)

                // WHEN the turn ends with a miss
                screenModel.onMiss()
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN its points, the Last line and the stored turn agree on 0
                val state = screenModel.state.value
                val turn = state.session!!.currentLeg.playerTurns.last()
                turn.totalScore shouldBe 65
                ParcheesiRules.turnPoints(turn, state.session!!.config) shouldBe 0
                state.getLastTurn(roulettePlayer1Id).label(isCountUp = true) shouldBe "Last: +0"
            }
        }

        "Should not add a dart that hit the target without the double under double-out" {
            runTest {
                // GIVEN a Parcheesi 301 double-out game with P1 on 281
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CLASSIC_301,
                        gameMode = GameMode.PARCHEESI,
                        doubleOut = true,
                        playerIds = listOf(roulettePlayer1Id, roulettePlayer2Id),
                    ),
                )
                repeat(4) {
                    screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                    screenModel.endTurn()
                    screenModel.onMiss()
                    screenModel.endTurn()
                }
                screenModel.onScoreSelect(20, Multiplier.DOUBLE)
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                screenModel.endTurn()
                screenModel.onMiss()
                screenModel.endTurn()
                advanceUntilIdle()
                screenModel.state.value.currentPlayerScore shouldBe 281

                // WHEN P1 throws S20 (301 without a double)
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN the dart shows but scores nothing: no win, no bounce, two darts left
                state.currentTurnThrows shouldBe listOf(Throw(20, Multiplier.SINGLE))
                state.currentPlayerScore shouldBe 281
                state.parcheesiTurnPoints shouldBe 0
                // AND the turn row marks it: the dart as not counted, NO DOUBLE as the turn's status
                state.parcheesiNonCountingDarts shouldBe listOf(true)
                state.parcheesiNonCountingDarts.last() shouldBe true
                state.isBounced shouldBe false
                state.isWinningDartThrown shouldBe false
                state.canThrow shouldBe true
                state.showGameCompleteDialog shouldBe false

                // WHEN P1 throws S1 instead (282)
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                val afterS1 = screenModel.state.value

                // THEN the S20 stays marked, the status goes back to the turn total of 1
                afterS1.parcheesiNonCountingDarts shouldBe listOf(true, false)
                afterS1.parcheesiNonCountingDarts.last() shouldBe false
                afterS1.parcheesiTurnPoints shouldBe 1

                // WHEN Undo removes the S1
                screenModel.undo()
                screenModel.state.value.parcheesiNonCountingDarts.last() shouldBe true

                // WHEN P1 then hits D10
                screenModel.onScoreSelect(10, Multiplier.DOUBLE)
                advanceUntilIdle()

                // THEN P1 wins
                screenModel.state.value.showGameCompleteDialog shouldBe true
            }
        }
    }

    "Checkout slot" - {
        "Should show no checkout once a Classic turn has busted" {
            runTest {
                // GIVEN Classic 301 (no double-out) with Player 1 on 50: T20 x3 (121), then T20 S11
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC)
                repeat(3) { screenModel.onScoreSelect(20, Multiplier.TRIPLE) }
                screenModel.endTurn()
                screenModel.onMiss()
                screenModel.endTurn()
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(11, Multiplier.SINGLE)
                screenModel.endTurn()
                screenModel.onMiss()
                screenModel.endTurn()
                advanceUntilIdle()
                val before = screenModel.state.first()
                before.currentPlayerScore shouldBe 50
                before.checkoutOptions.shouldNotBeNull()

                // WHEN Player 1 busts with T20 on the first dart
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN the score is back at 50 with darts left, but the turn is over: no route next to End Turn
                state.isBusted shouldBe true
                state.currentPlayerScore shouldBe 50
                state.checkoutOptions.shouldBeNull()
                // AND the slot is still reserved
                state.hasCheckoutSlot shouldBe true
            }
        }

        "Should show no checkout once a Parcheesi turn has bounced" {
            runTest {
                // GIVEN Parcheesi 301 (no double-out) with Player 1 on 300: five rounds of T20 against misses
                val (screenModel, _) = undoScreenModel(GameMode.PARCHEESI)
                repeat(5) {
                    screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                    screenModel.endTurn()
                    screenModel.onMiss()
                    screenModel.endTurn()
                }
                advanceUntilIdle()
                screenModel.state.first().currentPlayerScore shouldBe 300

                // WHEN Player 1 overshoots with S20 and bounces back to 282
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN 19 to go with darts left would be checkable, but the turn is over: no route
                state.isBounced shouldBe true
                state.currentPlayerScore shouldBe 282
                state.checkoutOptions.shouldBeNull()
                state.hasCheckoutSlot shouldBe true
            }
        }

        // Classic 301: P1 throws [first] (segment 0 is a miss), P2 three misses; P1 to throw with 3 darts
        suspend fun TestScope.classicAfter(doubleOut: Boolean, vararg first: Pair<Int, Multiplier>): ActiveGameState {
            val (screenModel, _) = configScreenModel(
                GameConfig(
                    gameType = GameType.CLASSIC_301,
                    gameMode = GameMode.CLASSIC,
                    doubleOut = doubleOut,
                    playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
                ),
            )
            first.forEach { (segment, multiplier) ->
                if (segment == 0) screenModel.onMiss() else screenModel.onScoreSelect(segment, multiplier)
            }
            screenModel.endTurn()
            repeat(3) { screenModel.onMiss() }
            screenModel.endTurn()
            advanceUntilIdle()
            return screenModel.state.first()
        }

        "Should show T20, T20, T20 on 180 without double-out" {
            runTest {
                // GIVEN Classic 301 without double-out and P1 on 180 (T20 T20 S1) with 3 darts
                val state =
                    classicAfter(false, 20 to Multiplier.TRIPLE, 20 to Multiplier.TRIPLE, 1 to Multiplier.SINGLE)

                // WHEN reading the route
                state.currentPlayerScore shouldBe 180
                val options = state.checkoutOptions.shouldNotBeNull()

                // THEN it is T20, T20, T20
                options.first().throws shouldBe List(3) { Throw(segment = 20, multiplier = Multiplier.TRIPLE) }
            }
        }

        "Should show no route on 181 without double-out" {
            runTest {
                // GIVEN Classic 301 without double-out and P1 on 181 (T20 T20 Miss) with 3 darts
                val state =
                    classicAfter(false, 20 to Multiplier.TRIPLE, 20 to Multiplier.TRIPLE, 0 to Multiplier.SINGLE)

                // WHEN reading the route
                // THEN there is none, as no 3 darts make 181
                state.currentPlayerScore shouldBe 181
                state.checkoutOptions.shouldBeNull()
            }
        }

        "Should show no route on 180 with double-out" {
            runTest {
                // GIVEN Classic 301 with double-out and P1 on 180 (T20 T20 S1) with 3 darts
                val state = classicAfter(true, 20 to Multiplier.TRIPLE, 20 to Multiplier.TRIPLE, 1 to Multiplier.SINGLE)

                // WHEN reading the route
                // THEN there is none, as 170 is the highest double-out finish
                state.currentPlayerScore shouldBe 180
                state.checkoutOptions.shouldBeNull()
            }
        }

        "Should show no route on 180 with only 2 darts left without double-out" {
            runTest {
                // GIVEN Classic 301 without double-out and P1 on 180 who misses the first dart
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                screenModel.endTurn()
                repeat(3) { screenModel.onMiss() }
                screenModel.endTurn()
                screenModel.onMiss()
                advanceUntilIdle()

                // WHEN reading the route
                val state = screenModel.state.first()

                // THEN there is none, as 2 darts make at most 120
                state.currentPlayerScore shouldBe 180
                state.throwsRemaining shouldBe 2
                state.checkoutOptions.shouldBeNull()
            }
        }

        "Should show S1 on 1 left without double-out" {
            runTest {
                // GIVEN Classic 301 without double-out and P1 on 1
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC)
                screenModel.playClassicToOneLeft()
                advanceUntilIdle()

                // WHEN reading the route
                val state = screenModel.state.first()

                // THEN it is S1
                state.currentPlayerScore shouldBe 1
                state.checkoutOptions.shouldNotBeNull().first().throws shouldBe
                    listOf(Throw(segment = 1, multiplier = Multiplier.SINGLE))
            }
        }

        // Parcheesi 301 (no double-out): P1 scores T20 T20 [last] (121 + last - 1), P2 T20 T20 S20 (140); P1 to throw
        suspend fun TestScope.parcheesiP1On(last: Int): ActiveGameState {
            val (screenModel, _) = undoScreenModel(GameMode.PARCHEESI)
            screenModel.onScoreSelect(20, Multiplier.TRIPLE)
            screenModel.onScoreSelect(20, Multiplier.TRIPLE)
            screenModel.onScoreSelect(last, Multiplier.SINGLE)
            screenModel.endTurn()
            screenModel.onScoreSelect(20, Multiplier.TRIPLE)
            screenModel.onScoreSelect(20, Multiplier.TRIPLE)
            screenModel.onScoreSelect(20, Multiplier.SINGLE)
            screenModel.endTurn()
            advanceUntilIdle()
            return screenModel.state.first()
        }

        "Should show the Parcheesi checkout instead of the knockout on 180 to go" {
            runTest {
                // GIVEN P1 on 121 (180 to go) and P2 on 140, a one-dart knockout
                val state = parcheesiP1On(1)
                state.currentPlayerScore shouldBe 121
                state.getPlayerScore(undoPlayer2Id) shouldBe 140
                state.knockoutRoutes.map { it.opponentId } shouldBe listOf(undoPlayer2Id)

                // WHEN reading the slot
                val hint = state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = true)

                // THEN it shows the checkout T20, T20, T20
                val checkout = hint.shouldBeInstanceOf<CheckoutSlotHint.Checkout>()
                checkout.options.first().throws shouldBe List(3) { Throw(segment = 20, multiplier = Multiplier.TRIPLE) }
            }
        }

        "Should show the Parcheesi knockout on 179 to go, which no 3 darts finish" {
            runTest {
                // GIVEN P1 on 122 (179 to go) and P2 on 140, a one-dart knockout
                val state = parcheesiP1On(2)
                state.currentPlayerScore shouldBe 122

                // WHEN reading the slot
                // THEN there is no checkout and the slot shows the knockout
                state.checkoutOptions.shouldBeNull()
                state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = true) shouldBe
                    CheckoutSlotHint.Knockout(state.knockoutRoutes)
            }
        }

        withData(
            nameFn = { (mode, expected) -> "Should ${if (expected) "" else "not "}reserve the slot in $mode" },
            GameMode.CLASSIC to true,
            GameMode.PARCHEESI to true,
            GameMode.CRICKET to false,
        ) { (mode, expected) ->
            runTest {
                // GIVEN a game in the mode
                val (screenModel, _) = undoScreenModel(mode)

                // WHEN reading the state
                val state = screenModel.state.first()

                // THEN only modes with a checkout reserve the slot
                state.hasCheckoutSlot shouldBe expected
            }
        }

        "Show Checkout Hints" - {
            withData(
                nameFn = { "Should hide the route only when off in $it" },
                GameMode.CLASSIC,
                GameMode.PARCHEESI,
                GameMode.CHECKOUT_PRACTICE,
            ) { mode ->
                runTest {
                    // GIVEN a game in a checkout mode on a checkable score
                    val screenModel = when (mode) {
                        // P1 T20 x3 (121 left), P2 a miss; P1 to throw
                        GameMode.CLASSIC -> undoScreenModel(GameMode.CLASSIC).first.apply {
                            repeat(3) { onScoreSelect(20, Multiplier.TRIPLE) }
                            endTurn()
                            onMiss()
                            endTurn()
                        }

                        // Four rounds of T20 against misses: P1 on 240 of 301, 61 to go
                        GameMode.PARCHEESI -> undoScreenModel(GameMode.PARCHEESI).first.apply {
                            repeat(4) {
                                onScoreSelect(20, Multiplier.TRIPLE)
                                endTurn()
                                onMiss()
                                endTurn()
                            }
                        }

                        // Practice target 40
                        GameMode.CHECKOUT_PRACTICE -> configScreenModel(
                            GameConfig(
                                gameType = GameType.CHECKOUT_EASY,
                                gameMode = GameMode.CHECKOUT_PRACTICE,
                                doubleOut = true,
                                playerIds = listOf(undoPlayer1Id),
                                checkoutPracticeTargets = listOf(40),
                            ),
                        ).first

                        GameMode.CRICKET, GameMode.ROULETTE -> error("not a checkout mode")
                    }
                    advanceUntilIdle()

                    // WHEN reading the state
                    val state = screenModel.state.first()

                    // THEN the route shows with hints on and is hidden with hints off
                    state.checkoutOptions.shouldNotBeNull()
                    state.visibleCheckoutOptions(showCheckoutHints = true) shouldBe state.checkoutOptions
                    state.visibleCheckoutOptions(showCheckoutHints = false).shouldBeNull()
                    // AND the slot stays reserved either way, so the input doesn't move
                    state.hasCheckoutSlot shouldBe true
                }
            }

            "Should hide the route of a turn with a dart thrown while keeping the dart" {
                runTest {
                    // GIVEN Classic with P1 on 121 and one dart (S20) thrown this turn
                    val (screenModel, _) = undoScreenModel(GameMode.CLASSIC)
                    repeat(3) { screenModel.onScoreSelect(20, Multiplier.TRIPLE) }
                    screenModel.endTurn()
                    screenModel.onMiss()
                    screenModel.endTurn()
                    screenModel.onScoreSelect(20, Multiplier.SINGLE)
                    advanceUntilIdle()

                    // WHEN reading the state
                    val state = screenModel.state.first()

                    // THEN the dart stays in the turn and the route for 101 follows the setting
                    state.currentTurnThrows.size shouldBe 1
                    state.currentPlayerScore shouldBe 101
                    state.visibleCheckoutOptions(showCheckoutHints = false).shouldBeNull()
                    state.visibleCheckoutOptions(showCheckoutHints = true).shouldNotBeNull()
                }
            }

            "Should show no route in Cricket whatever the setting" {
                runTest {
                    // GIVEN a Cricket game
                    val (screenModel, _) = undoScreenModel(GameMode.CRICKET)

                    // WHEN reading the state
                    val state = screenModel.state.first()

                    // THEN there is no route and no slot, hints on or off
                    state.visibleCheckoutOptions(showCheckoutHints = true).shouldBeNull()
                    state.visibleCheckoutOptions(showCheckoutHints = false).shouldBeNull()
                    state.hasCheckoutSlot shouldBe false
                }
            }
        }
    }

    "Knockout hint" - {
        // Parcheesi 301 (no double-out): P1 three misses, P2 S20 S1 (21); P1 to throw on 0 with P2 21 ahead
        suspend fun TestScope.parcheesiP2On21(): ActiveGameScreenModel {
            val (screenModel, _) = undoScreenModel(GameMode.PARCHEESI)
            repeat(3) { screenModel.onMiss() }
            screenModel.endTurn()
            screenModel.onScoreSelect(20, Multiplier.SINGLE)
            screenModel.onScoreSelect(1, Multiplier.SINGLE)
            screenModel.endTurn()
            advanceUntilIdle()
            return screenModel
        }

        "Should suggest knocking out the opponent ahead when no checkout exists" {
            runTest {
                // GIVEN P1 on 0 (281 to go, no checkout) and P2 21 ahead
                val screenModel = parcheesiP2On21()

                // WHEN reading the state
                val state = screenModel.state.first()

                // THEN the slot suggests T7 on P2 whenever knockout hints are on, whatever the checkout setting
                state.checkoutOptions.shouldBeNull()
                val routes = state.knockoutRoutes
                routes.map { it.opponentId } shouldBe listOf(undoPlayer2Id)
                routes.single().throws shouldBe listOf(Throw(segment = 7, multiplier = Multiplier.TRIPLE))
                state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = true) shouldBe
                    CheckoutSlotHint.Knockout(routes)
                state.checkoutSlotHint(showCheckoutHints = false, showKnockoutHints = true) shouldBe
                    CheckoutSlotHint.Knockout(routes)
                // AND nothing shows with knockout hints off
                state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = false).shouldBeNull()
                state.checkoutSlotHint(showCheckoutHints = false, showKnockoutHints = false).shouldBeNull()
            }
        }

        "Should suggest nothing under double-in until the player has doubled in" {
            runTest {
                // GIVEN Parcheesi 301 with double-in: P1 three misses, P2 D10 S1 (21); P1 to throw, not doubled in
                val (screenModel, _) = undoScreenModel(GameMode.PARCHEESI, doubleIn = true)
                repeat(3) { screenModel.onMiss() }
                screenModel.endTurn()
                screenModel.onScoreSelect(10, Multiplier.DOUBLE)
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                screenModel.endTurn()
                advanceUntilIdle()

                // WHEN reading the state before and after P1's D1
                val before = screenModel.state.first()
                screenModel.onScoreSelect(1, Multiplier.DOUBLE)
                advanceUntilIdle()
                val after = screenModel.state.first()

                // THEN no knockout is suggested before the double (a T7 would score nothing)
                before.getPlayerScore(undoPlayer2Id) shouldBe 21
                before.knockoutRoutes.shouldBeEmpty()
                before.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = true).shouldBeNull()
                // AND once doubled in (on 2, 19 to go with two darts) the route is back
                after.knockoutRoutes.single().throws shouldBe
                    listOf(Throw(segment = 19, multiplier = Multiplier.SINGLE))
            }
        }

        "Should recompute after every dart and drop a knocked-out opponent" {
            runTest {
                // GIVEN P1 on 0 and P2 21 ahead
                val screenModel = parcheesiP2On21()

                // WHEN P1 throws S1
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()

                // THEN the suggestion follows the new running score: 20 to go with two darts
                screenModel.state.first().knockoutRoutes.single().throws shouldBe
                    listOf(Throw(segment = 20, multiplier = Multiplier.SINGLE))

                // AND WHEN P1 lands on 21 with S20, knocking P2 back to 0
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN P2 is on 0 and no longer suggested
                state.getPlayerScore(undoPlayer2Id) shouldBe 0
                state.knockoutRoutes.shouldBeEmpty()
                state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = true).shouldBeNull()
            }
        }

        "Should disappear once the darts are thrown and when the last dart can't reach" {
            runTest {
                // GIVEN P1 on 0 and P2 21 ahead
                val screenModel = parcheesiP2On21()

                // WHEN P1 throws two S1 (19 to go, one dart left)
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()

                // THEN the last dart can still do it
                screenModel.state.first().knockoutRoutes.single().throws shouldBe
                    listOf(Throw(segment = 19, multiplier = Multiplier.SINGLE))

                // AND WHEN the third dart misses
                screenModel.onMiss()
                advanceUntilIdle()

                // THEN with no darts left there is no suggestion
                screenModel.state.first().knockoutRoutes.shouldBeEmpty()

                // AND WHEN the turn ends, P2 (21) to throw with P1 behind on 2
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN nobody is ahead of P2, so nothing is suggested
                screenModel.state.first().knockoutRoutes.shouldBeEmpty()
            }
        }

        "Should suggest nothing after a bounce" {
            runTest {
                // GIVEN P1 on 300 of 301 after five rounds of T20 against misses (P2 on 0)
                val (screenModel, _) = undoScreenModel(GameMode.PARCHEESI)
                repeat(5) {
                    screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                    screenModel.endTurn()
                    screenModel.onMiss()
                    screenModel.endTurn()
                }

                // WHEN P1 bounces with S20 (back to 282)
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                advanceUntilIdle()

                // THEN the turn is over: no knockout
                val state = screenModel.state.first()
                state.isBounced shouldBe true
                state.knockoutRoutes.shouldBeEmpty()
            }
        }

        "Should show the checkout first and the knockout only with checkout hints off" {
            runTest {
                // GIVEN P1 on 200 (101 to go, checkable) and P2 on 240 (40 ahead, a one-dart knockout)
                val (screenModel, _) = undoScreenModel(GameMode.PARCHEESI)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                screenModel.endTurn()
                repeat(3) { screenModel.onScoreSelect(20, Multiplier.TRIPLE) }
                screenModel.endTurn()
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.endTurn()
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.endTurn()
                advanceUntilIdle()

                // WHEN reading the state
                val state = screenModel.state.first()
                state.currentPlayerScore shouldBe 200
                state.getPlayerScore(undoPlayer2Id) shouldBe 240

                // THEN both a checkout and a knockout exist
                val checkout = state.checkoutOptions.shouldNotBeNull()
                state.knockoutRoutes.single().throws shouldBe
                    listOf(Throw(segment = 20, multiplier = Multiplier.DOUBLE))
                // AND the checkout wins while checkout hints are on, knockout setting or not
                state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = true) shouldBe
                    CheckoutSlotHint.Checkout(checkout)
                state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = false) shouldBe
                    CheckoutSlotHint.Checkout(checkout)
                // AND with checkout hints off the knockout shows, and with both off nothing does
                state.checkoutSlotHint(showCheckoutHints = false, showKnockoutHints = true) shouldBe
                    CheckoutSlotHint.Knockout(state.knockoutRoutes)
                state.checkoutSlotHint(showCheckoutHints = false, showKnockoutHints = false).shouldBeNull()
            }
        }

        withData(
            nameFn = { "Should never suggest a knockout in $it" },
            GameMode.CLASSIC,
            GameMode.CRICKET,
            GameMode.ROULETTE,
            GameMode.CHECKOUT_PRACTICE,
        ) { mode ->
            runTest {
                // GIVEN a game in another mode where P2 has scored more than P1
                val screenModel = when (mode) {
                    GameMode.CHECKOUT_PRACTICE -> configScreenModel(
                        GameConfig(
                            gameType = GameType.CHECKOUT_EASY,
                            gameMode = GameMode.CHECKOUT_PRACTICE,
                            doubleOut = true,
                            playerIds = listOf(undoPlayer1Id),
                            checkoutPracticeTargets = listOf(40),
                        ),
                    ).first

                    GameMode.ROULETTE -> rouletteScreenModel(targets = listOf(20, 19, 18))

                    GameMode.CLASSIC, GameMode.CRICKET -> undoScreenModel(mode).first.apply {
                        repeat(3) { onMiss() }
                        endTurn()
                        onScoreSelect(20, Multiplier.SINGLE)
                        onScoreSelect(1, Multiplier.SINGLE)
                        endTurn()
                    }

                    GameMode.PARCHEESI -> error("Parcheesi has knockouts")
                }
                advanceUntilIdle()

                // WHEN reading the state
                val state = screenModel.state.first()

                // THEN there are no knockouts, and the slot is what the checkout setting alone gives
                state.knockoutRoutes.shouldBeEmpty()
                state.checkoutSlotHint(showCheckoutHints = false, showKnockoutHints = true).shouldBeNull()
                state.checkoutSlotHint(showCheckoutHints = true, showKnockoutHints = true) shouldBe
                    state.visibleCheckoutOptions(showCheckoutHints = true)?.let { CheckoutSlotHint.Checkout(it) }
            }
        }
    }

    "Undo" - {
        "Should rewind only once when the dialog Undo is tapped twice" {
            runTest {
                // GIVEN Player 1 just won a Classic match
                val (screenModel, repository) = undoScreenModel(GameMode.CLASSIC)
                screenModel.playClassicToOneLeft()
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()

                // WHEN the dialog's Undo gets two taps before the dialog closes
                screenModel.undoWin()
                screenModel.undoWin()
                advanceUntilIdle()

                // THEN the winning turn is open with its winning dart
                val state = screenModel.state.value
                state.currentPlayerId shouldBe undoPlayer1Id
                state.currentTurnThrows.map { it.segment } shouldBe listOf(1)
                state.lastThrowResult.shouldBeInstanceOf<ThrowResult.Checkout>()
                // AND the saved game still holds the four turns before it
                repository.saved().currentLeg.playerTurns.size shouldBe 4
            }
        }

        "Should block more darts in a reopened winning turn and win again on End Turn" {
            runTest {
                // GIVEN Player 1 won leg 1 of a best-of-2-legs game and the Leg Won Undo was used
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC, legsToWin = 2)
                screenModel.playClassicToOneLeft()
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()
                screenModel.undoWin()

                // THEN no more darts can be thrown
                screenModel.state.value.canThrow shouldBe false

                // WHEN a dart is submitted anyway
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                // THEN it is not recorded
                screenModel.state.value.currentTurnThrows.size shouldBe 1

                // WHEN End Turn is pressed
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN the Leg Won dialog shows again, with the leg counted once Continue is pressed
                screenModel.state.value.showLegWonDialog shouldBe true
                screenModel.state.value.resultState.getLegsWon(undoPlayer1Id) shouldBe 1
            }
        }

        "Should reopen a successful Practice round live, without its checkout dart" {
            runTest {
                // GIVEN Practice on 40 then 32, round 1 checked out with S20 D10 (live play goes straight to 32)
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CHECKOUT_EASY,
                        gameMode = GameMode.CHECKOUT_PRACTICE,
                        doubleOut = true,
                        playerIds = listOf(undoPlayer1Id),
                        checkoutPracticeTargets = listOf(40, 32),
                    ),
                )
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                screenModel.onScoreSelect(10, Multiplier.DOUBLE)
                advanceUntilIdle()
                val live = screenModel.state.value
                live.currentCheckoutTarget shouldBe 32
                live.currentTurnThrows.shouldBeEmpty()
                live.checkoutPracticeState?.successCount shouldBe 1

                // WHEN one Undo goes back into round 1
                screenModel.undo()
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN round 1 (target 40) is live again with S20 and 20 remaining, the checkout dart gone
                state.checkoutRoundNumber shouldBe 1
                state.currentCheckoutTarget shouldBe 40
                state.currentTurnThrows shouldBe listOf(Throw(20, Multiplier.SINGLE))
                state.lastThrowResult shouldBe ThrowResult.Success(20)
                state.checkoutPracticeRemaining shouldBe 20
                state.canThrow shouldBe true
                state.isTurnEnded shouldBe false
                // AND the banner no longer counts that checkout
                state.checkoutPracticeState?.successCount shouldBe 0

                // WHEN the checkout dart is thrown again
                screenModel.onScoreSelect(10, Multiplier.DOUBLE)
                advanceUntilIdle()

                // THEN the round ends straight away, as live
                screenModel.state.value.currentCheckoutTarget shouldBe 32
                screenModel.state.value.checkoutPracticeState?.successCount shouldBe 1
            }
        }

        "Should reopen a failed Practice round with its Next Target step, as before" {
            runTest {
                // GIVEN Practice on 40 then 32, round 1 missed with three darts and ended
                val (screenModel, _) = configScreenModel(
                    GameConfig(
                        gameType = GameType.CHECKOUT_EASY,
                        gameMode = GameMode.CHECKOUT_PRACTICE,
                        doubleOut = true,
                        playerIds = listOf(undoPlayer1Id),
                        checkoutPracticeTargets = listOf(40, 32),
                    ),
                )
                repeat(3) { screenModel.onScoreSelect(1, Multiplier.SINGLE) }
                screenModel.endTurn()
                advanceUntilIdle()

                // WHEN Undo goes back into round 1
                screenModel.undo()
                val state = screenModel.state.value

                // THEN its three darts are back on 37 remaining and the round still ends with Next Target
                state.currentCheckoutTarget shouldBe 40
                state.currentTurnThrows.size shouldBe 3
                state.checkoutPracticeRemaining shouldBe 37
                state.canThrow shouldBe false
            }
        }

        "Should close the results dialog from its Undo" - {
            withData(
                nameFn = { it.first },
                "Roulette Complete" to GameConfig(
                    gameType = GameType.ROULETTE_SCORE,
                    gameMode = GameMode.ROULETTE,
                    doubleOut = false,
                    playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
                    rouletteTargetSegments = listOf(7),
                    rouletteTargetScore = 1,
                ),
                "Practice Complete" to GameConfig(
                    gameType = GameType.CHECKOUT_EASY,
                    gameMode = GameMode.CHECKOUT_PRACTICE,
                    doubleOut = true,
                    playerIds = listOf(undoPlayer1Id),
                    checkoutPracticeTargets = listOf(2),
                ),
            ) { (_, config) ->
                runTest {
                    // GIVEN a game finished in one round
                    val (screenModel, repository) = configScreenModel(config)
                    if (config.isRoulette) {
                        screenModel.onScoreSelect(7, Multiplier.SINGLE)
                        screenModel.endTurn()
                        screenModel.onMiss()
                        screenModel.endTurn()
                    } else {
                        screenModel.onScoreSelect(1, Multiplier.DOUBLE)
                    }
                    advanceUntilIdle()
                    screenModel.state.value.showGameCompleteDialog shouldBe true
                    screenModel.state.value.canUndoWin shouldBe true

                    // WHEN the dialog's Undo is pressed
                    screenModel.undoWin()
                    advanceUntilIdle()

                    // THEN the dialog closes and the game is in progress again
                    screenModel.state.value.showGameCompleteDialog shouldBe false
                    screenModel.state.value.session?.status shouldNotBe GameStatus.COMPLETED
                    repository.saved().status shouldBe GameStatus.IN_PROGRESS
                    val state = screenModel.state.value
                    if (config.isCheckoutPractice) {
                        // AND the final round is live again without its (only) checkout dart, on its target
                        state.currentTurnThrows.shouldBeEmpty()
                        state.currentCheckoutTarget shouldBe 2
                        state.canThrow shouldBe true
                        state.lastThrowResult.shouldBeNull()
                    } else {
                        state.currentTurnThrows.isNotEmpty() shouldBe true
                    }
                }
            }
        }

        "Should revert a Cricket leg win in a best-of-2-legs game" {
            runTest {
                // GIVEN Player 1 closing every number and winning leg 1 of a Cricket game
                val (screenModel, repository) = undoScreenModel(GameMode.CRICKET, legsToWin = 2)
                listOf(20, 19, 18).forEach { screenModel.onScoreSelect(it, Multiplier.TRIPLE) }
                screenModel.endTurn()
                screenModel.onMiss()
                screenModel.endTurn()
                listOf(17, 16, 15).forEach { screenModel.onScoreSelect(it, Multiplier.TRIPLE) }
                screenModel.endTurn()
                screenModel.onMiss()
                screenModel.endTurn()
                repeat(3) { screenModel.onScoreSelect(25, Multiplier.SINGLE) }
                advanceUntilIdle()
                screenModel.state.value.showLegWonDialog shouldBe true

                // WHEN the dialog's Undo is pressed
                screenModel.undoWin()
                advanceUntilIdle()

                // THEN leg 1 is unwon, with the bull darts in place and the marks as before End Turn
                val state = screenModel.state.value
                state.showLegWonDialog shouldBe false
                state.getLegsWon(undoPlayer1Id) shouldBe 0
                state.session?.legs?.size shouldBe 1
                state.lastThrowResult.shouldBeInstanceOf<ThrowResult.CricketWin>()
                state.cricketState?.getPlayerState(undoPlayer1Id)?.getMarks(25) shouldBe 3
                repository.saved().legs.single().winnerId shouldBe null
                repository.saved().currentLeg.cricketState?.getPlayerState(undoPlayer1Id)?.getMarks(25) shouldBe 0

                // WHEN Undo removes the last bull
                screenModel.undo()

                // THEN that number is open again
                screenModel.state.value.cricketState?.getPlayerState(undoPlayer1Id)?.getMarks(25) shouldBe 2
            }
        }

        "Should not save when undoing a dart" {
            runTest {
                // GIVEN a Classic game with a dart thrown
                val (screenModel, repository) = undoScreenModel(GameMode.CLASSIC)
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                advanceUntilIdle()

                // WHEN the dart is undone
                screenModel.undo()
                advanceUntilIdle()

                // THEN nothing is written: the saved game didn't change
                repository.updateCount shouldBe 0
            }
        }

        "Should save ABANDONED without the knockout of the turn in progress" {
            runTest {
                // GIVEN Player 1 on 20 and Player 2 knocking them out mid-turn
                val (screenModel, repository) = undoScreenModel(GameMode.PARCHEESI)
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                screenModel.endTurn()
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                advanceUntilIdle()

                // WHEN the game is abandoned
                screenModel.abandonGame()
                advanceUntilIdle()

                // THEN it is saved ABANDONED, with Player 1 on 20 and no phantom turn
                val saved = repository.saved()
                saved.status shouldBe GameStatus.ABANDONED
                saved.currentLeg.turns.none { it.isPhantom } shouldBe true
                saved.currentLeg.turns.single().scoreAfterTurn shouldBe 20
            }
        }

        "Should disable Undo when the stored leg doesn't replay" {
            runTest {
                // GIVEN a stored game whose first turn records a score the engine wouldn't produce
                val config = GameConfig(
                    gameType = GameType.CLASSIC_301,
                    doubleOut = false,
                    playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
                )
                val (played, _) = configScreenModel(config)
                played.onScoreSelect(20, Multiplier.SINGLE)
                played.endTurn()
                played.onScoreSelect(1, Multiplier.SINGLE)
                played.endTurn()
                advanceUntilIdle()
                val stored = played.state.value.session!!
                val corrupted = stored.copy(
                    legs = listOf(
                        stored.currentLeg.copy(
                            turns = stored.currentLeg.turns.mapIndexed { index, turn ->
                                if (index == 0) turn.copy(scoreAfterTurn = 100) else turn
                            },
                        ),
                    ),
                )
                val (screenModel, repository) = configScreenModel(config, session = corrupted)

                // THEN Undo is disabled
                screenModel.state.value.canUndo shouldBe false

                // WHEN it is pressed anyway
                screenModel.undo()
                advanceUntilIdle()

                // THEN nothing changes
                screenModel.state.value.session shouldBe corrupted
                repository.saved() shouldBe corrupted
            }
        }

        "Should be enabled only with darts thrown or an earlier turn in the leg" {
            runTest {
                // GIVEN a new Classic best-of-2-legs game
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC, legsToWin = 2)

                // THEN Undo is disabled on the first turn with no darts
                screenModel.state.value.canUndo shouldBe false

                // WHEN a dart is thrown
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                // THEN it is enabled
                screenModel.state.value.canUndo shouldBe true

                // WHEN the turn is ended
                screenModel.endTurn()
                advanceUntilIdle()
                // THEN it is still enabled, to go back to Player 1
                screenModel.state.value.canUndo shouldBe true

                // WHEN Player 1 wins the leg and the dialog is confirmed
                screenModel.undo()
                screenModel.undo()
                advanceUntilIdle()
                screenModel.state.value.canUndo shouldBe false
                screenModel.playClassicToOneLeft()
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()
                screenModel.state.value.showLegWonDialog shouldBe true
                screenModel.continueToNextLeg()
                screenModel.closeLegWonDialog()

                // THEN Undo is disabled on the new leg's first turn
                screenModel.state.value.canUndo shouldBe false
            }
        }

        "Should reopen the previous player's turn and save the state at its start" {
            runTest {
                // GIVEN Player 1 ended a turn of T20 S5, then Player 2 ended a turn of S1
                val (screenModel, repository) = undoScreenModel(GameMode.CLASSIC)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.onScoreSelect(5, Multiplier.SINGLE)
                screenModel.endTurn()
                advanceUntilIdle()
                val afterPlayer1 = repository.saved()
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                screenModel.endTurn()
                advanceUntilIdle()

                // WHEN Undo is pressed twice with no darts thrown
                screenModel.undo()
                advanceUntilIdle()
                // THEN Player 2's turn is open with their dart, saved as it was before it
                screenModel.state.value.currentPlayerId shouldBe undoPlayer2Id
                screenModel.state.value.currentTurnThrows.size shouldBe 1
                repository.saved() shouldBe afterPlayer1

                screenModel.undo()
                screenModel.undo()
                advanceUntilIdle()

                // THEN Player 1's turn is open with both darts and the score from before
                val state = screenModel.state.value
                state.currentPlayerId shouldBe undoPlayer1Id
                state.currentTurnThrows.map { it.segment } shouldBe listOf(20, 5)
                state.currentPlayerScore shouldBe 236
                state.getPlayerScore(undoPlayer1Id) shouldBe 301
                // AND the saved game has no turns, so a reopen starts at Player 1 with no darts
                repository.saved().currentLeg.turns shouldBe emptyList()
            }
        }

        "Should save the Parcheesi turn start without the knockout it caused" {
            runTest {
                // GIVEN Player 1 on 20 and Player 2 knocking them out with S20, then ending the turn
                val (screenModel, repository) = undoScreenModel(GameMode.PARCHEESI)
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                screenModel.endTurn()
                advanceUntilIdle()
                screenModel.onScoreSelect(20, Multiplier.SINGLE)
                screenModel.dismissKnockoutDialog()
                screenModel.endTurn()
                advanceUntilIdle()
                repository.saved().currentLeg.turns.count { it.isPhantom } shouldBe 1

                // WHEN Undo reopens Player 2's turn
                screenModel.undo()
                advanceUntilIdle()

                // THEN the knockout still shows while the dart is there, without the dialog
                screenModel.state.value.getPlayerScore(undoPlayer1Id) shouldBe 0
                screenModel.state.value.showKnockoutDialog shouldBe false
                // AND the saved game is back to Player 1 on 20 with no phantom
                val saved = repository.saved()
                saved.currentLeg.turns.none { it.isPhantom } shouldBe true
                saved.currentLeg.turns.single().scoreAfterTurn shouldBe 20

                // WHEN the knocking dart is undone too
                screenModel.undo()
                advanceUntilIdle()

                // THEN Player 1 is back on 20
                screenModel.state.value.getPlayerScore(undoPlayer1Id) shouldBe 20
            }
        }

        "Should end in progress in the repository when a win is undone straight away" {
            runTest {
                // GIVEN Player 1 one dart from winning, with the next save held in flight
                val (screenModel, repository) = undoScreenModel(GameMode.CLASSIC)
                screenModel.playClassicToOneLeft()
                advanceUntilIdle()
                val gate = CompletableDeferred<Unit>()
                repository.updateGate = gate

                // WHEN the winning dart lands (auto End Turn saves COMPLETED)
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()
                screenModel.state.value.showGameCompleteDialog shouldBe true
                // AND the dialog's Undo is pressed before that save finishes
                screenModel.undoWin()
                gate.complete(Unit)
                advanceUntilIdle()

                // THEN the repository holds the game in progress, without the winning turn
                val saved = repository.saved()
                saved.status shouldBe GameStatus.IN_PROGRESS
                saved.finishedAt shouldBe null
                saved.winnerId shouldBe null
                saved.currentLeg.winnerId shouldBe null
                saved.currentLeg.playerTurns.size shouldBe 4
                // AND the winning turn is open with its last dart, taking no more darts
                val state = screenModel.state.value
                state.showGameCompleteDialog shouldBe false
                state.session?.status shouldNotBe GameStatus.COMPLETED
                state.currentTurnThrows.last().segment shouldBe 1
                state.canThrow shouldBe false
                state.canUndo shouldBe true

                // WHEN End Turn is pressed again
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN the match is won again
                screenModel.state.value.showGameCompleteDialog shouldBe true
                repository.saved().status shouldBe GameStatus.COMPLETED
            }
        }

        "Should revert a won leg and its leg count from the Leg Won dialog" {
            runTest {
                // GIVEN Player 1 just won leg 1 of a best-of-2-legs game
                val (screenModel, repository) = undoScreenModel(GameMode.CLASSIC, legsToWin = 2)
                screenModel.playClassicToOneLeft()
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()
                screenModel.state.value.showLegWonDialog shouldBe true
                repository.saved().legs.first().winnerId shouldBe undoPlayer1Id

                // WHEN the dialog's Undo is pressed
                screenModel.undoWin()
                advanceUntilIdle()

                // THEN the dialog closes, the leg is unwon and the winning dart is in place
                val state = screenModel.state.value
                state.showLegWonDialog shouldBe false
                state.getLegsWon(undoPlayer1Id) shouldBe 0
                state.session?.legs?.size shouldBe 1
                state.currentTurnThrows.last().segment shouldBe 1
                state.lastThrowResult.shouldBeInstanceOf<ThrowResult.Checkout>()
                repository.saved().legs.size shouldBe 1
                repository.saved().legs.single().winnerId shouldBe null

                // WHEN Undo is pressed once more
                screenModel.undo()

                // THEN the winning dart is removed and darts can be thrown again
                screenModel.state.value.currentTurnThrows shouldBe emptyList()
                screenModel.state.value.canThrow shouldBe true
            }
        }
    }

    data class WinCase(
        val name: String,
        val config: GameConfig,
        // Plays up to the final darts of the last turn
        val setup: ActiveGameScreenModel.() -> Unit,
        val lastDarts: List<Pair<Int, Multiplier>>,
        // True when End Turn (Next Target) ends the game after the darts, false for a win that ends the turn itself
        val endsByButton: Boolean = false,
        val isLegWon: Boolean = false,
        val winnerId: Uuid = undoPlayer1Id,
        // Knockout phantoms the winning turn's earlier darts added, on screen behind the dialog
        val phantomsInWinningTurn: Int = 0,
    )

    fun twoPlayerConfig(mode: GameMode, legsToWin: Int = 1) = GameConfig(
        gameType = if (mode == GameMode.CRICKET) GameType.CRICKET_REGULAR else GameType.CLASSIC_301,
        gameMode = mode,
        doubleIn = false,
        doubleOut = false,
        playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
        legsToWin = legsToWin,
    )

    // Parcheesi 301: P1 S1, P2 T20 x3 (180), P1 T20 x3 (181); Player 2 to throw
    val playParcheesiToKnockAndWin: ActiveGameScreenModel.() -> Unit = {
        onScoreSelect(1, Multiplier.SINGLE)
        endTurn()
        repeat(3) { onScoreSelect(20, Multiplier.TRIPLE) }
        endTurn()
        repeat(3) { onScoreSelect(20, Multiplier.TRIPLE) }
        endTurn()
    }

    // Cricket: Player 1 closes 20 to 15 over two turns; the bull is left
    val playCricketToBull: ActiveGameScreenModel.() -> Unit = {
        listOf(20, 19, 18).forEach { onScoreSelect(it, Multiplier.TRIPLE) }
        endTurn()
        onMiss()
        endTurn()
        listOf(17, 16, 15).forEach { onScoreSelect(it, Multiplier.TRIPLE) }
        endTurn()
        onMiss()
        endTurn()
    }

    // Roulette on target 7: Player 1 hits a single and ends the turn; Player 2's turn is the last
    val playRouletteFirstPlayer: ActiveGameScreenModel.() -> Unit = {
        onScoreSelect(7, Multiplier.SINGLE)
        endTurn()
    }

    fun practiceConfig() = GameConfig(
        gameType = GameType.CHECKOUT_EASY,
        gameMode = GameMode.CHECKOUT_PRACTICE,
        doubleOut = true,
        playerIds = listOf(undoPlayer1Id),
        checkoutPracticeTargets = listOf(40, 2),
    )

    // Checkout Practice: round 1 (40) missed, round 2 (2) is the last
    val playPracticeFirstRound: ActiveGameScreenModel.() -> Unit = {
        repeat(3) { onMiss() }
        endTurn()
    }

    val winCases = listOf(
        WinCase(
            name = "Classic Leg Won",
            config = twoPlayerConfig(GameMode.CLASSIC, legsToWin = 2),
            setup = { playClassicToOneLeft() },
            lastDarts = listOf(1 to Multiplier.SINGLE),
            isLegWon = true,
        ),
        WinCase(
            name = "Classic Game Over",
            config = twoPlayerConfig(GameMode.CLASSIC),
            setup = { playClassicToOneLeft() },
            lastDarts = listOf(1 to Multiplier.SINGLE),
        ),
        WinCase(
            name = "Parcheesi Leg Won",
            config = twoPlayerConfig(GameMode.PARCHEESI, legsToWin = 2),
            setup = { playClassicToOneLeft() },
            lastDarts = listOf(1 to Multiplier.SINGLE),
            isLegWon = true,
        ),
        WinCase(
            // S1 lands on Player 1's 181 and knocks them out, then T20 T20 reaches 301
            name = "Parcheesi Leg Won after a knockout in the winning turn",
            config = twoPlayerConfig(GameMode.PARCHEESI, legsToWin = 2),
            setup = playParcheesiToKnockAndWin,
            lastDarts = listOf(1 to Multiplier.SINGLE, 20 to Multiplier.TRIPLE, 20 to Multiplier.TRIPLE),
            isLegWon = true,
            winnerId = undoPlayer2Id,
            phantomsInWinningTurn = 1,
        ),
        WinCase(
            name = "Parcheesi Game Over",
            config = twoPlayerConfig(GameMode.PARCHEESI),
            setup = { playClassicToOneLeft() },
            lastDarts = listOf(1 to Multiplier.SINGLE),
        ),
        WinCase(
            name = "Cricket Leg Won",
            config = twoPlayerConfig(GameMode.CRICKET, legsToWin = 2),
            setup = playCricketToBull,
            lastDarts = List(3) { 25 to Multiplier.SINGLE },
            isLegWon = true,
        ),
        WinCase(
            name = "Cricket Game Over",
            config = twoPlayerConfig(GameMode.CRICKET),
            setup = playCricketToBull,
            lastDarts = List(3) { 25 to Multiplier.SINGLE },
        ),
        WinCase(
            name = "Roulette Rounds Complete",
            config = GameConfig(
                gameType = GameType.ROULETTE_ROUNDS,
                gameMode = GameMode.ROULETTE,
                doubleOut = false,
                playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
                rouletteTargetSegments = listOf(7),
                rouletteRounds = 1,
            ),
            setup = playRouletteFirstPlayer,
            lastDarts = listOf(7 to Multiplier.DOUBLE, 0 to Multiplier.SINGLE, 0 to Multiplier.SINGLE),
            endsByButton = true,
            winnerId = undoPlayer2Id,
        ),
        WinCase(
            name = "Roulette Score Complete",
            config = GameConfig(
                gameType = GameType.ROULETTE_SCORE,
                gameMode = GameMode.ROULETTE,
                doubleOut = false,
                playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
                rouletteTargetSegments = listOf(7),
                rouletteTargetScore = 1,
            ),
            setup = playRouletteFirstPlayer,
            lastDarts = List(3) { 0 to Multiplier.SINGLE },
            endsByButton = true,
        ),
        WinCase(
            name = "Practice Complete after a checkout",
            config = practiceConfig(),
            setup = playPracticeFirstRound,
            lastDarts = listOf(1 to Multiplier.DOUBLE),
        ),
        WinCase(
            name = "Practice Complete after a miss",
            config = practiceConfig(),
            setup = playPracticeFirstRound,
            lastDarts = List(3) { 0 to Multiplier.SINGLE },
            endsByButton = true,
        ),
    )

    // What the screen draws from an engine
    fun GameEngine.view() = listOf(
        toGameSession(),
        getCurrentTurnThrows(),
        getCurrentPlayerId(),
        getCurrentPlayerScore(),
    )

    // Throws the case's final darts (and presses End Turn when it needs one). Returns the engine expected behind
    // the dialog, the one before the final End Turn, and the result of its last dart.
    fun ActiveGameScreenModel.finish(case: WinCase): Pair<GameEngine, ThrowResult?> {
        val start: Pair<GameEngine, ThrowResult?> = state.value.engine!! to null
        val expected = case.lastDarts.fold(start) { (engine, _), (segment, multiplier) ->
            engine.addThrow(segment, multiplier)
        }
        case.lastDarts.forEach { (segment, multiplier) ->
            if (segment == 0) onMiss() else onScoreSelect(segment, multiplier)
        }
        if (case.endsByButton) endTurn()
        return expected
    }

    "Win dialog backdrop" - {
        "Should show the game as it ended behind the dialog and save the win" - {
            withData(nameFn = { it.name }, winCases) { case ->
                runTest {
                    // GIVEN a game one turn from its end
                    val (screenModel, repository) = configScreenModel(case.config)
                    case.setup(screenModel)
                    advanceUntilIdle()

                    // WHEN the last turn ends it
                    val (expectedEngine, expectedResult) = screenModel.finish(case)
                    advanceUntilIdle()

                    // THEN the dialog shows over the engine from before the final End Turn
                    val state = screenModel.state.value
                    state.showLegWonDialog shouldBe case.isLegWon
                    state.showGameCompleteDialog shouldBe !case.isLegWon
                    state.engine!!.view() shouldBe expectedEngine.view()
                    state.session shouldBe expectedEngine.toGameSession()
                    // AND the last turn's darts and the last dart's result (OUT!, turn total) stay
                    state.currentTurnThrows.size shouldBe case.lastDarts.size
                    state.lastThrowResult shouldBe expectedResult
                    state.canThrow shouldBe false
                    // AND the leg isn't counted on screen yet, and a knockout from the winning turn still shows
                    state.getLegsWon(case.winnerId) shouldBe 0
                    state.session!!.currentLeg.turns.count { it.isPhantom } shouldBe case.phantomsInWinningTurn
                    state.session?.status shouldNotBe GameStatus.COMPLETED
                    // AND the repository already holds the session after the win
                    val pending = state.pendingWinEngine!!
                    repository.saved() shouldBe pending.toGameSession()
                    if (case.isLegWon) {
                        repository.saved().legs.size shouldBe 2
                        state.resultState.getLegsWon(case.winnerId) shouldBe 1
                    } else {
                        repository.saved().status shouldBe GameStatus.COMPLETED
                        state.resultState.session?.status shouldBe GameStatus.COMPLETED
                    }
                }
            }
        }

        "Should keep the last round and its target behind Roulette and Practice Complete" - {
            withData(nameFn = {
                it.name
            }, winCases.filter { it.config.isRoulette || it.config.isCheckoutPractice }) { case ->
                runTest {
                    // GIVEN a Roulette or Checkout Practice game played to its last round
                    val (screenModel, _) = configScreenModel(case.config)
                    case.setup(screenModel)

                    // WHEN the last round ends the game
                    screenModel.finish(case)
                    advanceUntilIdle()

                    // THEN the header still shows the last round and its target
                    val state = screenModel.state.value
                    if (state.isRoulette) {
                        state.rouletteRoundNumber shouldBe 1
                        state.currentRouletteTarget shouldBe 7
                        // AND the results dialog has the winner and the final scores, last turn included
                        val winnerScore = if (case.config.gameType == GameType.ROULETTE_ROUNDS) 2 else 1
                        state.resultState.session?.winnerId shouldBe case.winnerId
                        state.resultState.getPlayerScore(case.winnerId) shouldBe winnerScore
                    } else {
                        state.checkoutRoundNumber shouldBe 2
                        state.checkoutTotalRounds shouldBe 2
                        state.currentCheckoutTarget shouldBe 2
                        // AND the results dialog lists both rounds
                        state.resultState.checkoutPracticeState?.roundResults?.size shouldBe 2
                    }
                }
            }
        }

        "Should start the next leg on Continue" - {
            withData(nameFn = { it.name }, winCases.filter { it.isLegWon }) { case ->
                runTest {
                    // GIVEN the Leg Won dialog
                    val (screenModel, _) = configScreenModel(case.config)
                    case.setup(screenModel)
                    screenModel.finish(case)
                    advanceUntilIdle()
                    val behindDialog = screenModel.state.value
                    val next = behindDialog.pendingWinEngine!!

                    // WHEN Continue is pressed (twice, as a double tap)
                    screenModel.continueToNextLeg()
                    screenModel.continueToNextLeg()

                    // THEN the next leg is swapped in under the still-open dialog, which no longer offers Undo
                    val swapped = screenModel.state.value
                    swapped.showLegWonDialog shouldBe true
                    swapped.isLegWonDialogClosing shouldBe true
                    swapped.lastTurnResult shouldBe behindDialog.lastTurnResult
                    swapped.pendingWinEngine shouldBe null
                    swapped.engine shouldBe next
                    swapped.session shouldBe next.toGameSession()
                    swapped.lastThrowResult shouldBe null
                    swapped.canUndoWin shouldBe false

                    // WHEN the UI closes the dialog after drawing the next leg
                    screenModel.closeLegWonDialog()

                    // THEN the next leg is on screen, with the leg counted and nothing to undo
                    val state = screenModel.state.value
                    state.showLegWonDialog shouldBe false
                    state.lastTurnResult shouldBe null
                    state.isLegWonDialogClosing shouldBe false
                    state.pendingWinEngine shouldBe null
                    state.engine shouldBe next
                    state.session shouldBe next.toGameSession()
                    state.getLegsWon(case.winnerId) shouldBe 1
                    state.currentTurnThrows shouldBe emptyList()
                    state.lastThrowResult shouldBe null
                    state.canUndo shouldBe false
                    state.canThrow shouldBe true
                }
            }
        }

        "Should leave the screen as it was behind the dialog on Undo and save the turn start" - {
            withData(nameFn = { it.name }, winCases) { case ->
                runTest {
                    // GIVEN a win dialog over the ended game
                    val (screenModel, repository) = configScreenModel(case.config)
                    case.setup(screenModel)
                    screenModel.finish(case)
                    advanceUntilIdle()
                    val behindDialog = screenModel.state.value
                    val pending = behindDialog.pendingWinEngine!!
                    behindDialog.canUndoWin shouldBe true

                    // WHEN the dialog's Undo is pressed
                    screenModel.undoWin()
                    advanceUntilIdle()

                    // THEN only the dialog is gone; a Practice checkout round also loses its checkout dart and is
                    // live again (as the normal Undo reopens it)
                    val after = screenModel.state.value
                    if (case.name == "Practice Complete after a checkout") {
                        after.showGameCompleteDialog shouldBe false
                        after.pendingWinEngine.shouldBeNull()
                        after.canThrow shouldBe true
                    } else {
                        after shouldBe behindDialog.copy(
                            lastTurnResult = null,
                            showLegWonDialog = false,
                            showGameCompleteDialog = false,
                            pendingWinEngine = null,
                            // The game-over list goes with the win
                            gameAchievements = emptyList(),
                        )
                    }
                    // AND that is what rewinding the win produces
                    val rewind = TurnRewind.rewindTurn(pending.toGameSession(), crossLegBoundary = true)!!
                    rewind.engine.view() shouldBe after.engine!!.view()
                    rewind.lastThrowResult shouldBe after.lastThrowResult
                    // AND the saved game is the reopened turn's start, in progress, without its knockout
                    repository.saved() shouldBe TurnRewind.turnStartSession(behindDialog.session!!)
                    repository.saved().status shouldBe GameStatus.IN_PROGRESS
                    repository.saved().currentLeg.turns.none { it.isPhantom } shouldBe true
                }
            }
        }

        "Should ignore darts, End Turn and Undo while a win dialog shows" {
            runTest {
                // GIVEN Roulette Complete after a one-dart last turn, so the frozen turn still has darts left
                val case = winCases.first { it.name == "Roulette Rounds Complete" }
                    .copy(lastDarts = listOf(0 to Multiplier.SINGLE), winnerId = undoPlayer1Id)
                val (screenModel, repository) = configScreenModel(case.config)
                case.setup(screenModel)
                screenModel.finish(case)
                advanceUntilIdle()
                val behindDialog = screenModel.state.value
                behindDialog.showGameCompleteDialog shouldBe true
                behindDialog.canThrow shouldBe true
                val updates = repository.updateCount

                // WHEN a dart, End Turn and Undo arrive anyway
                screenModel.onScoreSelect(7, Multiplier.SINGLE)
                screenModel.endTurn()
                screenModel.undo()
                advanceUntilIdle()

                // THEN nothing changes and nothing more is saved
                screenModel.state.value shouldBe behindDialog
                repository.updateCount shouldBe updates
            }
        }
        "Should keep the Game Over dialog up and the game completed until the screen leaves" {
            runTest {
                // GIVEN Roulette Complete after a one-dart last turn, so the frozen turn still has darts left
                val case = winCases.first { it.name == "Roulette Rounds Complete" }
                    .copy(lastDarts = listOf(0 to Multiplier.SINGLE), winnerId = undoPlayer1Id)
                val (screenModel, repository) = configScreenModel(case.config)
                case.setup(screenModel)
                screenModel.finish(case)
                advanceUntilIdle()
                val behindDialog = screenModel.state.value
                val updates = repository.updateCount

                // THEN the repository already holds the completed game for Finish, which only pops the screen
                repository.saved().status shouldBe GameStatus.COMPLETED
                repository.saved().winnerId shouldBe undoPlayer1Id

                // WHEN the Leg Won steps, a dart, End Turn and Undo arrive while the screen is leaving
                screenModel.continueToNextLeg()
                screenModel.closeLegWonDialog()
                screenModel.onScoreSelect(7, Multiplier.SINGLE)
                screenModel.endTurn()
                screenModel.undo()
                advanceUntilIdle()

                // THEN the dialog stays over the ended game and nothing more is saved
                screenModel.state.value shouldBe behindDialog
                repository.updateCount shouldBe updates
            }
        }

        "Should ignore the dialog Undo after Continue" {
            runTest {
                // GIVEN Continue was pressed on Leg Won and the next leg is swapped in under the dialog
                val case = winCases.first { it.name == "Classic Leg Won" }
                val (screenModel, repository) = configScreenModel(case.config)
                case.setup(screenModel)
                screenModel.finish(case)
                advanceUntilIdle()
                screenModel.continueToNextLeg()
                advanceUntilIdle()
                val swapped = screenModel.state.value
                swapped.showLegWonDialog shouldBe true
                val updates = repository.updateCount

                // WHEN the dialog's Undo arrives before the dialog closes
                screenModel.undoWin()
                advanceUntilIdle()

                // THEN it is ignored: the next leg stays and nothing is saved
                screenModel.state.value shouldBe swapped
                repository.updateCount shouldBe updates

                // WHEN the dialog closes and another late Undo arrives
                screenModel.closeLegWonDialog()
                val nextLeg = screenModel.state.value
                screenModel.undoWin()
                advanceUntilIdle()

                // THEN it is ignored too
                screenModel.state.value shouldBe nextLeg
                repository.updateCount shouldBe updates
                repository.saved().legs.size shouldBe 2
            }
        }

        "Should not swap in the next leg on a Continue after the dialog Undo" {
            runTest {
                // GIVEN the dialog Undo was pressed on Leg Won
                val case = winCases.first { it.name == "Classic Leg Won" }
                val (screenModel, repository) = configScreenModel(case.config)
                case.setup(screenModel)
                screenModel.finish(case)
                advanceUntilIdle()
                screenModel.undoWin()
                advanceUntilIdle()
                val reopened = screenModel.state.value

                // WHEN a late Continue arrives
                screenModel.continueToNextLeg()
                screenModel.closeLegWonDialog()
                advanceUntilIdle()

                // THEN the reopened winning turn stays, in leg 1, with the leg not counted
                screenModel.state.value shouldBe reopened
                screenModel.state.value.session?.legs?.size shouldBe 1
                screenModel.state.value.getLegsWon(undoPlayer1Id) shouldBe 0
                repository.saved().legs.size shouldBe 1
            }
        }
    }

    "Scoreboard mode" - {
        "Should show the scoreboard until scoring opens, and again for the next thrower after End Turn" {
            runTest {
                // GIVEN a Classic game with Scoreboard mode on
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC)
                screenModel.state.value.showsScoreboard(scoreboardMode = true) shouldBe true

                // WHEN the player taps the scoreboard to enter their darts
                screenModel.openScoring()
                advanceUntilIdle()

                // THEN the game screen shows
                screenModel.state.value.showsScoreboard(scoreboardMode = true) shouldBe false

                // WHEN they throw and end the turn
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN the scoreboard is back, for player 2
                val state = screenModel.state.value
                state.showsScoreboard(scoreboardMode = true) shouldBe true
                state.currentPlayerId shouldBe undoPlayer2Id
            }
        }

        "Should only show the scoreboard while Scoreboard mode is on" {
            runTest {
                // GIVEN a Classic game between turns, scoring not opened
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.endTurn()
                advanceUntilIdle()
                val state = screenModel.state.value

                // WHEN the setting is off THEN the game screen shows; WHEN on THEN the scoreboard does
                state.showsScoreboard(scoreboardMode = false) shouldBe false
                state.showsScoreboard(scoreboardMode = true) shouldBe true
            }
        }

        "Should stay on the game screen when the dialog's Undo reopens the winning turn" {
            runTest {
                // GIVEN player 1 won the first leg of a best-of-3 with scoring open
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC, legsToWin = 2)
                screenModel.playClassicToOneLeft()
                screenModel.openScoring()
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()

                // WHEN the Leg Won dialog's Undo is tapped
                screenModel.undoWin()
                advanceUntilIdle()

                // THEN the game screen stays, with the winning turn reopened
                val state = screenModel.state.value
                state.showLegWonDialog shouldBe false
                state.currentPlayerId shouldBe undoPlayer1Id
                state.showsScoreboard(scoreboardMode = true) shouldBe false
            }
        }

        "Should bring the scoreboard back after a knockout turn ends in Parcheesi" {
            runTest {
                // GIVEN a Parcheesi 301 game where player 2 can knock player 1 (on 60) back to 0
                val (screenModel, _) = undoScreenModel(GameMode.PARCHEESI)
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.endTurn()
                screenModel.openScoring()
                advanceUntilIdle()

                // WHEN player 2 lands on 60 (the knockout dialog shows) and ends the turn
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                advanceUntilIdle()
                screenModel.state.value.showKnockoutDialog shouldBe true
                screenModel.state.value.showsScoreboard(scoreboardMode = true) shouldBe false
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN the knockout dialog is gone and the scoreboard shows player 1
                val state = screenModel.state.value
                state.showKnockoutDialog shouldBe false
                state.currentPlayerId shouldBe undoPlayer1Id
                state.showsScoreboard(scoreboardMode = true) shouldBe true
            }
        }

        "Should stay on the game screen when Undo reopens the previous turn" {
            runTest {
                // GIVEN player 1 ended a turn and player 2 opened scoring
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC)
                screenModel.openScoring()
                screenModel.onScoreSelect(20, Multiplier.TRIPLE)
                screenModel.endTurn()
                screenModel.openScoring()
                advanceUntilIdle()

                // WHEN Undo goes back into player 1's turn
                screenModel.undo()
                advanceUntilIdle()

                // THEN the game screen stays, with player 1's turn reopened
                val state = screenModel.state.value
                state.currentPlayerId shouldBe undoPlayer1Id
                state.showsScoreboard(scoreboardMode = true) shouldBe false
            }
        }

        "Should keep the game screen under the Leg Won dialog and show the scoreboard once the next leg is in" {
            runTest {
                // GIVEN a best-of-3 Classic 301 game with player 1 on 1 and scoring open
                val (screenModel, _) = undoScreenModel(GameMode.CLASSIC, legsToWin = 2)
                screenModel.playClassicToOneLeft()
                screenModel.openScoring()
                advanceUntilIdle()

                // WHEN player 1 checks out with S1
                screenModel.onScoreSelect(1, Multiplier.SINGLE)
                advanceUntilIdle()

                // THEN the Leg Won dialog shows on the game screen
                screenModel.state.value.showLegWonDialog shouldBe true
                screenModel.state.value.showsScoreboard(scoreboardMode = true) shouldBe false

                // WHEN Continue swaps the next leg in under the dialog
                screenModel.continueToNextLeg()
                advanceUntilIdle()

                // THEN the dialog's screen stays until it closes
                screenModel.state.value.showsScoreboard(scoreboardMode = true) shouldBe false

                // WHEN the dialog closes over the new leg
                screenModel.closeLegWonDialog()
                advanceUntilIdle()

                // THEN the scoreboard shows the new leg
                val state = screenModel.state.value
                state.showLegWonDialog shouldBe false
                state.showsScoreboard(scoreboardMode = true) shouldBe true
                state.currentPlayerScore shouldBe 301
            }
        }

        "Should save the toggle, and show the scoreboard as soon as it is turned on" {
            runTest {
                // GIVEN a Classic game with scoring open and the mode off
                val settings = FakeAppSettingsRepository()
                val (screenModel, _) = configScreenModel(
                    config = GameConfig(
                        gameType = GameType.CLASSIC_301,
                        gameMode = GameMode.CLASSIC,
                        doubleOut = false,
                        playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
                    ),
                    appSettingsRepository = settings,
                )
                screenModel.openScoring()

                // WHEN Scoreboard mode is turned on from the top bar
                screenModel.setScoreboardMode(true)
                advanceUntilIdle()

                // THEN it's saved and the scoreboard shows straight away
                settings.getCurrentSettings().scoreboardMode shouldBe true
                screenModel.state.value.showsScoreboard(scoreboardMode = true) shouldBe true

                // WHEN it's turned off again
                screenModel.setScoreboardMode(false)
                advanceUntilIdle()

                // THEN it's saved off, and the game screen stays even while the setting still reads on
                settings.getCurrentSettings().scoreboardMode shouldBe false
                screenModel.state.value.showsScoreboard(scoreboardMode = true) shouldBe false
            }
        }
    }

    "Loading a game that is not in progress" - {
        val classicConfig = GameConfig(
            gameType = GameType.CLASSIC_301,
            gameMode = GameMode.CLASSIC,
            doubleOut = false,
            playerIds = listOf(undoPlayer1Id, undoPlayer2Id),
        )

        // P1 scored 180 and P2 missed; then the game was finished or abandoned
        fun played(): GameSession = listOf(
            listOf(Throw(20, Multiplier.TRIPLE), Throw(20, Multiplier.TRIPLE), Throw(20, Multiplier.TRIPLE)),
            listOf(Throw(0, Multiplier.SINGLE)),
        ).fold(GameEngine.fromSession(GameSession(id = undoSessionId, config = classicConfig, startedAt = 0L))) {
                engine,
                throws,
            ->
            throws.fold(engine) { e, dart -> e.addThrow(dart.segment, dart.multiplier).first }.endTurn().first
        }.toGameSession()

        "Should show a completed game's Game Over dialog again, with no way to play on" - {
            withData(nameFn = { "Scoreboard mode = $it" }, false, true) { scoreboardMode ->
                runTest {
                    // GIVEN a match P1 won, saved as COMPLETED (the process died with the Game Over dialog up)
                    val won = GameEngine.fromSession(played())
                        .addThrow(20, Multiplier.TRIPLE).first
                        .addThrow(20, Multiplier.TRIPLE).first
                        .addThrow(1, Multiplier.SINGLE).first
                        .endTurn().first.toGameSession()
                    won.status shouldBe GameStatus.COMPLETED

                    // WHEN the game screen loads it
                    val (screenModel, repository) = configScreenModel(config = classicConfig, session = won)
                    val loaded = screenModel.state.value

                    // THEN the Game Over dialog is up for the winner, without Undo, over the final scores
                    loaded.isLoading shouldBe false
                    loaded.showGameCompleteDialog shouldBe true
                    loaded.isWinDialogUp shouldBe true
                    loaded.lastTurnResult shouldBe TurnResult.MatchWon(undoPlayer1Id)
                    loaded.canUndoWin shouldBe false
                    loaded.getPlayerScore(undoPlayer1Id) shouldBe 0
                    // AND Scoreboard mode can't cover it with a view that opens the keypad
                    val showWinDialog = loaded.showLegWonDialog || loaded.showGameCompleteDialog
                    (loaded.showsScoreboard(scoreboardMode) && !showWinDialog) shouldBe false

                    // WHEN darts, End Turn and Undo are tried anyway
                    screenModel.openScoring()
                    screenModel.onScoreSelect(20, Multiplier.SINGLE)
                    screenModel.onMiss()
                    screenModel.endTurn()
                    screenModel.undo()
                    screenModel.undoWin()
                    advanceUntilIdle()

                    // THEN nothing changes on screen or in the saved game
                    screenModel.state.value.currentTurnThrows.shouldBeEmpty()
                    screenModel.state.value.showGameCompleteDialog shouldBe true
                    repository.saved() shouldBe won
                }
            }
        }

        "Should show that an abandoned game has ended, with no input" - {
            withData(nameFn = { "Scoreboard mode = $it" }, false, true) { scoreboardMode ->
                runTest {
                    // GIVEN an abandoned game
                    val abandoned = played().copy(status = GameStatus.ABANDONED)

                    // WHEN the game screen loads it
                    val (screenModel, repository) = configScreenModel(config = classicConfig, session = abandoned)
                    val loaded = screenModel.state.value

                    // THEN the screen says so instead of showing the game (no keypad, no scoreboard to tap)
                    loaded.isLoading shouldBe false
                    loaded.error shouldBe "This game was abandoned"
                    loaded.showsScoreboard(scoreboardMode) shouldBe false
                    loaded.showGameCompleteDialog shouldBe false

                    // WHEN darts, End Turn and Undo are tried anyway
                    screenModel.openScoring()
                    screenModel.onScoreSelect(20, Multiplier.SINGLE)
                    screenModel.endTurn()
                    screenModel.undo()
                    advanceUntilIdle()

                    // THEN the saved game is untouched
                    screenModel.state.value.currentTurnThrows.shouldBeEmpty()
                    repository.saved() shouldBe abandoned
                }
            }
        }

        "Should not crash on a Checkout Practice save without targets" {
            runTest {
                // GIVEN a practice game whose target list is empty (malformed save)
                val config = GameConfig(
                    gameType = GameType.CHECKOUT_EASY,
                    gameMode = GameMode.CHECKOUT_PRACTICE,
                    playerIds = listOf(undoPlayer1Id),
                    checkoutPracticeTargets = emptyList(),
                )
                val (screenModel, repository) = configScreenModel(config)
                val stored = repository.saved()

                // WHEN a dart is entered and the turn ended
                screenModel.onScoreSelect(20, Multiplier.DOUBLE)
                screenModel.endTurn()
                advanceUntilIdle()

                // THEN nothing happens: no crash, no dart, nothing saved
                screenModel.state.value.currentTurnThrows.shouldBeEmpty()
                // (the refused dart and End Turn leave no result behind either)
                screenModel.state.value.lastThrowResult.shouldBeNull()
                screenModel.state.value.lastTurnResult.shouldBeNull()
                screenModel.state.value.error.shouldBeNull()
                repository.saved() shouldBe stored
            }
        }
    }
})
