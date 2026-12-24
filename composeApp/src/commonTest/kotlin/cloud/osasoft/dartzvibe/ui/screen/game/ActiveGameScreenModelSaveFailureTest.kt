package cloud.osasoft.dartzvibe.ui.screen.game

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.FakeAppSettingsRepository
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * A save that fails (full disk, locked database) must not end the game: the darts are only in the engine, so the
 * screen has to stay up and offer the save again.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalUuidApi::class)
class ActiveGameScreenModelSaveFailureTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    val sessionId = Uuid.parse("00000000-0000-0000-0000-000000000401")
    val player1Id = Uuid.parse("00000000-0000-0000-0000-000000000041")
    val player2Id = Uuid.parse("00000000-0000-0000-0000-000000000042")

    val session = GameSession(
        id = sessionId,
        config = GameConfig(
            gameType = GameType.CLASSIC_301,
            gameMode = GameMode.CLASSIC,
            doubleIn = false,
            doubleOut = false,
            playerIds = listOf(player1Id, player2Id),
            legsToWin = 1,
        ),
        startedAt = 0L,
    )

    suspend fun players() = FakePlayerRepository().apply {
        insertPlayer(Player(id = player1Id, name = "Player 1", createdAt = 0L))
        insertPlayer(Player(id = player2Id, name = "Player 2", createdAt = 0L))
    }

    // The achievement baseline is computed on the test dispatcher too: on Dispatchers.Default it could resume on
    // Dispatchers.Main after this spec has reset it
    suspend fun newScreenModel(gameRepository: GameRepository) = ActiveGameScreenModel(
        gameRepository = gameRepository,
        playerRepository = players(),
        appSettingsRepository = FakeAppSettingsRepository(),
        sessionId = sessionId,
        computeDispatcher = testDispatcher,
    )

    suspend fun TestScope.loadedGame(): Pair<ActiveGameScreenModel, FakeGameRepository> {
        val gameRepository = FakeGameRepository()
        gameRepository.insertSession(session)
        val screenModel = newScreenModel(gameRepository)
        advanceUntilIdle()
        return screenModel to gameRepository
    }

    /** Player 1 throws S20 S20 S20 and ends the turn; the save has run when this returns. */
    fun TestScope.playTurn(screenModel: ActiveGameScreenModel) {
        repeat(3) { screenModel.onScoreSelect(20, Multiplier.SINGLE) }
        screenModel.endTurn()
        advanceUntilIdle()
    }

    suspend fun FakeGameRepository.savedTurns() = getGameSessionById(sessionId).first()!!.currentLeg.turns

    "A failed save" - {
        "Should keep the game on screen and report the failure" {
            runTest {
                // GIVEN a loaded game whose storage rejects writes
                val (screenModel, gameRepository) = loadedGame()
                gameRepository.updateError = IllegalStateException("disk full")

                // WHEN a turn ends, so its save fails
                playTurn(screenModel)

                // THEN the game is still there, with the turn in the engine and the next player to throw
                val state = screenModel.state.value
                state.error.shouldBeNull()
                state.engine.shouldNotBeNull()
                state.currentPlayerId shouldBe player2Id
                state.session!!.currentLeg.turns.single().totalScore shouldBe 60
                // AND the failure is reported apart from the full-screen error
                state.saveFailure.shouldNotBeNull().message shouldBe "Couldn't save the game"
                gameRepository.savedTurns().size shouldBe 0
            }
        }

        "Should report a failure whose exception has no message" {
            runTest {
                // GIVEN storage failing with an exception without a message
                val (screenModel, gameRepository) = loadedGame()
                gameRepository.updateError = IllegalStateException()

                // WHEN a turn's save fails
                playTurn(screenModel)

                // THEN the failure still shows, with a text
                screenModel.state.value.error.shouldBeNull()
                screenModel.state.value.saveFailure.shouldNotBeNull().message shouldBe "Couldn't save the game"
            }
        }

        "Should save the latest game when Retry is tapped after storage recovers" {
            runTest {
                // GIVEN a turn whose save failed
                val (screenModel, gameRepository) = loadedGame()
                gameRepository.updateError = IllegalStateException("disk full")
                playTurn(screenModel)

                // WHEN storage works again and the player taps Retry
                gameRepository.updateError = null
                screenModel.retrySave()
                advanceUntilIdle()

                // THEN the turn is stored and the failure is gone
                gameRepository.savedTurns().single().totalScore shouldBe 60
                screenModel.state.value.saveFailure.shouldBeNull()
            }
        }

        "Should report a new failure when Retry fails again with the same message" {
            runTest {
                // GIVEN a turn whose save failed
                val (screenModel, gameRepository) = loadedGame()
                gameRepository.updateError = IllegalStateException("disk full")
                playTurn(screenModel)
                val first = screenModel.state.value.saveFailure.shouldNotBeNull()

                // WHEN Retry fails the same way
                screenModel.retrySave()
                advanceUntilIdle()

                // THEN it is a distinct failure, so the UI shows its message again
                val second = screenModel.state.value.saveFailure.shouldNotBeNull()
                second.message shouldBe first.message
                second shouldNotBe first
            }
        }

        "Should store everything with the next turn's save when the failure was dismissed" {
            runTest {
                // GIVEN a failed save that the player dismissed without retrying
                val (screenModel, gameRepository) = loadedGame()
                gameRepository.updateError = IllegalStateException("disk full")
                playTurn(screenModel)
                screenModel.dismissSaveFailure()
                screenModel.state.value.saveFailure.shouldBeNull()

                // WHEN storage recovers and the next player ends a turn
                gameRepository.updateError = null
                playTurn(screenModel)

                // THEN both turns are stored
                gameRepository.savedTurns().map { it.playerId } shouldBe listOf(player1Id, player2Id)
                screenModel.state.value.saveFailure.shouldBeNull()
            }
        }

        "Should clear the failure once a later save succeeds" {
            runTest {
                // GIVEN a failed save still showing
                val (screenModel, gameRepository) = loadedGame()
                gameRepository.updateError = IllegalStateException("disk full")
                playTurn(screenModel)

                // WHEN the game goes on and the next turn's save succeeds
                gameRepository.updateError = null
                playTurn(screenModel)

                // THEN nothing is left to retry
                screenModel.state.value.saveFailure.shouldBeNull()
                gameRepository.savedTurns().size shouldBe 2
            }
        }
    }

    "A failed load" - {
        "Should show the full-screen error with a fallback text when the exception has no message" {
            runTest {
                // GIVEN a game that can't be read
                val gameRepository = object : GameRepository by FakeGameRepository() {
                    override fun getGameSessionById(id: Uuid): Flow<GameSession?> =
                        flow { throw IllegalStateException() }
                }

                // WHEN the game screen loads it
                val screenModel = newScreenModel(gameRepository)
                advanceUntilIdle()

                // THEN the error screen has something to say
                screenModel.state.value.error shouldBe "Couldn't load the game"
                screenModel.state.value.saveFailure.shouldBeNull()
            }
        }
    }
})
