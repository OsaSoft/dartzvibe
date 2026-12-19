package cloud.osasoft.dartzvibe.domain.statistics

import cloud.osasoft.dartzvibe.data.model.CheckoutBandStat
import cloud.osasoft.dartzvibe.data.model.FixedDecimal
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameReference
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.H2HGameSummary
import cloud.osasoft.dartzvibe.data.model.HeadToHeadStatistics
import cloud.osasoft.dartzvibe.data.model.ModeStatistics
import cloud.osasoft.dartzvibe.data.model.Player
import cloud.osasoft.dartzvibe.data.model.PlayerStatistics
import cloud.osasoft.dartzvibe.data.model.StatAchievement
import cloud.osasoft.dartzvibe.data.model.StatisticsFilter
import cloud.osasoft.dartzvibe.data.model.Turn
import cloud.osasoft.dartzvibe.domain.game.ParcheesiRules
import cloud.osasoft.dartzvibe.domain.game.RouletteRules
import cloud.osasoft.dartzvibe.domain.game.scoredTurns
import cloud.osasoft.dartzvibe.domain.history.DartOutcome
import cloud.osasoft.dartzvibe.domain.history.cricketTurnEffects
import cloud.osasoft.dartzvibe.domain.history.parcheesiLegHistory
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Pure domain class that calculates player statistics from completed games.
 *
 * Statistics are mode-scoped: [StatisticsFilter.gameMode] selects which [ModeStatistics]
 * subtype is produced. Each mode has its own calculation path, so no metric ever blends
 * across modes (e.g. a Cricket point total never contaminates a Classic 3-dart average).
 */
@OptIn(ExperimentalUuidApi::class)
class StatisticsCalculator {

    companion object {
        /** Maximum score that can be checked out in a single turn with double-out (170 = T20, T20, Bull) */
        const val MAX_CHECKOUT_SCORE = 170

        /** Maximum score that can be checked out in a single turn without double-out (180 = T20, T20, T20) */
        const val MAX_CHECKOUT_SCORE_WITHOUT_DOUBLE_OUT = 180

        /** Checkout-practice difficulty bands, in display order. */
        private val CHECKOUT_BANDS = listOf(
            GameType.CHECKOUT_EASY,
            GameType.CHECKOUT_MEDIUM,
            GameType.CHECKOUT_HARD,
            GameType.CHECKOUT_FULL,
        )
    }

    /**
     * Calculate statistics for a player from a list of games.
     *
     * @param playerId The player to calculate stats for
     * @param games List of game sessions (should include completed games)
     * @param players List of all players (for name lookup)
     * @param filter Optional filter; [StatisticsFilter.gameMode] scopes to a single mode
     * @return Calculated statistics for the player
     */
    fun calculatePlayerStatistics(
        playerId: Uuid,
        games: List<GameSession>,
        players: List<Player>,
        filter: StatisticsFilter = StatisticsFilter(),
    ): PlayerStatistics {
        val relevantGames = filterRelevantGames(games, playerId, filter)

        if (relevantGames.isEmpty()) {
            return PlayerStatistics.empty(playerId)
        }

        val playerNameMap = players.associateBy { it.id }

        val modeStats: ModeStatistics? = when (filter.gameMode) {
            GameMode.CLASSIC -> calculateClassicStats(relevantGames, playerId, playerNameMap)
            GameMode.PARCHEESI -> calculateParcheesiStats(relevantGames, playerId)
            GameMode.CRICKET -> calculateCricketStats(relevantGames, playerId)
            GameMode.CHECKOUT_PRACTICE -> calculateCheckoutPracticeStats(relevantGames)
            GameMode.ROULETTE -> calculateRouletteStats(relevantGames, playerId)
            null -> null
        }

        return PlayerStatistics(
            playerId = playerId,
            gamesPlayed = relevantGames.size,
            gamesWithOpponents = countGamesWithOpponents(relevantGames),
            gamesWon = countGamesWon(relevantGames, playerId),
            gamesWonList = buildGamesWonList(relevantGames, playerId, playerNameMap),
            legsPlayed = countLegsPlayed(relevantGames.filter { it.hasOpponents }, playerId),
            legsWon = countLegsWon(relevantGames.filter { it.hasOpponents }, playerId),
            totalTurns = countPlayerTurns(relevantGames, playerId),
            modeStats = modeStats,
        )
    }

