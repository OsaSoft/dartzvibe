package cloud.osasoft.dartzvibe.ui.screen.game

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cloud.osasoft.dartzvibe.LocalAppSettings
import cloud.osasoft.dartzvibe.LocalAppSettingsRepository
import cloud.osasoft.dartzvibe.LocalGameRepository
import cloud.osasoft.dartzvibe.LocalPlayerRepository
import cloud.osasoft.dartzvibe.data.model.AppSettingsData
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.repository.AppSettingsRepository
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.ui.screen.canNavigateFrom
import cloud.osasoft.dartzvibe.ui.screen.game.components.AchievementCelebration
import cloud.osasoft.dartzvibe.ui.screen.game.components.ScoreboardView
import cloud.osasoft.dartzvibe.ui.screen.popFrom
import cloud.osasoft.dartzvibe.ui.screen.pushFrom
import cloud.osasoft.dartzvibe.ui.screen.settings.SettingsScreen
import cloud.osasoft.dartzvibe.ui.theme.dialogTextButtonColors
import kotlinx.coroutines.delay
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class ActiveGameScreen(
    private val sessionId: Uuid,
) : Screen {

    // Unique per instance: the ScreenModel store is keyed by it, so a new screen never reuses an old model
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val playerRepository = LocalPlayerRepository.current
        val gameRepository = LocalGameRepository.current
        val appSettingsRepository = LocalAppSettingsRepository.current
        val screenModel =
            rememberActiveGameScreenModel(gameRepository, playerRepository, appSettingsRepository, sessionId)
        val state by screenModel.state.collectAsState()
        val settings = LocalAppSettings.current
        val navigator = LocalNavigator.currentOrThrow
        // The win dialogs are drawn in the screen, so their buttons stay live while it slides away after Finish:
        // ignore taps once the screen is no longer on top
        val ifOnTop = { action: () -> Unit ->
            if (canNavigateFrom(top = navigator.lastItemOrNull, current = this)) action()
        }

        ActiveGameContent(
            state = state,
            settings = settings,
            onMultiplierChange = screenModel::setMultiplier,
            onScoreSelect = screenModel::onScoreSelect,
            onMiss = screenModel::onMiss,
            onUndo = screenModel::undo,
            onUndoWin = { ifOnTop(screenModel::undoWin) },
            onEndTurn = screenModel::endTurn,
            onContinueLegWon = { ifOnTop(screenModel::continueToNextLeg) },
            onCloseLegWon = screenModel::closeLegWonDialog,
            // The dialog leaves with the screen: closing it first would flash the ended game
            onDismissGameComplete = { navigator.popFrom(this@ActiveGameScreen) },
            onDismissKnockout = screenModel::dismissKnockoutDialog,
            onAbandonGame = {
                // Abandons only from the top screen: a second Yes during the slide must not pop Home too
                ifOnTop {
                    screenModel.abandonGame()
                    navigator.pop()
                }
            },
            onSettings = { navigator.pushFrom(this@ActiveGameScreen, SettingsScreen()) },
            onScoreboardModeChange = screenModel::setScoreboardMode,
            onOpenScoring = screenModel::openScoring,
            onDismissCelebration = screenModel::dismissCelebration,
            onRetrySave = screenModel::retrySave,
            onDismissSaveFailure = screenModel::dismissSaveFailure,
            onBack = { navigator.popFrom(this@ActiveGameScreen) },
        )
    }
}

