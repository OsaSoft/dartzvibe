package cloud.osasoft.dartzvibe.ui.screen.home

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalUuidApi::class)
class GamesListScreenModelTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    "Coming back to the Games list" - {
        "Should show a game's new status and a renamed player after returning from the game screens" {
            runTest {
                // GIVEN the list loaded with one in-progress game of Alice's
                val playerRepository = FakePlayerRepository()
                val gameRepository = FakeGameRepository()
                val alice = Player(id = Uuid.random(), name = "Alice", createdAt = 0L)
                playerRepository.insertPlayer(alice)
                val session = gameRepository.createGameSession(
                    GameConfig(gameType = GameType.CLASSIC_301, playerIds = listOf(alice.id)),
                )
                val screenModel = GamesListScreenModel(playerRepository, gameRepository)
                advanceUntilIdle()

                // WHEN the game is abandoned, Alice is renamed and a second game is started from the screens above
                gameRepository.updateGameSession(session.copy(status = GameStatus.ABANDONED))
                playerRepository.updatePlayer(alice.copy(name = "Alicia"))
                gameRepository.createGameSession(
                    GameConfig(gameType = GameType.CLASSIC_501, playerIds = listOf(alice.id)),
                )
                advanceUntilIdle()

                // THEN the list shows both games, the first as abandoned, with the new name
                val games = screenModel.state.value.games
                games.size shouldBe 2
                games.single { it.session.id == session.id }.session.status shouldBe GameStatus.ABANDONED
                games.flatMap { it.players }.map { it.name }.distinct() shouldBe listOf("Alicia")
            }
        }
    }

    "Deleting a game" - {
        "Should keep the list and report the failure when the delete fails" {
            runTest {
                // GIVEN the list showing one game, and storage that rejects deletes
                val playerRepository = FakePlayerRepository()
                val gameRepository = FakeGameRepository()
                val alice = Player(id = Uuid.random(), name = "Alice", createdAt = 0L)
                playerRepository.insertPlayer(alice)
                val session = gameRepository.createGameSession(
                    GameConfig(gameType = GameType.CLASSIC_301, playerIds = listOf(alice.id)),
                )
                val screenModel = GamesListScreenModel(playerRepository, gameRepository)
                advanceUntilIdle()
                gameRepository.deleteError = IllegalStateException()

                // WHEN the player confirms deleting it
                screenModel.showDeleteConfirmation(session)
                screenModel.confirmDelete()
                advanceUntilIdle()

                // THEN the list is still there, the dialog is closed and the failure has a text to show
                val state = screenModel.state.value
                state.error shouldBe null
                state.games.map { it.session.id } shouldBe listOf(session.id)
                state.gameToDelete shouldBe null
                state.deleteError shouldBe "Couldn't delete the game"

                // AND once shown, the message is cleared, and a later delete works
                screenModel.deleteErrorShown()
                screenModel.state.value.deleteError shouldBe null
                gameRepository.deleteError = null
                screenModel.showDeleteConfirmation(session)
                screenModel.confirmDelete()
                advanceUntilIdle()
                screenModel.state.value.games shouldBe emptyList()
            }
        }
    }

    "Loading" - {
        "Should show an error text when loading fails with an exception that has no message" {
            runTest {
                // GIVEN games that can't be read
                val gameRepository = object : GameRepository by FakeGameRepository() {
                    override fun getAllGameSessions(): Flow<List<GameSession>> = flow { throw IllegalStateException() }
                }

                // WHEN the list loads
                val screenModel = GamesListScreenModel(FakePlayerRepository(), gameRepository)
                advanceUntilIdle()

                // THEN the error branch has something to say
                screenModel.state.value.error shouldBe "Couldn't load the games"
            }
        }
    }
})