    private fun filterRelevantGames(
        games: List<GameSession>,
        playerId: Uuid,
        filter: StatisticsFilter,
    ): List<GameSession> = games.asSequence()
        .filter { it.status == GameStatus.COMPLETED }
        .filter { it.config.playerIds.contains(playerId) }
        .filter { filter.gameMode == null || it.config.gameMode == filter.gameMode }
        .filter { filter.gameType == null || it.config.gameType == filter.gameType }
        .toList()

    // ---- Universal helpers (mode-agnostic) ----

    /** A win needs an opponent: the engine names the only player of a solo game its winner, which beats nobody. */
    private fun countGamesWon(games: List<GameSession>, playerId: Uuid): Int =
        games.count { it.isWonAgainstOpponents(playerId) }

    /** The games a win rate is measured over: solo games can be neither won nor lost. */
    private fun countGamesWithOpponents(games: List<GameSession>): Int = games.count { it.hasOpponents }

    private fun buildGamesWonList(
        games: List<GameSession>,
        playerId: Uuid,
        playerNameMap: Map<Uuid, Player>,
    ): List<GameReference> = games
        .filter { it.isWonAgainstOpponents(playerId) }
        .map { createGameReference(it, playerId, playerNameMap) }

    private fun countLegsPlayed(games: List<GameSession>, playerId: Uuid): Int =
        games.sumOf { game ->
            game.legs.count { leg -> leg.turns.any { it.playerId == playerId } }
        }

    private fun countLegsWon(games: List<GameSession>, playerId: Uuid): Int =
        games.sumOf { game ->
            game.legs.count { leg ->
                leg.winnerId == playerId && leg.turns.any { it.playerId == playerId }
            }
        }

    private fun countPlayerTurns(games: List<GameSession>, playerId: Uuid): Int =
        games.sumOf { game ->
            game.legs.sumOf { leg ->
                leg.playerTurns.count { it.playerId == playerId }
            }
        }

    private fun collectAllTurns(
        games: List<GameSession>,
        playerId: Uuid,
        playerNameMap: Map<Uuid, Player>,
    ): List<TurnWithContext> = buildList {
        games.forEach { game ->
            val gameRef = createGameReference(game, playerId, playerNameMap)
            val maxCheckoutScore = maxCheckoutScore(game)
            game.legs.forEach { leg ->
                scoredTurns(leg, game.config)
                    .filter { it.turn.playerId == playerId }
                    .forEachIndexed { index, scored ->
                        add(
                            TurnWithContext(
                                turn = scored.turn,
                                points = scored.points,
                                legTurnIndex = index,
                                gameRef = gameRef,
                                maxCheckoutScore = maxCheckoutScore,
                            ),
                        )
                    }
            }
        }
    }

    private fun createGameReference(
        game: GameSession,
        playerId: Uuid,
        playerNameMap: Map<Uuid, Player>,
    ): GameReference {
        val opponentNames = game.config.playerIds
            .filter { it != playerId }
            .mapNotNull { playerNameMap[it]?.name }
            .joinToString(" vs ")

        return GameReference(
            sessionId = game.id,
            timestamp = game.startedAt,
            opponentNames = opponentNames.ifEmpty { "Solo" },
        )
    }

    // ---- Classic ----

    private fun calculateClassicStats(
        games: List<GameSession>,
        playerId: Uuid,
        playerNameMap: Map<Uuid, Player>,
    ): ModeStatistics.Classic {
        val turns = collectAllTurns(games, playerId, playerNameMap)
        val checkout = calculateCheckoutStats(games, turns, playerId)
        val high = countHighScores(turns, games, playerId, playerNameMap)

        return ModeStatistics.Classic(
            threeDartAverage = calculateThreeDartAverage(turns),
            first9Average = calculateFirst9Average(turns),
            checkoutAttempts = checkout.attempts,
            checkoutsHit = checkout.hits,
            checkoutPercentage = checkout.percentage,
            bestCheckout = findBestCheckout(games, playerId, playerNameMap),
            count180s = high.count180s,
            games180s = high.games180s,
            count140Plus = high.count140Plus,
            count100Plus = high.count100Plus,
            highestTurnScore = findHighestTurnScore(turns),
        )
    }

