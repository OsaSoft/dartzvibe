package cloud.osasoft.dartzvibe.data.repository

import cloud.osasoft.dartzvibe.data.model.CheckoutPracticeState
import cloud.osasoft.dartzvibe.data.model.CheckoutRoundResult
import cloud.osasoft.dartzvibe.data.model.CricketPlayerState
import cloud.osasoft.dartzvibe.data.model.CricketSegments
import cloud.osasoft.dartzvibe.data.model.CricketState
import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.RouletteState
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.data.model.Turn
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/*
 * One stored game per mode for GameRepositoryImplTest. They are not legal games: each is built by hand so that every
 * field of Leg, Turn, Throw and the per-mode states holds a non-default value somewhere (a renamed field or enum
 * constant then decodes to something else) and its default somewhere else (so the JSON written before defaults were
 * encoded leaves it out).
 */

@OptIn(ExperimentalUuidApi::class)
internal val P1: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a1")

@OptIn(ExperimentalUuidApi::class)
internal val P2: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a2")

/**
 * @property legsJsonBeforeDefaults The `legsJson` column as builds wrote it while `encodeDefaults` was off: real
 *   output of that code, frozen. It must keep decoding to [legs].
 * @property legsJson The column as the current code writes it. The code must keep writing exactly this and decoding
 *   it to [legs], so renaming a field or an enum constant fails the test.
 * @property cricketSegmentsJsonBeforeDefaults and [cricketSegmentsJson]: the same for the `cricketSegments` column.
 */
internal data class StoredGame(
    val config: GameConfig,
    val legs: List<Leg>,
    val legsJsonBeforeDefaults: String,
    val legsJson: String,
    val cricketSegmentsJsonBeforeDefaults: String? = null,
    val cricketSegmentsJson: String? = null,
)

/** A golden JSON literal is wrapped to fit the line length; JSON has no significant whitespace outside strings. */
private fun golden(wrapped: String): String = wrapped.lines().joinToString("") { it.trim() }

private fun single(segment: Int) = Throw(segment, Multiplier.SINGLE)

private fun double(segment: Int) = Throw(segment, Multiplier.DOUBLE)

private fun triple(segment: Int) = Throw(segment, Multiplier.TRIPLE)

@OptIn(ExperimentalUuidApi::class)
private val CLASSIC = StoredGame(
    config = GameConfig(
        gameType = GameType.CLASSIC_301,
        gameMode = GameMode.CLASSIC,
        doubleIn = true,
        doubleOut = false,
        playerIds = listOf(P1, P2),
        legsToWin = 2,
    ),
    legs = listOf(
        Leg(
            turns = listOf(
                Turn(P1, listOf(triple(20), double(25), single(0)), scoreBeforeTurn = 301, scoreAfterTurn = 191),
                Turn(P2, listOf(triple(20), triple(20), triple(20)), 301, 301, isBust = true),
            ),
            winnerId = P1,
        ),
        Leg(),
    ),
    legsJsonBeforeDefaults = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"TRIPLE"},{"segment":25,"multiplier":"DOUBLE"},{"segment":0,
        "multiplier":"SINGLE"}],"scoreBeforeTurn":301,"scoreAfterTurn":191},
        {"playerId":"00000000-0000-0000-0000-0000000000a2","throws":[{"segment":20,
        "multiplier":"TRIPLE"},{"segment":20,"multiplier":"TRIPLE"},{"segment":20,
        "multiplier":"TRIPLE"}],"scoreBeforeTurn":301,"scoreAfterTurn":301,"isBust":true}],
        "winnerId":"00000000-0000-0000-0000-0000000000a1"},{}]
        """,
    ),
    legsJson = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"TRIPLE"},{"segment":25,"multiplier":"DOUBLE"},{"segment":0,
        "multiplier":"SINGLE"}],"scoreBeforeTurn":301,"scoreAfterTurn":191,"isBust":false,
        "isBounce":false,"isPhantom":false},{"playerId":"00000000-0000-0000-0000-0000000000a2",
        "throws":[{"segment":20,"multiplier":"TRIPLE"},{"segment":20,"multiplier":"TRIPLE"},
        {"segment":20,"multiplier":"TRIPLE"}],"scoreBeforeTurn":301,"scoreAfterTurn":301,"isBust":true,
        "isBounce":false,"isPhantom":false}],"winnerId":"00000000-0000-0000-0000-0000000000a1",
        "cricketState":null,"checkoutPracticeState":null,"rouletteState":null},{"turns":[],
        "winnerId":null,"cricketState":null,"checkoutPracticeState":null,"rouletteState":null}]
        """,
    ),
)

