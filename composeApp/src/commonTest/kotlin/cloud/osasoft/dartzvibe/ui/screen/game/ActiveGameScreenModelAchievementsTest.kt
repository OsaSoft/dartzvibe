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
import cloud.osasoft.dartzvibe.data.model.Turn
import cloud.osasoft.dartzvibe.data.repository.FakeAppSettingsRepository
import cloud.osasoft.dartzvibe.data.repository.FakeGameRepository
import cloud.osasoft.dartzvibe.data.repository.FakePlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.Achievement
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotContain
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
class ActiveGameScreenModelAchievementsTest : FreeSpec({

    val testDispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(testDispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    val p1 = Uuid.parse("00000000-0000-0000-0000-000000000031")
    val p2 = Uuid.parse("00000000-0000-0000-0000-000000000032")
    val sessionId = Uuid.parse("00000000-0000-0000-0000-000000000099")

    val config = GameConfig(
        gameType = GameType.CLASSIC_301,
        gameMode = GameMode.CLASSIC,
        doubleOut = false,
        playerIds = listOf(p1, p2),
    )

    suspend fun TestScope.screenModel(
        session: GameSession = GameSession(id = sessionId, config = config, startedAt = 0L),
        history: List<GameSession> = emptyList(),
    ): ActiveGameScreenModel {
        val playerRepository = FakePlayerRepository()
        playerRepository.insertPlayer(Player(id = p1, name = "Player 1", createdAt = 0L))
        playerRepository.insertPlayer(Player(id = p2, name = "Player 2", createdAt = 0L))
        val gameRepository = FakeGameRepository()
        (history + session).forEach { gameRepository.insertSession(it) }
        val model = ActiveGameScreenModel(
            gameRepository = gameRepository,
            playerRepository = playerRepository,
            appSettingsRepository = FakeAppSettingsRepository(),
            sessionId = session.id,
            computeDispatcher = testDispatcher,
        )
        advanceUntilIdle()
        return model
    }

    fun ActiveGameScreenModel.celebrated(): List<Achievement> = state.value.celebrations.map { it.achievement }

    "Should celebrate on the dart that earns it, for the thrower" {
        runTest {
            // GIVEN a fresh Classic game
            val model = screenModel()

            // WHEN Player 1 throws T20 T20 (120) without ending the turn
            repeat(2) { model.onScoreSelect(20, Multiplier.TRIPLE) }

            // THEN Ton is queued for Player 1 at once
            model.state.value.celebrations shouldContainExactly listOf(AchievementUnlock(p1, Achievement.TON))

            // WHEN the third T20 lands
            model.onScoreSelect(20, Multiplier.TRIPLE)

            // THEN Ton-40 and Maximum follow, and Three in a Bed
            model.celebrated() shouldContainExactly listOf(
                Achievement.TON,
                Achievement.THREE_IN_A_BED,
                Achievement.TON_40,
                Achievement.MAXIMUM,
            )
        }
    }

    "Should not celebrate twice after an undo and a re-throw" {
        runTest {
            // GIVEN Player 1 threw T20 T20 and the Ton showed and was dismissed
            val model = screenModel()
            repeat(2) { model.onScoreSelect(20, Multiplier.TRIPLE) }
            model.dismissCelebration()

            // WHEN the dart is undone and thrown again
            model.undo()
            model.onScoreSelect(20, Multiplier.TRIPLE)

            // THEN nothing new is queued
            model.state.value.celebrations.shouldBeEmpty()
        }
    }

    "Should not celebrate what the player had already unlocked in another game" {
        runTest {
            // GIVEN a finished game where Player 1 already scored a Ton
            val earlier = GameSession(
                id = Uuid.random(),
                config = config,
                legs = listOf(
                    Leg(
                        turns = listOf(
                            Turn(
                                p1,
                                List(2) {
                                    Throw(20, Multiplier.TRIPLE)
                                },
                                scoreBeforeTurn = 301,
                                scoreAfterTurn = 181,
                            ),
                        ),
                    ),
                ),
                status = GameStatus.ABANDONED,
                startedAt = 0L,
            )
            val model = screenModel(history = listOf(earlier))

            // WHEN Player 1 scores 120 again
            repeat(2) { model.onScoreSelect(20, Multiplier.TRIPLE) }

            // THEN no celebration
            model.state.value.celebrations.shouldBeEmpty()
        }
    }

    // An in-progress 301 (single out) with Player 1 on 130 and to throw; no turn so far scored 100
    fun onOneThirty() = GameSession(
        id = sessionId,
        config = config,
        legs = listOf(
            Leg(
                turns = listOf(
                    Turn(p1, listOf(Throw(20, Multiplier.TRIPLE), Throw(13, Multiplier.TRIPLE)), 301, 202),
                    Turn(p2, listOf(Throw(0, Multiplier.SINGLE)), 301, 301),
                    Turn(p1, listOf(Throw(20, Multiplier.TRIPLE), Throw(12, Multiplier.SINGLE)), 202, 130),
                    Turn(p2, listOf(Throw(0, Multiplier.SINGLE)), 301, 301),
                ),
            ),
        ),
        startedAt = 0L,
    )

    "Should not celebrate a Ton on a turn that then busts" {
        runTest {
            // GIVEN Player 1 on 130
            val model = screenModel(session = onOneThirty())

            // WHEN T20 T20 leave 10 (the third dart can still bust), then S20 busts
            repeat(2) { model.onScoreSelect(20, Multiplier.TRIPLE) }
            val afterTwo = model.celebrated()
            model.onScoreSelect(20, Multiplier.SINGLE)

            // THEN no Ton, neither before nor after the bust
            afterTwo shouldNotContain Achievement.TON
            model.celebrated() shouldNotContain Achievement.TON
        }
    }

    "Should celebrate the Ton on the third dart once the turn is safe" {
        runTest {
            // GIVEN Player 1 on 130
            val model = screenModel(session = onOneThirty())

            // WHEN T20 T20 S5 leave 5
            repeat(2) { model.onScoreSelect(20, Multiplier.TRIPLE) }
            model.onScoreSelect(5, Multiplier.SINGLE)

            // THEN the Ton shows
            model.celebrated() shouldContain Achievement.TON
        }
    }

    "Should not celebrate again what a resumed game had already earned" {
        runTest {
            // GIVEN an in-progress game where Player 1 already scored 120
            val resumed = GameSession(
                id = sessionId,
                config = config,
                legs = listOf(Leg(turns = listOf(Turn(p1, List(2) { Throw(20, Multiplier.TRIPLE) }, 301, 181)))),
                startedAt = 0L,
            )
            val model = screenModel(session = resumed)

            // WHEN Player 2 throws a dart
            model.onScoreSelect(1, Multiplier.SINGLE)

            // THEN Player 1's Ton isn't celebrated again
            model.state.value.celebrations.shouldBeEmpty()
        }
    }

    "Should drop a queued celebration that an undo takes back" {
        runTest {
            // GIVEN the Ton banner up after T20 T20
            val model = screenModel()
            repeat(2) { model.onScoreSelect(20, Multiplier.TRIPLE) }
            model.celebrated() shouldContain Achievement.TON

            // WHEN the second dart is undone
            model.undo()

            // THEN the banner goes
            model.state.value.celebrations.shouldBeEmpty()
        }
    }

    "Should list the finished game's achievements in the results, including ones celebrated mid-game" {
        runTest {
            // GIVEN Player 1 scores 180, then checks out 121 next turn (301, single out)
            val model = screenModel()
            repeat(3) { model.onScoreSelect(20, Multiplier.TRIPLE) }
            model.endTurn()
            model.onMiss()
            model.endTurn()
            model.onScoreSelect(20, Multiplier.TRIPLE)
            model.onScoreSelect(20, Multiplier.TRIPLE)

            // WHEN the last dart wins the match
            model.onScoreSelect(1, Multiplier.SINGLE)
            advanceUntilIdle()

            // THEN the game-over list has the mid-game Maximum and the end-of-game First Blood and Winner
            val gameAchievements = model.state.value.gameAchievements
            gameAchievements shouldContain AchievementUnlock(p1, Achievement.MAXIMUM)
            gameAchievements shouldContain AchievementUnlock(p1, Achievement.FIRST_WIN)
            gameAchievements shouldContain AchievementUnlock(p2, Achievement.FIRST_GAME)
            gameAchievements shouldNotContain AchievementUnlock(p2, Achievement.FIRST_WIN)
            model.celebrated() shouldContain Achievement.FIRST_GAME

            // WHEN the win is undone from the dialog
            model.undoWin()

            // THEN the list is cleared
            model.state.value.gameAchievements.shouldBeEmpty()
            model.state.value.showGameCompleteDialog shouldBe false
        }
    }

    "Should list a solo Roulette game's mid-game achievements in the results too" {
        runTest {
            // GIVEN a solo 5-round Roulette game on 1, 2, 3, 4, 5
            val roulette = GameSession(
                id = sessionId,
                config = GameConfig(
                    gameType = GameType.ROULETTE_ROUNDS,
                    gameMode = GameMode.ROULETTE,
                    doubleOut = false,
                    playerIds = listOf(p1),
                    rouletteTargetSegments = listOf(1, 2, 3, 4, 5),
                    rouletteRounds = 5,
                ),
                startedAt = 0L,
            )
            val model = screenModel(session = roulette)

            // WHEN Player 1 trebles the target three times in round 1, then hits once in each later round
            repeat(3) { model.onScoreSelect(1, Multiplier.TRIPLE) }
            model.endTurn()
            (2..5).forEach { target ->
                model.onScoreSelect(target, Multiplier.SINGLE)
                repeat(2) { model.onMiss() }
                model.endTurn()
            }
            advanceUntilIdle()

            // THEN the results list Perfect Turn and Triple Threat (celebrated in round 1) beside the whole-game feats:
            // Never Miss, and Break the Bank for 13 points in 5 turns
            val achievements = model.state.value.gameAchievements.map { it.achievement }
            achievements shouldContain Achievement.PERFECT_TURN
            achievements shouldContain Achievement.TRIPLE_THREAT
            achievements shouldContain Achievement.NEVER_MISS
            achievements shouldContain Achievement.BREAK_THE_BANK
        }
    }
})