    private fun calculateThreeDartAverage(turns: List<TurnWithContext>): FixedDecimal {
        val valid = turns.filter { !it.turn.isBust && it.turn.throws.size == 3 }
        if (valid.isEmpty()) return FixedDecimal.ZERO
        return FixedDecimal.divide(valid.sumOf { it.points }, valid.size)
    }

    private fun calculateFirst9Average(turns: List<TurnWithContext>): FixedDecimal {
        val first9 = turns.filter { it.legTurnIndex < 3 && !it.turn.isBust }
        if (first9.isEmpty()) return FixedDecimal.ZERO
        return FixedDecimal.divide(first9.sumOf { it.points }, first9.size)
    }

    private fun calculateCheckoutStats(
        games: List<GameSession>,
        turns: List<TurnWithContext>,
        playerId: Uuid,
    ): CheckoutStats {
        val attempts = turns.count { it.turn.scoreBeforeTurn in 1..it.maxCheckoutScore }
        val hits = countLegsWon(games, playerId)
        return CheckoutStats(
            attempts = attempts,
            hits = hits,
            percentage = FixedDecimal.percentage(hits, attempts),
        )
    }

    /** Highest score a turn can finish from, so every won leg is also an attempt. */
    private fun maxCheckoutScore(game: GameSession): Int =
        if (game.config.doubleOut) MAX_CHECKOUT_SCORE else MAX_CHECKOUT_SCORE_WITHOUT_DOUBLE_OUT

    private fun findBestCheckout(
        games: List<GameSession>,
        playerId: Uuid,
        playerNameMap: Map<Uuid, Player>,
    ): StatAchievement? {
        var best: StatAchievement? = null
        games.forEach { game ->
            val gameRef = createGameReference(game, playerId, playerNameMap)
            game.legs.forEach { leg ->
                if (leg.winnerId != playerId) return@forEach
                val winningTurn = leg.playerTurns.lastOrNull { it.playerId == playerId } ?: return@forEach
                if (!winningTurn.isBust) {
                    val score = winningTurn.scoreBeforeTurn
                    val current = best
                    if (current == null || score > current.value) {
                        best = StatAchievement(score, gameRef)
                    }
                }
            }
        }
        return best
    }

    private fun countHighScores(
        turns: List<TurnWithContext>,
        games: List<GameSession>,
        playerId: Uuid,
        playerNameMap: Map<Uuid, Player>,
    ): HighScoreCounts {
        var count180s = 0
        var count140Plus = 0
        var count100Plus = 0
        val gamesWithOne80 = mutableSetOf<Uuid>()

        turns.forEach { ctx ->
            if (ctx.turn.isBust) return@forEach
            val score = ctx.points
            when {
                score >= 180 -> {
                    count180s++
                    count140Plus++
                    count100Plus++
                    gamesWithOne80.add(ctx.gameRef.sessionId)
                }

                score >= 140 -> {
                    count140Plus++
                    count100Plus++
                }

                score >= 100 -> count100Plus++
            }
        }

        val games180s = games
            .filter { it.id in gamesWithOne80 }
            .map { createGameReference(it, playerId, playerNameMap) }

        return HighScoreCounts(count180s, games180s, count140Plus, count100Plus)
    }

    private fun findHighestTurnScore(turns: List<TurnWithContext>): StatAchievement? {
        var highest: StatAchievement? = null
        turns.forEach { ctx ->
            if (ctx.turn.isBust) return@forEach
            val score = ctx.points
            val current = highest
            if (current == null || score > current.value) {
                highest = StatAchievement(score, ctx.gameRef)
            }
        }
        return highest
    }

