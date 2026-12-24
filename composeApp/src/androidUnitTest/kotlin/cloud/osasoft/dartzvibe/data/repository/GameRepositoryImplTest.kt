package cloud.osasoft.dartzvibe.data.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import cloud.osasoft.dartzvibe.data.local.DartzVibeDatabase
import cloud.osasoft.dartzvibe.data.model.CricketSegments
import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.domain.game.GameEngine
import cloud.osasoft.dartzvibe.domain.game.TurnRewind
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * [GameRepositoryImpl] on a real SQLite database: what it writes, that it reads it back, and that it keeps reading
 * what earlier builds wrote. The fakes in commonTest can't show any of that.
 *
 * Lives in androidUnitTest because [JdbcSqliteDriver] is JVM-only.
 */
@OptIn(ExperimentalUuidApi::class)
class GameRepositoryImplTest : FreeSpec({

    lateinit var driver: JdbcSqliteDriver
    lateinit var database: DartzVibeDatabase
    lateinit var repository: GameRepositoryImpl

    // Called first thing in every test rather than from beforeEach: withData's cases don't get the leaf-test hooks
    fun openDatabase() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        DartzVibeDatabase.Schema.create(driver)
        database = DartzVibeDatabase(driver)
        repository = GameRepositoryImpl(database)
    }

    /** Writes a row the way some build's `insert` did, with the given raw column values. */
    fun insertRow(
        id: String,
        game: StoredGame = STORED_GAMES.first(),
        gameType: String = game.config.gameType.name,
        gameMode: String = game.config.gameMode.name,
        playerIds: String = game.config.playerIds.joinToString(","),
        legsJson: String = game.legsJson,
        status: String = GameStatus.COMPLETED.name,
        startedAt: Long = 1_000L,
        winnerId: String? = null,
        cricketSegments: String? = game.cricketSegmentsJson,
    ) {
        database.gameSessionQueries.insert(
            id = id,
            gameType = gameType,
            gameMode = gameMode,
            doubleIn = if (game.config.doubleIn) 1L else 0L,
            doubleOut = if (game.config.doubleOut) 1L else 0L,
            playerIds = playerIds,
            legsToWin = game.config.legsToWin.toLong(),
            legsJson = legsJson,
            currentLegIndex = 0L,
            status = status,
            startedAt = startedAt,
            finishedAt = null,
            winnerId = winnerId,
            cricketSegments = cricketSegments,
            checkoutPracticeTargets = game.config.checkoutPracticeTargets?.toString(),
            rouletteTargetSegments = game.config.rouletteTargetSegments?.toString(),
            rouletteRounds = game.config.rouletteRounds?.toLong(),
            rouletteTargetScore = game.config.rouletteTargetScore?.toLong(),
        )
    }

    fun rawRow(id: Uuid) = database.gameSessionQueries.selectById(id.toString()).executeAsOne()

    val goodId = Uuid.parse("00000000-0000-0000-0000-00000000600d")
    val badId = Uuid.parse("00000000-0000-0000-0000-000000000bad")

    "Round trip" - {
        "Should read back a created and then updated game of every mode" - {
            withData(nameFn = { it.config.gameMode.name }, STORED_GAMES) { game ->
                openDatabase()
                // GIVEN a new game of this mode
                val created = repository.createGameSession(game.config)

                // THEN it reads back as created: in progress, one empty leg, with its whole config
                repository.getGameSessionById(created.id).first() shouldBe created
                created.config shouldBe game.config
                created.status shouldBe GameStatus.IN_PROGRESS

                // WHEN it is saved with legs played, finished and won
                val finished = created.copy(
                    legs = game.legs,
                    currentLegIndex = game.legs.lastIndex,
                    status = GameStatus.COMPLETED,
                    finishedAt = created.startedAt + 60_000L,
                    winnerId = P1,
                )
                repository.updateGameSession(finished)

                // THEN every query returns exactly that game
                repository.getGameSessionById(created.id).first() shouldBe finished
                repository.getAllGameSessions().first() shouldContainExactly listOf(finished)
                repository.getInProgressGame().first().shouldBeNull()
                repository.getCompletedGameCount().first() shouldBe 1
            }
        }

        "Should list games newest first, count the completed ones and delete one" {
            openDatabase()
            // GIVEN an old completed game, a newer one in progress and an abandoned one
            insertRow("00000000-0000-0000-0000-000000000001", status = "COMPLETED", startedAt = 1_000L)
            insertRow("00000000-0000-0000-0000-000000000002", status = "IN_PROGRESS", startedAt = 2_000L)
            insertRow("00000000-0000-0000-0000-000000000003", status = "ABANDONED", startedAt = 3_000L)

            // THEN the list is newest first, with one game in progress and one completed
            repository.getAllGameSessions().first().map { it.startedAt } shouldBe listOf(3_000L, 2_000L, 1_000L)
            repository.getInProgressGame().first()?.startedAt shouldBe 2_000L
            repository.getCompletedGameCount().first() shouldBe 1

            // WHEN the completed one is deleted
            repository.deleteGameSession(Uuid.parse("00000000-0000-0000-0000-000000000001"))

            // THEN it is gone from the list and the count
            repository.getAllGameSessions().first() shouldHaveSize 2
            repository.getCompletedGameCount().first() shouldBe 0
        }
    }

    "Stored format" - {
        "Should write the legs of every mode exactly as the frozen JSON" - {
            withData(nameFn = { it.config.gameMode.name }, STORED_GAMES) { game ->
                openDatabase()
                // GIVEN a game of this mode
                val created = repository.createGameSession(game.config)

                // WHEN its legs are saved
                repository.updateGameSession(created.copy(legs = game.legs))

                // THEN the stored text is the golden one: a renamed field or enum constant would change it
                rawRow(created.id).legsJson shouldBe game.legsJson
                rawRow(created.id).cricketSegments shouldBe game.cricketSegmentsJson
                rawRow(created.id).gameMode shouldBe game.config.gameMode.name
                rawRow(created.id).gameType shouldBe game.config.gameType.name
            }
        }

        "Should decode the frozen legs JSON of every mode" - {
            withData(nameFn = { it.config.gameMode.name }, STORED_GAMES) { game ->
                openDatabase()
                // GIVEN a row holding the JSON the current build writes
                insertRow(goodId.toString(), game)

                // THEN it decodes to the same legs and config
                val session = repository.getGameSessionById(goodId).first().shouldNotBeNull()
                session.legs shouldBe game.legs
                session.config shouldBe game.config
            }
        }

        "Should decode legs JSON written before defaults were encoded" - {
            withData(nameFn = { it.config.gameMode.name }, STORED_GAMES) { game ->
                openDatabase()
                // GIVEN a row saved by an earlier build, whose JSON leaves out every field equal to its default
                insertRow(
                    id = goodId.toString(),
                    game = game,
                    legsJson = game.legsJsonBeforeDefaults,
                    cricketSegments = game.cricketSegmentsJsonBeforeDefaults,
                )

                // THEN it decodes to the same legs and config: the missing fields get the defaults they had then
                val session = repository.getGameSessionById(goodId).first().shouldNotBeNull()
                session.legs shouldBe game.legs
                session.config shouldBe game.config
            }
        }

        "Should read a standard Cricket game's segments stored as an empty object before defaults were encoded" {
            openDatabase()
            // GIVEN an old standard Cricket game: its segments were the default, so `{}` was stored
            val cricket = STORED_GAMES.single { it.config.gameMode == GameMode.CRICKET }
            insertRow(
                id = goodId.toString(),
                game = cricket,
                gameType = GameType.CRICKET_REGULAR.name,
                cricketSegments = STANDARD_CRICKET_SEGMENTS_BEFORE_DEFAULTS,
            )

            // THEN it reads as 20 to 15 and the bull
            val session = repository.getGameSessionById(goodId).first().shouldNotBeNull()
            session.config.cricketSegments shouldBe CricketSegments(listOf(20, 19, 18, 17, 16, 15, 25))
        }

        "Should write a field that equals its default, so a later change of the default can't alter this game" {
            openDatabase()
            // GIVEN a new game: one empty leg, every field at its default
            val created = repository.createGameSession(GameConfig(GameType.CLASSIC_501, playerIds = listOf(P1)))

            // THEN the stored leg spells every field out
            rawRow(created.id).legsJson shouldBe
                """[{"turns":[],"winnerId":null,"cricketState":null,"checkoutPracticeState":null,"rouletteState":null}]"""
        }
    }

    "Undo on a game saved before defaults were encoded" - {
        "Should reopen the last turn, as it does on the same game played now" {
            openDatabase()
            // GIVEN a Parcheesi game with a knockout, as an earlier build stored it
            val config = GameConfig(GameType.CLASSIC_301, GameMode.PARCHEESI, playerIds = listOf(P1, P2))
            insertRow(
                id = goodId.toString(),
                game = StoredGame(config, emptyList(), "", ""),
                legsJson = PARCHEESI_GAME_PLAYED_BEFORE_DEFAULTS,
                status = GameStatus.IN_PROGRESS.name,
            )
            val stored = repository.getGameSessionById(goodId).first().shouldNotBeNull()

            // AND the same darts played through the current engine
            val turns = listOf(
                listOf(20 to Multiplier.SINGLE, 0 to Multiplier.SINGLE, 0 to Multiplier.SINGLE),
                listOf(10 to Multiplier.DOUBLE, 0 to Multiplier.SINGLE, 0 to Multiplier.SINGLE),
                listOf(19 to Multiplier.TRIPLE, 5 to Multiplier.SINGLE, 1 to Multiplier.SINGLE),
                listOf(20 to Multiplier.TRIPLE, 20 to Multiplier.TRIPLE, 25 to Multiplier.DOUBLE),
            )
            val fresh = GameSession(id = goodId, config = config, startedAt = stored.startedAt)
            val played = turns.fold(GameEngine.fromSession(fresh)) { engine, darts ->
                darts.fold(engine) { e, (segment, multiplier) -> e.addThrow(segment, multiplier).first }.endTurn().first
            }.toGameSession()

            // THEN the stored game is that game, phantom turn included
            stored shouldBe played
            stored.currentLeg.turns.count { it.isPhantom } shouldBe 1

            // WHEN Undo is pressed on the loaded game with no darts thrown
            val rewind = TurnRewind.undo(GameEngine.fromSession(stored))

            // THEN the last turn comes back with its three darts: the stored turns replayed to themselves
            val reopened = rewind.shouldNotBeNull().engine
            reopened.getCurrentPlayerId() shouldBe P2
            reopened.getCurrentTurnThrows().map { it.segment to it.multiplier } shouldBe turns.last()
            reopened.toGameSession().currentLeg.playerTurns shouldHaveSize 3

            // AND the game survives a save in the new format and Undo works on that too
            repository.updateGameSession(stored)
            rawRow(goodId).legsJson shouldContain """"isPhantom":false"""
            val resaved = repository.getGameSessionById(goodId).first().shouldNotBeNull()
            resaved shouldBe stored
            TurnRewind.undo(GameEngine.fromSession(resaved)).shouldNotBeNull()
        }
    }

    "Unreadable rows" - {
        data class BadRow(val what: String, val insert: () -> Unit)

        val badRows = listOf(
            BadRow("an unknown game type") { insertRow(badId.toString(), gameType = "CLASSIC_701") },
            BadRow("an unknown game mode") { insertRow(badId.toString(), gameMode = "SHANGHAI") },
            BadRow("an unknown status") { insertRow(badId.toString(), status = "PAUSED") },
            BadRow("a player id that is no UUID") { insertRow(badId.toString(), playerIds = "$P1,not-a-uuid") },
            BadRow("a winner id that is no UUID") { insertRow(badId.toString(), winnerId = "nobody") },
            BadRow("legs that are no JSON") { insertRow(badId.toString(), legsJson = "[{") },
            BadRow("legs with an unknown multiplier") {
                insertRow(
                    badId.toString(),
                    legsJson = STORED_GAMES.first().legsJson.replace("\"TRIPLE\"", "\"QUADRUPLE\""),
                )
            },
            BadRow("Cricket segments that are no JSON") { insertRow(badId.toString(), cricketSegments = "20,19") },
        )

        "Should leave the row out of the list and keep the readable games" - {
            withData(nameFn = { it.what }, badRows) { bad ->
                openDatabase()
                // GIVEN a readable game and a row with ${bad.what}
                insertRow(goodId.toString(), startedAt = 2_000L)
                bad.insert()

                // THEN the list holds the readable game only
                repository.getAllGameSessions().first().map { it.id } shouldBe listOf(goodId)
                // AND the unreadable one reads as missing by id, while the readable one is found
                repository.getGameSessionById(badId).first().shouldBeNull()
                repository.getGameSessionById(goodId).first()?.id shouldBe goodId
            }
        }

        "Should skip a row whose own id is no UUID" {
            openDatabase()
            // GIVEN a readable game and a row with a broken id
            insertRow(goodId.toString())
            insertRow("not-a-uuid")

            // THEN the list holds the readable game only
            repository.getAllGameSessions().first().map { it.id } shouldBe listOf(goodId)
        }

        "Should offer the newest readable game in progress to resume" {
            openDatabase()
            // GIVEN a readable game in progress and a newer unreadable one
            insertRow(goodId.toString(), status = "IN_PROGRESS", startedAt = 1_000L)
            insertRow(badId.toString(), status = "IN_PROGRESS", startedAt = 2_000L, gameMode = "SHANGHAI")

            // THEN the readable one is the game in progress
            repository.getInProgressGame().first()?.id shouldBe goodId
        }

        "Should report no game in progress when the only one is unreadable" {
            openDatabase()
            // GIVEN one unreadable game in progress
            insertRow(badId.toString(), status = "IN_PROGRESS", legsJson = "[{")

            // THEN there is nothing to resume, and nothing fails
            repository.getInProgressGame().first().shouldBeNull()
        }

        "Should log the skipped row, from the decode dispatcher and not the collector's thread" {
            openDatabase()
            // GIVEN a repository decoding on its own thread, and a log writer that records where each line is written
            val decodeThread = Executors.newSingleThreadExecutor { Thread(it, "decode-thread") }
            val logged = CopyOnWriteArrayList<Triple<Severity, String, String>>()
            Logger.setLogWriters(
                object : LogWriter() {
                    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
                        logged += Triple(severity, message, Thread.currentThread().name)
                    }
                },
            )
            try {
                val decodingRepository = GameRepositoryImpl(database, decodeThread.asCoroutineDispatcher())
                insertRow(badId.toString(), status = "IN_PROGRESS", gameMode = "SHANGHAI")

                // WHEN each query that decodes games meets the unreadable row
                decodingRepository.getAllGameSessions().first()
                decodingRepository.getGameSessionById(badId).first()
                decodingRepository.getInProgressGame().first()

                // THEN each logged an error naming the row, and all three decoded on the decode dispatcher
                val skipped = logged.filter { it.first == Severity.Error }
                skipped shouldHaveSize 3
                skipped.forEach { (_, message, thread) ->
                    message shouldContain badId.toString()
                    thread shouldStartWith "decode-thread"
                }
            } finally {
                Logger.setLogWriters(platformLogWriter())
                decodeThread.shutdown()
            }
        }
    }
})
