package cloud.osasoft.dartzvibe.ui.screen.achievements

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.AchievementEvaluator
import cloud.osasoft.dartzvibe.domain.achievements.AchievementStatus
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class AchievementsState(
    val player: Player? = null,
    /** Every achievement in catalog order (grouped by category). */
    val achievements: List<AchievementStatus> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
) {
    val unlockedCount: Int get() = achievements.count { it.isUnlocked }
}

@OptIn(ExperimentalUuidApi::class)
class AchievementsScreenModel(
    private val playerRepository: PlayerRepository,
    private val gameRepository: GameRepository,
    private val playerId: Uuid,
    /** Where achievements are evaluated over every saved game, off the main thread. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ScreenModel {

    private val log = Logger.withTag("AchievementsScreenModel")

    private val _state = MutableStateFlow(AchievementsState())
    val state: StateFlow<AchievementsState> = _state.asStateFlow()

    init {
        combine(
            playerRepository.getPlayerById(playerId),
            gameRepository.getAllGameSessions(),
        ) { player, games ->
            AchievementsState(
                player = player,
                achievements = AchievementEvaluator.evaluate(playerId, games),
                isLoading = false,
            )
        }.flowOn(computeDispatcher).onEach { newState ->
            _state.update { newState }
        }.catch { e ->
            log.e(e) { "Error loading achievements" }
            _state.update { it.copy(isLoading = false, error = e.message) }
        }.launchIn(screenModelScope)
    }
}
