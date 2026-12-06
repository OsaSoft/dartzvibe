package cloud.osasoft.dartzvibe.ui.screen.game.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.ui.screen.achievements.AchievementMedal
import cloud.osasoft.dartzvibe.ui.screen.game.AchievementUnlock
import kotlinx.coroutines.delay
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** How long the last queued celebration stays up. */
private const val CELEBRATION_MILLIS = 3_500L

/** Shorter while more are waiting, so a burst (a 180 unlocks several) doesn't lag behind the game. */
private const val QUEUED_CELEBRATION_MILLIS = 1_800L

/** The banner's height: a top app bar's, so at the top it covers the bar and nothing of the game below it. */
private val BannerSlotHeight = 64.dp

/**
 * The "Achievement unlocked" banner: [celebration] slides in over the top bar (or, with [atBottom], at the bottom of
 * the screen: Scoreboard mode has no top bar and shows the thrower's name there), and [onDismiss] is called after a
 * few seconds or on a tap, which brings in the next queued one. It's an overlay of a fixed height, so the input never
 * moves and long text never makes it cover more; it takes no touches outside the banner itself.
 */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
fun AchievementCelebration(
    celebration: AchievementUnlock?,
    players: Map<Uuid, Player>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    moreQueued: Boolean = false,
    atBottom: Boolean = false,
) {
    val currentMoreQueued = rememberUpdatedState(moreQueued)
    val currentOnDismiss = rememberUpdatedState(onDismiss)
    if (celebration != null) {
        // Keyed by the unlock: the same achievement for two players is two banners
        LaunchedEffect(celebration) {
            delay(QUEUED_CELEBRATION_MILLIS)
            // Stay up the full time unless more are waiting (they may have arrived meanwhile)
            if (!currentMoreQueued.value) delay(CELEBRATION_MILLIS - QUEUED_CELEBRATION_MILLIS)
            currentOnDismiss.value()
        }
    }
    AnimatedContent(
        targetState = celebration,
        transitionSpec = {
            val from = if (atBottom) 1 else -1
            // The old banner only fades, unclipped: sliding it out under a clip left a sliver of it over the top bar
            (slideInVertically { from * it } + fadeIn()) togetherWith fadeOut() using SizeTransform(clip = false)
        },
        contentAlignment = if (atBottom) Alignment.BottomCenter else Alignment.TopCenter,
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    if (atBottom) WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal else WindowInsetsSides.Top,
                ),
            ),
        label = "achievementCelebration",
    ) { shown ->
        if (shown != null) {
            CelebrationBanner(
                unlock = shown,
                playerName = players[shown.playerId]?.name,
                onClick = { currentOnDismiss.value() },
            )
        }
    }
}

@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
private fun CelebrationBanner(
    unlock: AchievementUnlock,
    playerName: String?,
    onClick: () -> Unit,
) {
    val achievement = unlock.achievement
    val spoken = listOfNotNull("Achievement unlocked", playerName, achievement.title, achievement.description)
        .joinToString(". ")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(BannerSlotHeight)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxSize()
                .clearAndSetSemantics {
                    contentDescription = spoken
                    liveRegion = LiveRegionMode.Polite
                }
                .clickable(onClick = onClick),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                AchievementMedal(unlocked = true, size = 36.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(achievement.title) }
                            playerName?.let { append(" · $it") }
                        },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = achievement.description,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The results dialogs' "Achievements unlocked" list: one line per unlock, with the player's name. */
@Suppress("ktlint:standard:function-naming")
@OptIn(ExperimentalUuidApi::class)
@Composable
fun GameAchievementsSummary(
    unlocks: List<AchievementUnlock>,
    players: Map<Uuid, Player>,
    showNames: Boolean,
    modifier: Modifier = Modifier,
) {
    if (unlocks.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Achievements unlocked",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        unlocks.forEach { unlock ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                AchievementMedal(unlocked = true, size = 28.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = unlock.achievement.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val name = players[unlock.playerId]?.name
                    Text(
                        text = if (showNames && name != null) {
                            "$name · ${unlock.achievement.description}"
                        } else {
                            unlock.achievement.description
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
