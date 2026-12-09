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
import kotlinx.coroutines.flow.Flow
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
    /** The player shown: the fixed one, or the one picked in the player selector. */
    val player: Player? = null,
    /** Everyone to choose from when the screen has a player selector (opened from Home), else empty. */
    val players: List<Player> = emptyList(),
    /** True when the screen was opened without a player (from Home) and shows a player selector. */
    val canPickPlayer: Boolean = false,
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
    /** The player to show, or null to show a player selector that starts on the first player (opened from Home). */
    private val playerId: Uuid?,
    /** Where achievements are evaluated over every saved game, off the main thread. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ScreenModel {

    private val log = Logger.withTag("AchievementsScreenModel")

    // A selector screen shows its (empty) selector from the first frame, so it doesn't pop in once loaded
    private val _state = MutableStateFlow(AchievementsState(canPickPlayer = playerId == null))
    val state: StateFlow<AchievementsState> = _state.asStateFlow()

    // Only used with a player selector: the player picked there, or null for the first one
    private val selectedPlayerId = MutableStateFlow<Uuid?>(null)

    init {
        val states = if (playerId != null) fixedPlayerStates(playerId) else pickedPlayerStates()
        states.flowOn(computeDispatcher).onEach { newState ->
            _state.update { newState }
        }.catch { e ->
            log.e(e) { "Error loading achievements" }
            _state.update { it.copy(isLoading = false, error = e.message) }
        }.launchIn(screenModelScope)
    }

    /** Shows another player's achievements; only meaningful when the screen has a player selector. */
    fun selectPlayer(id: Uuid) {
        selectedPlayerId.value = id
    }

    private fun fixedPlayerStates(playerId: Uuid): Flow<AchievementsState> = combine(
        playerRepository.getPlayerById(playerId),
        gameRepository.getAllGameSessions(),
    ) { player, games ->
        AchievementsState(
            player = player,
            achievements = AchievementEvaluator.evaluate(playerId, games),
            isLoading = false,
        )
    }

    // A picked player who gets deleted falls back to the first one; with no players the list stays empty.
    private fun pickedPlayerStates(): Flow<AchievementsState> = combine(
        playerRepository.getAllPlayers(),
        gameRepository.getAllGameSessions(),
        selectedPlayerId,
    ) { players, games, selectedId ->
        val player = players.find { it.id == selectedId } ?: players.firstOrNull()
        AchievementsState(
            player = player,
            players = players,
            canPickPlayer = true,
            achievements = player?.let { AchievementEvaluator.evaluate(it.id, games) } ?: emptyList(),
            isLoading = false,
        )
    }
}
