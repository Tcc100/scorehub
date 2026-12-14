package com.github.trivialloop.scorehub.games.qwixx

/**
 * Qwixx color rows.
 * RED and YELLOW go ascending (2..12).
 * GREEN and BLUE go descending (12..2).
 */
enum class QwixxColor {
    RED, YELLOW, GREEN, BLUE
}

/**
 * State of a single color row for one player.
 *
 * Numbers are stored as a set of checked values.
 * The "lock" checkbox is checked automatically when the last number is checked
 * (requires at least 5 other checks in that row first).
 *
 * Ascending rows (RED, YELLOW): numbers 2..12, locked when 12 is checked.
 * Descending rows (GREEN, BLUE): numbers 12..2, locked when 2 is checked.
 */
data class QwixxRowState(
    val color: QwixxColor,
    /** Numbers checked by this player in this row (not counting the lock). */
    val checked: MutableSet<Int> = mutableSetOf(),
    /** True once the lock checkbox is checked (last number + >= 5 others checked). */
    var locked: Boolean = false
) {
    companion object {
        /** Checks needed in a row before its last number (and with it the lock) can be checked. */
        const val MIN_CHECKS_BEFORE_LAST = 5
    }

    /** Ordered sequence of numbers for this row. */
    val numbers: List<Int>
        get() = if (color == QwixxColor.RED || color == QwixxColor.YELLOW)
            (2..12).toList()
        else
            (12 downTo 2).toList()

    /** The "last" number whose check also triggers the lock. */
    val lastNumber: Int get() = if (color == QwixxColor.RED || color == QwixxColor.YELLOW) 12 else 2

    /**
     * Returns true if [number] can still be checked by this player.
     * Rules:
     *  - Row must not be locked.
     *  - Number must not already be checked.
     *  - All numbers that come before it in the sequence must already be either
     *    checked or "skipped" (i.e. the number must not be before the last-checked number).
     *  - The last number (12 for ascending, 2 for descending) requires >= 5 others checked first.
     */
    fun canCheck(number: Int): Boolean {
        if (locked) return false
        if (checked.contains(number)) return false
        // Find the position of this number in the sequence
        val seq = numbers
        val idx = seq.indexOf(number)
        if (idx < 0) return false
        // All numbers before this one in the sequence that are after the last checked must be uncheckable
        // i.e., the number must be >= the last checked number (in sequence order)
        val lastCheckedIdx = checked.mapNotNull { seq.indexOf(it).takeIf { i -> i >= 0 } }.maxOrNull() ?: -1
        if (idx < lastCheckedIdx) return false
        // Last number requires at least 5 others checked
        if (number == lastNumber && checked.size < MIN_CHECKS_BEFORE_LAST) return false
        return true
    }

    /**
     * Correction: flips [number] between checked and unchecked, ignoring the order rule.
     * The lock follows the last number (checked → locked, unchecked → unlocked).
     *
     * The last number still needs [MIN_CHECKS_BEFORE_LAST] other checks to be checked. Once it is
     * checked it stays so, even if a later correction brings the others below that count.
     *
     * Returns false if nothing changed: [number] is not part of this row, or it is the last
     * number and too few others are checked.
     */
    fun toggle(number: Int): Boolean {
        if (number !in numbers) return false
        val isChecked = checked.contains(number)
        if (number == lastNumber && !isChecked && checked.size < MIN_CHECKS_BEFORE_LAST) return false
        if (isChecked) checked.remove(number) else checked.add(number)
        if (number == lastNumber) locked = !isChecked
        return true
    }

    /**
     * Checks [number]. If it is the last number, also sets [locked] = true.
     * Returns true if the check was performed.
     */
    fun check(number: Int): Boolean {
        if (!canCheck(number)) return false
        checked.add(number)
        if (number == lastNumber) locked = true
        return true
    }

    /**
     * Score for this row: triangular sum of number of checked values.
     * checked.size N → N*(N+1)/2  (1 check = 1pt, 2 = 3pt, 3 = 6pt … 12 = 78pt)
     * The lock checkbox itself counts as an extra check when computing the score
     * (locking means you have >= 6 checks: 5 + the last number, so the lock
     * adds one more to the count only if already included in [checked]).
     */
    /**
     * When locked, the 🔒 cell counts as one extra box on top of [checked].
     * Example: 6 numbers checked + lock = 7 boxes → 7*8/2 = 28 pts.
     */
    fun score(): Int {
        val n = checked.size + if (locked) 1 else 0
        return n * (n + 1) / 2
    }
}

