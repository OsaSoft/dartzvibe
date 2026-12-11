package cloud.osasoft.dartzvibe.domain.achievements

import cloud.osasoft.dartzvibe.data.model.CheckoutRoundResult
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.data.model.Turn
import cloud.osasoft.dartzvibe.domain.history.DartOutcome
import cloud.osasoft.dartzvibe.domain.history.RouletteTurnContext
import cloud.osasoft.dartzvibe.domain.history.cricketTurnEffects
import cloud.osasoft.dartzvibe.domain.history.parcheesiLegHistory
import cloud.osasoft.dartzvibe.domain.history.rouletteTurnContexts
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * One achievement for one player.
 *
 * @property progress How far a counter has got (capped at [Achievement.goal]); 1 or 0 for a one-off feat.
 * @property unlockedAt When the game that earned it ended (or started, for a game still in progress); null while
 *   locked.
 * @property sessionId The game that earned it; null while locked.
 */
@OptIn(ExperimentalUuidApi::class)
data class AchievementStatus(
    val achievement: Achievement,
    val progress: Int,
    val unlockedAt: Long?,
    val sessionId: Uuid?,
) {
    val isUnlocked: Boolean get() = unlockedAt != null
}

/**
 * Derives achievements from saved games, like `StatisticsCalculator` derives statistics, so nothing is stored:
 * history from before achievements existed counts, an undone turn takes its achievement back, and deleting a game
 * removes what it earned.
 *
 * Two kinds of rule:
 * - **Feats** are proven by a single game. Most come from one turn or one leg and count in a game of any status
 *   (a 180 thrown in an abandoned game was still thrown), so they can unlock mid-game. Feats about a whole game
 *   (Never Miss, Untouchable, …) only count once the game is completed.
 * - **Counters** (games finished, games won, modes finished) count completed games only.
 */
@OptIn(ExperimentalUuidApi::class)
object AchievementEvaluator {

    private const val MIN_TURNS_FOR_WHOLE_GAME = 5
    private const val PRACTICE_MIN_ROUNDS = 5
    private const val PRACTICE_STREAK = 5
    private const val SHARPSHOOTER_STREAK = 3
    private const val MAX_DART_SCORE = 60
    private const val DARTS_PER_TURN = 3
    private const val MISS_SEGMENT = 0
    private const val BULL_SEGMENT = 25
    private const val LEGACY_BULLSEYE_SEGMENT = 50

    /** Every achievement for [playerId], in catalog order, from all of [sessions] (other players' games are ignored). */
    fun evaluate(playerId: Uuid, sessions: List<GameSession>): List<AchievementStatus> {
        val games = sessions
            .filter { playerId in it.config.playerIds }
            .sortedBy { it.unlockTime }
        return Achievement.entries.map { achievement ->
            when (val rule = ruleFor(achievement)) {
                is Rule.Feat ->
                    games
                        .firstOrNull { rule.isMet(it, playerId) }
                        .let { game ->
                            AchievementStatus(
                                achievement = achievement,
                                progress = if (game != null) 1 else 0,
                                unlockedAt = game?.unlockTime,
                                sessionId = game?.id,
                            )
                        }

                is Rule.Counter -> counterStatus(achievement, rule, games, playerId)
            }
        }
    }

    /** The achievements [playerId] has unlocked in [sessions]. */
    fun unlocked(playerId: Uuid, sessions: List<GameSession>): Set<Achievement> =
        evaluate(playerId, sessions).filter { it.isUnlocked }.map { it.achievement }.toSet()

    /**
     * Achievements [live] (the game being played, or just finished) unlocks for [playerId] that aren't in
     * [alreadyUnlocked]. Feats only look at [live]; counters, once [live] is completed, count it on top of
     * [history] (the player's other games, without [live]). Cheap enough to run after every dart.
     */
    fun newlyUnlocked(
        playerId: Uuid,
        history: List<GameSession>,
        live: GameSession,
        alreadyUnlocked: Set<Achievement>,
    ): List<Achievement> {
        if (playerId !in live.config.playerIds) return emptyList()
        val games by lazy { (history.filter { it.id != live.id && playerId in it.config.playerIds } + live) }
        return Achievement.entries
            .filter { it !in alreadyUnlocked }
            .filter { achievement ->
                when (val rule = ruleFor(achievement)) {
                    is Rule.Feat -> rule.isMet(live, playerId)

                    is Rule.Counter ->
                        live.status == GameStatus.COMPLETED &&
                            counterKeys(rule, games, playerId).size >= achievement.goal
                }
            }
    }

