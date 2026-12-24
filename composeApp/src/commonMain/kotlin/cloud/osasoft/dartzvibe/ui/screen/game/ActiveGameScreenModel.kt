package cloud.osasoft.dartzvibe.ui.screen.game

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.repository.AppSettingsRepository
import cloud.osasoft.dartzvibe.data.repository.GameRepository
import cloud.osasoft.dartzvibe.data.repository.PlayerRepository
import cloud.osasoft.dartzvibe.domain.game.GameEngine
import cloud.osasoft.dartzvibe.domain.game.RewindResult
import cloud.osasoft.dartzvibe.domain.game.ThrowResult
import cloud.osasoft.dartzvibe.domain.game.TurnResult
import cloud.osasoft.dartzvibe.domain.game.TurnRewind
import cloud.osasoft.dartzvibe.ui.screen.launchToCompletion
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class ActiveGameScreenModel(
    private val gameRepository: GameRepository,
    private val playerRepository: PlayerRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val sessionId: Uuid,
    /** Where the achievement baseline (every saved game, evaluated per player) is computed, off the main thread. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ScreenModel {

    private val log = Logger.withTag("ActiveGameScreenModel")

    private val _state = MutableStateFlow(ActiveGameState())
    val state: StateFlow<ActiveGameState> = _state.asStateFlow()

    // Declared before init: loadGame() may run synchronously on an immediate dispatcher
    private val saveMutex = Mutex()
    private var pendingSave: GameSession? = null
    private var lastSaveRequested: GameSession? = null
    private var saveFailureCount = 0

    // Achievements: the baseline and what this game has already celebrated; the queue on screen stays in the state
    private val achievements = GameAchievementTracker(gameRepository, computeDispatcher)

    init {
        log.d { "Created for session $sessionId" }
        loadGame()
    }

    override fun onDispose() {
        log.d { "Disposed for session $sessionId" }
    }

    private fun loadGame() {
        screenModelScope.launch {
            try {
                _state.update { it.copy(isLoading = true) }

                // Load game session
                val session = gameRepository.getGameSessionById(sessionId).first()
                if (session == null) {
                    _state.update { it.copy(isLoading = false, error = "Game not found") }
                    return@launch
                }

                // Load players
                val allPlayers = playerRepository.getAllPlayers().first()
                val playersMap = allPlayers.associateBy { it.id }

                lastSaveRequested = session

                // A game that is no longer in progress (the process died with the Game Over dialog up and the
                // screen stack was restored) never comes back playable
                when (session.status) {
                    GameStatus.IN_PROGRESS -> {}

                    GameStatus.COMPLETED -> {
                        // The Game Over dialog again, over the final scores. No Undo: that needs the engine from
                        // before the winning End Turn (pendingWinEngine), which is gone
                        _state.update {
                            it.copy(
                                session = session,
                                players = playersMap,
                                engine = GameEngine.fromSession(session),
                                isLoading = false,
                                showGameCompleteDialog = true,
                                lastTurnResult = session.winnerId?.let { winnerId -> TurnResult.MatchWon(winnerId) },
                            )
                        }
                        return@launch
                    }

                    GameStatus.ABANDONED -> {
                        // No engine: nothing to play, and the message replaces the game (and the scoreboard view)
                        _state.update {
                            it.copy(
                                session = session,
                                players = playersMap,
                                isLoading = false,
                                error = "This game was abandoned",
                            )
                        }
                        return@launch
                    }
                }

                // Create game engine
                val engine = GameEngine.fromSession(session)

                _state.update {
                    it.copy(
                        session = session,
                        players = playersMap,
                        engine = engine,
                        isLoading = false,
                    )
                }

                log.d { "Loaded game session: ${session.id}" }
                // After the game shows: a long history must not hold up the game screen
                loadAchievementBaseline(session)
            } catch (e: Exception) {
                log.e(e) { "Error loading game" }
                _state.update { it.copy(isLoading = false, error = e.message ?: "Couldn't load the game") }
            }
        }
    }

    private fun loadAchievementBaseline(session: GameSession) {
        screenModelScope.launch {
            achievements.loadAchievementBaseline(session)
        }
    }

    /** Queues a celebration for every achievement [live] unlocks that hasn't been shown yet. */
    private fun celebrateNewAchievements(live: GameSession) {
        val unlocks = achievements.newAchievements(live)
        if (unlocks.isEmpty()) return
        _state.update { it.copy(celebrations = it.celebrations + unlocks) }
    }

    /**
     * After an undo: drops queued celebrations the rewound game no longer earns, so a banner never announces
     * something just taken back. They stay celebrated, as an achievement shows at most once per game.
     */
    private fun dropRevokedCelebrations(live: GameSession) {
        val stillEarned = achievements.stillEarned(queued = _state.value.celebrations, live = live) ?: return
        _state.update { state ->
            state.copy(
                celebrations = state.celebrations.filter {
                    it.achievement in stillEarned[it.playerId].orEmpty()
                },
            )
        }
    }

    /** The celebration on screen has had its time (or was tapped away): show the next one. */
    fun dismissCelebration() {
        _state.update { it.copy(celebrations = it.celebrations.drop(1)) }
    }

    /** Scoreboard mode: the player tapped the scoreboard view; show the game screen to enter their darts. */
    fun openScoring() {
        _state.update { it.copy(isScoringOpen = true) }
    }

    /**
     * The top bar's Scoreboard mode toggle. Turning it on shows the scoreboard straight away; turning it off keeps the
     * game screen. The choice is saved, so the next game starts the same way.
     */
    fun setScoreboardMode(enabled: Boolean) {
        _state.update { it.copy(isScoringOpen = !enabled) }
        launchToCompletion {
            appSettingsRepository.setScoreboardMode(enabled)
        }
    }

    fun setMultiplier(multiplier: Multiplier) {
        _state.update { it.copy(selectedMultiplier = multiplier) }
    }

    fun onMiss() {
        submitThrow(0, Multiplier.SINGLE)
    }

    fun onScoreSelect(segment: Int, multiplier: Multiplier) {
        // Validate: no triple bull
        if (segment == 25 && multiplier == Multiplier.TRIPLE) {
            return
        }
        submitThrow(segment, multiplier)
    }

    private fun submitThrow(segment: Int, multiplier: Multiplier) {
        // The keypad is hidden then; also guards a reopened winning turn against a late tap
        if (!_state.value.canThrow || _state.value.isWinDialogUp) return
        val engine = _state.value.engine ?: return

        val (newEngine, result) = engine.addThrow(segment, multiplier)
        // The engine refused the dart: keep the state (and the last dart's result) as it is
        if (result is ThrowResult.Rejected) return

        // Check for knockout in throw result (Parcheesi mode)
        val knockedOutIds = if (result is ThrowResult.SuccessWithKnockout) {
            result.knockedOutPlayerIds
        } else {
            emptyList()
        }

        _state.update {
            it.copy(
                engine = newEngine,
                session = newEngine.toGameSession(),
                selectedMultiplier = Multiplier.SINGLE,
                lastThrowResult = result,
                showKnockoutDialog = knockedOutIds.isNotEmpty(),
                knockedOutPlayerIds = knockedOutIds,
            )
        }

        celebrateNewAchievements(achievements.liveSession(newEngine, isBust = result is ThrowResult.Bust))

        // Auto-end turn on checkout (leg won) or Cricket win
        when (result) {
            is ThrowResult.Checkout -> endTurn()
            is ThrowResult.CricketWin -> endTurn()
            else -> {}
        }
    }

    /**
     * Removes the last dart or, with no darts thrown, reopens the previous player's turn in this leg
     * with all their darts. Never crosses into a finished leg.
     */
    fun undo() {
        if (_state.value.isWinDialogUp) return
        val engine = _state.value.engine ?: return
        val rewind = TurnRewind.undo(engine) ?: return
        applyRewind(rewind)
    }

    /**
     * Undo from the leg-won / game-over dialogs: closes the dialog, reverts the leg (and match) win and reopens
     * the winning turn with its last dart in place (a Checkout Practice checkout: without its checkout dart).
     */
    fun undoWin() {
        val current = _state.value
        // Only while the win is pending: not after a second tap, nor once Continue swapped in the next leg
        if (current.pendingWinEngine == null || !current.canUndoWin) return
        val engine = current.engine ?: return
        // Practice checkout: the reopened round loses its checkout dart and is live again, as TurnRewind.rewindTurn
        // reopens it. A missed final round keeps all its darts, like any reopened round
        if (current.isCheckoutPractice && current.lastThrowResult is ThrowResult.Checkout) {
            TurnRewind.undoLastThrow(engine)?.let { rewind ->
                applyRewind(rewind)
                return
            }
        }
        // The screen already shows the engine before the winning End Turn, which is what rewinding the win
        // produces (TurnRewindTest): keep it, so nothing moves when the dialog closes
        _state.update {
            it.copy(
                lastTurnResult = null,
                showGameCompleteDialog = false,
                showLegWonDialog = false,
                pendingWinEngine = null,
                gameAchievements = emptyList(),
            )
        }
        // In-progress darts are never saved: persist the state at the start of the reopened turn
        val turnStart = TurnRewind.turnStartSession(engine.toGameSession())
        if (turnStart != lastSaveRequested) saveGame(turnStart)
    }

    private fun applyRewind(rewind: RewindResult) {
        val newEngine = rewind.engine
        _state.update {
            it.copy(
                engine = newEngine,
                session = newEngine.toGameSession(),
                selectedMultiplier = Multiplier.SINGLE,
                lastThrowResult = rewind.lastThrowResult,
                lastTurnResult = null,
                showGameCompleteDialog = false,
                showLegWonDialog = false,
                showKnockoutDialog = false,
                knockedOutPlayerIds = emptyList(),
                pendingWinEngine = null,
                gameAchievements = emptyList(),
            )
        }
        dropRevokedCelebrations(
            achievements.liveSession(newEngine, isBust = rewind.lastThrowResult is ThrowResult.Bust),
        )
        // In-progress darts are never saved: persist the state at the start of the reopened turn
        val turnStart = TurnRewind.turnStartSession(newEngine.toGameSession())
        if (turnStart != lastSaveRequested) saveGame(turnStart)
    }

    fun endTurn() {
        if (_state.value.isWinDialogUp) return
        val engine = _state.value.engine ?: return

        val (newEngine, result) = engine.endTurn()
        if (result is TurnResult.Rejected) return

        val isWin = result is TurnResult.LegWon || result is TurnResult.MatchWon

        _state.update {
            if (isWin) {
                // Freeze the screen on the leg as it ended behind the dialog; Continue swaps in the next leg
                it.copy(
                    pendingWinEngine = newEngine,
                    lastTurnResult = result,
                    showGameCompleteDialog = result is TurnResult.MatchWon,
                    showLegWonDialog = result is TurnResult.LegWon,
                    selectedMultiplier = Multiplier.SINGLE,
                )
            } else {
                it.copy(
                    engine = newEngine,
                    session = newEngine.toGameSession(),
                    lastTurnResult = result,
                    showKnockoutDialog = false,
                    knockedOutPlayerIds = emptyList(),
                    selectedMultiplier = Multiplier.SINGLE,
                    lastThrowResult = null,
                    // The turn passed on: Scoreboard mode shows the next thrower
                    isScoringOpen = false,
                )
            }
        }

        val endedSession = newEngine.toGameSession()
        celebrateNewAchievements(endedSession)
        if (result is TurnResult.MatchWon) {
            _state.update { it.copy(gameAchievements = achievements.achievementsOfGame(endedSession)) }
        }

        // Save game state
        saveGame(endedSession)
    }

    /**
     * Saves are serialized and latest-wins: each launch writes whatever session is newest when it gets the lock,
     * so a slow earlier save (e.g. the COMPLETED one before a dialog Undo) can never land after a newer one.
     */
    private fun saveGame(session: GameSession) {
        pendingSave = session
        lastSaveRequested = session
        // Abandon, Finish and Back pop right after a save is requested, which disposes this model
        launchToCompletion {
            saveMutex.withLock {
                val toSave = pendingSave ?: return@withLock
                pendingSave = null
                try {
                    gameRepository.updateGameSession(toSave)
                    // Each save holds the whole game, so this one also stored what a failed one before it didn't
                    _state.update { if (it.saveFailure == null) it else it.copy(saveFailure = null) }
                    log.d { "Saved game session: ${toSave.id}" }
                } catch (e: Exception) {
                    // Not the full-screen error: the game is only in the engine now, so it has to stay playable
                    log.e(e) { "Error saving game" }
                    // A fixed text: the exception's own message (SQLite's, or none at all) is no use to a player
                    val failure = SaveFailure(++saveFailureCount, "Couldn't save the game")
                    _state.update { it.copy(saveFailure = failure) }
                }
            }
        }
    }

    /** Retry on the failed-save message: saves the latest session again. */
    fun retrySave() {
        if (_state.value.saveFailure == null) return
        lastSaveRequested?.let(::saveGame)
    }

    /** The failed-save message was closed without Retry; the next turn's save stores everything anyway. */
    fun dismissSaveFailure() {
        _state.update { it.copy(saveFailure = null) }
    }

    /**
     * Continue, step 1: swaps the next leg in while the Leg Won dialog stays up, so the ended leg is never seen
     * without the dialog. The UI calls [closeLegWonDialog] once a frame of the new leg is drawn. A repeated tap
     * does nothing.
     */
    fun continueToNextLeg() {
        _state.update {
            if (!it.showLegWonDialog) return@update it
            val next = it.pendingWinEngine ?: return@update it
            it.copy(
                engine = next,
                session = next.toGameSession(),
                lastThrowResult = null,
                pendingWinEngine = null,
            )
        }
    }

    /** Continue, step 2: closes the Leg Won dialog over the next leg; nothing while the win is still pending. */
    fun closeLegWonDialog() {
        _state.update {
            if (!it.isLegWonDialogClosing) return@update it
            // The next leg starts with the scoreboard (Scoreboard mode), as after any turn
            it.copy(showLegWonDialog = false, lastTurnResult = null, isScoringOpen = false)
        }
    }

    // Finish has no ScreenModel call: the screen pops with the Game Over dialog still up, so the ended game is
    // never seen without it

    fun dismissKnockoutDialog() {
        _state.update { it.copy(showKnockoutDialog = false, knockedOutPlayerIds = emptyList()) }
    }

    fun abandonGame() {
        val session = _state.value.engine?.toGameSession() ?: return
        // Without the in-progress turn, so a knockout phantom it caused isn't saved without its causing turn
        val abandonedSession = TurnRewind.turnStartSession(session).copy(status = GameStatus.ABANDONED)
        _state.update { it.copy(session = abandonedSession) }
        saveGame(abandonedSession)
    }
}