/**
 * Full state for one player.
 */
data class QwixxPlayerState(
    val playerId: Long,
    val playerName: String,
    val playerColor: Int,
    val rows: Map<QwixxColor, QwixxRowState> = QwixxColor.entries.associateWith { QwixxRowState(it) },
    /** Number of penalty boxes checked (0..4). Each costs 5 points. */
    var penalties: Int = 0
) {
    companion object {
        const val MAX_PENALTIES = 4
    }

    fun rowState(color: QwixxColor) = rows[color]!!

    /**
     * Correction: flips penalty box [penaltyIdx] (0-based). A checked box removes one penalty,
     * an unchecked one adds one (up to [MAX_PENALTIES]).
     */
    fun togglePenalty(penaltyIdx: Int) {
        if (penaltyIdx < penalties) penalties--
        else if (penalties < MAX_PENALTIES) penalties++
    }

    /** Total score: sum of color rows minus penalties. */
    fun totalScore(): Int {
        val colorScore = QwixxColor.entries.sumOf { rows[it]!!.score() }
        return colorScore - penalties * 5
    }
}

/**
 * Represents one full turn of Qwixx, tracked as the dice each player can still use.
 *
 *  - Every player (the active one included) has a **white die**: one optional check with the
 *    sum of the white dice, in any color row. It is used up by checking a number or by passing.
 *  - The active player also has a **colored die**: a second check. It is used up by checking a
 *    second number, by passing (only if they checked a number with the white die), or by a
 *    penalty.
 *  - The active player must check at least one number: without any check, the colored die can
 *    only be used by checking a number or by taking a penalty. A penalty can be taken as long as
 *    the active player has not checked anything this turn, and uses up both of their dice.
 *
 * Players act in any order; the active player may use both dice before the others have acted.
 * The turn is complete once no die is left ([isComplete]).
 *
 * [activePlayerIndex] is the index into the game's player list.
 */
