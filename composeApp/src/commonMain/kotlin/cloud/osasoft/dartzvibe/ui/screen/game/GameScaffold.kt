package cloud.osasoft.dartzvibe.ui.screen.game

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cloud.osasoft.dartzvibe.data.model.AppSettingsData
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.domain.game.TurnResult
import cloud.osasoft.dartzvibe.ui.screen.game.components.GameAchievementsSummary
import cloud.osasoft.dartzvibe.ui.screen.game.components.ScoreboardModeIcon
import cloud.osasoft.dartzvibe.ui.screen.game.components.WinDialogCard
import cloud.osasoft.dartzvibe.ui.screen.game.components.WinDialogLayer
import cloud.osasoft.dartzvibe.ui.screen.game.components.WinDialogScrim
import dartzvibe.composeapp.generated.resources.Res
import dartzvibe.composeapp.generated.resources.forever_alone_bw
import org.jetbrains.compose.resources.painterResource
import kotlin.uuid.ExperimentalUuidApi

/** The normal game screen: top bar, header and input, with the win dialog drawn over it. */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
internal fun GameScaffold(
    state: ActiveGameState,
    settings: AppSettingsData,
    showWinDialog: Boolean,
    headerHeightPx: MutableIntState,
    freeBelowInputPx: MutableIntState,
    scrollState: ScrollState,
    onMultiplierChange: (Multiplier) -> Unit,
    onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
    onMiss: () -> Unit,
    onUndo: () -> Unit,
    onUndoWin: () -> Unit,
    onEndTurn: () -> Unit,
    onContinueLegWon: () -> Unit,
    onDismissGameComplete: () -> Unit,
    onSettings: () -> Unit,
    onScoreboardModeChange: (Boolean) -> Unit,
    onAbandon: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            WinDialogDimmed(showWinDialog) {
                GameTopBar(
                    state = state,
                    scoreboardMode = settings.scoreboardMode,
                    onBack = onBack,
                    onSettings = onSettings,
                    onScoreboardModeChange = onScoreboardModeChange,
                    onAbandon = onAbandon,
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            GameBody(
                state = state,
                settings = settings,
                scrollState = scrollState,
                onHeaderHeight = { headerHeightPx.intValue = it },
                onFreeBelowInput = { freeBelowInputPx.intValue = minOf(freeBelowInputPx.intValue, it) },
                onMultiplierChange = onMultiplierChange,
                onScoreSelect = onScoreSelect,
                onMiss = onMiss,
                onUndo = onUndo,
                onEndTurn = onEndTurn,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    // TalkBack stays in the dialog, as it did in its window
                    .then(if (showWinDialog) Modifier.clearAndSetSemantics { } else Modifier),
            )
            if (showWinDialog) {
                WinDialogScrim(modifier = Modifier.fillMaxSize())
                val density = LocalDensity.current
                val topInsetPx = with(density) { padding.calculateTopPadding().roundToPx() }
                WinDialogLayer(
                    anchorPx = { topInsetPx + headerHeightPx.intValue - scrollState.value },
                    topInsetPx = topInsetPx,
                    bottomInsetPx = with(density) { padding.calculateBottomPadding().roundToPx() },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    WinDialog(
                        state = state,
                        onContinueLegWon = onContinueLegWon,
                        onDismissGameComplete = onDismissGameComplete,
                        onUndoWin = onUndoWin,
                    )
                }
            }
        }
    }
}

/** [content] under a [WinDialogScrim] while [dimmed]: the top bar, so it reads as under the win dialog too. */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun WinDialogDimmed(
    dimmed: Boolean,
    content: @Composable () -> Unit,
) {
    Box(modifier = if (dimmed) Modifier.clearAndSetSemantics { } else Modifier) {
        content()
        if (dimmed) WinDialogScrim(modifier = Modifier.matchParentSize())
    }
}

/**
 * The leg-won, game-over or results card for [state], drawn in the screen (see `WinDialog.kt`). Undo shows only
 * while the stored leg can be rewound.
 */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
