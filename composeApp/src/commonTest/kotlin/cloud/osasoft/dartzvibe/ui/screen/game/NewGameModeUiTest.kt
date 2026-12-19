package cloud.osasoft.dartzvibe.ui.screen.game

import cloud.osasoft.dartzvibe.data.model.GameMode
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe

/** What New Game shows for each mode, as it was when its `isX` checks were replaced by [newGameModeUi]. */
class NewGameModeUiTest : FreeSpec({

    data class Expected(
        val mode: GameMode,
        val description: String,
        val showsDoubleOptions: Boolean,
        val showsLegsOption: Boolean,
        val showsCheckoutRounds: Boolean,
        val showsRouletteGoal: Boolean,
    )

    val expected = listOf(
        Expected(
            mode = GameMode.CLASSIC,
            description = "Count down from 501 to 0",
            showsDoubleOptions = true,
            showsLegsOption = true,
            showsCheckoutRounds = false,
            showsRouletteGoal = false,
        ),
        Expected(
            mode = GameMode.PARCHEESI,
            description = "Count up to 501. Match another player's score to knock them back to 0!",
            showsDoubleOptions = true,
            showsLegsOption = true,
            showsCheckoutRounds = false,
            showsRouletteGoal = false,
        ),
        Expected(
            mode = GameMode.CRICKET,
            description = "Close segments and score points on closed numbers!",
            showsDoubleOptions = false,
            showsLegsOption = true,
            showsCheckoutRounds = false,
            showsRouletteGoal = false,
        ),
        Expected(
            mode = GameMode.CHECKOUT_PRACTICE,
            description = "Practice finishing! Random checkout targets with 3 darts per round.",
            showsDoubleOptions = false,
            showsLegsOption = false,
            showsCheckoutRounds = true,
            showsRouletteGoal = false,
        ),
        Expected(
            mode = GameMode.ROULETTE,
            description = "Random target each round! Score points by hitting the target segment.",
            showsDoubleOptions = false,
            showsLegsOption = false,
            showsCheckoutRounds = false,
            showsRouletteGoal = true,
        ),
    )

    "Should describe every game mode" {
        // GIVEN the expectations below
        // WHEN their modes are listed
        val described = expected.map { it.mode }

        // THEN none is missing: a new mode needs its row here
        described shouldBe GameMode.entries
    }

    "Should keep each mode's description and options" - {
        withData(nameFn = { it.mode.name }, expected) { case ->
            // GIVEN a mode
            // WHEN New Game resolves it
            val ui = newGameModeUi(case.mode)

            // THEN it shows what the mode showed before
            ui.description(501) shouldBe case.description
            ui.showsDoubleOptions shouldBe case.showsDoubleOptions
            ui.showsLegsOption shouldBe case.showsLegsOption
            ui.showsCheckoutRounds shouldBe case.showsCheckoutRounds
            ui.showsRouletteGoal shouldBe case.showsRouletteGoal
        }
    }
})
