package cloud.osasoft.dartzvibe.ui.screen.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cloud.osasoft.dartzvibe.data.model.AppSettingsData
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.domain.game.CricketTurnSummary
import cloud.osasoft.dartzvibe.ui.screen.game.components.CheckoutHint
import cloud.osasoft.dartzvibe.ui.screen.game.components.CricketInputPad
import cloud.osasoft.dartzvibe.ui.screen.game.components.CricketScoreboard
import cloud.osasoft.dartzvibe.ui.screen.game.components.CurrentTurnDisplay
import cloud.osasoft.dartzvibe.ui.screen.game.components.PlayerScoreCard
import cloud.osasoft.dartzvibe.ui.screen.game.components.RadialDartboard
import cloud.osasoft.dartzvibe.ui.screen.game.components.RouletteInputPad
import cloud.osasoft.dartzvibe.ui.screen.game.components.ScoreInputKeypad
import cloud.osasoft.dartzvibe.ui.screen.game.components.checkoutSlotText
import cloud.osasoft.dartzvibe.ui.screen.game.components.knockoutSlotText
import cloud.osasoft.dartzvibe.ui.screen.game.components.rouletteRoundLabel
import cloud.osasoft.dartzvibe.ui.screen.game.components.scoreCardTargetSuffix
import cloud.osasoft.dartzvibe.ui.theme.brandColors
import kotlin.uuid.ExperimentalUuidApi

/**
 * Everything above the input: scores or mode header, the current turn and (in checkout modes) the checkout slot.
 * [cricketRowHeight] set (Cricket on a short phone): the compact scoreboard with rows that tall, and the compact turn
 * card.
 */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
internal fun GameHeader(
    state: ActiveGameState,
    showCheckoutHints: Boolean,
    showKnockoutHints: Boolean,
    cricketRowHeight: Dp?,
    onUndo: () -> Unit,
) {
    // Player score cards, Cricket scoreboard, Checkout Practice header, or Roulette header
    if (state.isRoulette) {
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
    } else if (state.isCheckoutPractice) {
        CheckoutPracticeHeader(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )
    } else if (state.isCricket) {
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
    } else {
        // Tighter below than elsewhere: Classic and Parcheesi also lay out the checkout slot
        PlayerScoresRow(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, top = 6.dp, end = 8.dp, bottom = 4.dp),
        )
    }

    // Classic, Parcheesi and Checkout Practice reserve a checkout slot below the turn display
    val hasCheckoutSlot = state.hasCheckoutSlot

    // Current turn display
    // Roulette and Checkout Practice headers already show their own round progress. Behind the
    // win dialogs the engine is the one before the winning End Turn, so this is the leg's last round
    val hideRoundNumber = state.isRoulette || state.isCheckoutPractice
    CurrentTurnDisplay(
        roundNumber = if (hideRoundNumber) null else state.currentRoundNumber,
        currentThrows = state.currentTurnThrows,
        selectedMultiplier = state.selectedMultiplier,
        lastThrowResult = state.lastThrowResult,
        canUndo = state.canUndo,
        onUndo = onUndo,
        isCricket = state.session?.config?.gameMode == GameMode.CRICKET,
        cricketTurnSummary = state.cricketTurnSummary,
        rouletteTurnPoints = state.rouletteTurnPoints,
        turnTotal = state.parcheesiTurnPoints ?: state.classicTurnPoints,
        nonCountingDarts = state.parcheesiNonCountingDarts,
        compact = hasCheckoutSlot || cricketRowHeight != null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
    )

    // Checkout slot: always laid out at a fixed height in the modes that can have a checkout, so the
    // input below never moves when a suggestion appears, changes or disappears
    if (hasCheckoutSlot) {
        // The checkout route when the turn can finish, else (Parcheesi) a knockout suggestion
        val slotText = when (val hint = state.checkoutSlotHint(showCheckoutHints, showKnockoutHints)) {
            is CheckoutSlotHint.Checkout -> checkoutSlotText(hint.options)

            is CheckoutSlotHint.Knockout -> knockoutSlotText(hint.routes) { id ->
                state.getPlayer(id)?.name ?: "Player"
            }

            null -> null
        }
        CheckoutHint(
            text = slotText,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, top = 4.dp, end = 8.dp),
        )
    }
}

