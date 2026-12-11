package cloud.osasoft.dartzvibe.ui.screen.players

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cloud.osasoft.dartzvibe.LocalGameRepository
import cloud.osasoft.dartzvibe.LocalPlayerRepository
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.Achievement
import cloud.osasoft.dartzvibe.ui.screen.achievements.AchievementMedal
import cloud.osasoft.dartzvibe.ui.screen.achievements.AchievementsScreen
import cloud.osasoft.dartzvibe.ui.screen.game.NewGameScreen
import cloud.osasoft.dartzvibe.ui.screen.popFrom
import cloud.osasoft.dartzvibe.ui.screen.pushFrom
import cloud.osasoft.dartzvibe.ui.theme.AvatarColors
import cloud.osasoft.dartzvibe.ui.theme.dialogTextButtonColors
import kotlin.uuid.ExperimentalUuidApi

@OptIn(ExperimentalUuidApi::class)
class PlayerListScreen(
    private val fromNewGame: Boolean = false,
) : Screen {

    // Unique per instance: the ScreenModel store is keyed by it, so a new screen never reuses an old model
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val playerRepository = LocalPlayerRepository.current
        val gameRepository = LocalGameRepository.current
        val screenModel = rememberPlayerListScreenModel(playerRepository, gameRepository)
        val state by screenModel.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow

        PlayerListContent(
            state = state,
            showNewGameHint = fromNewGame,
            onBack = { navigator.popFrom(this@PlayerListScreen) },
            onAddPlayer = { navigator.pushFrom(this@PlayerListScreen, AddEditPlayerScreen()) },
            onOpenPlayer = { player ->
                navigator.pushFrom(this@PlayerListScreen, PlayerProfileScreen(playerId = player.id))
            },
            onEditPlayer = { player ->
                navigator.pushFrom(this@PlayerListScreen, AddEditPlayerScreen(playerId = player.id))
            },
            onOpenAchievements = { player ->
                navigator.pushFrom(this@PlayerListScreen, AchievementsScreen(playerId = player.id))
            },
            onDeletePlayer = { screenModel.showDeleteConfirmation(it) },
            onConfirmDelete = { screenModel.confirmDeletePlayer() },
            onDismissDelete = { screenModel.dismissDeleteConfirmation() },
            onNewGame = { navigator.pushFrom(this@PlayerListScreen, NewGameScreen()) },
        )
    }
}

@Composable
fun Screen.rememberPlayerListScreenModel(
    playerRepository: PlayerRepository,
    gameRepository: GameRepository,
): PlayerListScreenModel = rememberScreenModel { PlayerListScreenModel(playerRepository, gameRepository) }

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalUuidApi::class)
@Composable
fun PlayerListContent(
    state: PlayerListState,
    showNewGameHint: Boolean = false,
    onBack: () -> Unit,
    onAddPlayer: () -> Unit,
    onOpenPlayer: (Player) -> Unit,
    onEditPlayer: (Player) -> Unit,
    onOpenAchievements: (Player) -> Unit = {},
    onDeletePlayer: (Player) -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onNewGame: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Players") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onNewGame,
                        enabled = state.players.size >= 1,
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "New Game",
                            tint = if (state.players.size >= 1) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.5f)
                            },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddPlayer,
                containerColor = MaterialTheme.colorScheme.primary,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Player")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (showNewGameHint) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Add at least one player, then tap ▶ to start your game.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    state.isLoading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    state.error != null -> {
                        Text(
                            text = "Error: ${state.error}",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    state.players.isEmpty() -> {
                        EmptyPlayersMessage(
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.players, key = { it.id }) { player ->
                                PlayerCard(
                                    player = player,
                                    unlockedAchievements = state.unlockedAchievements[player.id] ?: 0,
                                    onOpen = { onOpenPlayer(player) },
                                    onEdit = { onEditPlayer(player) },
                                    onOpenAchievements = { onOpenAchievements(player) },
                                    onDelete = { onDeletePlayer(player) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    state.playerToDelete?.let { player ->
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text("Delete Player") },
            text = { Text("Are you sure you want to delete ${player.name}? This will also delete their statistics.") },
            confirmButton = {
                TextButton(onClick = onConfirmDelete, colors = dialogTextButtonColors()) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete, colors = dialogTextButtonColors()) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
fun PlayerCard(
    player: Player,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    unlockedAchievements: Int = 0,
    onOpenAchievements: () -> Unit = {},
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "Open profile") { onOpen() }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Avatar
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(AvatarColors.getColor(player.avatarColor)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = player.name.first().uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            // Name and nickname
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = player.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                player.nickname?.let { nickname ->
                    Text(
                        text = "\"$nickname\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AssistChip(
                    onClick = onOpenAchievements,
                    label = { Text("$unlockedAchievements / ${Achievement.entries.size}") },
                    leadingIcon = { AchievementMedal(unlocked = unlockedAchievements > 0, size = 20.dp) },
                    modifier = Modifier.semantics {
                        contentDescription =
                            "Achievements: $unlockedAchievements of ${Achievement.entries.size} unlocked"
                    },
                )
            }

            // Actions
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = "Edit",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
fun EmptyPlayersMessage(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Default.Person,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.outline,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "No players yet",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Tap + to add your first player",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}
