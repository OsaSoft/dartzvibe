package cloud.osasoft.dartzvibe.ui.screen.achievements

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.Achievement
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalUuidApi::class)
class AchievementsScreenModelTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    val alice = Player(id = Uuid.parse("00000000-0000-0000-0000-000000000041"), name = "Alice", createdAt = 0L)
    val bob = Player(id = Uuid.parse("00000000-0000-0000-0000-000000000042"), name = "Bob", createdAt = 0L)

    fun completedSoloGame(playerId: Uuid): GameSession = GameSession(
        id = Uuid.random(),
        config = GameConfig(gameType = GameType.CLASSIC_501, playerIds = listOf(playerId)),
        legs = listOf(Leg()),
        status = GameStatus.COMPLETED,
        startedAt = 0L,
        finishedAt = 1L,
        winnerId = playerId,
    )

    class Fixture(
        val model: AchievementsScreenModel,
        val players: FakePlayerRepository,
        val games: FakeGameRepository,
    )

    suspend fun TestScope.fixture(
        playerId: Uuid?,
        players: List<Player> = listOf(alice, bob),
        games: List<GameSession> = emptyList(),
    ): Fixture {
        val playerRepository = FakePlayerRepository()
        players.forEach { playerRepository.insertPlayer(it) }
        val gameRepository = FakeGameRepository()
        games.forEach { gameRepository.insertSession(it) }
        val model = AchievementsScreenModel(
            playerRepository = playerRepository,
            gameRepository = gameRepository,
            playerId = playerId,
            computeDispatcher = testDispatcher,
        )
        advanceUntilIdle()
        return Fixture(model, playerRepository, gameRepository)
    }

    fun AchievementsState.unlocked(): List<Achievement> = achievements.filter { it.isUnlocked }.map { it.achievement }

    "With a player selector (opened from Home)" - {
        "Should show the selector from the first frame, before anything loads" {
            runTest {
                // GIVEN / WHEN a model built without a player, not yet collected
                val model = AchievementsScreenModel(
                    playerRepository = FakePlayerRepository(),
                    gameRepository = FakeGameRepository(),
                    playerId = null,
                    computeDispatcher = testDispatcher,
                )

                // THEN it is loading, with the selector already shown
                model.state.value.isLoading shouldBe true
                model.state.value.canPickPlayer shouldBe true
            }
        }

        "Should start on the first player and list everyone to choose from" {
            runTest {
                // GIVEN Alice and Bob, and a completed game for Alice
                // WHEN the model loads without a player
                val state = fixture(playerId = null, games = listOf(completedSoloGame(alice.id))).model.state.value

                // THEN it shows Alice (first by name) and her unlocks, with both players to pick from
                state.isLoading shouldBe false
                state.canPickPlayer shouldBe true
                state.players shouldContainExactly listOf(alice, bob)
                state.player shouldBe alice
                state.unlocked() shouldContainExactly listOf(Achievement.FIRST_GAME)
            }
        }

        "Should show the picked player's achievements" {
            runTest {
                // GIVEN the selector on Alice, who has a completed game, and Bob, who has none
                val model = fixture(playerId = null, games = listOf(completedSoloGame(alice.id))).model

                // WHEN Bob is picked
                model.selectPlayer(bob.id)
                advanceUntilIdle()

                // THEN Bob's achievements show, with nothing unlocked
                model.state.value.player shouldBe bob
                model.state.value.unlocked().shouldBeEmpty()
                model.state.value.isLoading shouldBe false
            }
        }

        "Should update the picked player's achievements when a game is saved" {
            runTest {
                // GIVEN the selector on Bob, who has no games
                val fixture = fixture(playerId = null)
                fixture.model.selectPlayer(bob.id)
                advanceUntilIdle()

                // WHEN Bob finishes a game
                fixture.games.insertSession(completedSoloGame(bob.id))
                advanceUntilIdle()

                // THEN it counts for Bob
                fixture.model.state.value.player shouldBe bob
                fixture.model.state.value.unlocked() shouldContainExactly listOf(Achievement.FIRST_GAME)
            }
        }

        "Should fall back to the first player when the picked player is deleted" {
            runTest {
                // GIVEN the selector on Bob
                val fixture = fixture(playerId = null)
                fixture.model.selectPlayer(bob.id)
                advanceUntilIdle()

                // WHEN Bob is deleted
                fixture.players.deletePlayer(bob.id)
                advanceUntilIdle()

                // THEN Alice shows, and Bob is no longer offered
                fixture.model.state.value.player shouldBe alice
                fixture.model.state.value.players shouldContainExactly listOf(alice)
            }
        }

        "Should load to an empty list when there are no players" {
            runTest {
                // GIVEN no players
                // WHEN the model loads without a player
                val state = fixture(playerId = null, players = emptyList()).model.state.value

                // THEN loading ends with no player and nothing to list
                state.isLoading shouldBe false
                state.player shouldBe null
                state.players.shouldBeEmpty()
                state.achievements.shouldBeEmpty()
            }
        }
    }

    "With a fixed player (opened from Players or Statistics)" - {
        "Should show only that player, without a selector" {
            runTest {
                // GIVEN Alice and Bob, and a completed game for Bob
                // WHEN the model loads for Bob
                val state = fixture(playerId = bob.id, games = listOf(completedSoloGame(bob.id))).model.state.value

                // THEN it shows Bob's unlocks and no selector
                state.isLoading shouldBe false
                state.canPickPlayer shouldBe false
                state.players.shouldBeEmpty()
                state.player shouldBe bob
                state.unlocked() shouldContainExactly listOf(Achievement.FIRST_GAME)
            }
        }
    }
})