/** The score input for the mode and settings, or End Turn once the turn is complete. */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun GameInput(
    state: ActiveGameState,
    settings: AppSettingsData,
    maxHeight: Dp?,
    onMultiplierChange: (Multiplier) -> Unit,
    onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
    onMiss: () -> Unit,
    onEndTurn: () -> Unit,
) {
    // Score input keypad (hidden when turn is complete)
    if (state.canThrow) {
        if (state.isRoulette) {
            // Only the current target scores in Roulette: quick Miss/Hit/Double/Triple pad,
            // regardless of the keypad settings
            state.currentRouletteTarget?.let { target ->
                RouletteInputPad(
                    target = target,
                    onScoreSelect = onScoreSelect,
                    onMiss = onMiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (state.isCricket) {
            // Only the Cricket numbers, Bull and Miss score in Cricket: its own pad, regardless of the radial setting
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
        } else if (settings.useRadialKeypad) {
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
    } else {
        // End Turn button (shown when turn is complete - 3 throws or bust)
        FilledTonalButton(
            onClick = onEndTurn,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .height(48.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(if (state.isCheckoutPractice) "Next Target" else "End Turn")
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
fun PlayerScoresRow(
    state: ActiveGameState,
    modifier: Modifier = Modifier,
) {
    val session = state.session ?: return
    val playerIds = session.config.playerIds
    val legsToWin = session.config.legsToWin

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        playerIds.forEach { playerId ->
            val player = state.getPlayer(playerId)
            val isCurrentPlayer = playerId == state.currentPlayerId
            if (player != null) {
                PlayerScoreCard(
                    player = player,
                    score = if (isCurrentPlayer) state.currentPlayerScore else state.getPlayerScore(playerId),
                    legsWon = state.getLegsWon(playerId),
                    legsToWin = legsToWin,
                    isCurrentPlayer = isCurrentPlayer,
                    lastTurn = state.getLastTurn(playerId),
                    isCountUp = state.isCountUp,
                    targetSuffix = scoreCardTargetSuffix(
                        gameMode = session.config.gameMode,
                        gameType = session.config.gameType,
                        rouletteTargetScore = state.rouletteTargetScore,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** The Cricket turn slot text: "-", "1 mark", "4 marks" or "6 marks · +60". */
internal fun cricketTurnSummaryText(summary: CricketTurnSummary): String {
    if (summary.marks == 0) return "-"
    val marks = if (summary.marks == 1) "1 mark" else "${summary.marks} marks"
    return if (summary.points > 0) "$marks · +${summary.points}" else marks
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
fun CheckoutPracticeHeader(
    state: ActiveGameState,
    modifier: Modifier = Modifier,
) {
    val practiceState = state.checkoutPracticeState ?: return

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Round progress
            Text(
                text = "Round ${state.checkoutRoundNumber} of ${state.checkoutTotalRounds}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Target score (large)
            Text(
                text = "Target: ${state.currentCheckoutTarget ?: 0}",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Remaining score
            // Hidden at 0: a final checkout stays on screen behind Practice Complete, the darts row shows OUT!
            // Hidden lines stay laid out (transparent), so the header keeps its height and the input below never moves
            val remaining = state.checkoutPracticeRemaining
            val showRemaining = remaining != null
            Text(
                text = "Remaining: ${remaining ?: 0}",
                style = MaterialTheme.typography.titleMedium,
                // Hidden: keep it out of TalkBack too
                modifier = if (showRemaining) Modifier else Modifier.clearAndSetSemantics { },
                color = if (showRemaining) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                } else {
                    Color.Transparent
                },
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Success count
            Text(
                text = "Checkouts: ${practiceState.successCount}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
internal fun CheckoutPracticeResults(state: ActiveGameState) {
    val practiceState = state.checkoutPracticeState ?: return
    val totalRounds = practiceState.totalRounds
    val successCount = practiceState.successCount
    val successRate = if (totalRounds > 0) (successCount * 100) / totalRounds else 0

    val successfulRounds = practiceState.roundResults.filter { it.success }
    val avgDartsPerSuccess = if (successfulRounds.isNotEmpty()) {
        val total = successfulRounds.sumOf { it.dartsUsed } * 10 / successfulRounds.size
        "${total / 10}.${total % 10}"
    } else {
        "0.0"
    }

    Column {
        // Summary stats
        Text(
            text = "$successCount/$totalRounds - $successRate%",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (successfulRounds.isNotEmpty()) {
            Text(
                text = "Avg darts per checkout: $avgDartsPerSuccess",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Round-by-round results
        Text(
            text = "Round Results:",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))

        practiceState.roundResults.forEachIndexed { index, result ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${index + 1}. Target: ${result.target}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = if (result.success) {
                        "${result.dartsUsed} darts"
                    } else {
                        "Miss"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (result.success) {
                        MaterialTheme.brandColors.text
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
fun RouletteHeader(
    state: ActiveGameState,
    modifier: Modifier = Modifier,
) {
    val target = state.currentRouletteTarget ?: return

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Round info
            val roundInfo = rouletteRoundLabel(
                gameType = state.session?.config?.gameType,
                roundNumber = state.rouletteRoundNumber,
                totalRounds = state.rouletteTotalRounds,
                targetScore = state.rouletteTargetScore,
            )
            Text(
                text = roundInfo,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Target segment (large/prominent)
            val targetDisplay = if (target == 25) "BULL" else "$target"
            Text(
                text = targetDisplay,
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Text(
                text = "Hit this target!",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
            )
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
internal fun RouletteResults(state: ActiveGameState) {
    val session = state.session ?: return
    val winnerName = session.winnerId?.let { state.getPlayer(it)?.name } ?: "Player"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "$winnerName wins!",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Final scores
        Text(
            text = "Final Scores:",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))

        session.config.playerIds.forEach { playerId ->
            val player = state.getPlayer(playerId)
            val score = state.getPlayerScore(playerId)
            val isWinner = playerId == session.winnerId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = player?.name ?: "Unknown",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal,
                )
                Text(
                    text = "$score pts",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isWinner) FontWeight.Bold else FontWeight.Normal,
                    color = if (isWinner) {
                        MaterialTheme.brandColors.text
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }
}
