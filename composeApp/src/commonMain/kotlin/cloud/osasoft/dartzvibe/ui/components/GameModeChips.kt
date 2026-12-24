package cloud.osasoft.dartzvibe.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cloud.osasoft.dartzvibe.data.model.GameMode

/** The game-mode filter of Statistics, Head-to-Head and Leaderboard: one chip per mode in [modes], wrapping. */
@Suppress("ktlint:standard:function-naming")
@Composable
fun GameModeChips(
    selectedMode: GameMode,
    onSelectMode: (GameMode) -> Unit,
    modifier: Modifier = Modifier,
    modes: List<GameMode> = GameMode.entries,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        modes.forEach { mode ->
            FilterChip(
                selected = selectedMode == mode,
                onClick = { onSelectMode(mode) },
                label = { Text(mode.displayName) },
            )
        }
    }
}
