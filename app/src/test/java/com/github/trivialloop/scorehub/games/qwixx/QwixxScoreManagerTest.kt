package com.github.trivialloop.scorehub.games.qwixx

import org.junit.Test
import org.junit.Assert.*

class QwixxScoreManagerTest {

    // ─── QwixxRowState — numbers ──────────────────────────────────────────────

    @Test
    fun `ascending row numbers go from 2 to 12`() {
        val row = QwixxRowState(QwixxColor.RED)
        assertEquals(listOf(2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), row.numbers)
    }

    @Test
    fun `descending row numbers go from 12 to 2`() {
        val row = QwixxRowState(QwixxColor.GREEN)
        assertEquals(listOf(12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2), row.numbers)
    }

    @Test
    fun `ascending last number is 12`() {
        assertEquals(12, QwixxRowState(QwixxColor.RED).lastNumber)
        assertEquals(12, QwixxRowState(QwixxColor.YELLOW).lastNumber)
    }

    @Test
    fun `descending last number is 2`() {
        assertEquals(2, QwixxRowState(QwixxColor.GREEN).lastNumber)
        assertEquals(2, QwixxRowState(QwixxColor.BLUE).lastNumber)
    }

    // ─── QwixxRowState.canCheck ───────────────────────────────────────────────

    @Test
    fun `can check first number in empty row`() {
        val row = QwixxRowState(QwixxColor.RED)
        assertTrue(row.canCheck(2))
    }

    @Test
    fun `can check any number in empty ascending row`() {
        val row = QwixxRowState(QwixxColor.RED)
        assertTrue(row.canCheck(7))
    }

