package cloud.osasoft.dartzvibe.ui.screen.players

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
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
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.domain.achievements.AchievementStatus
import cloud.osasoft.dartzvibe.ui.screen.achievements.AchievementMedal
import cloud.osasoft.dartzvibe.ui.screen.achievements.AchievementProgressBar
import cloud.osasoft.dartzvibe.ui.screen.achievements.AchievementsScreen
import cloud.osasoft.dartzvibe.ui.screen.popFrom
import cloud.osasoft.dartzvibe.ui.screen.pushFrom
import cloud.osasoft.dartzvibe.ui.screen.statistics.SectionTitle
import cloud.osasoft.dartzvibe.ui.screen.statistics.StatCard
import cloud.osasoft.dartzvibe.ui.screen.statistics.StatRow
import cloud.osasoft.dartzvibe.ui.screen.statistics.StatisticsScreen
import cloud.osasoft.dartzvibe.ui.theme.AvatarColors
import cloud.osasoft.dartzvibe.util.formatDate
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A player's profile, opened from the Players list: their achievements on top, their statistics below. */
@OptIn(ExperimentalUuidApi::class)
class PlayerProfileScreen(
    private val playerId: Uuid,
) : Screen {

    // Unique per instance: the ScreenModel store is keyed by it, so a new screen never reuses an old model
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val playerRepository = LocalPlayerRepository.current
        val gameRepository = LocalGameRepository.current
        val screenModel = rememberPlayerProfileScreenModel(playerRepository, gameRepository, playerId)
        val state by screenModel.state.collectAsState()
        val navigator = LocalNavigator.currentOrThrow

        PlayerProfileContent(
            state = state,
            onBack = { navigator.popFrom(this@PlayerProfileScreen) },
            onEdit = { navigator.pushFrom(this@PlayerProfileScreen, AddEditPlayerScreen(playerId = playerId)) },
            onOpenAchievements = {
                navigator.pushFrom(this@PlayerProfileScreen, AchievementsScreen(playerId = playerId))
            },
            onOpenStatistics = { mode ->
                navigator.pushFrom(
                    this@PlayerProfileScreen,
                    StatisticsScreen(initialPlayerId = playerId, initialMode = mode),
                )
            },
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
fun Screen.rememberPlayerProfileScreenModel(
    playerRepository: PlayerRepository,
    gameRepository: GameRepository,
    playerId: Uuid,
): PlayerProfileScreenModel = rememberScreenModel {
    PlayerProfileScreenModel(playerRepository, gameRepository, playerId)
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerProfileContent(
    state: PlayerProfileState,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenStatistics: (GameMode) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.player?.name ?: "Player",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.player != null) {
                        IconButton(onClick = onEdit) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Edit player",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val player = state.player
            when {
                state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                state.error != null -> Text(
                    text = "Error: ${state.error}",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center),
                )

                player == null -> Text(
                    text = "Player not found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> ProfileBody(
                    player = player,
                    state = state,
                    onOpenAchievements = onOpenAchievements,
                    onOpenStatistics = onOpenStatistics,
                )
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun ProfileBody(
    player: Player,
    state: PlayerProfileState,
    onOpenAchievements: () -> Unit,
    onOpenStatistics: (GameMode) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        ProfileHeader(player)
        Spacer(modifier = Modifier.height(24.dp))

        SectionTitle("Achievements")
        AchievementsCard(
            unlocked = state.unlockedCount,
            total = state.achievements.size,
            recent = state.recentAchievements,
            onOpen = onOpenAchievements,
        )
        Spacer(modifier = Modifier.height(24.dp))

        SectionTitle("Statistics")
        StatRow {
            StatCard("Games", state.gamesPlayed.toString(), Modifier.weight(1f), Alignment.Start)
            StatCard("Wins", state.wins.toString(), Modifier.weight(1f), Alignment.Start)
        }
        Spacer(modifier = Modifier.height(16.dp))
        if (state.modes.isEmpty()) {
            Text(
                text = "No completed games yet",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            ModesCard(modes = state.modes, onOpenStatistics = onOpenStatistics)
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun ProfileHeader(player: Player) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(AvatarColors.getColor(player.avatarColor)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = player.name.first().uppercase(),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = player.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            player.nickname?.let { nickname ->
                Text(
                    text = "\"$nickname\"",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun AchievementsCard(
    unlocked: Int,
    total: Int,
    recent: List<AchievementStatus>,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.clickable(onClickLabel = "View all achievements", role = Role.Button) { onOpen() },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp),
            ) {
                AchievementMedal(unlocked = unlocked > 0, size = 48.dp)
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
            if (recent.isEmpty()) {
                Text(
                    text = "Play a game to start unlocking achievements",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
            } else {
                recent.forEach { status -> RecentAchievementRow(status) }
            }
            HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "View all achievements",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun RecentAchievementRow(status: AchievementStatus) {
    val unlockedAt = status.unlockedAt
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        AchievementMedal(unlocked = true, size = 32.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = status.achievement.title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (unlockedAt != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = formatDate(unlockedAt),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun ModesCard(
    modes: List<ModeSummary>,
    onOpenStatistics: (GameMode) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        modes.forEachIndexed { index, summary ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ModeRow(summary = summary, onClick = { onOpenStatistics(summary.mode) })
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
private fun ModeRow(
    summary: ModeSummary,
    onClick: () -> Unit,
) {
    val games = if (summary.gamesPlayed == 1) "1 game" else "${summary.gamesPlayed} games"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${summary.mode.displayName} statistics", role = Role.Button) { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = summary.mode.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = games,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = summary.metricDisplay,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary.metricLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
