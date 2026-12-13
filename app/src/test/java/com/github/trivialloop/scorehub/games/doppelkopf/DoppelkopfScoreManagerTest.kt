package com.github.trivialloop.scorehub.games.doppelkopf

import org.junit.Test
import org.junit.Assert.*

class DoppelkopfScoreManagerTest {

    private val players4 = listOf(1L, 2L, 3L, 4L)
    private val players5 = listOf(1L, 2L, 3L, 4L, 5L)

    private fun round(
        number: Int = 1,
        winners: Set<Long> = setOf(1L, 2L),
        value: Int = 1,
        bock: Boolean = false,
        sittingOut: Long? = null
    ) = DoppelkopfRound(number, winners, value, bock, sittingOut)

    private fun assertZeroSum(scores: Map<Long, Int>) = assertEquals(0, scores.values.sum())

    // ─── Normal game (2 vs. 2) ────────────────────────────────────────────────

    @Test fun `normal game - winners plus value, losers minus value`() {
        val scores = round(winners = setOf(1L, 3L), value = 4).computeScores(players4)
        assertEquals(mapOf(1L to 4, 2L to -4, 3L to 4, 4L to -4), scores)
        assertZeroSum(scores)
    }

    @Test fun `normal game is not a solo`() {
        val r = round(winners = setOf(1L, 3L))
        assertFalse(r.isSolo(players4))
        assertNull(r.soloistId(players4))
    }

    @Test fun `value 0 gives everybody 0`() {
        val scores = round(value = 0).computeScores(players4)
        assertTrue(scores.values.all { it == 0 })
        assertEquals(4, scores.size)
    }

    // ─── Solo ─────────────────────────────────────────────────────────────────

    @Test fun `won solo - soloist gets triple value`() {
        val r = round(winners = setOf(2L), value = 3)
        val scores = r.computeScores(players4)
        assertEquals(mapOf(1L to -3, 2L to 9, 3L to -3, 4L to -3), scores)
        assertZeroSum(scores)
        assertEquals(2L, r.soloistId(players4))
        assertTrue(r.isSolo(players4))
    }

    @Test fun `lost solo - soloist loses triple value`() {
        val r = round(winners = setOf(1L, 3L, 4L), value = 2)
        val scores = r.computeScores(players4)
        assertEquals(mapOf(1L to 2, 2L to -6, 3L to 2, 4L to 2), scores)
        assertZeroSum(scores)
        assertEquals(2L, r.soloistId(players4))
    }

    // ─── Bock doubling ────────────────────────────────────────────────────────

    @Test fun `bock doubles a normal game`() {
        val scores = round(winners = setOf(1L, 2L), value = 3).computeScores(players4, isBock = true)
        assertEquals(mapOf(1L to 6, 2L to 6, 3L to -6, 4L to -6), scores)
    }

    @Test fun `bock doubles a solo`() {
        val scores = round(winners = setOf(4L), value = 2).computeScores(players4, isBock = true)
        assertEquals(mapOf(1L to -4, 2L to -4, 3L to -4, 4L to 12), scores)
        assertZeroSum(scores)
    }

    // ─── Sitting out (5 players) ──────────────────────────────────────────────

    @Test fun `sitting-out player has no score`() {
        val scores = round(winners = setOf(1L, 2L), value = 5, sittingOut = 3L).computeScores(players5)
        assertEquals(mapOf(1L to 5, 2L to 5, 4L to -5, 5L to -5), scores)
        assertFalse(scores.containsKey(3L))
        assertZeroSum(scores)
    }

    @Test fun `sitting-out player marked as winner is ignored`() {
        val scores = round(winners = setOf(1L, 2L, 3L), value = 1, sittingOut = 3L).computeScores(players5)
        assertEquals(mapOf(1L to 1, 2L to 1, 4L to -1, 5L to -1), scores)
    }

    @Test fun `solo with 5 players`() {
        val r = round(winners = setOf(5L), value = 2, sittingOut = 1L)
        assertEquals(mapOf(2L to -2, 3L to -2, 4L to -2, 5L to 6), r.computeScores(players5))
        assertEquals(5L, r.soloistId(players5))
    }

