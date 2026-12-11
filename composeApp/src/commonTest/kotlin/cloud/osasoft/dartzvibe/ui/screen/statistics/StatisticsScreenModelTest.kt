package cloud.osasoft.dartzvibe.ui.screen.statistics

import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import io.kotest.core.spec.style.FreeSpec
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
class StatisticsScreenModelTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    val alice = Player(id = Uuid.random(), name = "Alice", avatarColor = 0, createdAt = 0L)
    val bob = Player(id = Uuid.random(), name = "Bob", avatarColor = 1, createdAt = 0L)

    suspend fun playerRepo(): FakePlayerRepository = FakePlayerRepository().apply {
        insertPlayer(alice)
        insertPlayer(bob)
    }

    "Should select the first player and Classic when opened without a selection" {
        runTest(testDispatcher) {
            // GIVEN Alice and Bob
            val repo = playerRepo()

            // WHEN Statistics opens from Home
            val model = StatisticsScreenModel(repo, FakeGameRepository())
            advanceUntilIdle()

            // THEN the first player and Classic are selected
            model.state.value.selectedPlayerId shouldBe alice.id
            model.state.value.selectedMode shouldBe GameMode.CLASSIC
        }
    }

    "Should open on the given player and mode" {
        runTest(testDispatcher) {
            // GIVEN Alice and Bob
            val repo = playerRepo()

            // WHEN Statistics opens from Bob's profile on his Cricket row
            val model = StatisticsScreenModel(
                playerRepository = repo,
                gameRepository = FakeGameRepository(),
                initialPlayerId = bob.id,
                initialMode = GameMode.CRICKET,
            )
            advanceUntilIdle()

            // THEN Bob and Cricket are selected
            model.state.value.selectedPlayerId shouldBe bob.id
            model.state.value.selectedPlayer shouldBe bob
            model.state.value.selectedMode shouldBe GameMode.CRICKET
        }
    }

    "Should fall back to the first player when the given player no longer exists" {
        runTest(testDispatcher) {
            // GIVEN Alice and Bob, and the id of a deleted player
            val repo = playerRepo()

            // WHEN Statistics opens on the deleted player
            val model = StatisticsScreenModel(
                playerRepository = repo,
                gameRepository = FakeGameRepository(),
                initialPlayerId = Uuid.random(),
            )
            advanceUntilIdle()

            // THEN the first player is selected instead
            model.state.value.selectedPlayerId shouldBe alice.id
        }
    }
})
