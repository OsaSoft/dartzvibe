package cloud.osasoft.dartzvibe.ui.screen.game

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cloud.osasoft.dartzvibe.data.model.AppSettingsData
import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.domain.game.TurnResult
import cloud.osasoft.dartzvibe.ui.screen.game.components.CricketInputPad
import cloud.osasoft.dartzvibe.ui.screen.game.components.CricketScoreboard
import cloud.osasoft.dartzvibe.ui.screen.game.components.RadialDartboard
import cloud.osasoft.dartzvibe.ui.screen.game.components.RouletteInputPad
import cloud.osasoft.dartzvibe.ui.screen.game.components.ScoreInputKeypad
import kotlin.uuid.ExperimentalUuidApi

/**
 * What the game screen shows for one [GameMode]: everything that used to be an `if (state.isX)` chain. No member has
 * a default, and [gameModeUi] is the only place that maps a mode to one, so a new mode can't fall into another mode's
 * branch: it doesn't compile until it has its own description.
 */
internal sealed interface GameModeUi {
    /** The top bar title. */
    fun title(config: GameConfig): String

    /** Whether a one-player game shows the "forever alone" icon beside the title. */
    val showsSoloIcon: Boolean

    /** Whether the turn card shows "Round N" (false where [Header] already shows the round). */
    val showsRoundNumber: Boolean

    /**
     * Whether the turn card keeps the darts centred with a fixed half for the turn summary beside them (a summary
     * that grows as darts land), instead of the turn total right after the darts.
     */
    val centersDartsBesideSummary: Boolean

    /** Whether the input shrinks to the height the header leaves, so a short phone doesn't scroll. */
    val fitsInputToHeight: Boolean

    /** The label of the button that replaces the input once the turn is complete. */
    val endTurnLabel: String

    /** The title of the results card when the match is over. */
    val gameCompleteTitle: String

    /**
     * What sits above the turn card: score cards, scoreboard or the mode's own header. Its height must not change
     * during a game (see "The input never moves mid-turn" in `.claude/rules/game-screen.md`). [cricketRowHeight] is
     * the row height [headerShrink] asked for, or null for the normal layout.
     */
    @Suppress("ktlint:standard:function-naming")
    @Composable
    fun Header(state: ActiveGameState, cricketRowHeight: Dp?)

    /** How the header gives way to the input on a short screen; null when it never shrinks. */
    @Composable
    fun headerShrink(state: ActiveGameState, showMultiplierButtons: Boolean): HeaderShrink?

    /** The score input while the player can throw. */
    @Suppress("ktlint:standard:function-naming")
    @Composable
    fun InputPad(
        state: ActiveGameState,
        settings: AppSettingsData,
        maxHeight: Dp?,
        onMultiplierChange: (Multiplier) -> Unit,
        onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
        onMiss: () -> Unit,
    )

    /** The body of the results card when the match is over (the achievements follow it). */
    @Suppress("ktlint:standard:function-naming")
    @Composable
    fun GameCompleteContent(state: ActiveGameState)
}

/** The one place a [GameMode] becomes its game-screen description. */
internal fun gameModeUi(mode: GameMode): GameModeUi = when (mode) {
    GameMode.CLASSIC -> ClassicGameUi
    GameMode.PARCHEESI -> ParcheesiGameUi
    GameMode.CRICKET -> CricketGameUi
    GameMode.CHECKOUT_PRACTICE -> CheckoutPracticeGameUi
    GameMode.ROULETTE -> RouletteGameUi
}

/** The loaded game's [GameModeUi]; null until the session is loaded. */
internal val ActiveGameState.modeUi: GameModeUi?
    get() = session?.config?.gameMode?.let { gameModeUi(it) }

internal data object ClassicGameUi : GameModeUi {
    override fun title(config: GameConfig): String = config.gameType.displayName

    override val showsSoloIcon = true
    override val showsRoundNumber = true
    override val centersDartsBesideSummary = false
    override val fitsInputToHeight = true
    override val endTurnLabel = "End Turn"
    override val gameCompleteTitle = "Game Over!"

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun Header(state: ActiveGameState, cricketRowHeight: Dp?) = ScoreCardsAboveCheckoutSlot(state)