@OptIn(ExperimentalUuidApi::class)
private val PARCHEESI = StoredGame(
    config = GameConfig(
        gameType = GameType.CLASSIC_501,
        gameMode = GameMode.PARCHEESI,
        playerIds = listOf(P1, P2),
    ),
    legs = listOf(
        Leg(
            turns = listOf(
                Turn(P1, listOf(single(20)), scoreBeforeTurn = 0, scoreAfterTurn = 20),
                Turn(P2, listOf(double(10)), scoreBeforeTurn = 0, scoreAfterTurn = 20),
                Turn(P1, emptyList(), scoreBeforeTurn = 20, scoreAfterTurn = 0, isPhantom = true),
                Turn(P1, listOf(triple(19)), scoreBeforeTurn = 0, scoreAfterTurn = 0, isBounce = true),
            ),
        ),
    ),
    legsJsonBeforeDefaults = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"SINGLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":20},
        {"playerId":"00000000-0000-0000-0000-0000000000a2","throws":[{"segment":10,
        "multiplier":"DOUBLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":20},
        {"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[],"scoreBeforeTurn":20,
        "scoreAfterTurn":0,"isPhantom":true},{"playerId":"00000000-0000-0000-0000-0000000000a1",
        "throws":[{"segment":19,"multiplier":"TRIPLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":0,
        "isBounce":true}]}]
        """,
    ),
    legsJson = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"SINGLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":20,"isBust":false,"isBounce":false,
        "isPhantom":false},{"playerId":"00000000-0000-0000-0000-0000000000a2","throws":[{"segment":10,
        "multiplier":"DOUBLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":20,"isBust":false,"isBounce":false,
        "isPhantom":false},{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[],
        "scoreBeforeTurn":20,"scoreAfterTurn":0,"isBust":false,"isBounce":false,"isPhantom":true},
        {"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":19,
        "multiplier":"TRIPLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":0,"isBust":false,"isBounce":true,
        "isPhantom":false}],"winnerId":null,"cricketState":null,"checkoutPracticeState":null,
        "rouletteState":null}]
        """,
    ),
)

