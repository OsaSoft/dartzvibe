package cloud.osasoft.dartzvibe.ui.screen.players

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.model.StatisticsFilter
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.AchievementEvaluator
import cloud.osasoft.dartzvibe.domain.achievements.AchievementStatus
import cloud.osasoft.dartzvibe.domain.achievements.isWonAgainstOpponents
import cloud.osasoft.dartzvibe.domain.statistics.StatisticsCalculator
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** One mode's line on the profile: how many games the player completed and the mode's headline metric. */
data class ModeSummary(
    val mode: GameMode,
    val gamesPlayed: Int,
    val metricLabel: String,
    val metricDisplay: String,
)

data class PlayerProfileState(
    val player: Player? = null,
    /** Every achievement in catalog order. */
    val achievements: List<AchievementStatus> = emptyList(),
    /** Completed games in every mode. */
    val gamesPlayed: Int = 0,
    /** Completed games won against an opponent: solo games never count, as for achievements. */
    val wins: Int = 0,
    /** One entry per mode with at least one completed game, in [GameMode] order. */
    val modes: List<ModeSummary> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
) {
    val unlockedCount: Int get() = achievements.count { it.isUnlocked }

    /** The most recently unlocked achievements, newest first. */
    val recentAchievements: List<AchievementStatus>
        get() = achievements.filter { it.isUnlocked }.sortedByDescending { it.unlockedAt }.take(RECENT_ACHIEVEMENTS)

    companion object {
        const val RECENT_ACHIEVEMENTS = 3
    }
}

/** A player's profile: their achievements and their statistics across every mode. */
@OptIn(ExperimentalUuidApi::class)
class PlayerProfileScreenModel(
    private val playerRepository: PlayerRepository,
    private val gameRepository: GameRepository,
    private val playerId: Uuid,
    /** Where achievements and statistics are computed over every saved game, off the main thread. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ScreenModel {

    private val log = Logger.withTag("PlayerProfileScreenModel")
    private val calculator = StatisticsCalculator()

    private val _state = MutableStateFlow(PlayerProfileState())
    val state: StateFlow<PlayerProfileState> = _state.asStateFlow()

    init {
        combine(
            playerRepository.getPlayerById(playerId).distinctUntilChanged(),
            gameRepository.getAllGameSessions(),
        ) { player, games ->
            val modes = GameMode.entries.mapNotNull { mode ->
                val stats = calculator.calculatePlayerStatistics(
                    playerId = playerId,
                    games = games,
                    // Other players' names only label game references, which the profile doesn't show
                    players = listOfNotNull(player),
                    filter = StatisticsFilter(gameMode = mode),
                )
                val modeStats = stats.modeStats
                if (stats.gamesPlayed == 0 || modeStats == null) {
                    null
                } else {
                    ModeSummary(
                        mode = mode,
                        gamesPlayed = stats.gamesPlayed,
                        metricLabel = modeStats.primaryMetricLabel,
                        metricDisplay = modeStats.primaryMetricDisplay,
                    )
                }
            }
            PlayerProfileState(
                player = player,
                achievements = AchievementEvaluator.evaluate(playerId, games),
                gamesPlayed = modes.sumOf { it.gamesPlayed },
                wins = games.count { it.isWonAgainstOpponents(playerId) },
                modes = modes,
                isLoading = false,
            )
        }.flowOn(computeDispatcher).onEach { newState ->
            _state.value = newState
        }.catch { e ->
            log.e(e) { "Error loading player profile" }
            _state.value = _state.value.copy(isLoading = false, error = e.message)
        }.launchIn(screenModelScope)
    }
}
