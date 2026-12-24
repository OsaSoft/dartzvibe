package cloud.osasoft.dartzvibe.data.repository

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.util.currentTimeMillis
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Fake implementation of GameRepository for testing purposes.
 */
@OptIn(ExperimentalUuidApi::class)
class FakeGameRepository : GameRepository {

    private val sessions = MutableStateFlow<Map<Uuid, GameSession>>(emptyMap())

    /** Number of times the whole history was asked for: screens that only need a count must not collect it. */
    var allGameSessionsCollections = 0
        private set

    override fun getAllGameSessions(): Flow<List<GameSession>> = flow {
        allGameSessionsCollections++
        emitAll(sessions.map { it.values.toList().sortedByDescending { s -> s.startedAt } })
    }

    override fun getGameSessionById(id: Uuid): Flow<GameSession?> = sessions.map { it[id] }

    // The most recently started one, as the SQL query orders them
    override fun getInProgressGame(): Flow<GameSession?> = sessions.map { map ->
        map.values.filter { it.status == GameStatus.IN_PROGRESS }.maxByOrNull { it.startedAt }
    }

    override fun getCompletedGameCount(): Flow<Int> = sessions.map { map ->
        map.values.count { it.status == GameStatus.COMPLETED }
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
        sessions.value = sessions.value + (session.id to session)
        return session
    }

    /** When set, the next update suspends until it completes, so tests can hold one save in flight. */
    var updateGate: CompletableDeferred<Unit>? = null

    /** While set, every update fails with it (after the gate, if any), as a full disk or a locked database would. */
    var updateError: Throwable? = null

    /** While set, every delete fails with it. */
    var deleteError: Throwable? = null

    /** Number of completed updateGameSession calls. */
    var updateCount = 0
        private set

    override suspend fun updateGameSession(session: GameSession) {
        val gate = updateGate
        updateGate = null
        gate?.await()
        updateError?.let { throw it }
        sessions.value = sessions.value + (session.id to session)
        updateCount++
    }

    override suspend fun deleteGameSession(id: Uuid) {
        deleteError?.let { throw it }
        sessions.value = sessions.value - id
    }

    // Test helpers
    fun clear() {
        sessions.value = emptyMap()
    }

    fun getSessionCount(): Int = sessions.value.size

    suspend fun insertSession(session: GameSession) {
        sessions.value = sessions.value + (session.id to session)
    }
}