@OptIn(ExperimentalUuidApi::class)
private val CRICKET = StoredGame(
    config = GameConfig(
        gameType = GameType.CRICKET_RANDOM,
        gameMode = GameMode.CRICKET,
        playerIds = listOf(P1, P2),
        legsToWin = 2,
        cricketSegments = CricketSegments(listOf(20, 18, 14, 11, 7, 5, 2)),
    ),
    legs = listOf(
        Leg(
            turns = listOf(Turn(P1, listOf(triple(20), double(20), single(18)), 0, 40)),
            winnerId = P1,
            cricketState = CricketState(
                segments = CricketSegments(listOf(20, 18, 14, 11, 7, 5, 2)),
                playerStates = mapOf(
                    P1 to CricketPlayerState(marks = mapOf(20 to 3, 18 to 1), points = 40),
                    P2 to CricketPlayerState(),
                ),
            ),
        ),
        Leg(cricketState = CricketState()),
    ),
    legsJsonBeforeDefaults = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"TRIPLE"},{"segment":20,"multiplier":"DOUBLE"},{"segment":18,
        "multiplier":"SINGLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":40}],
        "winnerId":"00000000-0000-0000-0000-0000000000a1","cricketState":{"segments":{"segments":[20,18,
        14,11,7,5,2]},"playerStates":{"00000000-0000-0000-0000-0000000000a1":{"marks":{"20":3,"18":1},
        "points":40},"00000000-0000-0000-0000-0000000000a2":{}}}},{"cricketState":{}}]
        """,
    ),
    legsJson = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"TRIPLE"},{"segment":20,"multiplier":"DOUBLE"},{"segment":18,
        "multiplier":"SINGLE"}],"scoreBeforeTurn":0,"scoreAfterTurn":40,"isBust":false,"isBounce":false,
        "isPhantom":false}],"winnerId":"00000000-0000-0000-0000-0000000000a1",
        "cricketState":{"segments":{"segments":[20,18,14,11,7,5,2]},
        "playerStates":{"00000000-0000-0000-0000-0000000000a1":{"marks":{"20":3,"18":1},"points":40},
        "00000000-0000-0000-0000-0000000000a2":{"marks":{},"points":0}}},"checkoutPracticeState":null,
        "rouletteState":null},{"turns":[],"winnerId":null,"cricketState":{"segments":{"segments":[20,19,
        18,17,16,15,25]},"playerStates":{}},"checkoutPracticeState":null,"rouletteState":null}]
        """,
    ),
    cricketSegmentsJsonBeforeDefaults = """{"segments":[20,18,14,11,7,5,2]}""",
    cricketSegmentsJson = """{"segments":[20,18,14,11,7,5,2]}""",
)

@OptIn(ExperimentalUuidApi::class)
private val CHECKOUT_PRACTICE = StoredGame(
    config = GameConfig(
        gameType = GameType.CHECKOUT_EASY,
        gameMode = GameMode.CHECKOUT_PRACTICE,
        playerIds = listOf(P1),
        checkoutPracticeTargets = listOf(40, 32),
    ),
    legs = listOf(
        Leg(
            turns = listOf(Turn(P1, listOf(double(20)), scoreBeforeTurn = 40, scoreAfterTurn = 0)),
            checkoutPracticeState = CheckoutPracticeState(
                targets = listOf(40, 32),
                currentRoundIndex = 1,
                roundResults = listOf(
                    CheckoutRoundResult(target = 40, success = true, dartsUsed = 1, throws = listOf(double(20))),
                ),
            ),
        ),
        Leg(checkoutPracticeState = CheckoutPracticeState(targets = listOf(40, 32))),
    ),
    legsJsonBeforeDefaults = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"DOUBLE"}],"scoreBeforeTurn":40,"scoreAfterTurn":0}],
        "checkoutPracticeState":{"targets":[40,32],"currentRoundIndex":1,"roundResults":[{"target":40,
        "success":true,"dartsUsed":1,"throws":[{"segment":20,"multiplier":"DOUBLE"}]}]}},
        {"checkoutPracticeState":{"targets":[40,32]}}]
        """,
    ),
    legsJson = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
        "multiplier":"DOUBLE"}],"scoreBeforeTurn":40,"scoreAfterTurn":0,"isBust":false,"isBounce":false,
        "isPhantom":false}],"winnerId":null,"cricketState":null,"checkoutPracticeState":{"targets":[40,
        32],"currentRoundIndex":1,"roundResults":[{"target":40,"success":true,"dartsUsed":1,
        "throws":[{"segment":20,"multiplier":"DOUBLE"}]}]},"rouletteState":null},{"turns":[],
        "winnerId":null,"cricketState":null,"checkoutPracticeState":{"targets":[40,32],
        "currentRoundIndex":0,"roundResults":[]},"rouletteState":null}]
        """,
    ),
)

