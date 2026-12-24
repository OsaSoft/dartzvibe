package cloud.osasoft.dartzvibe.ui.theme

import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual

/** A snackbar is drawn in the scheme's inverse colours: its text, and its action label (Retry on a failed save). */
class SnackbarColorsTest : FreeSpec({

    "Snackbar text" - {
        withData(
            nameFn = { "Should reach 4.5:1 for the message and the action label in ${it.first} theme" },
            "light" to LightColorScheme,
            "dark" to DarkColorScheme,
        ) { (_, scheme) ->
            // GIVEN the theme's snackbar surface
            val surface = scheme.inverseSurface

            // WHEN measuring the message and the action label against it
            // THEN both meet WCAG AA for normal-size text
            contrastRatio(scheme.inverseOnSurface, surface) shouldBeGreaterThanOrEqual 4.5f
            contrastRatio(scheme.inversePrimary, surface) shouldBeGreaterThanOrEqual 4.5f
        }
    }
})