    // ---- Parcheesi ----

    private fun calculateParcheesiStats(
        games: List<GameSession>,
        playerId: Uuid,
    ): ModeStatistics.Parcheesi {
        // Each turn with its game's config: ParcheesiRules needs it to tell which darts counted
        val playerTurnsWithConfig = games.flatMap { game ->
            game.legs.flatMap { leg ->
                leg.playerTurns.filter { it.playerId == playerId }.map { it to game.config }
            }
        }
        val playerTurns = playerTurnsWithConfig.map { (turn, _) -> turn }
        val validTurns = playerTurnsWithConfig.filter { (turn, _) -> !turn.isBust && turn.throws.size == 3 }
        val threeDartAverage = if (validTurns.isEmpty()) {
            FixedDecimal.ZERO
        } else {
            FixedDecimal.divide(
                validTurns.sumOf { (turn, config) -> ParcheesiRules.turnPoints(turn, config) },
                validTurns.size,
            )
        }

        val knockout = calculateKnockoutStats(games, playerId)

        val bounceTurns = playerTurns.count { it.isBounce }
        val bounceBackRate = FixedDecimal.percentage(bounceTurns, playerTurns.size)

        val legsWon = countLegsWon(games, playerId)
        val turnsInWonLegs = games.sumOf { game ->
            game.legs.filter { it.winnerId == playerId }.sumOf { leg ->
                leg.playerTurns.count { it.playerId == playerId }
            }
        }
        val avgTurnsToWin = if (legsWon > 0) {
            FixedDecimal.divide(turnsInWonLegs, legsWon)
        } else {
            FixedDecimal.ZERO
        }

        val gamesPlayed = countGamesWithOpponents(games)
        val gamesWon = countGamesWon(games, playerId)

        return ModeStatistics.Parcheesi(
            threeDartAverage = threeDartAverage,
            knockoutsDealt = knockout.knockoutsDealt,
            timesKnockedOut = knockout.timesKnockedOut,
            bounceBackRate = bounceBackRate,
            avgTurnsToWin = avgTurnsToWin,
            winRate = FixedDecimal.percentage(gamesWon, gamesPlayed),
            hasGamesWithOpponents = gamesPlayed > 0,
        )
    }

    // ---- Cricket ----

    private fun calculateCricketStats(
        games: List<GameSession>,
        playerId: Uuid,
    ): ModeStatistics.Cricket {
        var totalMarks = 0
        var totalRounds = 0
        var dartsOnTarget = 0
        var totalDarts = 0
        var totalClosed = 0
        var totalSegments = 0
        var totalPoints = 0

        games.forEach { game ->
            game.legs.forEach { leg ->
                val segments = leg.cricketState?.segments?.segments
                    ?: game.config.cricketSegments?.segments
                    ?: return@forEach
                val playerState = leg.cricketState?.getPlayerState(playerId)

                // Replayed through CricketRules, as the game scored them: marks are capped at three per number, the
                // marks beyond that count only while they score, and a number closed by everyone gives nothing
                cricketTurnEffects(leg, game.config)
                    .filter { it.turn.playerId == playerId }
                    .forEach { effect ->
                        totalRounds++
                        effect.darts.forEach { dart ->
                            totalDarts++
                            if (dart.outcome == DartOutcome.HIT) dartsOnTarget++
                            totalMarks += dart.marks
                        }
                    }

                if (playerState != null) {
                    totalSegments += segments.size
                    totalClosed += segments.count { playerState.isClosed(it) }
                    totalPoints += playerState.points
                }
            }
        }

        return ModeStatistics.Cricket(
            marksPerRound = FixedDecimal.divide(totalMarks, totalRounds),
            closeRate = FixedDecimal.percentage(totalClosed, totalSegments),
            avgPointsPerGame = FixedDecimal.divide(totalPoints, games.size),
            hitRate = FixedDecimal.percentage(dartsOnTarget, totalDarts),
        )
    }

    // ---- Checkout practice ----

