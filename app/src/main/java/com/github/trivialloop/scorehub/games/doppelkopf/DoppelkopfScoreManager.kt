package com.github.trivialloop.scorehub.games.doppelkopf

/**
 * Doppelkopf scoring — manual game value.
 *
 * ScoreHub does not compute the game value (announcements, special points…): the players
 * agree on it and enter it together with the winners of the deal.
 *
 * Zero-sum property: the sum of all player scores for any round equals 0.
 *
 *   2 winners / 2 losers : each winner +value, each loser −value
 *   1 winner  / 3 losers : won solo  → soloist +3 × value, each opponent −value
 *   3 winners / 1 loser  : lost solo → soloist −3 × value, each opponent +value
 *   no winner            : only for a game value of 0 (undecided game), everybody scores 0
 *
 * Only 4 players take part in a deal. With 5 players at the table one of them sits out
 * ([DoppelkopfRound.sittingOutId]) and gets no score for that round.
 *
 * Bock rounds: a round can trigger Bock rounds ([DoppelkopfRound.triggersBock]). The next
 * `playerCount` rounds are then doubled. A trigger while Bock rounds are still pending adds
 * another `playerCount` rounds to the remaining ones (values are never quadrupled).
 * The Bock state is derived from the whole round list — always recompute it from round 1
 * with [DoppelkopfScoring.computeResults], never store it standalone.
 */

/**
 * A single Doppelkopf round.
 *
 * @param winnerIds     players of the winning party (1 to 3 of the 4 active players)
 * @param gameValue     agreed game value, before Bock doubling
 * @param triggersBock  true if this round starts (or extends) Bock rounds
 * @param sittingOutId  5-player only: the player who does not take part in this deal
 */
data class DoppelkopfRound(
    val roundNumber: Int,
    val winnerIds: Set<Long>,
    val gameValue: Int,
    val triggersBock: Boolean = false,
    val sittingOutId: Long? = null
) {
    companion object {
        const val ACTIVE_PLAYERS = 4
        const val MAX_GAME_VALUE = 999
        const val BOCK_MULTIPLIER = 2
    }

    /** Players taking part in this deal, in table order. */
    fun activePlayerIds(playerIds: List<Long>): List<Long> =
        playerIds.filter { it != sittingOutId }

    /** True when one player played alone against the three others (won or lost). */
    fun isSolo(playerIds: List<Long>): Boolean = soloistId(playerIds) != null

    /** The player who played alone, or null for a normal 2 vs. 2 game. */
    fun soloistId(playerIds: List<Long>): Long? {
        val active = activePlayerIds(playerIds)
        val winners = active.filter { it in winnerIds }
        val losers = active.filter { it !in winnerIds }
        return when {
            winners.size == 1 -> winners.first()
            losers.size == 1 -> losers.first()
            else -> null
        }
    }

    /**
     * True when the round can be scored: 4 active players, a valid value and 1 to 3 winners.
     * A round worth 0 points may also have no winner at all (undecided game).
     */
    fun isValid(playerIds: List<Long>): Boolean {
        val active = activePlayerIds(playerIds)
        val winnerCount = active.count { it in winnerIds }
        val winnersValid = winnerCount in 1 until ACTIVE_PLAYERS || (winnerCount == 0 && gameValue == 0)
        return active.size == ACTIVE_PLAYERS && winnersValid && gameValue in 0..MAX_GAME_VALUE
    }

    /**
     * Computes per-player scores. Sum is always 0.
     * The sitting-out player has no entry in the returned map.
     *
     * @param isBock true if this round is a Bock round (game value doubled)
     */
    fun computeScores(playerIds: List<Long>, isBock: Boolean = false): Map<Long, Int> {
        val active = activePlayerIds(playerIds)
        val winners = active.filter { it in winnerIds }
        val losers = active.filter { it !in winnerIds }
        val value = if (isBock) gameValue * BOCK_MULTIPLIER else gameValue

        // A lone player wins or loses against every opponent
        val winnerScore = if (winners.size == 1) value * losers.size else value
        val loserScore = if (losers.size == 1) -value * winners.size else -value

        return active.associateWith { if (it in winnerIds) winnerScore else loserScore }
    }
}

