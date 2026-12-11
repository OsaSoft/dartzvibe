package cloud.osasoft.dartzvibe.domain.achievements

import cloud.osasoft.dartzvibe.data.model.CheckoutPracticeState
import cloud.osasoft.dartzvibe.data.model.CheckoutRoundResult
import cloud.osasoft.dartzvibe.data.model.CricketPlayerState
import cloud.osasoft.dartzvibe.data.model.CricketState
import cloud.osasoft.dartzvibe.data.model.GameConfig
import cloud.osasoft.dartzvibe.data.model.GameMode
import cloud.osasoft.dartzvibe.data.model.GameSession
import cloud.osasoft.dartzvibe.data.model.GameStatus
import cloud.osasoft.dartzvibe.data.model.GameType
import cloud.osasoft.dartzvibe.data.model.Leg
import cloud.osasoft.dartzvibe.data.model.Multiplier
import cloud.osasoft.dartzvibe.data.model.Throw
import cloud.osasoft.dartzvibe.data.model.Turn
import io.kotest.core.spec.style.FreeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class AchievementEvaluatorTest : FreeSpec({

    val p1 = Uuid.parse("00000000-0000-0000-0000-000000000001")
    val p2 = Uuid.parse("00000000-0000-0000-0000-000000000002")

    fun t(segment: Int, multiplier: Multiplier = Multiplier.SINGLE) = Throw(segment, multiplier)
    val t20 = t(20, Multiplier.TRIPLE)
    val miss = t(0)
    val bullseye = t(25, Multiplier.DOUBLE)

    fun turn(
        player: Uuid,
        vararg throws: Throw,
        before: Int = 0,
        after: Int = before,
        isBust: Boolean = false,
        isPhantom: Boolean = false,
    ) = Turn(
        playerId = player,
        throws = throws.toList(),
        scoreBeforeTurn = before,
        scoreAfterTurn = after,
        isBust = isBust,
        isPhantom = isPhantom,
    )

    fun game(
        mode: GameMode = GameMode.CLASSIC,
        type: GameType = GameType.CLASSIC_501,
        players: List<Uuid> = listOf(p1, p2),
        legs: List<Leg> = listOf(Leg()),
        status: GameStatus = GameStatus.COMPLETED,
        winner: Uuid? = null,
        finishedAt: Long? = 100L,
        legsToWin: Int = 1,
        rouletteTargets: List<Int>? = null,
    ) = GameSession(
        id = Uuid.random(),
        config = GameConfig(
            gameType = type,
            gameMode = mode,
            playerIds = players,
            legsToWin = legsToWin,
            rouletteTargetSegments = rouletteTargets,
            rouletteRounds = rouletteTargets?.size,
        ),
        legs = legs,
        status = status,
        startedAt = 0L,
        finishedAt = finishedAt.takeIf { status == GameStatus.COMPLETED },
        winnerId = winner,
    )

    fun unlocked(vararg sessions: GameSession, player: Uuid = p1) =
        AchievementEvaluator.unlocked(player, sessions.toList())

    fun status(achievement: Achievement, vararg sessions: GameSession) =
        AchievementEvaluator.evaluate(p1, sessions.toList()).single { it.achievement == achievement }

    "Classic turn scores" - {
        "Should unlock Ton, Ton-40 and Maximum for a 180, even in an unfinished game" {
            // GIVEN an in-progress Classic game where Player 1 threw 180
            val session = game(
                status = GameStatus.IN_PROGRESS,
                legs = listOf(Leg(turns = listOf(turn(p1, t20, t20, t20, before = 501, after = 321)))),
            )

            // WHEN evaluated
            val result = unlocked(session)

            // THEN all three score feats are unlocked, and only for Player 1
            result shouldContainAll listOf(Achievement.TON, Achievement.TON_40, Achievement.MAXIMUM)
            unlocked(session, player = p2) shouldNotContain Achievement.TON
        }

        "Should not count a bust turn" {
            // GIVEN a Classic turn of T20 T20 that bust
            val session = game(
                legs = listOf(Leg(turns = listOf(turn(p1, t20, t20, before = 110, after = 110, isBust = true)))),
            )

            // WHEN evaluated / THEN no Ton
            unlocked(session) shouldNotContain Achievement.TON
        }

        "Should not count darts thrown before the double under double-in" {
            // GIVEN a double-in game where Player 1 threw T20 x3 before doubling in (score unchanged)
            val session = game(
                legs = listOf(Leg(turns = listOf(turn(p1, t20, t20, t20, before = 501, after = 501)))),
            )

            // WHEN evaluated / THEN no Maximum
            unlocked(session) shouldNotContain Achievement.MAXIMUM
        }

        "Should not count Classic score feats in Parcheesi" {
            // GIVEN a Parcheesi 180
            val session = game(
                mode = GameMode.PARCHEESI,
                legs = listOf(Leg(turns = listOf(turn(p1, t20, t20, t20, before = 0, after = 180)))),
            )

            // WHEN evaluated / THEN no Maximum
            unlocked(session) shouldNotContain Achievement.MAXIMUM
        }
    }

    "Classic checkouts" - {
        "Should unlock Big Fish and Ton-up Finish for a 170 bull finish" {
            // GIVEN Player 1 checks out 170 with T20 T20 Bull
            val session = game(
                legs = listOf(
                    Leg(turns = listOf(turn(p1, t20, t20, bullseye, before = 170, after = 0)), winnerId = p1),
                ),
            )

            // WHEN evaluated
            val result = unlocked(session)

            // THEN every checkout feat that applies is unlocked
            result shouldContainAll listOf(Achievement.BIG_FISH, Achievement.TON_UP_FINISH, Achievement.BULL_FINISH)
            result shouldNotContain Achievement.MADHOUSE
        }

        "Should unlock Madhouse for a double 1 finish" {
            // GIVEN a checkout on D1
            val session = game(
                legs = listOf(Leg(turns = listOf(turn(p1, t(1, Multiplier.DOUBLE), before = 2, after = 0)))),
            )

            // WHEN evaluated / THEN Madhouse
            unlocked(session) shouldContain Achievement.MADHOUSE
        }

        withData(
            nameFn = { (darts, expected) -> "Should judge a 501 leg won in $darts darts: $expected" },
            9 to setOf(Achievement.NINE_DARTER, Achievement.SPEEDSTER),
            21 to setOf(Achievement.SPEEDSTER),
            24 to emptySet(),
        ) { (darts, expected) ->
            // GIVEN a 501 leg Player 1 won with [darts] darts (scores don't matter for the dart count)
            val turns = List(darts / 3) { turn(p1, t20, t20, t20, before = 501, after = 321) }
            val session = game(legs = listOf(Leg(turns = turns, winnerId = p1)))

            // WHEN evaluated
            val result = unlocked(session)

            // THEN exactly the leg-speed feats for that count are unlocked
            (result intersect setOf(Achievement.NINE_DARTER, Achievement.SPEEDSTER)) shouldBe expected
        }
    }

    "General feats" - {
        "Should unlock Bullseye, Hat Trick and Three in a Bed in any mode" {
            // GIVEN a Cricket turn with three bullseyes
            val session = game(
                mode = GameMode.CRICKET,
                type = GameType.CRICKET_REGULAR,
                status = GameStatus.ABANDONED,
                legs = listOf(Leg(turns = listOf(turn(p1, bullseye, bullseye, bullseye)))),
            )

            // WHEN evaluated / THEN all three
            unlocked(session) shouldContainAll
                listOf(Achievement.BULLSEYE, Achievement.HAT_TRICK, Achievement.THREE_IN_A_BED)
        }

        "Should not count three misses as Three in a Bed" {
            // GIVEN a turn of three misses
            val session = game(legs = listOf(Leg(turns = listOf(turn(p1, miss, miss, miss)))))

            // WHEN evaluated / THEN nothing
            unlocked(session) shouldNotContain Achievement.THREE_IN_A_BED
        }

        "Should unlock Whitewash only for a multi-leg win without a lost leg" {
            // GIVEN a best-of-3 Player 1 won 2-0, and one they won 2-1
            val clean = game(legsToWin = 2, winner = p1, legs = listOf(Leg(winnerId = p1), Leg(winnerId = p1)))
            val close = game(
                legsToWin = 2,
                winner = p1,
                legs = listOf(Leg(winnerId = p1), Leg(winnerId = p2), Leg(winnerId = p1)),
            )

            // WHEN evaluated / THEN only the clean sweep counts
            unlocked(clean) shouldContain Achievement.WHITEWASH
            unlocked(close) shouldNotContain Achievement.WHITEWASH
        }
    }

    "Counters" - {
        "Should count completed games only and show progress" {
            // GIVEN three completed games and one abandoned
            val sessions = List(3) { game() } + game(status = GameStatus.ABANDONED)

            // WHEN evaluated
            val games10 = status(Achievement.GAMES_10, *sessions.toTypedArray())

            // THEN progress is 3 of 10 and First Blood is unlocked
            games10.progress shouldBe 3
            games10.isUnlocked shouldBe false
            status(Achievement.FIRST_GAME, *sessions.toTypedArray()).isUnlocked shouldBe true
        }

        "Should date a counter by the game that reached the goal" {
            // GIVEN ten completed games finishing at 10, 20, …, 100
            val sessions = (1..10).map { game(finishedAt = it * 10L) }.shuffled()

            // WHEN evaluated
            val games10 = status(Achievement.GAMES_10, *sessions.toTypedArray())

            // THEN it unlocked with the tenth game
            games10.unlockedAt shouldBe 100L
            games10.sessionId shouldBe sessions.single { it.finishedAt == 100L }.id
        }

        "Should not count a solo game as a win" {
            // GIVEN a solo game Player 1 won
            val solo = game(players = listOf(p1), winner = p1)

            // WHEN evaluated / THEN Winner stays locked, First Blood unlocks
            unlocked(solo) shouldNotContain Achievement.FIRST_WIN
            unlocked(solo) shouldContain Achievement.FIRST_GAME
        }

        "Should unlock Explorer once every mode has a finished game" {
            // GIVEN a completed game in each mode but Roulette
            val allButRoulette = GameMode.entries.filter { it != GameMode.ROULETTE }.map { game(mode = it) }

            // WHEN evaluated before and after a Roulette game
            val before = status(Achievement.EXPLORER, *allButRoulette.toTypedArray())
            val after = status(Achievement.EXPLORER, *(allButRoulette + game(mode = GameMode.ROULETTE)).toTypedArray())

            // THEN progress goes 4 → unlocked
            before.progress shouldBe GameMode.entries.size - 1
            after.isUnlocked shouldBe true
        }
    }

    "Roulette" - {
        val targets = listOf(1, 2, 3, 4, 5)

        fun rouletteGame(
            turnsOfP1: List<List<Throw>>,
            status: GameStatus = GameStatus.COMPLETED,
            type: GameType = GameType.ROULETTE_ROUNDS,
        ): GameSession {
            // Solo game: each turn is one round, aimed at targets[round]
            val turns = turnsOfP1.foldIndexed(emptyList<Turn>()) { index, acc, throws ->
                val before = acc.lastOrNull()?.scoreAfterTurn ?: 0
                val points = throws.filter { it.segment == targets[index % targets.size] }.sumOf { it.multiplier.value }
                acc + turn(p1, *throws.toTypedArray(), before = before, after = before + points)
            }
            return game(
                mode = GameMode.ROULETTE,
                type = type,
                players = listOf(p1),
                status = status,
                rouletteTargets = targets,
                legs = listOf(Leg(turns = turns)),
            )
        }

        "Should unlock Never Miss when every turn of a finished 5-round game hits" {
            // GIVEN five rounds, each with one single on the target
            val session = rouletteGame(targets.map { listOf(t(it), miss, miss) })

            // WHEN evaluated / THEN Never Miss, but not In the Black (5 points in 5 turns)
            unlocked(session) shouldContain Achievement.NEVER_MISS
            unlocked(session) shouldNotContain Achievement.IN_THE_BLACK
        }

        "Should not unlock whole-game feats before the game is finished" {
            // GIVEN the same rounds in a game still in progress
            val session = rouletteGame(targets.map { listOf(t(it), t(it), miss) }, status = GameStatus.IN_PROGRESS)

            // WHEN evaluated / THEN neither whole-game feat
            unlocked(session) shouldNotContain Achievement.NEVER_MISS
            unlocked(session) shouldNotContain Achievement.IN_THE_BLACK
        }

        "Should unlock In the Black with more points than turns" {
            // GIVEN five rounds of two hits each, one round missed entirely
            val session = rouletteGame(
                targets.mapIndexed { i, target ->
                    if (i ==
                        0
                    ) {
                        listOf(miss)
                    } else {
                        listOf(t(target), t(target))
                    }
                },
            )

            // WHEN evaluated / THEN In the Black (8 points in 5 turns), not Never Miss
            unlocked(session) shouldContain Achievement.IN_THE_BLACK
            unlocked(session) shouldNotContain Achievement.NEVER_MISS
        }

        "Should unlock Break the Bank with exactly twice as many points as turns" {
            // GIVEN five rounds of two singles on the target
            val session = rouletteGame(targets.map { listOf(t(it), t(it), miss) })

            // WHEN evaluated / THEN Break the Bank (10 points in 5 turns), and In the Black too
            unlocked(session) shouldContainAll listOf(Achievement.BREAK_THE_BANK, Achievement.IN_THE_BLACK)
        }

        "Should not unlock Break the Bank one point short of twice the turns" {
            // GIVEN five rounds worth 9 points: one round has a single hit
            val session = rouletteGame(
                targets.mapIndexed { i, target -> if (i == 0) listOf(t(target)) else listOf(t(target), t(target)) },
            )

            // WHEN evaluated / THEN In the Black (9 points in 5 turns), but not Break the Bank
            unlocked(session) shouldContain Achievement.IN_THE_BLACK
            unlocked(session) shouldNotContain Achievement.BREAK_THE_BANK
        }

        "Should unlock Break the Bank in a Roulette score game" {
            // GIVEN the score variant, five rounds worth 15 points
            val session = rouletteGame(
                targets.map { listOf(t(it, Multiplier.TRIPLE)) },
                type = GameType.ROULETTE_SCORE,
            )

            // WHEN evaluated / THEN Break the Bank
            unlocked(session) shouldContain Achievement.BREAK_THE_BANK
        }

        "Should not unlock Break the Bank in fewer than 5 turns or before the game is finished" {
            // GIVEN four perfect rounds in a finished game, and five perfect rounds in a game still in progress
            val short = rouletteGame(targets.take(4).map { List(3) { _ -> t(it) } })
            val unfinished = rouletteGame(targets.map { List(3) { _ -> t(it) } }, status = GameStatus.IN_PROGRESS)

            // WHEN evaluated / THEN neither unlocks Break the Bank
            unlocked(short) shouldNotContain Achievement.BREAK_THE_BANK
            unlocked(unfinished) shouldNotContain Achievement.BREAK_THE_BANK
        }

        "Should unlock Perfect Turn, Triple Threat and Sharpshooter" {
            // GIVEN three perfect rounds in a row, the first all trebles
            val session = rouletteGame(
                listOf(
                    List(3) { t(1, Multiplier.TRIPLE) },
                    List(3) { t(2) },
                    List(3) { t(3) },
                ),
                status = GameStatus.IN_PROGRESS,
            )

            // WHEN evaluated / THEN all three per-turn feats
            unlocked(session) shouldContainAll
                listOf(Achievement.PERFECT_TURN, Achievement.TRIPLE_THREAT, Achievement.SHARPSHOOTER)
        }

        "Should not unlock Sharpshooter when a streak is broken" {
            // GIVEN perfect, miss-one, perfect, perfect
            val session = rouletteGame(
                listOf(List(3) { t(1) }, listOf(t(2), t(2), miss), List(3) { t(3) }, List(3) { t(4) }),
            )

            // WHEN evaluated / THEN Perfect Turn but no Sharpshooter
            unlocked(session) shouldContain Achievement.PERFECT_TURN
            unlocked(session) shouldNotContain Achievement.SHARPSHOOTER
        }
    }

    "Roulette hit rate" - {
        val targets = listOf(1, 2, 3, 4, 5, 6)

        /** [rounds] holds each round's darts per player, in [players] order; round `i` aims at `targets[i]`. */
        fun hitRateGame(
            rounds: List<List<List<Throw>>>,
            players: List<Uuid> = listOf(p1),
            type: GameType = GameType.ROULETTE_ROUNDS,
            status: GameStatus = GameStatus.COMPLETED,
        ): GameSession {
            val scores = players.associateWith { 0 }.toMutableMap()
            val turns = rounds.flatMapIndexed { round, darts ->
                players.zip(darts) { player, throws ->
                    val before = scores.getValue(player)
                    val points = throws.filter { it.segment == targets[round] }.sumOf { it.multiplier.value }
                    scores[player] = before + points
                    turn(player, *throws.toTypedArray(), before = before, after = before + points)
                }
            }
            return game(
                mode = GameMode.ROULETTE,
                type = type,
                players = players,
                status = status,
                rouletteTargets = targets,
                legs = listOf(Leg(turns = turns)),
            )
        }

        /** Solo rounds where round `i` puts `hits[i]` single darts on its target and misses the rest. */
        fun soloHits(vararg hits: Int) = hits.mapIndexed { round, count ->
            listOf(List(3) { dart -> if (dart < count) t(targets[round]) else miss })
        }

        withData(
            nameFn = { (hits, expected) -> "Should ${if (expected) "" else "not "}unlock Hot Hand for hits $hits" },
            // 6 turns, 9 hits: exactly 1.5 per turn
            listOf(2, 1, 2, 1, 2, 1) to true,
            // 5 turns, 8 hits: 1.6 per turn
            listOf(2, 2, 2, 1, 1) to true,
            // 5 turns, 7 hits: 1.4 per turn
            listOf(2, 2, 1, 1, 1) to false,
            // 4 turns, 6 hits: 1.5 per turn but under the 5-turn minimum
            listOf(2, 1, 2, 1) to false,
        ) { (hits, expected) ->
            // GIVEN a finished solo game with those hits per turn
            val session = hitRateGame(soloHits(*hits.toIntArray()))

            // WHEN evaluated / THEN Hot Hand only at 1.5 hits per turn or more over 5+ turns
            (Achievement.HOT_HAND in unlocked(session)) shouldBe expected
        }

        "Should count a treble as one hit, not three" {
            // GIVEN five turns with one treble on the target each (15 points, 5 hits)
            val session = hitRateGame(targets.take(5).map { listOf(listOf(t(it, Multiplier.TRIPLE), miss, miss)) })

            // WHEN evaluated / THEN no Hot Hand (In the Black, scored on points, does unlock)
            unlocked(session) shouldNotContain Achievement.HOT_HAND
            unlocked(session) shouldContain Achievement.IN_THE_BLACK
        }

        "Should not unlock Hot Hand before the game is finished" {
            // GIVEN five turns of two hits in a game still in progress
            val session = hitRateGame(soloHits(2, 2, 2, 2, 2), status = GameStatus.IN_PROGRESS)

            // WHEN evaluated / THEN no Hot Hand yet
            unlocked(session) shouldNotContain Achievement.HOT_HAND
        }

        "Should average each player's own hits over their own turns in a Score game" {
            // GIVEN a finished 2-player Score game: p1 hits twice a round, p2 once
            val session = hitRateGame(
                rounds = targets.take(5).map { target ->
                    listOf(listOf(t(target), t(target), miss), listOf(t(target), miss, miss))
                },
                players = listOf(p1, p2),
                type = GameType.ROULETTE_SCORE,
            )

            // WHEN evaluated / THEN p1 (2.0 per turn) has Hot Hand and p2 (1.0 per turn) doesn't
            unlocked(session, player = p1) shouldContain Achievement.HOT_HAND
            unlocked(session, player = p2) shouldNotContain Achievement.HOT_HAND
        }

        "Should not count darts on another round's target as hits" {
            // GIVEN five turns of two darts each, all on the previous round's target (or 6 in round 1)
            val session = hitRateGame(
                (0 until 5).map { round ->
                    val wrong = targets[(round + targets.size - 1) % targets.size]
                    listOf(listOf(t(wrong), t(wrong), miss))
                },
            )

            // WHEN evaluated / THEN no Hot Hand
            unlocked(session) shouldNotContain Achievement.HOT_HAND
        }
    }

    "Parcheesi" - {
        "Should unlock Hitman for three knockouts dealt in one game" {
            // GIVEN three phantoms for Player 2, each before a Player 1 turn that caused it
            val turns = List(3) {
                listOf(turn(p2, before = 100, after = 0, isPhantom = true), turn(p1, t20, before = 0, after = 60))
            }.flatten()
            val session =
                game(mode = GameMode.PARCHEESI, status = GameStatus.IN_PROGRESS, legs = listOf(Leg(turns = turns)))

            // WHEN evaluated / THEN Hitman for Player 1, nothing for the victim
            unlocked(session) shouldContain Achievement.HITMAN
            unlocked(session, player = p2) shouldNotContain Achievement.HITMAN
        }

        "Should split Comeback Kid and Untouchable by whether the winner was knocked out" {
            // GIVEN a win after a knockout, and a clean win
            val knocked = game(
                mode = GameMode.PARCHEESI,
                winner = p1,
                legs = listOf(Leg(turns = listOf(turn(p1, before = 50, after = 0, isPhantom = true), turn(p2, t20)))),
            )
            val clean = game(mode = GameMode.PARCHEESI, winner = p1, legs = listOf(Leg(turns = listOf(turn(p1, t20)))))

            // WHEN evaluated / THEN one each
            unlocked(knocked) shouldContain Achievement.COMEBACK_KID
            unlocked(knocked) shouldNotContain Achievement.UNTOUCHABLE
            unlocked(clean) shouldContain Achievement.UNTOUCHABLE
            unlocked(clean) shouldNotContain Achievement.COMEBACK_KID
        }
    }

    "Cricket" - {
        "Should unlock White Horse for triples on three different open numbers" {
            // GIVEN Player 1's first turn: T20 T19 T18
            val session = game(
                mode = GameMode.CRICKET,
                type = GameType.CRICKET_REGULAR,
                status = GameStatus.IN_PROGRESS,
                legs = listOf(Leg(turns = listOf(turn(p1, t20, t(19, Multiplier.TRIPLE), t(18, Multiplier.TRIPLE))))),
            )

            // WHEN evaluated / THEN White Horse and Nine Marks
            unlocked(session) shouldContainAll listOf(Achievement.WHITE_HORSE, Achievement.NINE_MARKS)
        }

        "Should not count White Horse on a number the player already closed" {
            // GIVEN Player 1 closed 20 in an earlier turn, then threw T20 T19 T18
            val session = game(
                mode = GameMode.CRICKET,
                type = GameType.CRICKET_REGULAR,
                status = GameStatus.IN_PROGRESS,
                legs = listOf(
                    Leg(
                        turns = listOf(
                            turn(p1, t20),
                            turn(p2, miss),
                            turn(p1, t20, t(19, Multiplier.TRIPLE), t(18, Multiplier.TRIPLE)),
                        ),
                    ),
                ),
            )

            // WHEN evaluated / THEN Nine Marks still counts, White Horse doesn't
            unlocked(session) shouldContain Achievement.NINE_MARKS
            unlocked(session) shouldNotContain Achievement.WHITE_HORSE
        }
    }

    "Cricket marks and shutouts" - {
        fun cricket(turns: List<Turn>, leg: Leg = Leg(turns = turns)) = game(
            mode = GameMode.CRICKET,
            type = GameType.CRICKET_REGULAR,
            status = GameStatus.IN_PROGRESS,
            legs = listOf(leg),
        )

        "Should not count Nine Marks on numbers closed for everyone" {
            // GIVEN Player 2 closed 20, 19 and 18 in one turn, Player 1 with singles over three turns
            val singles = { n: Int -> turn(p1, t(n), t(n), t(n)) }
            val turns = listOf(
                turn(p2, t20, t(19, Multiplier.TRIPLE), t(18, Multiplier.TRIPLE)),
                singles(20),
                turn(p2, miss),
                singles(19),
                turn(p2, miss),
                singles(18),
                turn(p2, miss),
                // WHEN Player 1 throws T20 T19 T18 on the dead numbers
                turn(p1, t20, t(19, Multiplier.TRIPLE), t(18, Multiplier.TRIPLE)),
            )

            // THEN Player 1 has no Nine Marks, Player 2 (who closed with triples) has
            unlocked(cricket(turns)) shouldNotContain Achievement.NINE_MARKS
            unlocked(cricket(turns), player = p2) shouldContain Achievement.NINE_MARKS
        }

        "Should unlock Shutout only while every opponent has 0 points" {
            // GIVEN two legs Player 1 won, one with Player 2 on 0 points and one on 15
            fun wonLeg(opponentPoints: Int) = Leg(
                winnerId = p1,
                cricketState = CricketState(
                    playerStates = mapOf(
                        p1 to CricketPlayerState(points = 40),
                        p2 to CricketPlayerState(points = opponentPoints),
                    ),
                ),
            )

            // WHEN evaluated / THEN only the leg with 0 counts
            unlocked(cricket(emptyList(), wonLeg(0))) shouldContain Achievement.SHUTOUT
            unlocked(cricket(emptyList(), wonLeg(15))) shouldNotContain Achievement.SHUTOUT
        }
    }

    "Checkout Practice" - {
        fun practice(results: List<Pair<Int, Int?>>, status: GameStatus = GameStatus.COMPLETED): GameSession {
            // Each pair: target and darts used on a success, or null for a miss
            val rounds = results.map { (target, darts) ->
                CheckoutRoundResult(
                    target = target,
                    success = darts != null,
                    dartsUsed = darts ?: 3,
                    throws = emptyList(),
                )
            }
            return game(
                mode = GameMode.CHECKOUT_PRACTICE,
                type = GameType.CHECKOUT_FULL,
                players = listOf(p1),
                status = status,
                legs = listOf(
                    Leg(
                        checkoutPracticeState = CheckoutPracticeState(
                            targets = results.map { it.first },
                            roundResults = rounds,
                            currentRoundIndex = rounds.size,
                        ),
                    ),
                ),
            )
        }

        "Should unlock On Fire, Flawless, One-Dart Wonder and High Roller" {
            // GIVEN a finished 5-round session, all checked out, one with a single dart and one from 120
            val session = practice(listOf(40 to 1, 120 to 3, 32 to 2, 16 to 2, 8 to 2))

            // WHEN evaluated / THEN all four
            unlocked(session) shouldContainAll listOf(
                Achievement.ON_FIRE,
                Achievement.FLAWLESS,
                Achievement.ONE_DART_WONDER,
                Achievement.HIGH_ROLLER,
            )
        }

        "Should not unlock Flawless for a session with a miss or under 5 rounds" {
            // GIVEN a 4-round perfect session and a 5-round session with a miss
            val short = practice(listOf(40 to 2, 32 to 2, 16 to 2, 8 to 2))
            val missed = practice(listOf(40 to 2, 32 to null, 16 to 2, 8 to 2, 4 to 2))

            // WHEN evaluated / THEN neither
            unlocked(short) shouldNotContain Achievement.FLAWLESS
            unlocked(missed) shouldNotContain Achievement.FLAWLESS
            unlocked(missed) shouldNotContain Achievement.ON_FIRE
        }
    }

    "Live evaluation" - {
        "Should unlock a Maximum from the turn in progress" {
            // GIVEN an in-progress game and Player 1's three T20s not yet ended
            val session = game(status = GameStatus.IN_PROGRESS)
            val live = AchievementEvaluator.withTurnInProgress(
                session = session,
                playerId = p1,
                throws = listOf(t20, t20, t20),
                scoreBeforeTurn = 501,
                scoreAfterTurn = 321,
                isBust = false,
            )

            // WHEN checking what it unlocks
            val new = AchievementEvaluator.newlyUnlocked(
                p1,
                emptyList(),
                live,
                alreadyUnlocked = setOf(Achievement.TON),
            )

            // THEN Maximum and Ton-40, but not the already unlocked Ton
            new shouldContainAll listOf(Achievement.MAXIMUM, Achievement.TON_40)
            new shouldNotContain Achievement.TON
        }

        withData(
            nameFn = { (darts, left) ->
                "Should hold a Classic Ton back while ${darts.size} darts leave $left: ${if (left <= 61 && darts.size < 3) "can bust" else "safe"}"
            },
            listOf(t20, t20) to 10,
            listOf(t20, t20) to 70,
            listOf(t20, t20, t(5)) to 5,
        ) { (darts, left) ->
            // GIVEN a turn in progress scoring 100+ that leaves [left]
            val live = AchievementEvaluator.withTurnInProgress(
                session = game(status = GameStatus.IN_PROGRESS),
                playerId = p1,
                throws = darts,
                scoreBeforeTurn = left + darts.sumOf { it.score },
                scoreAfterTurn = left,
                isBust = false,
            )

            // WHEN checking what it unlocks
            val new = AchievementEvaluator.newlyUnlocked(p1, emptyList(), live, alreadyUnlocked = emptySet())

            // THEN Ton waits while the darts left could still bust the turn (at most 60 per dart + 1 left)
            val canStillBust = darts.size < 3 && left <= 60 * (3 - darts.size) + 1
            (Achievement.TON in new) shouldBe !canStillBust
        }

        "Should add counters only once the live game is completed" {
            // GIVEN nine finished games in history
            val history = List(9) { game() }
            val inProgress = game(status = GameStatus.IN_PROGRESS)

            // WHEN the tenth is still in progress, then completed
            val during = AchievementEvaluator.newlyUnlocked(p1, history, inProgress, alreadyUnlocked = emptySet())
            val after = AchievementEvaluator.newlyUnlocked(
                p1,
                history,
                inProgress.copy(status = GameStatus.COMPLETED, finishedAt = 200L),
                alreadyUnlocked = emptySet(),
            )

            // THEN Regular unlocks only at the end
            during shouldNotContain Achievement.GAMES_10
            after shouldContain Achievement.GAMES_10
        }
    }
})