@OptIn(ExperimentalUuidApi::class)
@Composable
fun Screen.rememberActiveGameScreenModel(
    gameRepository: GameRepository,
    playerRepository: PlayerRepository,
    appSettingsRepository: AppSettingsRepository,
    sessionId: Uuid,
): ActiveGameScreenModel = rememberScreenModel {
    ActiveGameScreenModel(gameRepository, playerRepository, appSettingsRepository, sessionId)
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class, ExperimentalComposeUiApi::class)
@Composable
fun ActiveGameContent(
    state: ActiveGameState,
    settings: AppSettingsData,
    onMultiplierChange: (Multiplier) -> Unit,
    onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
    onMiss: () -> Unit,
    onUndo: () -> Unit,
    onUndoWin: () -> Unit,
    onEndTurn: () -> Unit,
    onContinueLegWon: () -> Unit,
    onCloseLegWon: () -> Unit,
    onDismissGameComplete: () -> Unit,
    onDismissKnockout: () -> Unit,
    onAbandonGame: () -> Unit,
    onSettings: () -> Unit,
    onScoreboardModeChange: (Boolean) -> Unit,
    onOpenScoring: () -> Unit,
    onDismissCelebration: () -> Unit = {},
    onRetrySave: () -> Unit = {},
    onDismissSaveFailure: () -> Unit = {},
    onBack: () -> Unit,
) {
    var showAbandonConfirmDialog by remember { mutableStateOf(false) }
    val showWinDialog = state.showLegWonDialog || state.showGameCompleteDialog
    // The header's height, set while the screen lays out, and the screen's scroll: the win dialog sits below the
    // header, so it never covers the darts row
    val headerHeightPx = remember { mutableIntStateOf(0) }
    // The least room seen below the input (it is tallest as a keypad, shorter as End Turn): decides whether the failed
    // save message fits under it
    val freeBelowInputPx = remember { mutableIntStateOf(Int.MAX_VALUE) }
    val scrollState = rememberScrollState()

    // Like the dialog window's ignored dismiss request: only the dialog's buttons close it
    BackHandler(enabled = showWinDialog) { }

    // Achievement celebrations are drawn over whichever view shows (scoreboard, game screen, win dialog), so they
    // never move the input
    Box(modifier = Modifier.fillMaxSize()) {
        // Scoreboard mode between turns: the big view covers the whole screen, top bar included. Win dialogs only come
        // up while someone is scoring, so they never show over it
        val showsScoreboard = state.showsScoreboard(settings.scoreboardMode) && !showWinDialog
        if (showsScoreboard) {
            ScoreboardView(
                state = state,
                settings = settings,
                onOpenScoring = onOpenScoring,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            GameScaffold(
                state = state,
                settings = settings,
                showWinDialog = showWinDialog,
                headerHeightPx = headerHeightPx,
                freeBelowInputPx = freeBelowInputPx,
                scrollState = scrollState,
                onMultiplierChange = onMultiplierChange,
                onScoreSelect = onScoreSelect,
                onMiss = onMiss,
                onUndo = onUndo,
                onUndoWin = onUndoWin,
                onEndTurn = onEndTurn,
                onContinueLegWon = onContinueLegWon,
                onDismissGameComplete = onDismissGameComplete,
                onSettings = onSettings,
                onScoreboardModeChange = onScoreboardModeChange,
                onAbandon = { showAbandonConfirmDialog = true },
                onBack = onBack,
            )
        }
        AchievementCelebration(
            celebration = state.celebrations.firstOrNull(),
            players = state.players,
            onDismiss = onDismissCelebration,
            moreQueued = state.celebrations.size > 1,
            atBottom = showsScoreboard,
            modifier = Modifier.align(if (showsScoreboard) Alignment.BottomCenter else Alignment.TopCenter),
        )
        SaveFailureSnackbar(
            failure = state.saveFailure,
            onRetry = onRetrySave,
            onDismiss = onDismissSaveFailure,
            fitsBelowInput = with(LocalDensity.current) {
                freeBelowInputPx.intValue >= SaveFailureSnackbarHeight.toPx()
            },
        )
    }

    // Continue swapped the next leg in under the dialog: close it only after a frame of that leg is drawn, so the
    // ended leg never shows without the dialog
    if (state.isLegWonDialogClosing) {
        LaunchedEffect(Unit) {
            repeat(2) { withFrameNanos { } }
            onCloseLegWon()
        }
    }

    // Abandon game confirmation dialog
    if (showAbandonConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showAbandonConfirmDialog = false },
            title = { Text("Abandon Game") },
            text = { Text("Are you sure you want to abandon this game? It cannot be resumed.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAbandonConfirmDialog = false
                        onAbandonGame()
                    },
                    colors = dialogTextButtonColors(),
                ) {
                    Text("Yes")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAbandonConfirmDialog = false }, colors = dialogTextButtonColors()) {
                    Text("No")
                }
            },
        )
    }

    // Knockout dialog (Parcheesi mode)
    if (state.showKnockoutDialog) {
        val knockedOutNames = state.knockedOutPlayerIds.mapNotNull { state.getPlayer(it)?.name }
        val knockedOutText = when (knockedOutNames.size) {
            1 -> "${knockedOutNames.first()} was knocked back to 0!"
            2 -> "${knockedOutNames[0]} and ${knockedOutNames[1]} were knocked back to 0!"
            else -> knockedOutNames.joinToString(", ") + " were knocked back to 0!"
        }

        AlertDialog(
            onDismissRequest = onDismissKnockout,
            title = { Text("Knockout!") },
            text = { Text(knockedOutText) },
            confirmButton = {
                TextButton(onClick = onDismissKnockout, colors = dialogTextButtonColors()) {
                    Text("Continue")
                }
            },
        )
    }
}

/** Room a one-line snackbar takes in its host: its 48 dp plus the host's 12 dp above and below. */
private val SaveFailureSnackbarHeight = 72.dp

/** How long the failed save message stays away before it shows again, so a Retry that failed is seen to have run. */
private const val SAVE_FAILURE_REAPPEAR_MS = 600L

/**
 * A failed save: a message with Retry that stays until it's retried, closed, or a later save succeeds. It is drawn
 * above every view of the game (scoreboard, win dialog and its scrim), so it never moves the input and Retry is always
 * reachable.
 *
 * It sits in the empty space below the input when there is enough ([fitsBelowInput]: tall phones), where it covers
 * nothing. A short phone has no such space, and there it goes over the top bar rather than over keypad keys: the game
 * has to stay playable, and the bar's buttons are back as soon as the message is closed.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun BoxScope.SaveFailureSnackbar(
    failure: SaveFailure?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    fitsBelowInput: Boolean,
) {
    val hostState = remember { SnackbarHostState() }
    var shownBefore by remember { mutableStateOf(false) }
    if (failure != null) {
        // Keyed on the failure, not its text: a Retry that fails the same way shows again. Leaving the composition
        // (a later save went through) cancels showSnackbar, which takes the message down
        LaunchedEffect(failure.id) {
            if (shownBefore) delay(SAVE_FAILURE_REAPPEAR_MS)
            shownBefore = true
            val result = hostState.showSnackbar(
                message = failure.message,
                actionLabel = "Retry",
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
            when (result) {
                SnackbarResult.ActionPerformed -> onRetry()
                SnackbarResult.Dismissed -> onDismiss()
            }
        }
    }
    SnackbarHost(
        hostState = hostState,
        modifier = Modifier
            .align(if (fitsBelowInput) Alignment.BottomCenter else Alignment.TopCenter)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(if (fitsBelowInput) WindowInsetsSides.Bottom else WindowInsetsSides.Top),
            ),
    )
}
