package cloud.osasoft.dartzvibe.ui.screen.home

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.util.currentTimeMillis
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Tests for HomeScreenModel — player/game count thresholds and in-progress game state.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalUuidApi::class)
class HomeScreenModelTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    fun makePlayer(name: String): Player = Player(
        id = Uuid.random(),
        name = name,
        avatarColor = 0,
        createdAt = currentTimeMillis(),
    )

    fun makeCompletedSession(playerIds: List<Uuid>): GameSession = GameSession(
        id = Uuid.random(),
        config = GameConfig(
            gameType = GameType.CLASSIC_501,
            playerIds = playerIds,
        ),
        legs = listOf(Leg()),
        currentLegIndex = 0,
        status = GameStatus.COMPLETED,
        startedAt = currentTimeMillis(),
        finishedAt = currentTimeMillis(),
        winnerId = playerIds.firstOrNull(),
    )

    fun makeInProgressSession(playerIds: List<Uuid>): GameSession = GameSession(
        id = Uuid.random(),
        config = GameConfig(
            gameType = GameType.CLASSIC_501,
            playerIds = playerIds,
        ),
        legs = listOf(Leg()),
        currentLegIndex = 0,
        status = GameStatus.IN_PROGRESS,
        startedAt = currentTimeMillis(),
        finishedAt = null,
        winnerId = null,
    )

    "Loading versus loaded zero" - {
        "Should report loading with blank subtitles before the counts arrive" {
            runTest {
                // GIVEN repositories that hold players and a completed game
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                gameRepo.insertSession(makeCompletedSession(listOf(alice.id)))

                // WHEN the model is built and nothing has been collected yet
                val screenModel = HomeScreenModel(playerRepo, gameRepo)
                val state = screenModel.state.value

                // THEN the counts are unknown and no count shows (no "0 players" / "0 completed" flash)
                state.isLoading shouldBe true
                state.countsKnown shouldBe false
                state.playersSubtitle shouldBe null
                state.gamesSubtitle shouldBe null
            }
        }

        "Should report loaded zero with the zero wording once empty repositories load" {
            runTest {
                // GIVEN empty repositories
                val screenModel = HomeScreenModel(FakePlayerRepository(), FakeGameRepository())

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN it is loaded, and a real zero reads "0 players" with no Games subtitle
                state.isLoading shouldBe false
                state.countsKnown shouldBe true
                state.playerCount shouldBe 0
                state.playersSubtitle shouldBe "0 players"
                state.gamesSubtitle shouldBe null
            }
        }

        "Should report the real counts once loaded" {
            runTest {
                // GIVEN one player and one completed game
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                gameRepo.insertSession(makeCompletedSession(listOf(alice.id)))
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN the subtitles show the counts
                state.isLoading shouldBe false
                state.playersSubtitle shouldBe "1 player"
                state.gamesSubtitle shouldBe "1 completed"
            }
        }

        "Should draw Statistics, Head-to-Head and Leaderboard enabled while loading" {
            runTest {
                // GIVEN repositories with data, and a model that hasn't collected yet
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                gameRepo.insertSession(makeCompletedSession(listOf(alice.id)))

                // WHEN the model is built
                val state = HomeScreenModel(playerRepo, gameRepo).state.value

                // THEN the buttons keep their enabled look (no grey flicker on launch)
                state.isLoading shouldBe true
                state.statisticsEnabled shouldBe true
                state.headToHeadEnabled shouldBe true
                state.leaderboardEnabled shouldBe true
                state.achievementsEnabled shouldBe true
            }
        }

        "Should draw Statistics, Head-to-Head and Leaderboard disabled once a real zero loads" {
            runTest {
                // GIVEN empty repositories
                val screenModel = HomeScreenModel(FakePlayerRepository(), FakeGameRepository())

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN the buttons are disabled
                state.statisticsEnabled shouldBe false
                state.headToHeadEnabled shouldBe false
                state.leaderboardEnabled shouldBe false
                state.achievementsEnabled shouldBe false
            }
        }

        "Should keep Head-to-Head disabled with games but only one player once loaded" {
            runTest {
                // GIVEN one player and one completed game
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                gameRepo.insertSession(makeCompletedSession(listOf(alice.id)))
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN Statistics and Leaderboard are enabled, Head-to-Head isn't
                state.statisticsEnabled shouldBe true
                state.leaderboardEnabled shouldBe true
                state.headToHeadEnabled shouldBe false
            }
        }

        "Should enable Achievements for a player with no completed games once loaded" - {
            withData(
                nameFn = { it.first },
                "no games" to null,
                "only an in-progress game" to GameStatus.IN_PROGRESS,
                "only an abandoned game" to GameStatus.ABANDONED,
            ) { (_, gameStatus) ->
                runTest {
                    // GIVEN one player, with no games or only a game that isn't completed
                    val playerRepo = FakePlayerRepository()
                    val gameRepo = FakeGameRepository()
                    val alice = makePlayer("Alice")
                    playerRepo.insertPlayer(alice)
                    gameStatus?.let { status ->
                        gameRepo.insertSession(makeInProgressSession(listOf(alice.id)).copy(status = status))
                    }
                    val screenModel = HomeScreenModel(playerRepo, gameRepo)

                    // WHEN state loads
                    advanceUntilIdle()
                    val state = screenModel.state.value

                    // THEN Achievements is enabled (feats count mid-game), while Statistics needs a completed game
                    state.achievementsEnabled shouldBe true
                    state.statisticsEnabled shouldBe false
                }
            }
        }

        "Should show no count when loading fails" {
            runTest {
                // GIVEN a player repository whose flow throws
                val playerRepo = object : PlayerRepository by FakePlayerRepository() {
                    override fun getAllPlayers(): Flow<List<Player>> = flow { throw IllegalStateException("DB down") }
                }
                val screenModel = HomeScreenModel(playerRepo, FakeGameRepository())

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN loading has ended with an error, but the counts are unknown rather than "0 players"
                state.isLoading shouldBe false
                state.error shouldBe "DB down"
                state.countsKnown shouldBe false
                state.playersSubtitle shouldBe null
                state.gamesSubtitle shouldBe null
                state.statisticsEnabled shouldBe false
                state.headToHeadEnabled shouldBe false
                state.leaderboardEnabled shouldBe false
                state.achievementsEnabled shouldBe false
            }
        }

        "Should show no count when loading fails with an exception that has no message" {
            runTest {
                // GIVEN a player repository whose flow throws without a message
                val playerRepo = object : PlayerRepository by FakePlayerRepository() {
                    override fun getAllPlayers(): Flow<List<Player>> = flow { throw IllegalStateException() }
                }
                val screenModel = HomeScreenModel(playerRepo, FakeGameRepository())

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.value

                // THEN the error is still recorded, so the counts stay unknown
                state.error shouldNotBe null
                state.countsKnown shouldBe false
                state.playersSubtitle shouldBe null
            }
        }
    }

    "Player count thresholds" - {
        "Should report playerCount 0 with no players" {
            runTest {
                // GIVEN empty repositories
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN playerCount is 0 (New Game should be disabled)
                state.playerCount shouldBe 0
            }
        }

        "Should report playerCount 1 after one player is added" {
            runTest {
                // GIVEN a repository with one player
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN one player is inserted
                playerRepo.insertPlayer(makePlayer("Alice"))
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN playerCount is 1 (New Game should be enabled, Head-to-Head still disabled)
                state.playerCount shouldBe 1
            }
        }

        "Should update playerCount reactively when player is deleted" {
            runTest {
                // GIVEN a repository with one player
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                val screenModel = HomeScreenModel(playerRepo, gameRepo)
                advanceUntilIdle()

                // WHEN that player is deleted
                playerRepo.deletePlayer(alice.id)
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN playerCount drops back to 0 (New Game re-disabled)
                state.playerCount shouldBe 0
            }
        }
    }

    "Head-to-Head threshold" - {
        "Should require exactly 2 players for Head-to-Head to be enabled" {
            runTest {
                // GIVEN one player exists
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                val screenModel = HomeScreenModel(playerRepo, gameRepo)
                advanceUntilIdle()
                val stateOne = screenModel.state.first()

                // THEN playerCount < 2 (Head-to-Head disabled)
                (stateOne.playerCount >= 2) shouldBe false

                // WHEN a second player is added
                playerRepo.insertPlayer(makePlayer("Bob"))
                advanceUntilIdle()
                val stateTwo = screenModel.state.first()

                // THEN playerCount >= 2 (Head-to-Head enabled)
                (stateTwo.playerCount >= 2) shouldBe true
            }
        }

        "Should not enable Head-to-Head with exactly 1 player" {
            runTest {
                // GIVEN exactly one player
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                playerRepo.insertPlayer(makePlayer("Alice"))
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN playerCount is below the Head-to-Head threshold of 2
                state.playerCount shouldBe 1
                (state.playerCount >= 2) shouldBe false
            }
        }
    }

    "Narrow queries" - {
        "Should count completed games and find the game in progress without reading the whole history" {
            runTest {
                // GIVEN a player with two finished games and one in progress
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                repeat(2) { gameRepo.insertSession(makeCompletedSession(listOf(alice.id))) }
                val inProgress = makeInProgressSession(listOf(alice.id))
                gameRepo.insertSession(inProgress)

                // WHEN Home loads and a game is saved while it stays subscribed
                val screenModel = HomeScreenModel(playerRepo, gameRepo)
                advanceUntilIdle()
                gameRepo.updateGameSession(inProgress.copy(status = GameStatus.COMPLETED))
                advanceUntilIdle()

                // THEN it shows the new count and no game to resume
                val state = screenModel.state.value
                state.completedGameCount shouldBe 3
                state.inProgressGame shouldBe null
                // AND it never decoded every saved game to get there
                gameRepo.allGameSessionsCollections shouldBe 0
            }
        }
    }

    "In-progress game state" - {
        "Should expose inProgressGame as null when no game is in progress" {
            runTest {
                // GIVEN no games exist
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN inProgressGame is null (Resume button hidden)
                state.inProgressGame shouldBe null
            }
        }

        "Should expose inProgressGame when a session is in progress" {
            runTest {
                // GIVEN one player and one in-progress session
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                val session = makeInProgressSession(listOf(alice.id))
                gameRepo.insertSession(session)
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN inProgressGame is populated (Resume button shown)
                state.inProgressGame shouldNotBe null
                state.inProgressGame?.id shouldBe session.id
            }
        }

        "Should populate inProgressGamePlayers with player names for the session" {
            runTest {
                // GIVEN two players and an in-progress session with both
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                val bob = makePlayer("Bob")
                playerRepo.insertPlayer(alice)
                playerRepo.insertPlayer(bob)
                val session = makeInProgressSession(listOf(alice.id, bob.id))
                gameRepo.insertSession(session)
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN inProgressGamePlayers contains both players (Resume subtitle shows "Alice vs Bob")
                state.inProgressGamePlayers.map { it.name }.toSet() shouldBe setOf("Alice", "Bob")
            }
        }

        "Should not count in-progress session in completedGameCount" {
            runTest {
                // GIVEN one in-progress session and one completed session
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                gameRepo.insertSession(makeInProgressSession(listOf(alice.id)))
                gameRepo.insertSession(makeCompletedSession(listOf(alice.id)))
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN only the completed session is counted (Statistics/Leaderboard threshold)
                state.completedGameCount shouldBe 1
            }
        }
    }

    "Coming back to Home" - {
        "Should hide Resume Game once the game is abandoned while Home stays in the stack" {
            runTest {
                // GIVEN Home loaded with a game in progress (its model survives while the game screen is on top)
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                val session = makeInProgressSession(listOf(alice.id))
                gameRepo.insertSession(session)
                val screenModel = HomeScreenModel(playerRepo, gameRepo)
                advanceUntilIdle()
                screenModel.state.value.inProgressGame?.id shouldBe session.id

                // WHEN the game screen saves the game as abandoned
                gameRepo.updateGameSession(session.copy(status = GameStatus.ABANDONED))
                advanceUntilIdle()

                // THEN Home no longer offers Resume Game
                screenModel.state.value.inProgressGame shouldBe null
                screenModel.state.value.inProgressGamePlayers shouldBe emptyList()
            }
        }

        "Should count a game finished and a player added while Home stays in the stack" {
            runTest {
                // GIVEN Home loaded with one player and a game in progress
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val alice = makePlayer("Alice")
                playerRepo.insertPlayer(alice)
                val session = makeInProgressSession(listOf(alice.id))
                gameRepo.insertSession(session)
                val screenModel = HomeScreenModel(playerRepo, gameRepo)
                advanceUntilIdle()

                // WHEN the game is finished and another player is added from the screens above
                gameRepo.updateGameSession(session.copy(status = GameStatus.COMPLETED, winnerId = alice.id))
                playerRepo.insertPlayer(makePlayer("Bob"))
                advanceUntilIdle()

                // THEN the counts and Resume Game are up to date
                val state = screenModel.state.value
                state.inProgressGame shouldBe null
                state.completedGameCount shouldBe 1
                state.playerCount shouldBe 2
            }
        }
    }

    "New Game routing condition" - {
        "Should have playerCount < 1 when no players exist (route to PlayerListScreen)" {
            runTest {
                // GIVEN empty player repository
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN the routing condition (playerCount >= 1) is false → navigate to PlayerListScreen
                (state.playerCount >= 1) shouldBe false
            }
        }

        "Should have playerCount >= 1 when at least one player exists (route to NewGameScreen)" {
            runTest {
                // GIVEN one player
                val playerRepo = FakePlayerRepository()
                val gameRepo = FakeGameRepository()
                playerRepo.insertPlayer(makePlayer("Alice"))
                val screenModel = HomeScreenModel(playerRepo, gameRepo)

                // WHEN state loads
                advanceUntilIdle()
                val state = screenModel.state.first()

                // THEN the routing condition (playerCount >= 1) is true → navigate to NewGameScreen
                (state.playerCount >= 1) shouldBe true
            }
        }
    }
})
