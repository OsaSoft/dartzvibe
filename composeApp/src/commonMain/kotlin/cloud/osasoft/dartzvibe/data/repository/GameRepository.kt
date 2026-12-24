package cloud.osasoft.dartzvibe.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import cloud.osasoft.dartzvibe.data.local.DartzVibeDatabase
import cloud.osasoft.dartzvibe.data.model.CricketSegments
import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.util.currentTimeMillis
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.tatarka.inject.annotations.Inject
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Repository interface for GameSession data operations.
 */
@OptIn(ExperimentalUuidApi::class)
interface GameRepository {
    /** Every saved game, newest first. A game that can't be read is left out. */
    fun getAllGameSessions(): Flow<List<GameSession>>

    /** The game, or null when there is none with that id or it can't be read. */
    fun getGameSessionById(id: Uuid): Flow<GameSession?>

    /** The most recently started game that is still in progress and readable. */
    fun getInProgressGame(): Flow<GameSession?>

    /** How many games are completed, without reading them. */
    fun getCompletedGameCount(): Flow<Int>

    suspend fun createGameSession(config: GameConfig): GameSession

    suspend fun updateGameSession(session: GameSession)

    suspend fun deleteGameSession(id: Uuid)
}

/**
 * SQLDelight implementation of GameRepository.
 *
 * `mapToList(Dispatchers.IO)` moves only the query off the collector's thread. Turning rows into [GameSession]s decodes
 * each game's legs JSON, so every flow ends with `flowOn(decodeDispatcher)`: the collectors are ScreenModels on the main
 * thread.
 */
@OptIn(ExperimentalUuidApi::class)
@Inject
class GameRepositoryImpl(
    private val database: DartzVibeDatabase,
    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : GameRepository {

    private val log = Logger.withTag("GameRepository")
    private val queries = database.gameSessionQueries

    // encodeDefaults: a field equal to its default is written too, so a default changed in a later build can't
    // silently change the games saved by this one. Rows from builds before this still lack those fields.
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun getAllGameSessions(): Flow<List<GameSession>> {
        log.d { "Fetching all game sessions" }
        return queries
            .selectAll()
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { list -> list.mapNotNull { it.toGameSessionOrNull() } }
            .flowOn(decodeDispatcher)
    }

    override fun getGameSessionById(id: Uuid): Flow<GameSession?> {
        log.d { "Fetching game session by id: $id" }
        return queries
            .selectById(id.toString())
            .asFlow()
            .mapToOneOrNull(Dispatchers.IO)
            .map { it?.toGameSessionOrNull() }
            .flowOn(decodeDispatcher)
    }

    override fun getInProgressGame(): Flow<GameSession?> {
        log.d { "Fetching in-progress game" }
        return queries
            .selectByStatus(GameStatus.IN_PROGRESS.name)
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { list -> list.firstNotNullOfOrNull { it.toGameSessionOrNull() } }
            .flowOn(decodeDispatcher)
    }

    override fun getCompletedGameCount(): Flow<Int> {
        log.d { "Counting completed games" }
        return queries
            .countCompleted()
            .asFlow()
            .mapToOne(Dispatchers.IO)
            .map { it.toInt() }
    }

    override suspend fun createGameSession(config: GameConfig): GameSession {
        val session = GameSession(
            id = Uuid.random(),
            config = config,
            legs = listOf(Leg()),
            currentLegIndex = 0,
            status = GameStatus.IN_PROGRESS,
            startedAt = currentTimeMillis(),
            finishedAt = null,
            winnerId = null,
        )

        log.d { "Creating game session: ${session.id}" }
        withContext(Dispatchers.IO) {
            queries.insert(
                id = session.id.toString(),
                gameType = session.config.gameType.name,
                gameMode = session.config.gameMode.name,
                doubleIn = if (session.config.doubleIn) 1L else 0L,
                doubleOut = if (session.config.doubleOut) 1L else 0L,
                playerIds = session.config.playerIds.joinToString(",") { it.toString() },
                legsToWin = session.config.legsToWin.toLong(),
                legsJson = json.encodeToString(session.legs),
                currentLegIndex = session.currentLegIndex.toLong(),
                status = session.status.name,
                startedAt = session.startedAt,
                finishedAt = session.finishedAt,
                winnerId = session.winnerId?.toString(),
                cricketSegments = config.cricketSegments?.let { json.encodeToString(it) },
                checkoutPracticeTargets = config.checkoutPracticeTargets?.let {
                    json.encodeToString(it)
                },
                rouletteTargetSegments = config.rouletteTargetSegments?.let {
                    json.encodeToString(it)
                },
                rouletteRounds = config.rouletteRounds?.toLong(),
                rouletteTargetScore = config.rouletteTargetScore?.toLong(),
            )
        }
        return session
    }

    override suspend fun updateGameSession(session: GameSession) {
        log.d { "Updating game session: ${session.id}" }
        withContext(Dispatchers.IO) {
            queries.update(
                legsJson = json.encodeToString(session.legs),
                currentLegIndex = session.currentLegIndex.toLong(),
                status = session.status.name,
                finishedAt = session.finishedAt,
                winnerId = session.winnerId?.toString(),
                id = session.id.toString(),
            )
        }
    }

    override suspend fun deleteGameSession(id: Uuid) {
        log.d { "Deleting game session: $id" }
        withContext(Dispatchers.IO) {
            queries.delete(id.toString())
        }
    }

    /**
     * One row that can't be read (an enum name or UUID this build doesn't know, undecodable JSON) must not take every
     * history screen down with it: it is logged and left out.
     */
    private fun cloud.osasoft.dartzvibe.data.local.GameSession.toGameSessionOrNull(): GameSession? = try {
        toGameSession()
    } catch (e: IllegalArgumentException) {
        // Enum.valueOf, Uuid.parse and SerializationException all are IllegalArgumentExceptions
        log.e(e) { "Skipping unreadable game session: $id" }
        null
    }

    private fun cloud.osasoft.dartzvibe.data.local.GameSession.toGameSession(): GameSession {
        val playerIdList = playerIds.split(",").map { Uuid.parse(it.trim()) }
        val legsList: List<Leg> = json.decodeFromString(legsJson)

        return GameSession(
            id = Uuid.parse(id),
            config = GameConfig(
                gameType = GameType.valueOf(gameType),
                gameMode = GameMode.valueOf(gameMode),
                doubleIn = doubleIn != 0L,
                doubleOut = doubleOut != 0L,
                playerIds = playerIdList,
                legsToWin = legsToWin.toInt(),
                cricketSegments = cricketSegments?.let { json.decodeFromString<CricketSegments>(it) },
                checkoutPracticeTargets = checkoutPracticeTargets?.let {
                    json.decodeFromString<List<Int>>(it)
                },
                rouletteTargetSegments = rouletteTargetSegments?.let {
                    json.decodeFromString<List<Int>>(it)
                },
                rouletteRounds = rouletteRounds?.toInt(),
                rouletteTargetScore = rouletteTargetScore?.toInt(),
            ),
            legs = legsList,
            currentLegIndex = currentLegIndex.toInt(),
            status = GameStatus.valueOf(status),
            startedAt = startedAt,
            finishedAt = finishedAt,
            winnerId = winnerId?.let { Uuid.parse(it) },
        )
    }
}