    @Test fun `default sitting-out rotates with the dealer`() {
        assertEquals(1L, DoppelkopfScoring.defaultSittingOutId(1, players5))
        assertEquals(2L, DoppelkopfScoring.defaultSittingOutId(2, players5))
        assertEquals(5L, DoppelkopfScoring.defaultSittingOutId(5, players5))
        assertEquals(1L, DoppelkopfScoring.defaultSittingOutId(6, players5))
    }

    @Test fun `nobody sits out with 4 players`() {
        assertNull(DoppelkopfScoring.defaultSittingOutId(1, players4))
        assertNull(DoppelkopfScoring.defaultSittingOutId(7, players4))
    }

    @Test fun `dealer rotates with 4 players`() {
        assertEquals(1L, DoppelkopfScoring.defaultDealerId(1, players4))
        assertEquals(4L, DoppelkopfScoring.defaultDealerId(4, players4))
        assertEquals(1L, DoppelkopfScoring.defaultDealerId(5, players4))
    }

    @Test fun `dealer sits out with 5 players`() {
        for (n in 1..10) assertEquals(
            DoppelkopfScoring.defaultDealerId(n, players5),
            DoppelkopfScoring.defaultSittingOutId(n, players5)
        )
    }

    @Test fun `no dealer without players`() =
        assertNull(DoppelkopfScoring.defaultDealerId(1, emptyList()))

    // ─── Validation ───────────────────────────────────────────────────────────

    @Test fun `valid with 1, 2 or 3 winners`() {
        assertTrue(round(winners = setOf(1L)).isValid(players4))
        assertTrue(round(winners = setOf(1L, 2L)).isValid(players4))
        assertTrue(round(winners = setOf(1L, 2L, 3L)).isValid(players4))
    }

    @Test fun `invalid with no winner or only winners`() {
        assertFalse(round(winners = emptySet()).isValid(players4))
        assertFalse(round(winners = setOf(1L, 2L, 3L, 4L)).isValid(players4))
    }

    @Test fun `value 0 needs no winner`() {
        val r = round(winners = emptySet(), value = 0)
        assertTrue(r.isValid(players4))
        assertEquals(players4.associateWith { 0 }, r.computeScores(players4))
        assertFalse(r.isSolo(players4))
    }

    @Test fun `value 0 without winner still needs a sitting-out player with 5 players`() {
        assertFalse(round(winners = emptySet(), value = 0).isValid(players5))
        assertTrue(round(winners = emptySet(), value = 0, sittingOut = 2L).isValid(players5))
    }

    @Test fun `value 0 with only winners stays invalid`() =
        assertFalse(round(winners = setOf(1L, 2L, 3L, 4L), value = 0).isValid(players4))

    @Test fun `undecided round can trigger bock rounds`() {
        val rounds = listOf(round(1, winners = emptySet(), value = 0, bock = true), round(2, value = 2))
        val results = DoppelkopfScoring.computeResults(rounds, players4)
        assertTrue(results[1].isBock)
        assertEquals(4, results[1].scores[1L])
    }

    @Test fun `invalid value`() {
        assertFalse(round(value = -1).isValid(players4))
        assertFalse(round(value = DoppelkopfRound.MAX_GAME_VALUE + 1).isValid(players4))
        assertTrue(round(value = 0).isValid(players4))
        assertTrue(round(value = DoppelkopfRound.MAX_GAME_VALUE).isValid(players4))
    }

    @Test fun `5 players need a sitting-out player`() {
        assertFalse(round(sittingOut = null).isValid(players5))
        assertTrue(round(sittingOut = 5L).isValid(players5))
    }

    @Test fun `winners must be active players`() {
        // Only winner is the sitting-out player → no active winner
        assertFalse(round(winners = setOf(5L), sittingOut = 5L).isValid(players5))
    }

    // ─── Bock rounds across the round list ────────────────────────────────────

    private fun bockFlags(rounds: List<DoppelkopfRound>, ids: List<Long>) =
        DoppelkopfScoring.computeResults(rounds, ids).map { it.isBock }

    @Test fun `no bock without trigger`() {
        val rounds = (1..6).map { round(it) }
        assertTrue(bockFlags(rounds, players4).none { it })
        assertEquals(0, DoppelkopfScoring.pendingBockRounds(rounds, players4))
    }

    @Test fun `no pending bock rounds before the first round`() =
        assertEquals(0, DoppelkopfScoring.pendingBockRounds(emptyList(), players4))