/** A round together with its Bock state and the resulting scores. */
data class DoppelkopfRoundResult(
    val round: DoppelkopfRound,
    /** True if this round is doubled. */
    val isBock: Boolean,
    /** Per-player scores, Bock doubling included. No entry for the sitting-out player. */
    val scores: Map<Long, Int>,
    /** Running total of every player after this round (sitting-out player included). */
    val totals: Map<Long, Int>,
    /** Bock rounds still to play before this round (this round included if [isBock]). */
    val bockRemainingBefore: Int,
    /** Bock rounds still to play after this round. */
    val bockRemainingAfter: Int
)

object DoppelkopfScoring {

    /** Number of rounds doubled by one Bock trigger. */
    fun bockRoundsPerTrigger(playerCount: Int): Int = playerCount

    /** Threads the Bock state through [rounds] and computes every round's scores. */
    fun computeResults(rounds: List<DoppelkopfRound>, playerIds: List<Long>): List<DoppelkopfRoundResult> {
        val perTrigger = bockRoundsPerTrigger(playerIds.size)
        var remaining = 0
        var totals = playerIds.associateWith { 0 }
        return rounds.map { round ->
            val before = remaining
            val isBock = before > 0
            if (isBock) remaining--
            if (round.triggersBock) remaining += perTrigger
            val scores = round.computeScores(playerIds, isBock)
            totals = totals.mapValues { (pid, total) -> total + (scores[pid] ?: 0) }
            DoppelkopfRoundResult(
                round = round,
                isBock = isBock,
                scores = scores,
                totals = totals,
                bockRemainingBefore = before,
                bockRemainingAfter = remaining
            )
        }
    }

    /** Bock rounds still to play after the last of [rounds] (i.e. for the next round). */
    fun pendingBockRounds(rounds: List<DoppelkopfRound>, playerIds: List<Long>): Int =
        computeResults(rounds, playerIds).lastOrNull()?.bockRemainingAfter ?: 0

    /** Total per player over all [rounds]. */
    fun computeTotals(rounds: List<DoppelkopfRound>, playerIds: List<Long>): Map<Long, Int> {
        return computeResults(rounds, playerIds).lastOrNull()?.totals ?: playerIds.associateWith { 0 }
    }

    /**
     * Place of every player for the given [totals] (1 = highest total). Players with the same
     * total share a place, and the following place is skipped (1, 1, 3, 4).
     */
    fun computeRanks(totals: Map<Long, Int>): Map<Long, Int> =
        totals.mapValues { (_, total) -> 1 + totals.values.count { it > total } }

    /**
     * Standing of every player for the given [totals], used to tint the total row:
     * highest total → [DoppelkopfStanding.FIRST], lowest → [DoppelkopfStanding.LAST], the others
     * are [DoppelkopfStanding.UPPER] or [DoppelkopfStanding.LOWER] depending on whether more
     * players are behind or ahead of them, and [DoppelkopfStanding.MIDDLE] when it is balanced.
     * Everybody is [DoppelkopfStanding.MIDDLE] when all totals are equal.
     */
    fun computeStandings(totals: Map<Long, Int>): Map<Long, DoppelkopfStanding> {
        val best = totals.values.maxOrNull()
        val worst = totals.values.minOrNull()
        return totals.mapValues { (_, total) ->
            val ahead = totals.values.count { it > total }
            val behind = totals.values.count { it < total }
            when {
                best == worst -> DoppelkopfStanding.MIDDLE
                total == best -> DoppelkopfStanding.FIRST
                total == worst -> DoppelkopfStanding.LAST
                ahead < behind -> DoppelkopfStanding.UPPER
                ahead > behind -> DoppelkopfStanding.LOWER
                else -> DoppelkopfStanding.MIDDLE
            }
        }
    }

    /**
     * Dealer of round [roundNumber] (1-based): rotates every round, starting with the first
     * player. Null without players.
     */
    fun defaultDealerId(roundNumber: Int, playerIds: List<Long>): Long? =
        if (playerIds.isEmpty()) null else playerIds[(roundNumber - 1).mod(playerIds.size)]

    /**
     * Default sitting-out player of round [roundNumber] (1-based): the dealer.
     * Null when nobody sits out (4 players).
     */
    fun defaultSittingOutId(roundNumber: Int, playerIds: List<Long>): Long? =
        if (playerIds.size <= DoppelkopfRound.ACTIVE_PLAYERS) null
        else defaultDealerId(roundNumber, playerIds)
}

/** Position of a player in the current standings (see [DoppelkopfScoring.computeStandings]). */
enum class DoppelkopfStanding { FIRST, UPPER, MIDDLE, LOWER, LAST }

data class DoppelkopfPlayerState(
    val playerId: Long,
    val playerName: String,
    val playerColor: Int
)