    /**
     * [session] with the turn in progress appended as if it had ended, so per-turn feats can unlock on the dart that
     * earns them. In-progress darts are never saved (see `TurnRewind`), so this session is only for evaluating.
     *
     * A Classic turn that the darts left could still bust counts as busted, so a Ton isn't announced on a turn that
     * then busts: with `n` darts thrown, the rest can bust it only while at most `60 × (3 − n) + 1` is left.
     */
    fun withTurnInProgress(
        session: GameSession,
        playerId: Uuid,
        throws: List<Throw>,
        scoreBeforeTurn: Int,
        scoreAfterTurn: Int,
        isBust: Boolean,
    ): GameSession {
        if (throws.isEmpty()) return session
        val leg = session.currentLeg
        val canStillBust = session.config.gameMode == GameMode.CLASSIC &&
            throws.size < DARTS_PER_TURN &&
            scoreAfterTurn != 0 &&
            scoreAfterTurn <= MAX_DART_SCORE * (DARTS_PER_TURN - throws.size) + 1
        val turn = Turn(
            playerId = playerId,
            throws = throws,
            scoreBeforeTurn = scoreBeforeTurn,
            scoreAfterTurn = scoreAfterTurn,
            isBust = isBust || canStillBust,
        )
        val legs = session.legs.toMutableList()
        legs[session.currentLegIndex] = leg.copy(turns = leg.turns + turn)
        return session.copy(legs = legs)
    }

    // ---- Rules ----

    private sealed interface Rule {
        /** Proven by one game; [completedOnly] feats need the game finished. */
        class Feat(
            val completedOnly: Boolean = false,
            val mode: GameMode? = null,
            val test: (GameSession, Uuid) -> Boolean,
        ) : Rule {
            fun isMet(game: GameSession, playerId: Uuid): Boolean =
                (!completedOnly || game.status == GameStatus.COMPLETED) &&
                    (mode == null || game.config.gameMode == mode) &&
                    test(game, playerId)
        }

        /** Counted over completed games: the union of each game's keys must reach the achievement's goal. */
        class Counter(val keys: (GameSession, Uuid) -> Set<String>) : Rule
    }

    private val finishedGame = Rule.Counter { game, _ -> setOf(game.id.toString()) }
    private val wonGame = Rule.Counter { game, playerId ->
        if (game.isWonAgainstOpponents(playerId)) setOf(game.id.toString()) else emptySet()
    }
    private val finishedMode = Rule.Counter { game, _ -> setOf(game.config.gameMode.name) }

