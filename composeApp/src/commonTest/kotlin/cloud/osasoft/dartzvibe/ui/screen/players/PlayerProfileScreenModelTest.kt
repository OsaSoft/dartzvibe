package cloud.osasoft.dartzvibe.ui.screen.players

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.data.model.Turn
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.Achievement
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalUuidApi::class)
class PlayerProfileScreenModelTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    val alice = Player(id = Uuid.random(), name = "Alice", avatarColor = 0, createdAt = 0L)
    val bob = Player(id = Uuid.random(), name = "Bob", avatarColor = 1, createdAt = 0L)
    val t20 = Throw(20, Multiplier.TRIPLE)

    fun game(
        players: List<Uuid>,
        winner: Uuid?,
        mode: GameMode = GameMode.CLASSIC,
        type: GameType = GameType.CLASSIC_501,
        turns: List<Turn> = emptyList(),
        status: GameStatus = GameStatus.COMPLETED,
        finishedAt: Long = 100L,
    ) = GameSession(
        id = Uuid.random(),
        config = GameConfig(gameType = type, gameMode = mode, playerIds = players),
        legs = listOf(Leg(turns = turns, winnerId = winner)),
        status = status,
        startedAt = 0L,
        finishedAt = finishedAt.takeIf { status == GameStatus.COMPLETED },
        winnerId = winner,
    )

    suspend fun repos(vararg sessions: GameSession): Pair<FakePlayerRepository, FakeGameRepository> {
        val playerRepo = FakePlayerRepository()
        playerRepo.insertPlayer(alice)
        playerRepo.insertPlayer(bob)
        val gameRepo = FakeGameRepository()
        sessions.forEach { gameRepo.insertSession(it) }
        return playerRepo to gameRepo
    }

    "Should show no games, no modes and no recent achievements for a new player" {
        runTest(testDispatcher) {
            // GIVEN Alice with no saved games
            val (playerRepo, gameRepo) = repos()

            // WHEN the profile loads
            val model = PlayerProfileScreenModel(playerRepo, gameRepo, alice.id, testDispatcher)
            advanceUntilIdle()

            // THEN it has the player, an empty record and every achievement locked
            val state = model.state.value
            state.isLoading shouldBe false
            state.player shouldBe alice
            state.gamesPlayed shouldBe 0
            state.wins shouldBe 0
            state.modes.shouldBeEmpty()
            state.unlockedCount shouldBe 0
            state.achievements.size shouldBe Achievement.entries.size
            state.recentAchievements.shouldBeEmpty()
        }
    }

    "Should count games per mode and only count wins against an opponent" {
        runTest(testDispatcher) {
            // GIVEN two Classic games with Bob (one won, one lost), a solo Classic game Alice finished,
            // a Cricket game she won, and an abandoned game
            val (playerRepo, gameRepo) = repos(
                game(
                    listOf(alice.id, bob.id),
                    winner = alice.id,
                    turns = listOf(Turn(alice.id, listOf(t20, t20, t20), 501, 321)),
                ),
                game(listOf(alice.id, bob.id), winner = bob.id),
                game(listOf(alice.id), winner = alice.id),
                game(
                    listOf(alice.id, bob.id),
                    winner = alice.id,
                    mode = GameMode.CRICKET,
                    type = GameType.CRICKET_REGULAR,
                ),
                game(listOf(alice.id, bob.id), winner = null, status = GameStatus.ABANDONED),
            )

            // WHEN the profile loads
            val model = PlayerProfileScreenModel(playerRepo, gameRepo, alice.id, testDispatcher)
            advanceUntilIdle()

            // THEN completed games count in every mode, the solo and abandoned games are not wins,
            // and modes come in GameMode order with their headline metric label
            val state = model.state.value
            state.gamesPlayed shouldBe 4
            state.wins shouldBe 2
            state.modes.map { it.mode to it.gamesPlayed } shouldBe listOf(
                GameMode.CLASSIC to 3,
                GameMode.CRICKET to 1,
            )
            state.modes.map { it.metricLabel } shouldBe listOf("3-dart avg", "MPR")
            state.modes.first().metricDisplay shouldBe "180.0"
        }
    }

    "Should list the most recently unlocked achievements first" {
        runTest(testDispatcher) {
            // GIVEN an earlier game where Alice first beat Bob, and a later one where she threw a 180
            // (which unlocks several achievements at once)
            val (playerRepo, gameRepo) = repos(
                game(listOf(alice.id, bob.id), winner = alice.id, finishedAt = 100L),
                game(
                    listOf(alice.id, bob.id),
                    winner = bob.id,
                    turns = listOf(Turn(alice.id, listOf(t20, t20, t20), 501, 321)),
                    finishedAt = 200L,
                ),
            )

            // WHEN the profile loads
            val model = PlayerProfileScreenModel(playerRepo, gameRepo, alice.id, testDispatcher)
            advanceUntilIdle()

            // THEN only the newest unlocks show, capped at three, and the older First Win is left out
            val state = model.state.value
            val recent = state.recentAchievements
            recent.size shouldBe PlayerProfileState.RECENT_ACHIEVEMENTS
            recent.map { it.unlockedAt } shouldBe listOf(200L, 200L, 200L)
            recent.map { it.achievement }.contains(Achievement.FIRST_WIN) shouldBe false
            state.achievements.single { it.achievement == Achievement.FIRST_WIN }.unlockedAt shouldBe 100L
        }
    }

    "Should show the new name after the player is edited" {
        runTest(testDispatcher) {
            // GIVEN Alice's profile is open
            val (playerRepo, gameRepo) = repos()
            val model = PlayerProfileScreenModel(playerRepo, gameRepo, alice.id, testDispatcher)
            advanceUntilIdle()

            // WHEN she is renamed from Edit Player
            playerRepo.updatePlayer(alice.copy(name = "Alicia", nickname = "Ace"))
            advanceUntilIdle()

            // THEN the profile shows the new name without reopening
            model.state.value.player?.name shouldBe "Alicia"
            model.state.value.player?.nickname shouldBe "Ace"
        }
    }

    "Should show no player once the player is deleted" {
        runTest(testDispatcher) {
            // GIVEN Alice's profile is open
            val (playerRepo, gameRepo) = repos()
            val model = PlayerProfileScreenModel(playerRepo, gameRepo, alice.id, testDispatcher)
            advanceUntilIdle()

            // WHEN she is deleted
            playerRepo.deletePlayer(alice.id)
            advanceUntilIdle()

            // THEN the profile has no player (the screen shows "Player not found")
            model.state.value.player shouldBe null
        }
    }
})