private fun WinDialog(
    state: ActiveGameState,
    onContinueLegWon: () -> Unit,
    onDismissGameComplete: () -> Unit,
    onUndoWin: () -> Unit,
) {
    val undoWin = onUndoWin.takeIf { state.canUndoWin }
    if (state.showLegWonDialog) {
        val result = state.lastTurnResult as? TurnResult.LegWon
        val winnerName = result?.let { state.getPlayer(it.winnerId)?.name } ?: "Player"
        WinDialogCard(
            title = "Leg Won!",
            confirmLabel = "Continue",
            onConfirm = onContinueLegWon,
            onUndo = undoWin,
        ) {
            Text("$winnerName wins the leg!", style = MaterialTheme.typography.bodyMedium)
        }
    } else if (state.isRoulette) {
        // Final scores and winner come from the state after the last turn; the screen behind keeps the round
        WinDialogCard(
            title = "Roulette Complete!",
            confirmLabel = "Finish",
            onConfirm = onDismissGameComplete,
            onUndo = undoWin,
        ) {
            RouletteResults(state = state.resultState)
            GameAchievements(state = state)
        }
    } else if (state.isCheckoutPractice) {
        WinDialogCard(
            title = "Practice Complete!",
            confirmLabel = "Finish",
            onConfirm = onDismissGameComplete,
            onUndo = undoWin,
        ) {
            CheckoutPracticeResults(state = state.resultState)
            GameAchievements(state = state)
        }
    } else {
        val result = state.lastTurnResult as? TurnResult.MatchWon
        val winnerName = result?.let { state.getPlayer(it.winnerId)?.name } ?: "Player"
        WinDialogCard(
            title = "Game Over!",
            confirmLabel = "Finish",
            onConfirm = onDismissGameComplete,
            onUndo = undoWin,
        ) {
            Text(
                text = "$winnerName wins the match!",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            GameAchievements(state = state)
        }
    }
}

/** The finished game's achievements under the results, with names when more than one player played. */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
private fun GameAchievements(state: ActiveGameState) {
    if (state.gameAchievements.isEmpty()) return
    Spacer(modifier = Modifier.height(16.dp))
    GameAchievementsSummary(
        unlocks = state.gameAchievements,
        players = state.players,
        showNames = (state.session?.config?.playerIds?.size ?: 1) > 1,
    )
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalUuidApi::class)
@Composable
private fun GameTopBar(
    state: ActiveGameState,
    scoreboardMode: Boolean,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onScoreboardModeChange: (Boolean) -> Unit,
    onAbandon: () -> Unit,
) {
    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    when {
                        state.isCheckoutPractice -> "Checkout Practice"

                        state.isRoulette -> "Roulette"

                        else ->
                            state.session
                                ?.config
                                ?.gameType
                                ?.displayName ?: "Game"
                    },
                    fontWeight = FontWeight.Bold,
                    // Three actions leave a 360 dp phone little room: "Checkout Practice" must not wrap
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val isSoloGame = state.session?.config?.playerIds?.size == 1
                if (isSoloGame && !state.isCheckoutPractice && !state.isRoulette) {
                    Image(
                        painter = painterResource(Res.drawable.forever_alone_bw),
                        contentDescription = "Forever alone",
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        actions = {
            // Selected look while on: a filled circle in the bar's text colour
            IconToggleButton(
                checked = scoreboardMode,
                onCheckedChange = onScoreboardModeChange,
                // TalkBack: "Scoreboard mode, switch, on" rather than a checkbox
                modifier = Modifier.semantics {
                    role = Role.Switch
                    stateDescription = if (scoreboardMode) "On" else "Off"
                },
                colors = IconButtonDefaults.iconToggleButtonColors(
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    checkedContainerColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Icon(ScoreboardModeIcon, contentDescription = "Scoreboard mode")
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings")
            }
            IconButton(onClick = onAbandon) {
                Icon(Icons.Default.Close, contentDescription = "Abandon game")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    )
}
