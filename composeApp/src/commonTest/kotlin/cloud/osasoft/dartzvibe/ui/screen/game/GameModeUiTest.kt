package cloud.osasoft.dartzvibe.ui.screen.game

import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameType
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** What each mode's game screen shows, as it was when the per-mode `if` chains were replaced by [gameModeUi]. */
@OptIn(ExperimentalUuidApi::class)
class GameModeUiTest : FreeSpec({

    data class Expected(
        val mode: GameMode,
        val gameType: GameType,
        val title: String,
        val showsSoloIcon: Boolean,
        val showsRoundNumber: Boolean,
        val centersDartsBesideSummary: Boolean,
        val fitsInputToHeight: Boolean,
        val endTurnLabel: String,
        val gameCompleteTitle: String,
    )

    val expected = listOf(
        Expected(
            mode = GameMode.CLASSIC,
            gameType = GameType.CLASSIC_301,
            title = "301",
            showsSoloIcon = true,
            showsRoundNumber = true,
            centersDartsBesideSummary = false,
            fitsInputToHeight = true,
            endTurnLabel = "End Turn",
            gameCompleteTitle = "Game Over!",
        ),
        Expected(
            mode = GameMode.PARCHEESI,
            gameType = GameType.CLASSIC_501,
            title = "501",
            showsSoloIcon = true,
            showsRoundNumber = true,
            centersDartsBesideSummary = false,
            fitsInputToHeight = true,
            endTurnLabel = "End Turn",
            gameCompleteTitle = "Game Over!",
        ),
        Expected(
            mode = GameMode.CRICKET,
            gameType = GameType.CRICKET_REGULAR,
            title = "Regular",
            showsSoloIcon = true,
            showsRoundNumber = true,
            centersDartsBesideSummary = true,
            fitsInputToHeight = true,
            endTurnLabel = "End Turn",
            gameCompleteTitle = "Game Over!",
        ),
        Expected(
            mode = GameMode.CHECKOUT_PRACTICE,
            gameType = GameType.CHECKOUT_EASY,
            title = "Checkout Practice",
            showsSoloIcon = false,
            showsRoundNumber = false,
            centersDartsBesideSummary = false,
            fitsInputToHeight = true,
            endTurnLabel = "Next Target",
            gameCompleteTitle = "Practice Complete!",
        ),
        Expected(
            mode = GameMode.ROULETTE,
            gameType = GameType.ROULETTE_ROUNDS,
            title = "Roulette",
            showsSoloIcon = false,
            showsRoundNumber = false,
            centersDartsBesideSummary = false,
            fitsInputToHeight = false,
            endTurnLabel = "End Turn",
            gameCompleteTitle = "Roulette Complete!",
        ),
    )

    "Should describe every game mode" {
        // GIVEN the expectations below
        // WHEN their modes are listed
        val described = expected.map { it.mode }

        // THEN none is missing: a new mode needs its row here
        described shouldBe GameMode.entries
    }

    "Should keep each mode's title, labels and layout flags" - {
        withData(nameFn = { it.mode.name }, expected) { case ->
            // GIVEN a game of the mode
            val config = GameConfig(
                gameType = case.gameType,
                gameMode = case.mode,
                playerIds = listOf(Uuid.parse("00000000-0000-0000-0000-000000000001")),
            )

            // WHEN the game screen resolves the mode
            val ui = gameModeUi(case.mode)

            // THEN it shows what the mode showed before
            ui.title(config) shouldBe case.title
            ui.showsSoloIcon shouldBe case.showsSoloIcon
            ui.showsRoundNumber shouldBe case.showsRoundNumber
            ui.centersDartsBesideSummary shouldBe case.centersDartsBesideSummary
            ui.fitsInputToHeight shouldBe case.fitsInputToHeight
            ui.endTurnLabel shouldBe case.endTurnLabel
            ui.gameCompleteTitle shouldBe case.gameCompleteTitle
        }
    }

    "Should fit the input to the height where the screen did before: a checkout slot, or Cricket" - {
        withData(nameFn = { it.name }, GameMode.entries) { mode ->
            // GIVEN a loaded game of the mode
            val config = GameConfig(
                gameType = mode.supportedTypes.first(),
                gameMode = mode,
                playerIds = listOf(Uuid.parse("00000000-0000-0000-0000-000000000001")),
            )
            val state = ActiveGameState(
                session = GameSession(
                    id = Uuid.parse("00000000-0000-0000-0000-000000000002"),
                    config = config,
                    startedAt = 0L,
                ),
                isLoading = false,
            )

            // WHEN the game screen resolves its mode
            val ui = state.modeUi

            // THEN the flag is what the screen computed before
            ui?.fitsInputToHeight shouldBe (state.hasCheckoutSlot || state.isCricket)
        }
    }
})
