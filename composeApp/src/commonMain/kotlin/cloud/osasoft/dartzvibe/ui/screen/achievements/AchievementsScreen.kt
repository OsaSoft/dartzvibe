package cloud.osasoft.dartzvibe.ui.screen.achievements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cloud.osasoft.dartzvibe.LocalGameRepository
import cloud.osasoft.dartzvibe.LocalPlayerRepository
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.AchievementStatus
import cloud.osasoft.dartzvibe.ui.screen.gamedetail.GameDetailScreen
import cloud.osasoft.dartzvibe.ui.screen.popFrom
import cloud.osasoft.dartzvibe.ui.screen.pushFrom
import cloud.osasoft.dartzvibe.ui.screen.statistics.PlayerSelector
import cloud.osasoft.dartzvibe.util.formatDate
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * One player's achievements: unlocked ones with the date and a link to the game, locked ones with progress.
 * Without a [playerId] (opened from Home) it shows a player selector that starts on the first player.
 */
@OptIn(ExperimentalUuidApi::class)
class AchievementsScreen(
    private val playerId: Uuid? = null,
) : Screen {

    // Unique per instance: the ScreenModel store is keyed by it, so a new screen never reuses an old model
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val playerRepository = LocalPlayerRepository.current
        val gameRepository = LocalGameRepository.current
        val screenModel = rememberAchievementsScreenModel(playerRepository, gameRepository, playerId)
        val state by screenModel.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow

        AchievementsContent(
            state = state,
            onBack = { navigator.popFrom(this@AchievementsScreen) },
            onSelectPlayer = screenModel::selectPlayer,
            onOpenGame = { gameId -> navigator.pushFrom(this@AchievementsScreen, GameDetailScreen(gameId)) },
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
fun Screen.rememberAchievementsScreenModel(
    playerRepository: PlayerRepository,
    gameRepository: GameRepository,
    playerId: Uuid?,
): AchievementsScreenModel = rememberScreenModel {
    AchievementsScreenModel(playerRepository, gameRepository, playerId)
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalUuidApi::class)
@Composable
fun AchievementsContent(
    state: AchievementsState,
    onBack: () -> Unit,
    onOpenGame: (Uuid) -> Unit,
    onSelectPlayer: (Uuid) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Achievements")
                        // With the player selector the name is already below the bar
                        state.player?.takeUnless { state.canPickPlayer }?.let { player ->
                            Text(
                                text = player.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Outside the loading/content switch, so it stays put while the list below changes player
            // Hidden with no players to pick (all deleted while this screen sat in the back stack)
            if (state.canPickPlayer && (state.isLoading || state.players.isNotEmpty())) {
                PlayerSelector(
                    players = state.players,
                    selectedPlayer = state.player,
                    onSelectPlayer = onSelectPlayer,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 12.dp),
                )
                // The list scrolls under the pinned selector; the divider marks where it's cut
                HorizontalDivider()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                    state.error != null -> Text(
                        text = "Error: ${state.error}",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    state.canPickPlayer && state.player == null -> Text(
                        text = "No players yet",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    // Keyed by player, so a newly picked player's list starts at the top, on their summary
                    else -> key(state.player?.id) { AchievementList(state = state, onOpenGame = onOpenGame) }
                }
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
private fun AchievementList(
    state: AchievementsState,
    onOpenGame: (Uuid) -> Unit,
) {
    val byCategory = state.achievements.groupBy { it.achievement.category }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "summary") {
            SummaryCard(unlocked = state.unlockedCount, total = state.achievements.size)
        }
        byCategory.forEach { (category, statuses) ->
            item(key = "header-${category.name}") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 4.dp),
                ) {
                    Text(
                        text = category.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${statuses.count { it.isUnlocked }} / ${statuses.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(statuses, key = { it.achievement.name }) { status ->
                AchievementRow(status = status, onOpenGame = onOpenGame)
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun SummaryCard(
    unlocked: Int,
    total: Int,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
        ) {
            AchievementMedal(unlocked = true, size = 48.dp)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$unlocked of $total unlocked",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                AchievementProgressBar(
                    progress = if (total > 0) unlocked.toFloat() / total else 0f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
private fun AchievementRow(
    status: AchievementStatus,
    onOpenGame: (Uuid) -> Unit,
) {
    val achievement = status.achievement
    val sessionId = status.sessionId
    val unlockedAt = status.unlockedAt
    val stateText = when {
        unlockedAt != null -> "Unlocked ${formatDate(unlockedAt)}"
        achievement.goal > 1 -> "${status.progress} / ${achievement.goal}"
        else -> "Locked"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = if (status.isUnlocked) 2.dp else 0.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (sessionId != null) {
                        Modifier.clickable(onClickLabel = "Open game", role = Role.Button) { onOpenGame(sessionId) }
                    } else {
                        Modifier
                    },
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = "${achievement.title}. ${achievement.description}. $stateText"
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            AchievementMedal(unlocked = status.isUnlocked)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = achievement.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = achievement.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (!status.isUnlocked && achievement.goal > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AchievementProgressBar(
                            progress = status.progress.toFloat() / achievement.goal,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stateText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        text = stateText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