    @Test
    fun `cannot check number before last checked in ascending row`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(6)
        assertFalse(row.canCheck(4))
        assertFalse(row.canCheck(5))
    }

    @Test
    fun `can check number after last checked in ascending row`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(6)
        assertTrue(row.canCheck(7))
        assertTrue(row.canCheck(10))
    }

    @Test
    fun `cannot check number before last checked in descending row`() {
        val row = QwixxRowState(QwixxColor.GREEN)
        row.check(8)   // sequence: 12 11 10 9 8 ... → 8 is index 4
        assertFalse(row.canCheck(12))
        assertFalse(row.canCheck(9))
    }

    @Test
    fun `can check number after last checked in descending row`() {
        val row = QwixxRowState(QwixxColor.GREEN)
        row.check(8)
        assertTrue(row.canCheck(7))
        assertTrue(row.canCheck(3))
    }

    @Test
    fun `cannot check last number without 5 other checks`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(2); row.check(3); row.check(4); row.check(5)
        assertFalse(row.canCheck(12))
    }

    @Test
    fun `can check last number with exactly 5 other checks`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(2); row.check(3); row.check(4); row.check(5); row.check(6)
        assertTrue(row.canCheck(12))
    }

    @Test
    fun `cannot check already checked number`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(5)
        assertFalse(row.canCheck(5))
    }

    @Test
    fun `cannot check any number when row is locked`() {
        val row = QwixxRowState(QwixxColor.RED)
        repeat(5) { i -> row.check(i + 2) }   // check 2,3,4,5,6
        row.check(12)                           // lock
        assertTrue(row.locked)
        assertFalse(row.canCheck(7))
        assertFalse(row.canCheck(8))
    }

    // ─── QwixxRowState.check ─────────────────────────────────────────────────

    @Test
    fun `check returns true when valid`() {
        val row = QwixxRowState(QwixxColor.RED)
        assertTrue(row.check(5))
        assertTrue(row.checked.contains(5))
    }

    @Test
    fun `check returns false when invalid`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(8)
        assertFalse(row.check(5))   // 5 is before 8 in sequence
        assertFalse(row.checked.contains(5))
    }

    @Test
    fun `checking last number sets locked to true`() {
        val row = QwixxRowState(QwixxColor.RED)
        repeat(5) { i -> row.check(i + 2) }
        assertFalse(row.locked)
        row.check(12)
        assertTrue(row.locked)
    }

    @Test
    fun `checking last number in descending row locks the row`() {
        val row = QwixxRowState(QwixxColor.GREEN)
        // Check 12, 11, 10, 9, 8 (5 checks), then check 2 (last)
        listOf(12, 11, 10, 9, 8).forEach { row.check(it) }
        row.check(2)
        assertTrue(row.locked)
    }

    // ─── QwixxRowState.score ─────────────────────────────────────────────────

    @Test
    fun `score is 0 with no checks`() {
        assertEquals(0, QwixxRowState(QwixxColor.RED).score())
    }

    @Test
    fun `score is 1 with 1 check`() {
        val row = QwixxRowState(QwixxColor.RED).apply { check(5) }
        assertEquals(1, row.score())
    }

    @Test
    fun `score is 3 with 2 checks`() {
        val row = QwixxRowState(QwixxColor.RED).apply { check(5); check(6) }
        assertEquals(3, row.score())
    }

    @Test
    fun `score is 6 with 3 checks`() {
        val row = QwixxRowState(QwixxColor.RED).apply { check(3); check(4); check(5) }
        assertEquals(6, row.score())
    }

    @Test
    fun `score follows triangular formula`() {
        val row = QwixxRowState(QwixxColor.RED)
        for (n in 2..7) row.check(n)   // 6 checks
        assertEquals(21, row.score())  // 1+2+3+4+5+6 = 21
    }

    @Test
    fun `score is 78 with all 11 numbers checked plus lock`() {
        val row = QwixxRowState(QwixxColor.RED)
        for (n in 2..11) row.check(n)   // 10 checks
        row.check(12)                    // 11th (last) number → also locks (locked = true)
        // A row has 11 numbers (2..12). 11 numbers + 1 lock cell = 12 boxes → 12*13/2 = 78
        assertEquals(78, row.score())
    }

    @Test
    fun `score is 66 with 11 checks when not locked`() {
        // Simulate all 11 numbers checked manually without triggering the lock
        // (edge case: locked flag false but 11 items in checked)
        val row = QwixxRowState(QwixxColor.RED)
        for (n in 2..12) row.checked.add(n)   // bypass check() to avoid setting locked
        // locked = false, so no +1 → 11*12/2 = 66
        assertEquals(66, row.score())
    }

    @Test
    fun `score adds 1 for lock cell when locked`() {
        val row = QwixxRowState(QwixxColor.RED)
        // 5 checks then check 12 to lock
        for (n in 2..6) row.check(n)   // 5 checks
        row.check(12)                  // 6th check + lock
        // 6 numbers + 1 lock = 7 boxes → 7*8/2 = 28
        assertEquals(28, row.score())
    }

    // ─── QwixxPlayerState.totalScore ─────────────────────────────────────────

    @Test
    fun `total score is 0 with nothing checked`() {
        val player = QwixxPlayerState(1L, "Alice", 0xFF0000)
        assertEquals(0, player.totalScore())
    }

    @Test
    fun `total score sums all color rows`() {
        val player = QwixxPlayerState(1L, "Alice", 0xFF0000)
        player.rowState(QwixxColor.RED).check(5)        // 1 pt
        player.rowState(QwixxColor.YELLOW).check(3)     // 1 pt
        player.rowState(QwixxColor.YELLOW).check(4)     // → 3 pts total for yellow
        player.rowState(QwixxColor.GREEN).check(12)     // 1 pt
        player.rowState(QwixxColor.BLUE).check(10)      // 1 pt
        // red=1, yellow=3, green=1, blue=1 = 6
        assertEquals(6, player.totalScore())
    }

    @Test
    fun `each penalty deducts 5 points`() {
        val player = QwixxPlayerState(1L, "Alice", 0xFF0000)
        player.rowState(QwixxColor.RED).check(5)
        player.rowState(QwixxColor.RED).check(6)
        player.rowState(QwixxColor.RED).check(7)   // 6 pts
        player.penalties = 2                        // -10
        assertEquals(-4, player.totalScore())
    }

    @Test
    fun `total score can be negative with many penalties`() {
        val player = QwixxPlayerState(1L, "Alice", 0xFF0000)
        player.penalties = 4   // -20, no color checks
        assertEquals(-20, player.totalScore())
    }

    // ─── QwixxGameState.checkEndCondition ────────────────────────────────────

    @Test
    fun `game does not end with 3 penalties`() {
        val player = QwixxPlayerState(1L, "Alice", 0xFF0000).apply { penalties = 3 }
        val state  = QwixxGameState(listOf(player))
        assertFalse(state.checkEndCondition())
    }

    @Test
    fun `game ends when a player reaches 4 penalties`() {
        val player = QwixxPlayerState(1L, "Alice", 0xFF0000).apply { penalties = 4 }
        val state  = QwixxGameState(listOf(player))
        assertTrue(state.checkEndCondition())
    }

    @Test
    fun `game does not end with 1 locked color`() {
        val state = QwixxGameState(listOf(QwixxPlayerState(1L, "Alice", 0xFF0000)))
        state.lockState.lock(QwixxColor.RED)
        assertFalse(state.checkEndCondition())
    }

    @Test
    fun `game ends when 2 colors are locked`() {
        val state = QwixxGameState(listOf(QwixxPlayerState(1L, "Alice", 0xFF0000)))
        state.lockState.lock(QwixxColor.RED)
        state.lockState.lock(QwixxColor.YELLOW)
        assertTrue(state.checkEndCondition())
    }

    @Test
    fun `game ends when 3 colors are locked`() {
        val state = QwixxGameState(listOf(QwixxPlayerState(1L, "Alice", 0xFF0000)))
        state.lockState.lock(QwixxColor.RED)
        state.lockState.lock(QwixxColor.GREEN)
        state.lockState.lock(QwixxColor.BLUE)
        assertTrue(state.checkEndCondition())
    }

    // ─── QwixxGameState.syncLocks ────────────────────────────────────────────

    @Test
    fun `syncLocks propagates player lock to global state`() {
        val alice  = QwixxPlayerState(1L, "Alice", 0xFF0000)
        val bob    = QwixxPlayerState(2L, "Bob",   0x00FF00)
        val state  = QwixxGameState(listOf(alice, bob))

        // Alice locks red row manually
        for (n in 2..11) alice.rowState(QwixxColor.RED).check(n)
        alice.rowState(QwixxColor.RED).check(12)
        assertTrue(alice.rowState(QwixxColor.RED).locked)

        state.syncLocks()

        // Global lock should be set
        assertTrue(state.lockState.isLocked(QwixxColor.RED))
        // Bob's row should also be locked now
        assertTrue(bob.rowState(QwixxColor.RED).locked)
    }

    @Test
    fun `syncLocks does not lock colors that are not locked by any player`() {
        val alice = QwixxPlayerState(1L, "Alice", 0xFF0000)
        val state = QwixxGameState(listOf(alice))
        state.syncLocks()
        assertFalse(state.lockState.isLocked(QwixxColor.RED))
        assertFalse(state.lockState.isLocked(QwixxColor.YELLOW))
    }

    // ─── Edge cases ───────────────────────────────────────────────────────────

    @Test
    fun `checking same number twice has no effect`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(5)
        row.check(5)
        assertEquals(1, row.checked.size)
        assertEquals(1, row.score())
    }

    @Test
    fun `two players have independent row states`() {
        val alice = QwixxPlayerState(1L, "Alice", 0xFF0000)
        val bob   = QwixxPlayerState(2L, "Bob",   0x00FF00)

        alice.rowState(QwixxColor.RED).check(5)
        assertFalse(bob.rowState(QwixxColor.RED).checked.contains(5))
    }

    @Test
    fun `score is consistent with penalty and color checks`() {
        val player = QwixxPlayerState(1L, "Alice", 0xFF0000)
        // Red: 2,3,4,5,6 → 5 checks = 15 pts
        for (n in 2..6) player.rowState(QwixxColor.RED).check(n)
        // Yellow: 2 → 1 pt
        player.rowState(QwixxColor.YELLOW).check(2)
        // 1 penalty = -5
        player.penalties = 1
        // 15 + 1 - 5 = 11
        assertEquals(11, player.totalScore())
    }

    // ─── QwixxRound ───────────────────────────────────────────────────────────
    // A turn is tracked as the dice each player can still use:
    //   white die   – every player's optional check (or pass)
    //   colored die – the active player's second check (or pass / penalty)

    private fun newRound() = QwixxRound(roundNumber = 1, activePlayerIndex = 0)

    @Test
    fun `a new round has nobody finished yet and no active check`() {
        val round = newRound()
        assertTrue(round.playersFinished.isEmpty())
        assertFalse(round.activeCheckedFirst)
        assertFalse(round.activeSecondDone)
    }

    @Test
    fun `a new round has no colors locked this turn`() {
        assertTrue(newRound().colorsLockedThisTurn.isEmpty())
    }

    @Test
    fun `every player starts with a white die, only the active one with a colored die`() {
        val round = newRound()
        assertTrue((0..2).all { round.hasWhiteDie(it) })
        assertTrue(round.hasColoredDie(0))
        assertFalse(round.hasColoredDie(1))
        assertFalse(round.hasColoredDie(2))
        assertFalse(round.isComplete(3))
    }

    @Test
    fun `a non-active player's check uses their white die`() {
        val round = newRound()
        round.onNumberChecked(1)
        assertFalse(round.hasWhiteDie(1))
        assertFalse(round.canCheckNumber(1))
        assertFalse(round.canPass(1))
        assertFalse(round.activeCheckedFirst)
    }

    @Test
    fun `a non-active player can pass once`() {
        val round = newRound()
        assertTrue(round.pass(1))
        assertFalse(round.hasWhiteDie(1))
        assertFalse(round.pass(1))
    }

    @Test
    fun `the active player can use both dice before the others act`() {
        val round = newRound()
        round.onNumberChecked(0)
        assertFalse(round.hasWhiteDie(0))
        assertTrue(round.hasColoredDie(0))
        assertTrue(round.activeCheckedFirst)
        assertTrue(round.canCheckNumber(0))

        round.onNumberChecked(0)
        assertFalse(round.hasColoredDie(0))
        assertFalse(round.canCheckNumber(0))
        // The others still have their white die
        assertTrue(round.hasWhiteDie(1))
        assertFalse(round.isComplete(2))
    }

    @Test
    fun `the turn is complete once every die is used`() {
        val round = newRound()
        round.onNumberChecked(0)
        round.onNumberChecked(0)
        assertTrue(round.pass(1))
        assertFalse(round.isComplete(3))
        round.onNumberChecked(2)
        assertTrue(round.isComplete(3))
    }

    @Test
    fun `the turn is not complete while the active player still has the colored die`() {
        val round = newRound()
        assertTrue(round.pass(0))
        assertTrue(round.pass(1))
        assertFalse(round.isComplete(2))
    }

    @Test
    fun `the active player can pass the colored die after a check`() {
        val round = newRound()
        round.onNumberChecked(0)
        assertTrue(round.canPass(0))
        assertTrue(round.pass(0))
        assertTrue(round.activeSecondDone)
    }

    @Test
    fun `the active player cannot pass the colored die without any check`() {
        val round = newRound()
        assertTrue(round.pass(0))          // white die passed
        assertFalse(round.canPass(0))      // second action is now mandatory
        assertFalse(round.pass(0))
        assertTrue(round.hasColoredDie(0))
        assertTrue(round.canCheckNumber(0))
        assertTrue(round.canTakePenalty(0))
    }

    @Test
    fun `a check after passing the white die uses the colored die`() {
        val round = newRound()
        assertTrue(round.pass(0))
        round.onNumberChecked(0)
        assertTrue(round.activeSecondDone)
        assertFalse(round.activeCheckedFirst)
        assertTrue(round.isComplete(1))
    }

    @Test
    fun `a penalty as first action uses up both dice`() {
        val round = newRound()
        assertTrue(round.canTakePenalty(0))
        assertTrue(round.takePenalty(0))
        assertFalse(round.hasWhiteDie(0))
        assertFalse(round.hasColoredDie(0))
        assertFalse(round.canCheckNumber(0))
        assertFalse(round.isComplete(2))   // the other player still has to act
        assertTrue(round.pass(1))
        assertTrue(round.isComplete(2))
    }

    @Test
    fun `no penalty once the active player has checked a number`() {
        val round = newRound()
        round.onNumberChecked(0)
        assertFalse(round.canTakePenalty(0))
        assertFalse(round.takePenalty(0))
        assertTrue(round.hasColoredDie(0))
    }

    @Test
    fun `no penalty for non-active players or once the turn of the active player is over`() {
        val round = newRound()
        assertFalse(round.canTakePenalty(1))
        assertFalse(round.takePenalty(1))
        assertTrue(round.takePenalty(0))
        assertFalse(round.takePenalty(0))
    }

    // ─── Corrections (long press) ─────────────────────────────────────────────

    private fun newGame(playerCount: Int = 2) = QwixxGameState(
        (1..playerCount).map { QwixxPlayerState(it.toLong(), "P$it", 0) }
    ).also { it.currentRound = QwixxRound(1, 0) }

    @Test
    fun `toggle checks and unchecks a number`() {
        val row = QwixxRowState(QwixxColor.RED)
        assertTrue(row.toggle(5))
        assertTrue(row.checked.contains(5))
        assertTrue(row.toggle(5))
        assertFalse(row.checked.contains(5))
    }

    @Test
    fun `toggle ignores the order rule`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.check(9)
        assertFalse(row.canCheck(4))
        assertTrue(row.toggle(4))
        assertEquals(setOf(4, 9), row.checked)
    }

    @Test
    fun `toggle rejects a number outside the row`() {
        val row = QwixxRowState(QwixxColor.RED)
        assertFalse(row.toggle(13))
        assertTrue(row.checked.isEmpty())
    }

    /** Checks the first five numbers of [row] by correction, so its last number can be checked. */
    private fun fiveChecks(row: QwixxRowState) = row.numbers.take(5).forEach { row.toggle(it) }

    @Test
    fun `toggling the last number sets and clears the lock`() {
        val row = QwixxRowState(QwixxColor.GREEN)
        fiveChecks(row)
        assertTrue(row.toggle(2))
        assertTrue(row.locked)
        assertEquals(28, row.score())   // 6 checks + lock = 7 → 28 pts
        assertTrue(row.toggle(2))
        assertFalse(row.locked)
        assertEquals(15, row.score())   // 5 checks
    }

    @Test
    fun `the last number cannot be toggled on with fewer than 5 other checks`() {
        val row = QwixxRowState(QwixxColor.RED)
        row.numbers.take(4).forEach { row.toggle(it) }
        assertFalse(row.toggle(12))
        assertFalse(row.checked.contains(12))
        assertFalse(row.locked)
        row.toggle(6)                    // fifth check
        assertTrue(row.toggle(12))
        assertTrue(row.locked)
    }

    @Test
    fun `the last number stays checked when a correction leaves fewer than 5 others`() {
        val row = QwixxRowState(QwixxColor.RED)
        fiveChecks(row)
        row.toggle(12)
        assertTrue(row.toggle(3))        // uncheck one of the five
        assertEquals(4, row.checked.count { it != 12 })
        assertTrue(row.checked.contains(12))
        assertTrue(row.locked)
    }

    @Test
    fun `the last number can always be toggled off, but not back on below 5 others`() {
        val row = QwixxRowState(QwixxColor.RED)
        fiveChecks(row)
        row.toggle(12)
        row.toggle(3)
        assertTrue(row.toggle(12))       // off
        assertFalse(row.locked)
        assertFalse(row.toggle(12))      // only 4 others left
        assertFalse(row.locked)
    }

    @Test
    fun `toggle penalty adds on an unchecked box and removes on a checked one`() {
        val player = QwixxPlayerState(1L, "P1", 0)
        player.togglePenalty(0)
        player.togglePenalty(1)
        assertEquals(2, player.penalties)
        player.togglePenalty(0)
        assertEquals(1, player.penalties)
        player.togglePenalty(3)
        assertEquals(2, player.penalties)
    }

    @Test
    fun `toggle penalty never exceeds the maximum or goes below zero`() {
        val player = QwixxPlayerState(1L, "P1", 0)
        repeat(6) { player.togglePenalty(3) }
        assertEquals(QwixxPlayerState.MAX_PENALTIES, player.penalties)
        repeat(6) { player.togglePenalty(0) }
        assertEquals(0, player.penalties)
    }

    @Test
    fun `toggleNumber leaves the turn untouched`() {
        val game = newGame()
        val before = game.currentRound!!.copy()
        game.toggleNumber(1, QwixxColor.RED, 7)
        assertTrue(game.players[1].rowState(QwixxColor.RED).checked.contains(7))
        assertEquals(before, game.currentRound)
        assertEquals(0, game.activePlayerIndex)
    }

    @Test
    fun `toggling the last number locks the color globally, toggling it back unlocks`() {
        val game = newGame()
        fiveChecks(game.players[0].rowState(QwixxColor.RED))
        game.toggleNumber(0, QwixxColor.RED, 12)
        assertTrue(game.lockState.isLocked(QwixxColor.RED))
        assertTrue(game.currentRound!!.colorsLockedThisTurn.contains(QwixxColor.RED))
        game.toggleNumber(0, QwixxColor.RED, 12)
        assertFalse(game.lockState.isLocked(QwixxColor.RED))
        assertFalse(game.currentRound!!.colorsLockedThisTurn.contains(QwixxColor.RED))
    }

    @Test
    fun `a rejected last-number correction does not lock the color`() {
        val game = newGame()
        game.toggleNumber(0, QwixxColor.RED, 12)
        assertFalse(game.players[0].rowState(QwixxColor.RED).locked)
        assertFalse(game.lockState.isLocked(QwixxColor.RED))
    }

    @Test
    fun `a color stays locked while another player still has the row locked`() {
        val game = newGame()
        fiveChecks(game.players[0].rowState(QwixxColor.BLUE))
        fiveChecks(game.players[1].rowState(QwixxColor.BLUE))
        game.toggleNumber(0, QwixxColor.BLUE, 2)
        game.toggleNumber(1, QwixxColor.BLUE, 2)
        game.toggleNumber(0, QwixxColor.BLUE, 2)
        assertTrue(game.lockState.isLocked(QwixxColor.BLUE))
        game.toggleNumber(1, QwixxColor.BLUE, 2)
        assertFalse(game.lockState.isLocked(QwixxColor.BLUE))
    }
}