    private fun calculateCheckoutPracticeStats(
        games: List<GameSession>,
    ): ModeStatistics.CheckoutPractice {
        val allResults = games.flatMap { game ->
            game.legs.flatMap { leg -> leg.checkoutPracticeState?.roundResults.orEmpty() }
        }
        val successes = allResults.filter { it.success }
        val totalRounds = allResults.size
        val successCount = successes.size

        val avgDarts = if (successCount > 0) {
            FixedDecimal.divide(successes.sumOf { it.dartsUsed }, successCount)
        } else {
            FixedDecimal.ZERO
        }
        val bestTarget = successes.maxOfOrNull { it.target }

        val bands = CHECKOUT_BANDS.mapNotNull { band ->
            val bandGames = games.filter { it.config.gameType == band }
            if (bandGames.isEmpty()) return@mapNotNull null
            val results = bandGames.flatMap { game ->
                game.legs.flatMap { leg -> leg.checkoutPracticeState?.roundResults.orEmpty() }
            }
            CheckoutBandStat(
                band = band,
                successCount = results.count { it.success },
                attempts = results.size,
            )
        }

        return ModeStatistics.CheckoutPractice(
            successRate = FixedDecimal.percentage(successCount, totalRounds),
            successCount = successCount,
            totalRounds = totalRounds,
            avgDartsToCheckout = avgDarts,
            bestTarget = bestTarget,
            sessionsCompleted = games.size,
            bands = bands,
        )
    }

    // ---- Roulette ----

    private fun calculateRouletteStats(
        games: List<GameSession>,
        playerId: Uuid,
    ): ModeStatistics.Roulette {
        var hits = 0
        var totalDarts = 0
        var totalPoints = 0
        var turnCount = 0
        var bestRoundScore = 0

        games.forEach { game ->
            val targets = game.config.rouletteTargetSegments.orEmpty()
            val playerCount = game.config.playerIds.size.coerceAtLeast(1)

            game.legs.forEach { leg ->
                leg.playerTurns.forEachIndexed { index, turn ->
                    if (turn.playerId != playerId) return@forEachIndexed
                    val target = rouletteTargetFor(targets, playerCount, index)
                    turnCount++
                    val turnPoints = turn.scoreAfterTurn - turn.scoreBeforeTurn
                    totalPoints += turnPoints
                    if (turnPoints > bestRoundScore) bestRoundScore = turnPoints
                    turn.throws.forEach { t ->
                        totalDarts++
                        if (t.segment == target) hits++
                    }
                }
            }
        }

        val gamesWon = countGamesWon(games, playerId)

        return ModeStatistics.Roulette(
            pointsPerRound = FixedDecimal.divide(totalPoints, turnCount),
            bestRoundScore = bestRoundScore,
            hitRate = FixedDecimal.percentage(hits, totalDarts),
            winRate = FixedDecimal.percentage(gamesWon, countGamesWithOpponents(games)),
        )
    }

    /**
     * Resolve the roulette target segment a throw at [turnIndex] (0-based position within
     * the leg's [Leg.playerTurns]) was aimed at. Exposed for tests that lock the invariant
     * that this derivation matches the engine. Rounds advance every [playerCount] turns and
     * roulette legs contain no phantom turns, so integer division is exact for any prefix.
     */
    fun rouletteTargetFor(targets: List<Int>, playerCount: Int, turnIndex: Int): Int {
        val roundIndex = turnIndex / playerCount.coerceAtLeast(1)
        return RouletteRules.targetFor(targets, roundIndex)
    }

