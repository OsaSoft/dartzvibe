package cloud.osasoft.dartzvibe.ui.screen.achievements

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Gold medal fill and the trophy drawn on it. Both themes use the same pair: the dark trophy keeps ~9:1 on the gold,
 * and the gold disc reads on light and dark surfaces alike, so the medal needs no per-theme colours.
 */
internal val MedalGold = Color(0xFFFFC107)
internal val MedalOnGold = Color(0xFF4E342E)

/** Gold for progress bars: the medal gold on dark surfaces, a deep gold that keeps ~4.5:1 on light ones. */
@Composable
internal fun achievementProgressColor(): Color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
    MedalGold
} else {
    Color(0xFF8D6E00)
}

/** A gold progress bar on the outline-variant track, without Material's gap and end dot. */
@Suppress("ktlint:standard:function-naming")
@Composable
fun AchievementProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    LinearProgressIndicator(
        progress = { progress },
        color = achievementProgressColor(),
        trackColor = MaterialTheme.colorScheme.outlineVariant,
        gapSize = 0.dp,
        drawStopIndicator = {},
        modifier = modifier,
    )
}

/** A round medal: a trophy on gold when [unlocked], a padlock on the surface variant otherwise. */
@Suppress("ktlint:standard:function-naming")
@Composable
fun AchievementMedal(
    unlocked: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (unlocked) MedalGold else MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (unlocked) Icons.Default.EmojiEvents else Icons.Default.Lock,
            contentDescription = null,
            tint = if (unlocked) MedalOnGold else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.55f),
        )
    }
}