data class QwixxRound(
    val roundNumber: Int,
    val activePlayerIndex: Int,
    /** Whether the active player checked a number with their white die. */
    var activeCheckedFirst: Boolean = false,
    /** Whether the active player's colored die is used up (second check, pass or penalty). */
    var activeSecondDone: Boolean = false,
    /** Players whose white die is used up (indices into player list, active player included). */
    val playersFinished: MutableSet<Int> = mutableSetOf(),
    /**
     * Colors that were globally locked during THIS turn (i.e. a player just checked the last
     * number in that color row this round). Used by [QwixxGameActivity] to allow other players
     * who haven't acted yet to still check the last number themselves, earning their own lock,
     * even though the global lock is already set.
     */
    val colorsLockedThisTurn: MutableSet<QwixxColor> = mutableSetOf()
) {
    /** True while [playerIdx] can still use the white dice. */
    fun hasWhiteDie(playerIdx: Int): Boolean = !playersFinished.contains(playerIdx)

    /** True while [playerIdx] is the active player and can still make their second check. */
    fun hasColoredDie(playerIdx: Int): Boolean = playerIdx == activePlayerIndex && !activeSecondDone

    /** True if [playerIdx] may check a number now. */
    fun canCheckNumber(playerIdx: Int): Boolean = hasWhiteDie(playerIdx) || hasColoredDie(playerIdx)

    /**
     * True if [playerIdx] may pass now: the white die can always be passed, the colored die only
     * once the active player has checked a number.
     */
    fun canPass(playerIdx: Int): Boolean =
        hasWhiteDie(playerIdx) || (hasColoredDie(playerIdx) && activeCheckedFirst)

    /** True if [playerIdx] is the active player and may take a penalty now. */
    fun canTakePenalty(playerIdx: Int): Boolean = hasColoredDie(playerIdx) && !activeCheckedFirst

    /** Uses up a die of [playerIdx] for a checked number: the white one first, then the colored one. */
    fun onNumberChecked(playerIdx: Int) {
        if (hasWhiteDie(playerIdx)) {
            playersFinished.add(playerIdx)
            if (playerIdx == activePlayerIndex) activeCheckedFirst = true
        } else if (hasColoredDie(playerIdx)) {
            activeSecondDone = true
        }
    }

    /** Passes the next die of [playerIdx]. Returns false if they cannot pass now. */
    fun pass(playerIdx: Int): Boolean {
        if (!canPass(playerIdx)) return false
        if (hasWhiteDie(playerIdx)) playersFinished.add(playerIdx) else activeSecondDone = true
        return true
    }

    /** The active player takes a penalty, using up both dice. Returns false if not allowed. */
    fun takePenalty(playerIdx: Int): Boolean {
        if (!canTakePenalty(playerIdx)) return false
        playersFinished.add(playerIdx)
        activeSecondDone = true
        return true
    }

    /** True once no player has a die left: the turn is over. */
    fun isComplete(playerCount: Int): Boolean =
        activeSecondDone && (0 until playerCount).all { playersFinished.contains(it) }
}

/**
 * Global lock state: which colors are locked, and who locked them.
 * A color becomes locked when any player checks the last number in that row.
 * Once locked, no player can check any number in that color.
 */
data class QwixxLockState(
    val lockedColors: MutableSet<QwixxColor> = mutableSetOf()
) {
    fun isLocked(color: QwixxColor) = lockedColors.contains(color)
    fun lock(color: QwixxColor) { lockedColors.add(color) }
    fun unlock(color: QwixxColor) { lockedColors.remove(color) }
    fun lockCount() = lockedColors.size
}

/**
 * Overall game state.
 */
data class QwixxGameState(
    val players: List<QwixxPlayerState>,
    val lockState: QwixxLockState = QwixxLockState(),
    var currentRound: QwixxRound? = null,
    var activePlayerIndex: Int = 0,
    var isOver: Boolean = false
) {
    /**
     * Correction: flips [number] in [color] for player [playerIdx] without touching the turn
     * (dice, active player). The global lock of [color] is re-derived from the players' rows:
     * locked if anybody has locked the row, open again otherwise.
     */
    fun toggleNumber(playerIdx: Int, color: QwixxColor, number: Int) {
        if (!players[playerIdx].rowState(color).toggle(number)) return
        if (players.any { it.rowState(color).locked }) {
            if (!lockState.isLocked(color)) {
                lockState.lock(color)
                // Locked during this turn: players who have not acted yet may still follow
                currentRound?.colorsLockedThisTurn?.add(color)
            }
        } else {
            lockState.unlock(color)
            currentRound?.colorsLockedThisTurn?.remove(color)
        }
    }

    /**
     * Returns true if the game-ending condition is met:
     * - 4 penalty boxes are checked by any single player, OR
     * - 2 or more colors are globally locked.
     */
    fun checkEndCondition(): Boolean {
        if (players.any { it.penalties >= 4 }) return true
        if (lockState.lockCount() >= 2) return true
        return false
    }

    /**
     * After any player checks the last number of a color row,
     * that color must be globally locked.
     */
    fun syncLocks() {
        for (player in players) {
            for (color in QwixxColor.entries) {
                if (player.rowState(color).locked) {
                    lockState.lock(color)
                }
            }
        }
        // Also propagate global lock back to all players' rows
        for (color in lockState.lockedColors) {
            for (player in players) {
                player.rowState(color).locked = true
            }
        }
    }
}