    private fun ruleFor(achievement: Achievement): Rule = when (achievement) {
        Achievement.FIRST_GAME, Achievement.GAMES_10, Achievement.GAMES_50, Achievement.GAMES_100 -> finishedGame

        Achievement.FIRST_WIN, Achievement.WINS_10, Achievement.WINS_50, Achievement.WINS_100 -> wonGame

        Achievement.EXPLORER -> finishedMode

        Achievement.BULLSEYE -> Rule.Feat { game, p -> game.turnsOf(p).any { turn -> turn.throws.any(::isBullseye) } }

        Achievement.HAT_TRICK -> Rule.Feat { game, p ->
            game.turnsOf(p).any { turn -> turn.throws.size == 3 && turn.throws.all(::isBull) }
        }

        Achievement.THREE_IN_A_BED -> Rule.Feat { game, p ->
            game.turnsOf(p).any { turn ->
                turn.throws.size == 3 && turn.throws.first().segment != MISS_SEGMENT && turn.throws.distinct().size == 1
            }
        }

        Achievement.WHITEWASH -> Rule.Feat(completedOnly = true) { game, p ->
            val wonLegs = game.legs.mapNotNull { it.winnerId }
            game.config.legsToWin >= 2 && game.isWonAgainstOpponents(p) && wonLegs.size >= 2 && wonLegs.all { it == p }
        }

        Achievement.TON -> classicTurnTotal { it >= 100 }

        Achievement.TON_40 -> classicTurnTotal { it >= 140 }

        Achievement.MAXIMUM -> classicTurnTotal { it == 180 }

        Achievement.TON_UP_FINISH -> classicCheckout { it.scoreBeforeTurn >= 100 }

        Achievement.BIG_FISH -> classicCheckout { it.scoreBeforeTurn == 170 }

        Achievement.BULL_FINISH -> classicCheckout { isBullseye(it.throws.last()) }

        Achievement.MADHOUSE -> classicCheckout { turn ->
            turn.throws.last().let { it.segment == 1 && it.multiplier == Multiplier.DOUBLE }
        }

        Achievement.SPEEDSTER -> classic501LegIn(maxDarts = 21)

        Achievement.NINE_DARTER -> classic501LegIn(maxDarts = 9)

        Achievement.HITMAN -> Rule.Feat(mode = GameMode.PARCHEESI) { game, p ->
            game.legs.sumOf { leg ->
                parcheesiLegHistory(leg).turns.filter { it.turn.playerId == p }.sumOf { it.knockouts.size }
            } >= 3
        }

        Achievement.COMEBACK_KID -> Rule.Feat(completedOnly = true, mode = GameMode.PARCHEESI) { game, p ->
            game.isWonAgainstOpponents(p) && game.timesKnockedOut(p) > 0
        }

        Achievement.UNTOUCHABLE -> Rule.Feat(completedOnly = true, mode = GameMode.PARCHEESI) { game, p ->
            game.isWonAgainstOpponents(p) && game.timesKnockedOut(p) == 0
        }

        Achievement.WHITE_HORSE -> Rule.Feat(mode = GameMode.CRICKET) { game, p ->
            game.legs.any { leg ->
                cricketTurnEffects(leg, game.config).any { effect ->
                    effect.turn.playerId == p &&
                        effect.darts.size == 3 &&
                        effect.darts.all { it.dart.multiplier == Multiplier.TRIPLE && it.marksAdded > 0 } &&
                        effect.darts.map { it.dart.segment }.distinct().size == 3
                }
            }
        }

        // Marks as `CricketRules.turnSummary` counts them: a dart on a number closed for everyone counts 0
        Achievement.NINE_MARKS -> Rule.Feat(mode = GameMode.CRICKET) { game, p ->
            game.legs.any { leg ->
                cricketTurnEffects(leg, game.config).any { effect ->
                    effect.turn.playerId == p && effect.darts.sumOf { dart ->
                        dart.marksAdded + if (dart.pointsScored > 0) dart.pointsScored / dart.dart.segment else 0
                    } >= 9
                }
            }
        }

        Achievement.SHUTOUT -> Rule.Feat(mode = GameMode.CRICKET) { game, p ->
            val opponents = game.config.playerIds - p
            opponents.isNotEmpty() && game.legs.any { leg ->
                val state = leg.cricketState
                leg.winnerId == p && state != null && opponents.all { state.getPlayerState(it).points == 0 }
            }
        }

        Achievement.ONE_DART_WONDER -> practiceRound { it.success && it.dartsUsed == 1 }

        Achievement.HIGH_ROLLER -> practiceRound { it.success && it.target >= 101 }

        Achievement.ON_FIRE -> Rule.Feat(mode = GameMode.CHECKOUT_PRACTICE) { game, _ ->
            game.practiceRounds().longestRun { it.success } >= PRACTICE_STREAK
        }

        Achievement.FLAWLESS -> Rule.Feat(completedOnly = true, mode = GameMode.CHECKOUT_PRACTICE) { game, _ ->
            val rounds = game.practiceRounds()
            rounds.size >= PRACTICE_MIN_ROUNDS && rounds.all { it.success }
        }

        Achievement.NEVER_MISS -> Rule.Feat(completedOnly = true, mode = GameMode.ROULETTE) { game, p ->
            val turns = game.rouletteTurnsOf(p)
            turns.size >= MIN_TURNS_FOR_WHOLE_GAME && turns.all { turn -> DartOutcome.HIT in turn.dartOutcomes }
        }

        Achievement.IN_THE_BLACK -> Rule.Feat(completedOnly = true, mode = GameMode.ROULETTE) { game, p ->
            val turns = game.rouletteTurnsOf(p)
            turns.size >= MIN_TURNS_FOR_WHOLE_GAME && turns.sumOf { it.points } > turns.size
        }

        Achievement.BREAK_THE_BANK -> Rule.Feat(completedOnly = true, mode = GameMode.ROULETTE) { game, p ->
            val turns = game.rouletteTurnsOf(p)
            turns.size >= MIN_TURNS_FOR_WHOLE_GAME && turns.sumOf { it.points } >= 2 * turns.size
        }

        Achievement.PERFECT_TURN -> Rule.Feat(mode = GameMode.ROULETTE) { game, p ->
            game.rouletteTurnsOf(p).any { it.isPerfect }
        }

        Achievement.TRIPLE_THREAT -> Rule.Feat(mode = GameMode.ROULETTE) { game, p ->
            game.rouletteTurnsOf(p).any { it.points >= 9 }
        }

        Achievement.SHARPSHOOTER -> Rule.Feat(mode = GameMode.ROULETTE) { game, p ->
            game.rouletteTurnsOf(p).longestRun { it.isPerfect } >= SHARPSHOOTER_STREAK
        }

        // Hits are darts on the target, whatever the multiplier (a treble is one hit), as in the Roulette hit rate
        Achievement.HOT_HAND -> Rule.Feat(completedOnly = true, mode = GameMode.ROULETTE) { game, p ->
            val turns = game.rouletteTurnsOf(p)
            val hits = turns.sumOf { turn -> turn.dartOutcomes.count { it == DartOutcome.HIT } }
            turns.size >= MIN_TURNS_FOR_WHOLE_GAME && hits * 2 >= turns.size * 3
        }
    }

