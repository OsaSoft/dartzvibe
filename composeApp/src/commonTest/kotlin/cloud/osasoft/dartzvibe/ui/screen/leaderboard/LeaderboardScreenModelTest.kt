package cloud.osasoft.dartzvibe.ui.screen.leaderboard

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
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
class LeaderboardScreenModelTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    val alice = Player(id = Uuid.random(), name = "Alice", avatarColor = 0, createdAt = 0L)
    val bob = Player(id = Uuid.random(), name = "Bob", avatarColor = 1, createdAt = 0L)

    fun game(
        gameMode: GameMode,
        gameType: GameType,
        playerIds: List<Uuid>,
        winnerId: Uuid,
    ) = GameSession(
        id = Uuid.random(),
        config = GameConfig(gameType = gameType, gameMode = gameMode, playerIds = playerIds),
        legs = listOf(Leg(winnerId = winnerId)),
        status = GameStatus.COMPLETED,
        startedAt = 0L,
        finishedAt = 1L,
        winnerId = winnerId,
    )

    suspend fun model(vararg games: GameSession): LeaderboardScreenModel {
        val players = FakePlayerRepository().apply {
            insertPlayer(alice)
            insertPlayer(bob)
        }
        val gameRepository = FakeGameRepository().apply { games.forEach { insertSession(it) } }
        return LeaderboardScreenModel(players, gameRepository)
    }

    "Should offer the win metrics in a mode played against opponents" {
        runTest(testDispatcher) {
            // GIVEN / WHEN the leaderboard opens on Classic
            val model = model()
            advanceUntilIdle()

            // THEN
            model.state.value.availableMetrics shouldBe LeaderboardSortMetric.entries
        }
    }

    "Should offer only the top metric in Checkout Practice, which is always played alone" {
        runTest(testDispatcher) {
            // GIVEN the leaderboard sorted by win rate
            val model = model()
            advanceUntilIdle()
            model.selectSortMetric(LeaderboardSortMetric.WIN_RATE)

            // WHEN switching to Checkout Practice
            model.selectMode(GameMode.CHECKOUT_PRACTICE)
            advanceUntilIdle()

            // THEN the win metrics are gone and the sort falls back to the mode's own metric
            model.state.value.availableMetrics shouldBe listOf(LeaderboardSortMetric.PRIMARY)
            model.state.value.sortMetric shouldBe LeaderboardSortMetric.PRIMARY
        }
    }

    "Should keep the chosen win metric when switching between modes that offer it" {
        runTest(testDispatcher) {
            // GIVEN the leaderboard sorted by games won
            val model = model()
            advanceUntilIdle()
            model.selectSortMetric(LeaderboardSortMetric.GAMES_WON)

            // WHEN switching to Cricket
            model.selectMode(GameMode.CRICKET)
            advanceUntilIdle()

            // THEN
            model.state.value.sortMetric shouldBe LeaderboardSortMetric.GAMES_WON
        }
    }

    "Should rank by wins against opponents, not by solo games finished" {
        runTest(testDispatcher) {
            // GIVEN Alice finished three solo Classic games; Bob beat Alice once
            val model = model(
                game(GameMode.CLASSIC, GameType.CLASSIC_501, listOf(alice.id), alice.id),
                game(GameMode.CLASSIC, GameType.CLASSIC_501, listOf(alice.id), alice.id),
                game(GameMode.CLASSIC, GameType.CLASSIC_501, listOf(alice.id), alice.id),
                game(GameMode.CLASSIC, GameType.CLASSIC_501, listOf(alice.id, bob.id), bob.id),
            )
            advanceUntilIdle()

            // WHEN sorting by games won
            model.selectSortMetric(LeaderboardSortMetric.GAMES_WON)

            // THEN Bob leads with his one real win, and the records count only the game they played each other
            val entries = model.state.value.entries
            entries.map { it.player.name } shouldBe listOf("Bob", "Alice")
            entries.map { it.recordLabel } shouldBe listOf("1/1 games won", "0/1 games won")
        }
    }

    "Should rank a player who only played alone below a player who lost every game" - {
        withData(LeaderboardSortMetric.WIN_RATE, LeaderboardSortMetric.GAMES_WON) { metric ->
            runTest(testDispatcher) {
                // GIVEN Alice (listed first) only played Parcheesi alone; Bob lost to Carol
                val carol = Player(id = Uuid.random(), name = "Carol", avatarColor = 2, createdAt = 0L)
                val model = model(
                    game(GameMode.PARCHEESI, GameType.CLASSIC_301, listOf(alice.id), alice.id),
                    game(GameMode.PARCHEESI, GameType.CLASSIC_301, listOf(bob.id, carol.id), carol.id),
                )
                advanceUntilIdle()
                model.selectMode(GameMode.PARCHEESI)
                advanceUntilIdle()

                // WHEN
                model.selectSortMetric(metric)

                // THEN Bob's real 0% ranks above Alice, who has no win rate at all
                val entries = model.state.value.entries
                entries.map { it.player.name } shouldBe listOf("Bob", "Alice")
                entries.map { it.statistics.winRateDisplay } shouldBe listOf("0.0%", "-")
                entries.map { it.statistics.modeStats?.primaryMetricDisplay } shouldBe listOf("0.0%", "-")
            }
        }
    }

    "Should describe a player who only played alone without a win record" {
        runTest(testDispatcher) {
            // GIVEN Alice finished two Checkout Practice sessions
            val model = model(
                game(GameMode.CHECKOUT_PRACTICE, GameType.CHECKOUT_EASY, listOf(alice.id), alice.id),
                game(GameMode.CHECKOUT_PRACTICE, GameType.CHECKOUT_EASY, listOf(alice.id), alice.id),
            )
            advanceUntilIdle()

            // WHEN
            model.selectMode(GameMode.CHECKOUT_PRACTICE)
            advanceUntilIdle()

            // THEN
            val entry = model.state.value.entries.single()
            entry.recordLabel shouldBe "2 solo games"
            entry.statistics.winRateDisplay shouldBe "-"
        }
    }
})
