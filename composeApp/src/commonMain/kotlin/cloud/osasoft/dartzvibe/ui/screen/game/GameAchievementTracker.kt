package cloud.osasoft.dartzvibe.ui.screen.game

import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.domain.achievements.Achievement
import cloud.osasoft.dartzvibe.domain.achievements.AchievementEvaluator
import cloud.osasoft.dartzvibe.domain.game.GameEngine
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * What the running game unlocks, for [ActiveGameScreenModel]. It owns the achievement baseline and the set this game
 * has already celebrated ([newAchievements] adds to it); the model owns the queue on screen
 * (`ActiveGameState.celebrations`) and the results list (`gameAchievements`).
 */
@OptIn(ExperimentalUuidApi::class)
internal class GameAchievementTracker(
    private val gameRepository: GameRepository,
    /** Where the achievement baseline (every saved game, evaluated per player) is computed, off the main thread. */
    private val computeDispatcher: CoroutineDispatcher,
) {
    private val log = Logger.withTag("ActiveGameScreenModel")

    // Achievements: the players' other games and what each had unlocked before this game (null until loaded; nothing
    // celebrates before that), and what this game has already celebrated (kept after an undo, so a re-earned
    // achievement doesn't celebrate twice)
    private var achievementBaseline: AchievementBaseline? = null
    private var celebrated: Map<Uuid, Set<Achievement>> = emptyMap()

    private class AchievementBaseline(
        val history: List<GameSession>,
        val unlockedBeforeGame: Map<Uuid, Set<Achievement>>,
    )

    /**
     * Loads what each player had unlocked before this game. A resumed game's own achievements so far count as
     * celebrated, so they don't show again on the next dart.
     */
    suspend fun loadAchievementBaseline(session: GameSession) {
        try {
            val players = session.config.playerIds
            val (baseline, alreadyEarned) = withContext(computeDispatcher) {
                val history = gameRepository.getAllGameSessions().first().filter { it.id != session.id }
                val unlocked = players.associateWith { AchievementEvaluator.unlocked(it, history) }
                val earned = players.associateWith { playerId ->
                    AchievementEvaluator.newlyUnlocked(
                        playerId = playerId,
                        history = history,
                        live = session,
                        alreadyUnlocked = unlocked[playerId].orEmpty(),
                    ).toSet()
                }
                AchievementBaseline(history, unlocked) to earned
            }
            achievementBaseline = baseline
            celebrated = alreadyEarned
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Achievements are a bonus: a failure here must never stop the game
            log.e(e) { "Error loading achievements" }
        }
    }

    /** Every achievement [live] unlocks that hasn't been shown yet, now counted as celebrated. */
    fun newAchievements(live: GameSession): List<AchievementUnlock> {
        val baseline = achievementBaseline ?: return emptyList()
        val unlocks = live.config.playerIds.flatMap { playerId ->
            AchievementEvaluator.newlyUnlocked(
                playerId = playerId,
                history = baseline.history,
                live = live,
                alreadyUnlocked = baseline.unlockedBeforeGame[playerId].orEmpty() + celebrated[playerId].orEmpty(),
            ).map { AchievementUnlock(playerId, it) }
        }
        if (unlocks.isEmpty()) return emptyList()
        celebrated = celebrated + unlocks.groupBy { it.playerId }.mapValues { (playerId, new) ->
            celebrated[playerId].orEmpty() + new.map { it.achievement }
        }
        return unlocks
    }

    /** Everything the finished game [finished] unlocked, whether or not it was celebrated mid-game. */
    fun achievementsOfGame(finished: GameSession): List<AchievementUnlock> {
        val baseline = achievementBaseline ?: return emptyList()
        return finished.config.playerIds.flatMap { playerId ->
            AchievementEvaluator.newlyUnlocked(
                playerId = playerId,
                history = baseline.history,
                live = finished,
                alreadyUnlocked = baseline.unlockedBeforeGame[playerId].orEmpty(),
            ).map { AchievementUnlock(playerId, it) }
        }
    }

    /**
     * Per player of the [queued] celebrations, what the rewound game [live] still earns; null when there is nothing to
     * check (nothing queued, or the baseline hasn't loaded).
     */
    fun stillEarned(queued: List<AchievementUnlock>, live: GameSession): Map<Uuid, Set<Achievement>>? {
        val baseline = achievementBaseline ?: return null
        if (queued.isEmpty()) return null
        return queued.map { it.playerId }.distinct().associateWith { playerId ->
            AchievementEvaluator.newlyUnlocked(
                playerId = playerId,
                history = baseline.history,
                live = live,
                alreadyUnlocked = baseline.unlockedBeforeGame[playerId].orEmpty(),
            ).toSet()
        }
    }

    /** [engine]'s session with the turn in progress appended, for evaluating achievements (never saved). */
    fun liveSession(engine: GameEngine, isBust: Boolean = false): GameSession {
        val playerId = engine.getCurrentPlayerId()
        return AchievementEvaluator.withTurnInProgress(
            session = engine.toGameSession(),
            playerId = playerId,
            throws = engine.getCurrentTurnThrows(),
            scoreBeforeTurn = engine.getPlayerScore(playerId),
            scoreAfterTurn = engine.getCurrentPlayerScore(),
            isBust = isBust,
        )
    }
}