@OptIn(ExperimentalUuidApi::class)
private val ROULETTE = StoredGame(
    config = GameConfig(
        gameType = GameType.ROULETTE_SCORE,
        gameMode = GameMode.ROULETTE,
        playerIds = listOf(P1, P2),
        rouletteTargetSegments = listOf(7, 25, 13),
        rouletteRounds = 3,
        rouletteTargetScore = 5,
    ),
    legs = listOf(
        Leg(
            turns = listOf(Turn(P1, listOf(single(7), triple(7), single(0)), scoreBeforeTurn = 0, scoreAfterTurn = 4)),
            rouletteState = RouletteState(currentRoundIndex = 2),
        ),
        Leg(rouletteState = RouletteState()),
    ),
    legsJsonBeforeDefaults = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":7,
        "multiplier":"SINGLE"},{"segment":7,"multiplier":"TRIPLE"},{"segment":0,"multiplier":"SINGLE"}],
        "scoreBeforeTurn":0,"scoreAfterTurn":4}],"rouletteState":{"currentRoundIndex":2}},
        {"rouletteState":{}}]
        """,
    ),
    legsJson = golden(
        """
        [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":7,
        "multiplier":"SINGLE"},{"segment":7,"multiplier":"TRIPLE"},{"segment":0,"multiplier":"SINGLE"}],
        "scoreBeforeTurn":0,"scoreAfterTurn":4,"isBust":false,"isBounce":false,"isPhantom":false}],
        "winnerId":null,"cricketState":null,"checkoutPracticeState":null,
        "rouletteState":{"currentRoundIndex":2}},{"turns":[],"winnerId":null,"cricketState":null,
        "checkoutPracticeState":null,"rouletteState":{"currentRoundIndex":0}}]
        """,
    ),
)

internal val STORED_GAMES = listOf(CLASSIC, PARCHEESI, CRICKET, CHECKOUT_PRACTICE, ROULETTE)

/**
 * The `legsJson` of a Parcheesi 301 game played through the engine by a build without `encodeDefaults`, frozen: S20 0 0
 * by [P1], D10 0 0 by [P2] (landing on 20 knocks P1 back to 0, a phantom turn), T19 S5 S1 by P1, T20 T20 bullseye by
 * P2. Undo replays stored turns and compares them with these, so it must still work on such a game.
 */
internal val PARCHEESI_GAME_PLAYED_BEFORE_DEFAULTS: String = golden(
    """
    [{"turns":[{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":20,
    "multiplier":"SINGLE"},{"segment":0,"multiplier":"SINGLE"},{"segment":0,"multiplier":"SINGLE"}],
    "scoreBeforeTurn":0,"scoreAfterTurn":20},{"playerId":"00000000-0000-0000-0000-0000000000a1",
    "throws":[],"scoreBeforeTurn":20,"scoreAfterTurn":0,"isPhantom":true},
    {"playerId":"00000000-0000-0000-0000-0000000000a2","throws":[{"segment":10,"multiplier":"DOUBLE"},
    {"segment":0,"multiplier":"SINGLE"},{"segment":0,"multiplier":"SINGLE"}],"scoreBeforeTurn":0,
    "scoreAfterTurn":20},{"playerId":"00000000-0000-0000-0000-0000000000a1","throws":[{"segment":19,
    "multiplier":"TRIPLE"},{"segment":5,"multiplier":"SINGLE"},{"segment":1,"multiplier":"SINGLE"}],
    "scoreBeforeTurn":0,"scoreAfterTurn":63},{"playerId":"00000000-0000-0000-0000-0000000000a2",
    "throws":[{"segment":20,"multiplier":"TRIPLE"},{"segment":20,"multiplier":"TRIPLE"},{"segment":25,
    "multiplier":"DOUBLE"}],"scoreBeforeTurn":20,"scoreAfterTurn":190}]}]
    """,
)

/** A standard Cricket game's `cricketSegments` column before defaults were encoded: every field was the default. */
internal const val STANDARD_CRICKET_SEGMENTS_BEFORE_DEFAULTS = "{}"
