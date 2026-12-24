package cloud.osasoft.dartzvibe.ui.screen.game.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.domain.game.CricketTurnSummary
import cloud.osasoft.dartzvibe.domain.game.ThrowResult
import cloud.osasoft.dartzvibe.ui.screen.game.cricketTurnSummaryText
import cloud.osasoft.dartzvibe.ui.theme.brandColors
import cloud.osasoft.dartzvibe.ui.theme.multiplierColors

@Suppress("ktlint:standard:function-naming")
@Composable
fun CurrentTurnDisplay(
    roundNumber: Int?,
    currentThrows: List<Throw>,
    lastThrowResult: ThrowResult?,
    canUndo: Boolean,
    onUndo: () -> Unit,
    // Keeps the darts centred with a fixed half beside them for the turn summary (Cricket), see GameModeUi
    centersDartsBesideSummary: Boolean = false,
    cricketTurnSummary: CricketTurnSummary? = null,
    rouletteTurnPoints: Int? = null,
    // The turn total to show instead of the darts' sum (Parcheesi: a dart that didn't count adds nothing)
    turnTotal: Int? = null,
    // Per dart, whether it didn't count (Parcheesi: exact target without the double-out double); empty elsewhere
    nonCountingDarts: List<Boolean> = emptyList(),
    // Tighter vertical spacing, used where the checkout slot also needs room above the input
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = if (compact) 6.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Current round (hidden when the mode header already shows round progress)
            roundNumber?.let { round ->
                Text(
                    text = "Round $round",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(if (compact) 2.dp else 4.dp))
            }

            // At least as tall as the turn total that appears with the first dart: above 1.0 font scale its line
            // is taller than the 36 dp chips, and the input below would drop on the first dart of every turn
            val turnTotalLineHeight = with(LocalDensity.current) {
                MaterialTheme.typography.headlineMedium.lineHeight
                    .takeIf { it.isSp }
                    ?.toDp() ?: 36.dp
            }
            Row(
                // Cricket: two equal halves either side of the dart boxes keep them centred and still, with the
                // summary in the right half, however long it gets
                modifier = (if (centersDartsBesideSummary) Modifier.fillMaxWidth() else Modifier).heightIn(
                    min = turnTotalLineHeight,
                ),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (centersDartsBesideSummary) {
                    Spacer(modifier = Modifier.weight(1f))
                }

                // Throw boxes
                currentThrows.forEachIndexed { index, throwObj ->
                    ThrowDisplay(throwObj, notCounted = nonCountingDarts.getOrNull(index) == true)
                }

                // Placeholder for remaining throws
                repeat(3 - currentThrows.size) {
                    ThrowPlaceholder()
                }

                // Turn total or status (BUST/BOUNCE/OUT!/WIN!). Cricket keeps its half even before the first dart, so
                // the dart boxes don't slide sideways as the summary appears and grows
                if (centersDartsBesideSummary || currentThrows.isNotEmpty()) {
                    if (!centersDartsBesideSummary) {
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    val isBust = lastThrowResult is ThrowResult.Bust
                    val isBounce = lastThrowResult is ThrowResult.BounceBack
                    val isCheckout = lastThrowResult is ThrowResult.Checkout
                    val isCricketWin = lastThrowResult is ThrowResult.CricketWin
                    // The last dart hit the target without the double: say why it scored nothing
                    val isNoDouble = nonCountingDarts.lastOrNull() == true
                    val displayText = when {
                        isBust -> "BUST"

                        isBounce -> "BOUNCE"

                        isNoDouble -> "NO DOUBLE"

                        isCheckout -> "OUT!"

                        isCricketWin -> "WIN!"

                        // The whole turn's marks and points, not just the last dart's
                        cricketTurnSummary != null -> cricketTurnSummaryText(cricketTurnSummary)

                        // Roulette shows the whole turn's points, not just the last dart's
                        rouletteTurnPoints != null -> "+$rouletteTurnPoints"

                        else -> "${turnTotal ?: currentThrows.sumOf { it.score }}"
                    }
                    val displayColor = when {
                        isBust -> MaterialTheme.colorScheme.error

                        // Grey at the BUST/BOUNCE/OUT! size: not BUST's red (the score isn't lost), OUT!'s red or BOUNCE's colour
                        isNoDouble -> MaterialTheme.colorScheme.onSurfaceVariant

                        isBounce -> MaterialTheme.colorScheme.tertiary

                        isCheckout -> MaterialTheme.brandColors.text

                        isCricketWin -> MaterialTheme.brandColors.text

                        cricketTurnSummary != null && cricketTurnSummary.points > 0 ->
                            MaterialTheme.brandColors.text

                        rouletteTurnPoints != null && rouletteTurnPoints > 0 -> MaterialTheme.brandColors.text

                        rouletteTurnPoints != null -> MaterialTheme.colorScheme.error

                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    BoxWithConstraints(
                        modifier = if (centersDartsBesideSummary) {
                            Modifier.weight(
                                1f,
                            ).padding(start = 8.dp)
                        } else {
                            Modifier
                        },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val baseStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                        // Cricket: one size for every state, shrunk once so the widest summary fits its half; the
                        // text then never changes size from dart to dart
                        val textStyle = if (centersDartsBesideSummary) {
                            val textMeasurer = rememberTextMeasurer()
                            val maxWidthPx = constraints.maxWidth
                            remember(maxWidthPx, baseStyle) {
                                val widest = textMeasurer.measure(
                                    text = CRICKET_WIDEST_SUMMARY,
                                    style = baseStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                ).size.width
                                baseStyle.copy(fontSize = baseStyle.fontSize * fitTextScale(widest, maxWidthPx))
                            }
                        } else {
                            // One line: a long status (NO DOUBLE) shrinks to the room right of the darts
                            val textMeasurer = rememberTextMeasurer()
                            val maxWidthPx = constraints.maxWidth
                            remember(displayText, maxWidthPx, baseStyle) {
                                val width = textMeasurer.measure(
                                    text = displayText,
                                    style = baseStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                ).size.width
                                val scale = fitTextScale(width, maxWidthPx)
                                if (scale < 1f) baseStyle.copy(fontSize = baseStyle.fontSize * scale) else baseStyle
                            }
                        }
                        if (currentThrows.isNotEmpty()) {
                            Text(
                                text = displayText,
                                style = textStyle,
                                color = displayColor,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            // Undo button
            Spacer(modifier = Modifier.height(if (compact) 4.dp else 8.dp))
            OutlinedButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.height(36.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Undo")
            }
        }
    }
}

/** The widest Cricket turn summary (three scoring triples), which sets the summary's one font size. */
private const val CRICKET_WIDEST_SUMMARY = "9 marks · +180"

@Suppress("ktlint:standard:function-naming")
@Composable
fun ThrowDisplay(
    throwObj: Throw,
    // Parcheesi: the dart didn't count (exact target without the double): its own chip, ringed in red with a ✕ badge
    notCounted: Boolean = false,
) {
    val displayText = when {
        throwObj.segment == 0 -> "Miss"
        throwObj.segment == 25 && throwObj.multiplier == Multiplier.DOUBLE -> "BULL"
        else -> "${throwObj.multiplier.name.first()}${throwObj.segment}"
    }

    // Doubles/triples use the shared multiplier accents (as in GameDetail and the keypad); singles use
    // secondaryContainer because surfaceVariant would vanish on this card
    val colorScheme = MaterialTheme.colorScheme
    val multiplierColors = MaterialTheme.multiplierColors
    val (backgroundColor, textColor) = when (throwObj.multiplier) {
        Multiplier.SINGLE -> colorScheme.secondaryContainer to colorScheme.onSecondaryContainer
        Multiplier.DOUBLE -> multiplierColors.double to multiplierColors.onDouble
        Multiplier.TRIPLE -> multiplierColors.triple to multiplierColors.onTriple
    }
    val shape = RoundedCornerShape(6.dp)

    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(shape)
            .background(backgroundColor)
            .then(
                if (notCounted) {
                    Modifier.nonCountingDartChip(
                        shape = shape,
                        ringColor = colorScheme.error,
                        markColor = colorScheme.onError,
                        gapColor = colorScheme.surface,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = displayText,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            fontWeight = FontWeight.Bold,
            modifier = if (notCounted) Modifier.nonCountingDartLabel() else Modifier,
        )
    }
}

@Suppress("ktlint:standard:function-naming")
@Composable
fun ThrowPlaceholder() {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "-",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}