    @Test fun `trigger doubles the next 4 rounds with 4 players`() {
        val rounds = listOf(round(1, bock = true)) + (2..7).map { round(it) }
        assertEquals(
            listOf(false, true, true, true, true, false, false),
            bockFlags(rounds, players4)
        )
    }

    @Test fun `trigger doubles the next 5 rounds with 5 players`() {
        val rounds = listOf(round(1, bock = true, sittingOut = 1L)) +
                (2..7).map { round(it, sittingOut = 5L) }
        assertEquals(
            listOf(false, true, true, true, true, true, false),
            bockFlags(rounds, players5)
        )
    }

    @Test fun `triggering round itself is not doubled`() {
        val results = DoppelkopfScoring.computeResults(listOf(round(1, value = 2, bock = true)), players4)
        assertFalse(results[0].isBock)
        assertEquals(2, results[0].scores[1L])
        assertEquals(0, results[0].bockRemainingBefore)
        assertEquals(4, results[0].bockRemainingAfter)
    }

    @Test fun `trigger during bock rounds extends the remaining rounds`() {
        // Round 1 triggers (4 pending). Round 3 is the 2nd Bock round and triggers again:
        // 2 remaining + 4 new = 6 more doubled rounds (4..9).
        val rounds = (1..11).map { round(it, bock = it == 1 || it == 3) }
        val results = DoppelkopfScoring.computeResults(rounds, players4)
        assertEquals(
            listOf(false, true, true, true, true, true, true, true, true, false, false),
            results.map { it.isBock }
        )
        assertEquals(6, results[2].bockRemainingAfter)
    }

    @Test fun `remaining counters count down`() {
        val rounds = listOf(round(1, bock = true)) + (2..6).map { round(it) }
        val results = DoppelkopfScoring.computeResults(rounds, players4)
        assertEquals(listOf(0, 4, 3, 2, 1, 0), results.map { it.bockRemainingBefore })
        assertEquals(listOf(4, 3, 2, 1, 0, 0), results.map { it.bockRemainingAfter })
    }

    @Test fun `pending bock rounds for the next round`() {
        val rounds = listOf(round(1, bock = true), round(2))
        assertEquals(3, DoppelkopfScoring.pendingBockRounds(rounds, players4))
    }

    @Test fun `two triggers in a row add up`() {
        val rounds = listOf(round(1, bock = true), round(2, bock = true))
        // 4 after round 1; round 2 consumes one and adds 4
        assertEquals(7, DoppelkopfScoring.pendingBockRounds(rounds, players4))
    }

    @Test fun `removing the trigger removes the doubling`() {
        val rounds = listOf(round(1, bock = true), round(2, value = 3))
        assertEquals(6, DoppelkopfScoring.computeResults(rounds, players4)[1].scores[1L])
        val edited = listOf(rounds[0].copy(triggersBock = false), rounds[1])
        assertEquals(3, DoppelkopfScoring.computeResults(edited, players4)[1].scores[1L])
    }

    // ─── Totals ───────────────────────────────────────────────────────────────

    @Test fun `totals include bock doubling and stay zero-sum`() {
        val rounds = listOf(
            round(1, winners = setOf(1L, 2L), value = 2, bock = true),   // 1,2: +2   3,4: −2
            round(2, winners = setOf(3L), value = 1),                    // Bock solo: 3: +6, others −2
            round(3, winners = setOf(1L, 4L), value = 3)                 // Bock: 1,4: +6   2,3: −6
        )
        val totals = DoppelkopfScoring.computeTotals(rounds, players4)
        assertEquals(mapOf(1L to 6, 2L to -6, 3L to -2, 4L to 2), totals)
        assertZeroSum(totals)
    }

    @Test fun `totals with 5 players skip sitting-out rounds`() {
        val rounds = listOf(
            round(1, winners = setOf(2L, 3L), value = 2, sittingOut = 1L),
            round(2, winners = setOf(1L, 3L), value = 1, sittingOut = 2L)
        )
        val totals = DoppelkopfScoring.computeTotals(rounds, players5)
        assertEquals(mapOf(1L to 1, 2L to 2, 3L to 3, 4L to -3, 5L to -3), totals)
        assertZeroSum(totals)
    }

