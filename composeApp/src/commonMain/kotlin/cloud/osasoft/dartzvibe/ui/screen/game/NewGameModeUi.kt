package cloud.osasoft.dartzvibe.ui.screen.game

import cloud.osasoft.dartzvibe.data.model.GameMode

/**
 * What New Game shows for one [GameMode]: the line under the mode chips and which rows the Game Options card has.
 * No field has a default, and [newGameModeUi] is the only place that maps a mode to one, so a new mode doesn't
 * compile until it says what its options are.
 */
internal data class NewGameModeUi(
    /** The line under the mode chips; it gets the selected game type's starting score. */
    val description: (targetScore: Int) -> String,
    /** The Double In and Double Out switches. */
    val showsDoubleOptions: Boolean,
    /** The Legs to Win picker. */
    val showsLegsOption: Boolean,
    /** The Rounds picker of Checkout Practice (`NewGameState.checkoutPracticeRounds`). */
    val showsCheckoutRounds: Boolean,
    /** Roulette's goal: Rounds or Target Score, as the game type says. */
    val showsRouletteGoal: Boolean,
)

/** The one place a [GameMode] becomes its New Game description. */
internal fun newGameModeUi(mode: GameMode): NewGameModeUi = when (mode) {
    GameMode.CLASSIC -> NewGameModeUi(
        description = { targetScore -> "Count down from $targetScore to 0" },
        showsDoubleOptions = true,
        showsLegsOption = true,
        showsCheckoutRounds = false,
        showsRouletteGoal = false,
    )

    GameMode.PARCHEESI -> NewGameModeUi(
        description = { targetScore ->
            "Count up to $targetScore. Match another player's score to knock them back to 0!"
        },
        showsDoubleOptions = true,
        showsLegsOption = true,
        showsCheckoutRounds = false,
        showsRouletteGoal = false,
    )

    GameMode.CRICKET -> NewGameModeUi(
        description = { "Close segments and score points on closed numbers!" },
        showsDoubleOptions = false,
        showsLegsOption = true,
        showsCheckoutRounds = false,
        showsRouletteGoal = false,
    )

    GameMode.CHECKOUT_PRACTICE -> NewGameModeUi(
        description = { "Practice finishing! Random checkout targets with 3 darts per round." },
        showsDoubleOptions = false,
        showsLegsOption = false,
        showsCheckoutRounds = true,
        showsRouletteGoal = false,
    )

    GameMode.ROULETTE -> NewGameModeUi(
        description = { "Random target each round! Score points by hitting the target segment." },
        showsDoubleOptions = false,
        showsLegsOption = false,
        showsCheckoutRounds = false,
        showsRouletteGoal = true,
    )
}
