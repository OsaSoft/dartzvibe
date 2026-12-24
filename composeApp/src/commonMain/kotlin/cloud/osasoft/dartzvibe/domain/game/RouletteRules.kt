package cloud.osasoft.dartzvibe.domain.game

/**
 * Roulette target selection, shared by [RouletteModeEngine], the active game screen, statistics and
 * the Game Details history so they always agree on which segment a round was aimed at.
 */
internal object RouletteRules {

    private const val FALLBACK_TARGET = 1

    /** New Game's defaults, for configs that lack the value. */
    private const val DEFAULT_ROUNDS = 10
    private const val DEFAULT_TARGET_SCORE = 30

    /**
     * The round count of a Rounds game. A missing or non-positive one (old or malformed saves) falls back to
     * [DEFAULT_ROUNDS], so the game ends instead of running forever (null) or after its first round (0).
     */
    fun roundsOrDefault(rounds: Int?): Int = rounds?.takeIf { it > 0 } ?: DEFAULT_ROUNDS

    /** The target of a Score game; missing or non-positive falls back to [DEFAULT_TARGET_SCORE], like the rounds. */
    fun targetScoreOrDefault(targetScore: Int?): Int = targetScore?.takeIf { it > 0 } ?: DEFAULT_TARGET_SCORE

    /**
     * Target segment for the 0-based [roundIndex]. Rounds past the end of [targets] wrap around;
     * a missing or empty list (old or malformed configs) falls back to segment 1.
     */
    fun targetFor(targets: List<Int>?, roundIndex: Int): Int = if (targets.isNullOrEmpty()) {
        FALLBACK_TARGET
    } else {
        targets[roundIndex % targets.size]
    }
}
