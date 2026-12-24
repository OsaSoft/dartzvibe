package cloud.osasoft.dartzvibe.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * A screen's body inside a `Box`: a centred spinner while [isLoading], the centred "Error: …" line when [error] is
 * set, otherwise [content] (which picks its own empty state).
 */
@Suppress("ktlint:standard:function-naming")
@Composable
fun BoxScope.LoadingOrError(
    isLoading: Boolean,
    error: String?,
    content: @Composable BoxScope.() -> Unit,
) {
    when {
        isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

        error != null -> Text(
            text = "Error: $error",
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.align(Alignment.Center),
        )

        else -> content()
    }
}
