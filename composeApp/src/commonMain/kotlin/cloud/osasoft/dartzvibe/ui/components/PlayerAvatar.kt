package cloud.osasoft.dartzvibe.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import cloud.osasoft.dartzvibe.ui.theme.AvatarColors

/**
 * A player's avatar: the first letter of [name] on a circle [size] wide.
 *
 * [avatarColor] is the player's `Player.avatarColor` (an [AvatarColors] index), with a white letter. Null draws the
 * brand-red circle (`colorScheme.primary`) instead, for the screens that don't show the player's own colour.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun PlayerAvatar(
    name: String,
    avatarColor: Int?,
    size: Dp,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarColor?.let { AvatarColors.getColor(it) } ?: MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.take(1).uppercase(),
            style = textStyle,
            color = if (avatarColor != null) Color.White else MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.Bold,
        )
    }
}