    /**
     * Calculate head-to-head statistics between two players, scoped to a single game mode.
     *
     * Each player's [HeadToHeadStatistics.player1Stats]/[HeadToHeadStatistics.player2Stats] is a
     * mode-scoped [PlayerStatistics] over the shared games, so the comparison uses the same
     * per-mode metrics as the single-player view (no Classic-only assumptions).
     *
     * @param gameMode Mode to compare in. Solo modes (Checkout Practice) never match two players.
     */
    fun calculateHeadToHeadStatistics(
        player1Id: Uuid,
        player2Id: Uuid,
        games: List<GameSession>,
        players: List<Player> = emptyList(),
        gameMode: GameMode? = null,
        gameTypeFilter: GameType? = null,
    ): HeadToHeadStatistics {
        // Games where BOTH players participated, completed, in the selected mode.
        val h2hGames = games.asSequence()
            .filter { it.status == GameStatus.COMPLETED }
            .filter { gameMode == null || it.config.gameMode == gameMode }
            .filter { it.config.gameMode != GameMode.CHECKOUT_PRACTICE }
            .filter { it.config.playerIds.contains(player1Id) }
            .filter { it.config.playerIds.contains(player2Id) }
            .filter { gameTypeFilter == null || it.config.gameType == gameTypeFilter }
            .sortedByDescending { it.startedAt }
            .toList()

        if (h2hGames.isEmpty()) {
            return HeadToHeadStatistics.empty(player1Id, player2Id)
        }

        val recentGames = h2hGames.take(10).map { game ->
            H2HGameSummary(
                sessionId = game.id,
                timestamp = game.startedAt,
                gameType = game.config.gameType,
                winnerId = game.winnerId,
                winnerName = game.winnerId?.let { winnerId -> players.firstOrNull { it.id == winnerId }?.name },
                player1LegsWon = game.legs.count { it.winnerId == player1Id },
                player2LegsWon = game.legs.count { it.winnerId == player2Id },
            )
        }

        val filter = StatisticsFilter(gameMode = gameMode, gameType = gameTypeFilter)

        return HeadToHeadStatistics(
            player1Id = player1Id,
            player2Id = player2Id,
            gamesPlayed = h2hGames.size,
            player1Wins = h2hGames.count { it.winnerId == player1Id },
            player2Wins = h2hGames.count { it.winnerId == player2Id },
            player1Stats = calculatePlayerStatistics(player1Id, h2hGames, players, filter),
            player2Stats = calculatePlayerStatistics(player2Id, h2hGames, players, filter),
            recentGames = recentGames,
        )
    }

    /**
     * Calculate knockout statistics for a player from Parcheesi games.
     *
     * Knockouts are stored as phantom turns that sit *before* the turn that caused them (see
     * [parcheesiLegHistory]), so the causing turn's player dealt the knockout and the phantom's
     * player suffered it. Knockouts from a turn that was never finished have no stored causing
     * turn, so they only count as [KnockoutStats.timesKnockedOut].
     */
    private fun calculateKnockoutStats(
        games: List<GameSession>,
        playerId: Uuid,
    ): KnockoutStats {
        val histories = games
            .filter { it.config.gameMode == GameMode.PARCHEESI }
            .flatMap { game -> game.legs.map { leg -> parcheesiLegHistory(leg) } }

        val knockoutsDealt = histories.sumOf { history ->
            history.turns
                .filter { it.turn.playerId == playerId }
                .sumOf { it.knockouts.size }
        }
        val timesKnockedOut = histories.sumOf { history ->
            (history.turns.flatMap { it.knockouts } + history.unfinishedTurnKnockouts)
                .count { it.playerId == playerId }
        }
        return KnockoutStats(knockoutsDealt, timesKnockedOut)
    }

    /** Internal class to track turn context. */
    private data class TurnWithContext(
        val turn: Turn,
        /** The points the turn scored ([scoredTurns]), not the sum of its darts. */
        val points: Int,
        val legTurnIndex: Int,
        val gameRef: GameReference,
        /** Highest `scoreBeforeTurn` that counts as a checkout attempt in this turn's game. */
        val maxCheckoutScore: Int,
    )

    /** Checkout statistics result. */
    private data class CheckoutStats(
        val attempts: Int,
        val hits: Int,
        val percentage: FixedDecimal,
    )

    /** High score counts result. */
    private data class HighScoreCounts(
        val count180s: Int,
        val games180s: List<GameReference>,
        val count140Plus: Int,
        val count100Plus: Int,
    )

    /** Knockout statistics result for Parcheesi games. */
    private data class KnockoutStats(
        val knockoutsDealt: Int,
        val timesKnockedOut: Int,
    )
}