    @Composable
    override fun headerShrink(state: ActiveGameState, showMultiplierButtons: Boolean): HeaderShrink? = null

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun InputPad(
        state: ActiveGameState,
        settings: AppSettingsData,
        maxHeight: Dp?,
        onMultiplierChange: (Multiplier) -> Unit,
        onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
        onMiss: () -> Unit,
    ) = KeypadOrDartboard(state, settings, maxHeight, onMultiplierChange, onScoreSelect, onMiss)

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun GameCompleteContent(state: ActiveGameState) = MatchWinner(state)
}

// The same as Classic today, spelled out: each mode answers for itself, so changing one never changes the other
internal data object ParcheesiGameUi : GameModeUi {
    override fun title(config: GameConfig): String = config.gameType.displayName

    override val showsSoloIcon = true
    override val showsRoundNumber = true
    override val centersDartsBesideSummary = false
    override val fitsInputToHeight = true
    override val endTurnLabel = "End Turn"
    override val gameCompleteTitle = "Game Over!"

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun Header(state: ActiveGameState, cricketRowHeight: Dp?) = ScoreCardsAboveCheckoutSlot(state)

    @Composable
    override fun headerShrink(state: ActiveGameState, showMultiplierButtons: Boolean): HeaderShrink? = null

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun InputPad(
        state: ActiveGameState,
        settings: AppSettingsData,
        maxHeight: Dp?,
        onMultiplierChange: (Multiplier) -> Unit,
        onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
        onMiss: () -> Unit,
    ) = KeypadOrDartboard(state, settings, maxHeight, onMultiplierChange, onScoreSelect, onMiss)

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun GameCompleteContent(state: ActiveGameState) = MatchWinner(state)
}

internal data object CricketGameUi : GameModeUi {
    override fun title(config: GameConfig): String = config.gameType.displayName

    override val showsSoloIcon = true
    override val showsRoundNumber = true
    override val centersDartsBesideSummary = true
    override val fitsInputToHeight = true
    override val endTurnLabel = "End Turn"
    override val gameCompleteTitle = "Game Over!"

    @Suppress("ktlint:standard:function-naming")
    @OptIn(ExperimentalUuidApi::class)
    @Composable
    override fun Header(state: ActiveGameState, cricketRowHeight: Dp?) {
        val session = state.session
        val cricketState = state.cricketState
        if (session != null && cricketState != null) {
            CricketScoreboard(
                segments = cricketState.segments,
                playerIds = session.config.playerIds,
                players = state.players,
                cricketState = cricketState,
                currentPlayerId = state.currentPlayerId,
                rowHeight = cricketRowHeight,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = if (cricketRowHeight != null) 4.dp else 8.dp),
            )
        }
    }

    // On short phones the scoreboard rows shrink so the pad fits below them
    @Composable
    override fun headerShrink(
        state: ActiveGameState,
        showMultiplierButtons: Boolean,
    ): HeaderShrink? = cricketHeaderShrink(state = state, showMultiplierButtons = showMultiplierButtons)

    // Only the Cricket numbers, Bull and Miss score in Cricket: its own pad, regardless of the radial setting
    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun InputPad(
        state: ActiveGameState,
        settings: AppSettingsData,
        maxHeight: Dp?,
        onMultiplierChange: (Multiplier) -> Unit,
        onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
        onMiss: () -> Unit,
    ) {
        state.cricketState?.let { cricketState ->
            CricketInputPad(
                segments = cricketState.segments.segments,
                selectedMultiplier = state.selectedMultiplier,
                canThrow = state.canThrow,
                showMultiplierButtons = settings.showMultiplierButtons,
                onMultiplierChange = onMultiplierChange,
                onScoreSelect = onScoreSelect,
                onMiss = onMiss,
                modifier = Modifier.fillMaxWidth(),
                maxHeight = maxHeight,
            )
        }
    }

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun GameCompleteContent(state: ActiveGameState) = MatchWinner(state)
}

internal data object CheckoutPracticeGameUi : GameModeUi {
    override fun title(config: GameConfig): String = "Checkout Practice"

    override val showsSoloIcon = false