    /**
     * Points a Classic turn scored, from its stored scores: under double-in, darts before the first double count 0
     * although [Turn.totalScore] still adds them up.
     */
    private fun classicTurnTotal(test: (Int) -> Boolean) = Rule.Feat(mode = GameMode.CLASSIC) { game, p ->
        game.turnsOf(p).any { !it.isBust && test(it.scoreBeforeTurn - it.scoreAfterTurn) }
    }

    /** A Classic leg's winning turn: the only way a countdown score reaches 0. */
    private fun classicCheckout(test: (Turn) -> Boolean) = Rule.Feat(mode = GameMode.CLASSIC) { game, p ->
        game.turnsOf(p).any { turn ->
            !turn.isBust && turn.scoreAfterTurn == 0 && turn.throws.isNotEmpty() && test(turn)
        }
    }

    private fun classic501LegIn(maxDarts: Int) = Rule.Feat(mode = GameMode.CLASSIC) { game, p ->
        game.config.gameType == GameType.CLASSIC_501 && game.legs.any { leg ->
            leg.winnerId == p && leg.dartsThrownBy(p) <= maxDarts
        }
    }

    private fun practiceRound(test: (CheckoutRoundResult) -> Boolean) =
        Rule.Feat(mode = GameMode.CHECKOUT_PRACTICE) { game, _ -> game.practiceRounds().any(test) }

    // ---- Counters ----

    private fun counterKeys(rule: Rule.Counter, games: List<GameSession>, playerId: Uuid): Set<String> = games
        .filter { it.status == GameStatus.COMPLETED }
        .flatMap { rule.keys(it, playerId) }
        .toSet()

    /** Progress so far, and the game whose keys first took the count to the goal. */
    private fun counterStatus(
        achievement: Achievement,
        rule: Rule.Counter,
        games: List<GameSession>,
        playerId: Uuid,
    ): AchievementStatus {
        val completed = games.filter { it.status == GameStatus.COMPLETED }
        val keysSoFar = mutableSetOf<String>()
        val unlockingGame = completed.firstOrNull { game ->
            keysSoFar += rule.keys(game, playerId)
            keysSoFar.size >= achievement.goal
        }
        return AchievementStatus(
            achievement = achievement,
            progress = keysSoFar.size.coerceAtMost(achievement.goal),
            unlockedAt = unlockingGame?.unlockTime,
            sessionId = unlockingGame?.id,
        )
    }

    // ---- Game helpers ----

    private val GameSession.unlockTime: Long get() = finishedAt ?: startedAt

    private fun GameSession.turnsOf(playerId: Uuid): List<Turn> =
        legs.flatMap { leg -> leg.playerTurns.filter { it.playerId == playerId } }

    private fun GameSession.timesKnockedOut(playerId: Uuid): Int = legs.sumOf { leg ->
        val history = parcheesiLegHistory(leg)
        (history.turns.flatMap { it.knockouts } + history.unfinishedTurnKnockouts).count { it.playerId == playerId }
    }

    private fun GameSession.practiceRounds() = legs.flatMap { it.checkoutPracticeState?.roundResults.orEmpty() }

    private fun GameSession.rouletteTurnsOf(playerId: Uuid) =
        legs.flatMap { leg -> rouletteTurnContexts(leg, config).filter { it.turn.playerId == playerId } }

    private val RouletteTurnContext.isPerfect: Boolean
        get() = dartOutcomes.size == 3 && dartOutcomes.all { it == DartOutcome.HIT }

    private fun Leg.dartsThrownBy(playerId: Uuid): Int =
        playerTurns.filter { it.playerId == playerId }.sumOf { it.throws.size }

    private fun <T> List<T>.longestRun(test: (T) -> Boolean): Int = fold(0 to 0) { (best, current), item ->
        val run = if (test(item)) current + 1 else 0
        maxOf(best, run) to run
    }.first

    private fun isBull(dart: Throw): Boolean = dart.segment == BULL_SEGMENT || dart.segment == LEGACY_BULLSEYE_SEGMENT

    private fun isBullseye(dart: Throw): Boolean = dart.segment == LEGACY_BULLSEYE_SEGMENT ||
        (dart.segment == BULL_SEGMENT && dart.multiplier == Multiplier.DOUBLE)
}

/** A completed game [playerId] won against at least one opponent: a solo game is never a win. */
@OptIn(ExperimentalUuidApi::class)
fun GameSession.isWonAgainstOpponents(playerId: Uuid): Boolean =
    status == GameStatus.COMPLETED && winnerId == playerId && config.playerIds.size >= 2
