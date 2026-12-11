package cloud.osasoft.dartzvibe.domain.achievements

import cloud.osasoft.dartzvibe.data.model.GameMode

/** Where an achievement is listed on the Achievements screen. */
enum class AchievementCategory(val displayName: String) {
    GENERAL("General"),
    CLASSIC("Classic"),
    PARCHEESI("Parcheesi"),
    CRICKET("Cricket"),
    CHECKOUT_PRACTICE("Checkout Practice"),
    ROULETTE("Roulette"),
}

/**
 * The achievement catalog, in display order within each [category]. Nothing about achievements is stored: they are
 * derived from the saved games ([AchievementEvaluator]), so the enum names are only identifiers in code.
 *
 * [goal] is above 1 for the counters (games played, games won, modes finished), which show progress while locked.
 */
enum class Achievement(
    val title: String,
    val description: String,
    val category: AchievementCategory,
    val goal: Int = 1,
) {
    // ---- General ----
    FIRST_GAME("First Blood", "Finish your first game", AchievementCategory.GENERAL),
    FIRST_WIN("Winner", "Win a game against an opponent", AchievementCategory.GENERAL),
    GAMES_10("Regular", "Finish 10 games", AchievementCategory.GENERAL, goal = 10),
    GAMES_50("Devotee", "Finish 50 games", AchievementCategory.GENERAL, goal = 50),
    GAMES_100("Centurion", "Finish 100 games", AchievementCategory.GENERAL, goal = 100),
    WINS_10("Contender", "Win 10 games against opponents", AchievementCategory.GENERAL, goal = 10),
    WINS_50("Champion", "Win 50 games against opponents", AchievementCategory.GENERAL, goal = 50),
    WINS_100("Legend", "Win 100 games against opponents", AchievementCategory.GENERAL, goal = 100),
    EXPLORER("Explorer", "Finish a game in every mode", AchievementCategory.GENERAL, goal = GameMode.entries.size),
    BULLSEYE("Bullseye", "Hit the bullseye", AchievementCategory.GENERAL),
    HAT_TRICK("Hat Trick", "Hit the bull with all 3 darts of a turn", AchievementCategory.GENERAL),
    THREE_IN_A_BED("Three in a Bed", "Put all 3 darts of a turn in the same bed", AchievementCategory.GENERAL),
    WHITEWASH("Whitewash", "Win a match of 2 or more legs without losing a leg", AchievementCategory.GENERAL),

    // ---- Classic ----
    TON("Ton", "Score 100 or more in one turn", AchievementCategory.CLASSIC),
    TON_40("Ton-40", "Score 140 or more in one turn", AchievementCategory.CLASSIC),
    MAXIMUM("Maximum", "Score 180 in one turn", AchievementCategory.CLASSIC),
    TON_UP_FINISH("Ton-up Finish", "Check out from 100 or more", AchievementCategory.CLASSIC),
    BIG_FISH("Big Fish", "Check out 170", AchievementCategory.CLASSIC),
    BULL_FINISH("Bull Finish", "Check out on the bullseye", AchievementCategory.CLASSIC),
    MADHOUSE("Madhouse", "Check out on double 1", AchievementCategory.CLASSIC),
    SPEEDSTER("Speedster", "Win a 501 leg in 21 darts or fewer", AchievementCategory.CLASSIC),
    NINE_DARTER("Nine-Darter", "Win a 501 leg in 9 darts", AchievementCategory.CLASSIC),

    // ---- Parcheesi ----
    HITMAN("Hitman", "Knock opponents back to 0 three times in one game", AchievementCategory.PARCHEESI),
    COMEBACK_KID("Comeback Kid", "Win a game after being knocked back to 0", AchievementCategory.PARCHEESI),
    UNTOUCHABLE("Untouchable", "Win a game without ever being knocked back", AchievementCategory.PARCHEESI),

    // ---- Cricket ----
    WHITE_HORSE("White Horse", "Triples on 3 different open numbers in one turn", AchievementCategory.CRICKET),
    NINE_MARKS("Nine Marks", "Score 9 marks in one turn", AchievementCategory.CRICKET),
    SHUTOUT("Shutout", "Win a leg while every opponent has 0 points", AchievementCategory.CRICKET),

    // ---- Checkout Practice ----
    ONE_DART_WONDER(
        "One-Dart Wonder",
        "Check out a target with your first dart",
        AchievementCategory.CHECKOUT_PRACTICE,
    ),
    HIGH_ROLLER("High Roller", "Check out a target of 101 or more", AchievementCategory.CHECKOUT_PRACTICE),
    ON_FIRE("On Fire", "Check out 5 targets in a row", AchievementCategory.CHECKOUT_PRACTICE),
    FLAWLESS(
        "Flawless",
        "Check out every target of a session of 5 or more rounds",
        AchievementCategory.CHECKOUT_PRACTICE,
    ),

    // ---- Roulette ----
    NEVER_MISS("Never Miss", "Hit the target in every turn of a game (5+ turns)", AchievementCategory.ROULETTE),
    IN_THE_BLACK("In the Black", "Finish a game with more points than turns (5+ turns)", AchievementCategory.ROULETTE),
    BREAK_THE_BANK(
        "Break the Bank",
        "Finish a game averaging 2+ points per turn (5+ turns)",
        AchievementCategory.ROULETTE,
    ),
    PERFECT_TURN("Perfect Turn", "Hit the target with all 3 darts of a turn", AchievementCategory.ROULETTE),
    TRIPLE_THREAT("Triple Threat", "Score 9 points in one turn", AchievementCategory.ROULETTE),
    SHARPSHOOTER("Sharpshooter", "Hit the target with every dart for 3 turns in a row", AchievementCategory.ROULETTE),
    HOT_HAND("Hot Hand", "Average 1.5+ hits per turn in a game (5+ turns)", AchievementCategory.ROULETTE),
}