    // The header already shows the round
    override val showsRoundNumber = false
    override val centersDartsBesideSummary = false
    override val fitsInputToHeight = true
    override val endTurnLabel = "Next Target"
    override val gameCompleteTitle = "Practice Complete!"

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun Header(state: ActiveGameState, cricketRowHeight: Dp?) {
        CheckoutPracticeHeader(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }

    @Composable
    override fun headerShrink(state: ActiveGameState, showMultiplierButtons: Boolean): HeaderShrink? = null

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun InputPad(
        state: ActiveGameState,
        settings: AppSettingsData,
        maxHeight: Dp?,
        onMultiplierChange: (Multiplier) -> Unit,
        onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
        onMiss: () -> Unit,
    ) = KeypadOrDartboard(state, settings, maxHeight, onMultiplierChange, onScoreSelect, onMiss)

    // The round results come from the state after the last turn; the screen behind keeps the round
    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun GameCompleteContent(state: ActiveGameState) = CheckoutPracticeResults(state = state.resultState)
}

internal data object RouletteGameUi : GameModeUi {
    override fun title(config: GameConfig): String = "Roulette"

    override val showsSoloIcon = false

    // The header already shows the round
    override val showsRoundNumber = false
    override val centersDartsBesideSummary = false

    // Roulette's pad keeps its own height
    override val fitsInputToHeight = false
    override val endTurnLabel = "End Turn"
    override val gameCompleteTitle = "Roulette Complete!"

    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun Header(state: ActiveGameState, cricketRowHeight: Dp?) {
        RouletteHeader(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )
        PlayerScoresRow(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        )
    }

    @Composable
    override fun headerShrink(state: ActiveGameState, showMultiplierButtons: Boolean): HeaderShrink? = null

    // Only the current target scores in Roulette: quick Miss/Hit/Double/Triple pad, regardless of the keypad settings
    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun InputPad(
        state: ActiveGameState,
        settings: AppSettingsData,
        maxHeight: Dp?,
        onMultiplierChange: (Multiplier) -> Unit,
        onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
        onMiss: () -> Unit,
    ) {
        state.currentRouletteTarget?.let { target ->
            RouletteInputPad(
                target = target,
                onScoreSelect = onScoreSelect,
                onMiss = onMiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    // Final scores and winner come from the state after the last turn; the screen behind keeps the round
    @Suppress("ktlint:standard:function-naming")
    @Composable
    override fun GameCompleteContent(state: ActiveGameState) = RouletteResults(state = state.resultState)
}

/** The players' score cards. Tighter below than elsewhere: these modes also lay out the checkout slot. */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun ScoreCardsAboveCheckoutSlot(state: ActiveGameState) {
    PlayerScoresRow(
        state = state,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, top = 6.dp, end = 8.dp, bottom = 4.dp),
    )
}

/** The full-board input: the radial dartboard or the grid keypad, as the settings say. */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun KeypadOrDartboard(
    state: ActiveGameState,
    settings: AppSettingsData,
    maxHeight: Dp?,
    onMultiplierChange: (Multiplier) -> Unit,
    onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
    onMiss: () -> Unit,
) {
    if (settings.useRadialKeypad) {
        RadialDartboard(
            selectedMultiplier = state.selectedMultiplier,
            canThrow = state.canThrow,
            showMultiplierButtons = settings.showMultiplierButtons,
            swipeMultiplierMode = settings.swipeMultiplierMode,
            onMultiplierChange = onMultiplierChange,
            onScoreSelect = onScoreSelect,
            onMiss = onMiss,
            modifier = Modifier.fillMaxWidth(),
            maxHeight = maxHeight,
        )
    } else {
        ScoreInputKeypad(
            selectedMultiplier = state.selectedMultiplier,
            canThrow = state.canThrow,
            showMultiplierButtons = settings.showMultiplierButtons,
            onMultiplierChange = onMultiplierChange,
            onScoreSelect = onScoreSelect,
            onMiss = onMiss,
            modifier = Modifier.fillMaxWidth(),
            maxHeight = maxHeight,
        )
    }
}

/** "Ann wins the match!", for the modes whose match ends with a [TurnResult.MatchWon]. */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
private fun MatchWinner(state: ActiveGameState) {
    val result = state.lastTurnResult as? TurnResult.MatchWon
    val winnerName = result?.let { state.getPlayer(it.winnerId)?.name } ?: "Player"
    Text(
        text = "$winnerName wins the match!",
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}