    @Test fun `running totals after each round`() {
        val rounds = listOf(
            round(1, winners = setOf(1L, 2L), value = 2),
            round(2, winners = setOf(3L), value = 1),
            round(3, winners = emptySet(), value = 0)
        )
        val results = DoppelkopfScoring.computeResults(rounds, players4)
        assertEquals(mapOf(1L to 2, 2L to 2, 3L to -2, 4L to -2), results[0].totals)
        assertEquals(mapOf(1L to 1, 2L to 1, 3L to 1, 4L to -3), results[1].totals)
        assertEquals(results[1].totals, results[2].totals)
        results.forEach { assertZeroSum(it.totals) }
    }

    @Test fun `running total of the sitting-out player is carried over`() {
        val rounds = listOf(
            round(1, winners = setOf(2L, 3L), value = 2, sittingOut = 1L),
            round(2, winners = setOf(1L, 3L), value = 1, sittingOut = 2L)
        )
        val results = DoppelkopfScoring.computeResults(rounds, players5)
        assertEquals(0, results[0].totals[1L])
        assertEquals(2, results[0].totals[2L])
        assertEquals(2, results[1].totals[2L])   // sat out: unchanged
        assertFalse(results[1].scores.containsKey(2L))
    }

    // ─── Places ───────────────────────────────────────────────────────────────

    @Test fun `places follow the totals, highest first`() = assertEquals(
        mapOf(1L to 2, 2L to 4, 3L to 1, 4L to 3),
        DoppelkopfScoring.computeRanks(mapOf(1L to 4, 2L to -9, 3L to 7, 4L to -2))
    )

    @Test fun `equal totals share a place and the next one is skipped`() = assertEquals(
        mapOf(1L to 1, 2L to 1, 3L to 3, 4L to 3),
        DoppelkopfScoring.computeRanks(mapOf(1L to 2, 2L to 2, 3L to -2, 4L to -2))
    )

    @Test fun `everybody is first without points`() = assertEquals(
        players5.associateWith { 1 },
        DoppelkopfScoring.computeRanks(players5.associateWith { 0 })
    )

    // ─── Standings (total row tint) ───────────────────────────────────────────

    private fun standings(vararg totals: Int) =
        DoppelkopfScoring.computeStandings(totals.withIndex().associate { (i, t) -> (i + 1).toLong() to t })
            .values.toList()

    @Test fun `standings with 4 distinct totals have no middle`() = assertEquals(
        listOf(DoppelkopfStanding.FIRST, DoppelkopfStanding.UPPER, DoppelkopfStanding.LOWER, DoppelkopfStanding.LAST),
        standings(9, 3, -2, -10)
    )

    @Test fun `standings with 5 distinct totals have one middle`() = assertEquals(
        listOf(DoppelkopfStanding.LAST, DoppelkopfStanding.LOWER, DoppelkopfStanding.MIDDLE,
            DoppelkopfStanding.UPPER, DoppelkopfStanding.FIRST),
        standings(-8, -3, 0, 4, 7)
    )

    @Test fun `all equal totals are all middle`() =
        assertTrue(standings(0, 0, 0, 0).all { it == DoppelkopfStanding.MIDDLE })

    @Test fun `shared first and shared last`() = assertEquals(
        listOf(DoppelkopfStanding.FIRST, DoppelkopfStanding.FIRST, DoppelkopfStanding.LAST, DoppelkopfStanding.LAST),
        standings(2, 2, -2, -2)
    )

    @Test fun `tie in the middle of 4 players is middle`() = assertEquals(
        listOf(DoppelkopfStanding.FIRST, DoppelkopfStanding.MIDDLE, DoppelkopfStanding.MIDDLE, DoppelkopfStanding.LAST),
        standings(6, 0, 0, -6)
    )

    @Test fun `tie for second of 5 players is upper`() = assertEquals(
        listOf(DoppelkopfStanding.FIRST, DoppelkopfStanding.UPPER, DoppelkopfStanding.UPPER,
            DoppelkopfStanding.LOWER, DoppelkopfStanding.LAST),
        standings(6, 1, 1, -2, -6)
    )

    @Test fun `won solo leaves three players last`() = assertEquals(
        listOf(DoppelkopfStanding.FIRST, DoppelkopfStanding.LAST, DoppelkopfStanding.LAST, DoppelkopfStanding.LAST),
        standings(9, -3, -3, -3)
    )

    @Test fun `totals are 0 without rounds`() {
        val totals = DoppelkopfScoring.computeTotals(emptyList(), players4)
        assertEquals(players4.associateWith { 0 }, totals)
    }
}
