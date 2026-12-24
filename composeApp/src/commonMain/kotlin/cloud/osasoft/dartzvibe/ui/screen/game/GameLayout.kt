package cloud.osasoft.dartzvibe.ui.screen.game

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import cloud.osasoft.dartzvibe.data.model.AppSettingsData
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.ui.screen.game.components.CricketMinRowHeight
import cloud.osasoft.dartzvibe.ui.screen.game.components.CricketRowHeight
import cloud.osasoft.dartzvibe.ui.screen.game.components.CricketTargetKeyHeight
import cloud.osasoft.dartzvibe.ui.screen.game.components.KeypadPadding
import cloud.osasoft.dartzvibe.ui.screen.game.components.KeypadRowGap
import cloud.osasoft.dartzvibe.ui.screen.game.components.cricketPadHeightPx
import cloud.osasoft.dartzvibe.ui.screen.game.components.fitScoreboardRowHeight

/**
 * The game below the top bar: loading, error, or the header with the input below it. [onHeaderHeight] gets the
 * header's height in pixels each time it's laid out (the win dialog sits below it).
 */
@Suppress("ktlint:standard:function-naming")
@Composable
internal fun GameBody(
    state: ActiveGameState,
    settings: AppSettingsData,
    scrollState: ScrollState,
    onHeaderHeight: (Int) -> Unit,
    onFreeBelowInput: (Int) -> Unit,
    onMultiplierChange: (Multiplier) -> Unit,
    onScoreSelect: (segment: Int, multiplier: Multiplier) -> Unit,
    onMiss: () -> Unit,
    onUndo: () -> Unit,
    onEndTurn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isLoading) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
    } else if (state.error != null) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Error: ${state.error}",
                color = MaterialTheme.colorScheme.error,
            )
        }
    } else {
        BoxWithConstraints(modifier = modifier) {
            // The screen's height without the bars: stable for the whole game
            val viewportHeight = maxHeight
            HeaderThenInput(
                viewportHeight = viewportHeight,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
                // Cricket: on short phones the scoreboard rows shrink so the pad fits below them
                shrink = cricketHeaderShrink(state = state, showMultiplierButtons = settings.showMultiplierButtons),
                onHeaderHeight = onHeaderHeight,
                onFreeBelowInput = onFreeBelowInput,
                header = { cricketRowHeight ->
                    GameHeader(
                        state = state,
                        showCheckoutHints = settings.showCheckoutHints,
                        showKnockoutHints = settings.showKnockoutHints,
                        cricketRowHeight = cricketRowHeight,
                        onUndo = onUndo,
                    )
                },
                input = { heightLeft ->
                    GameInput(
                        state = state,
                        settings = settings,
                        // Classic, Parcheesi, Checkout Practice and Cricket fit the input to the height their fixed
                        // rows leave, so short phones don't scroll; Roulette keeps main's layout
                        maxHeight = heightLeft.takeIf { state.hasCheckoutSlot || state.isCricket },
                        onMultiplierChange = onMultiplierChange,
                        onScoreSelect = onScoreSelect,
                        onMiss = onMiss,
                        onEndTurn = onEndTurn,
                    )
                },
            )
        }
    }
}

/**
 * How the header may shrink on a short screen: its [rows] flexible rows (the Cricket scoreboard's) shrink, down to
 * [minRowHeight], so the input gets [inputHeight].
 */
private data class HeaderShrink(
    val rows: Int,
    val inputHeight: Dp,
    val minRowHeight: Dp,
)

/**
 * Cricket's [HeaderShrink]: the scoreboard's rows give way so the Cricket pad gets keys [CricketTargetKeyHeight]
 * tall. Null in the other modes, whose header never shrinks.
 */
@Composable
private fun cricketHeaderShrink(
    state: ActiveGameState,
    showMultiplierButtons: Boolean,
): HeaderShrink? {
    val cricketState = state.cricketState?.takeIf { state.isCricket } ?: return null
    val hintLine = MaterialTheme.typography.labelSmall.lineHeight
    val inputHeight = with(LocalDensity.current) {
        // The S/D/T row (MultiplierButton is 40 dp), or the swipe hint (one label line under 4 dp of padding)
        val hintHeight = (if (hintLine.isSp) hintLine.toDp() else 0.dp) + 4.dp
        cricketPadHeightPx(
            keyHeightPx = CricketTargetKeyHeight.roundToPx(),
            paddingPx = KeypadPadding.roundToPx(),
            gapPx = KeypadRowGap.roundToPx(),
            topRowPx = if (showMultiplierButtons) 40.dp.roundToPx() else 0,
            bottomRowPx = if (showMultiplierButtons) 0 else hintHeight.roundToPx(),
        ).toDp()
    }
    // Never below the rows' own text (the marks' titleSmall in a box 2 dp under the row, the labelLarge label), so a
    // larger font scale can't clip them
    val minRowHeight = with(LocalDensity.current) {
        val marksLine = MaterialTheme.typography.titleSmall.lineHeight
        val labelLine = MaterialTheme.typography.labelLarge.lineHeight
        maxOf(
            CricketMinRowHeight,
            (if (marksLine.isSp) marksLine.toDp() else 0.dp) + 2.dp,
            if (labelLine.isSp) labelLine.toDp() else 0.dp,
        )
    }
    return HeaderShrink(
        rows = cricketState.segments.segments.size,
        inputHeight = inputHeight,
        minRowHeight = minRowHeight,
    )
}

/**
 * Stacks [header] and [input] like a Column (inside the screen's vertical scroll) and passes [input] the height the
 * header leaves of [viewportHeight]. The header is measured first and on its own, so that height depends only on
 * the viewport and the header's fixed rows, never on what the input shows (board, keypad or End Turn).
 *
 * [header] gets null for its normal layout. With [shrink], if that leaves the input less than its height, the header
 * gets a row height instead: the compact layout, with its flexible rows as tall as lets the input fit (see
 * [fitScoreboardRowHeight]), between [CricketMinRowHeight] and [CricketRowHeight].
 */
@Suppress("ktlint:standard:function-naming")
@Composable
private fun HeaderThenInput(
    viewportHeight: Dp,
    header: @Composable (rowHeight: Dp?) -> Unit,
    input: @Composable (heightLeft: Dp) -> Unit,
    modifier: Modifier = Modifier,
    shrink: HeaderShrink? = null,
    onHeaderHeight: (Int) -> Unit = {},
    onFreeBelowInput: (Int) -> Unit = {},
) {
    SubcomposeLayout(modifier = modifier) { constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val viewportPx = viewportHeight.roundToPx()
        val measureHeader = { slot: HeaderSlot, rowHeight: Dp? ->
            subcompose(slot) { header(rowHeight) }.map { it.measure(childConstraints) }
        }
        val fullHeader = measureHeader(HeaderSlot.HEADER, null)
        val inputPx = shrink?.inputHeight?.roundToPx()
        val headerPlaceables = if (inputPx == null || viewportPx - fullHeader.sumOf { it.height } >= inputPx) {
            fullHeader
        } else {
            // Measure the compact header at the smallest rows, then size the rows to what the input leaves
            val minRowPx = shrink.minRowHeight.roundToPx()
            val atMinRows = measureHeader(HeaderSlot.HEADER_AT_MIN_ROWS, minRowPx.toDp())
            val rowPx = fitScoreboardRowHeight(
                availablePx = viewportPx,
                fixedPx = atMinRows.sumOf { it.height } - shrink.rows * minRowPx,
                padPx = inputPx,
                rows = shrink.rows,
                minPx = minRowPx,
                nominalPx = CricketRowHeight.roundToPx(),
            )
            if (rowPx == minRowPx) atMinRows else measureHeader(HeaderSlot.HEADER_FITTED, rowPx.toDp())
        }
        val headerHeight = headerPlaceables.sumOf { it.height }
        onHeaderHeight(headerHeight)
        val heightLeft = (viewportPx - headerHeight).coerceAtLeast(0).toDp()
        val inputPlaceables = subcompose(HeaderSlot.INPUT) { input(heightLeft) }.map { it.measure(childConstraints) }
        val placeables = headerPlaceables + inputPlaceables
        onFreeBelowInput((viewportPx - placeables.sumOf { it.height }).coerceAtLeast(0))
        val height = constraints.constrainHeight(placeables.sumOf { it.height })

        layout(constraints.maxWidth, height) {
            var y = 0
            placeables.forEach { placeable ->
                placeable.place(x = 0, y = y)
                y += placeable.height
            }
        }
    }
}

private enum class HeaderSlot { HEADER, HEADER_AT_MIN_ROWS, HEADER_FITTED, INPUT }
