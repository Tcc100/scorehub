package com.github.trivialloop.scorehub.games.qwixx

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.lifecycleScope
import com.github.trivialloop.scorehub.R
import com.github.trivialloop.scorehub.data.AppDatabase
import com.github.trivialloop.scorehub.data.GameResult
import com.github.trivialloop.scorehub.databinding.ActivityQwixxGameBinding
import com.github.trivialloop.scorehub.ui.GameResultsDialog
import com.github.trivialloop.scorehub.ui.HelpDialogs
import com.github.trivialloop.scorehub.utils.LocaleHelper
import com.github.trivialloop.scorehub.utils.ScoreSheetManager
import com.github.trivialloop.scorehub.utils.ScoreSheetPrefs
import kotlinx.coroutines.launch

class QwixxGameActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQwixxGameBinding
    private lateinit var database: AppDatabase
    private lateinit var playerIds: LongArray
    private lateinit var playerNames: Array<String>
    private lateinit var playerColors: IntArray

    private lateinit var gameState: QwixxGameState

    // Cell dimensions in px — computed from screen size
    private var cellW: Int = 0   // width of one cell  (varies with player count)
    private var cellH: Int = 0   // height of one cell (fills screen vertically)

    // True when the table is laid out for landscape: one sheet per player, every color on a
    // single unwrapped line (set by computeCellSize, together with the cell dimensions)
    private var landscape = false

    // True while the system bars and the toolbar are hidden to give the grid the whole screen
    private var fullscreen = false

    // Portrait with narrow player columns: the name cell is two lines high, name above dice
    // (set by computeCellSize)
    private var twoLineNames = false

    companion object {
        const val GAME_TYPE = "qwixx"

        private val ROW_COLOR_RED     = 0xFFE53935.toInt()
        private val ROW_COLOR_YELLOW  = 0xFFFDD835.toInt()
        private val ROW_COLOR_GREEN   = 0xFF43A047.toInt()
        private val ROW_COLOR_BLUE    = 0xFF1E88E5.toInt()
        private val ROW_COLOR_PENALTY = 0xFF757575.toInt()

        private val ASCENDING_GRID = listOf(
            listOf(2,  3,  4),
            listOf(5,  6,  7),
            listOf(8,  9,  10),
            listOf(11, 12, null)
        )
        private val DESCENDING_GRID = listOf(
            listOf(12, 11, 10),
            listOf(9,  8,  7),
            listOf(6,  5,  4),
            listOf(3,  2,  null)
        )
        private val PENALTY_ROW = listOf(0, 1, 2, 3)

        // Horizontal margin around a die icon in the name cell (dp)
        private const val DIE_MARGIN_DP = 2
        // Die slots next to each name: white + colored
        private const val DICE_PER_NAME = 2
        // Space before the name in its cell (dp)
        private const val NAME_PADDING_DP = 4
        // Padlock icon: share of the smaller cell side, and opacity (0–255) while out of reach
        private const val LOCK_ICON_PERCENT = 55
        private const val LOCK_DIMMED_ALPHA = 90
        // Player names are auto-sized between these text sizes (sp) to fit their space
        private const val NAME_TEXT_MIN_SP = 7
        private const val NAME_TEXT_MAX_SP = 14
        // Landscape: the name + dice block takes 1/3 of the header line, the rest stays empty
        private const val LANDSCAPE_NAME_BLOCK_DIVISOR = 3
        // Portrait: below this name cell width (dp) the name and the dice are stacked on two lines
        private const val TWO_LINE_NAME_BELOW_DP = 96

        // Thick border between players (dp)
        private const val PLAYER_BORDER_DP  = 3
        // Thin divider between color sections within a player (dp)
        private const val SECTION_BORDER_DP = 2

        // Grid rows count (used for height calculation):
        // 1 name + 4 color rows × 4 lines + 1 penalty + 1 total = 19
        private const val GRID_ROWS = 19
        // Each player column is 3 cells wide
        private const val CELLS_PER_PLAYER = 3
        // 4 dividers between color blocks + 1 before penalty + 1 before total... = 5
        private const val SECTION_DIVIDERS = 5

        // ── Landscape: one sheet per player, each color on one line ──
        // A color line is 11 numbers + lock + 1 penalty box
        private const val LANDSCAPE_LINE_CELLS = 13
        // A sheet is 1 header line (name + total) + 4 color lines
        private const val LANDSCAPE_SHEET_LINES = 5
        // Width of the total cell in the header line, in cells
        private const val LANDSCAPE_TOTAL_CELLS = 2
        // Color strip at the start of each color line (dp)
        private const val LANDSCAPE_SWATCH_DP = 8
        // Up to this many players the sheets are stacked in one column, above in two
        private const val LANDSCAPE_SINGLE_COLUMN_MAX_PLAYERS = 2
    }

    override fun attachBaseContext(newBase: Context) {
        val language = LocaleHelper.getPersistedLocale(newBase)
        super.attachBaseContext(LocaleHelper.setLocale(newBase, language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQwixxGameBinding.inflate(layoutInflater)
        setContentView(binding.root)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->

            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())

            binding.appBarLayout.setPadding(
                0,
                systemBars.top,
                0,
                0
            )

            binding.root.setPadding(
                systemBars.left,
                0,
                systemBars.right,
                systemBars.bottom
            )
            insets
        }

        database     = AppDatabase.getDatabase(this)
        playerIds    = intent.getLongArrayExtra("PLAYER_IDS")     ?: longArrayOf()
        playerNames  = intent.getStringArrayExtra("PLAYER_NAMES") ?: arrayOf()
        playerColors = intent.getIntArrayExtra("PLAYER_COLORS")   ?: intArrayOf()

        val players = playerIds.indices.map { i ->
            QwixxPlayerState(playerIds[i], playerNames[i], playerColors[i])
        }
        gameState = QwixxGameState(players)
        gameState.currentRound = QwixxRound(1, 0)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.qwixx_game)

        // Rebuild whenever the available space changes (first layout, rotation)
        binding.scoreTableContainer.addOnLayoutChangeListener { v, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) {
                v.post { computeCellSize(); buildTable() }
            }
        }

        onBackPressedDispatcher.addCallback(this) {
            // The toolbar is hidden in full screen, so back is the way out of it
            if (fullscreen) setFullscreen(false) else showQuitGameDialog()
        }
    }

    // ─── Cell size ────────────────────────────────────────────────────────────

    private fun computeCellSize() {
        val w = binding.scoreTableContainer.width
        val h = binding.scoreTableContainer.height

        landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (landscape) {
            // Sheets separated (and surrounded) by thick player borders
            val sheetW = (w - dpToPx(PLAYER_BORDER_DP) * (landscapeSheetColumns() + 1)) / landscapeSheetColumns()
            val sheetH = (h - dpToPx(PLAYER_BORDER_DP) * (landscapeSheetRows() + 1)) / landscapeSheetRows()
            cellW = (sheetW - dpToPx(LANDSCAPE_SWATCH_DP) - dpToPx(SECTION_BORDER_DP)) / LANDSCAPE_LINE_CELLS
            cellH = sheetH / LANDSCAPE_SHEET_LINES
            twoLineNames = false
            return
        }

        val nPlayers   = gameState.players.size
        // Total cell-columns = 1 label + nPlayers * CELLS_PER_PLAYER
        val totalCols  = 1 + nPlayers * CELLS_PER_PLAYER
        // Account for thick player borders (between players, and between label and first player)
        val playerBorderTotal = dpToPx(PLAYER_BORDER_DP) * (nPlayers + 1)
        val availW     = w - playerBorderTotal

        // Height: GRID_ROWS rows + 5 section dividers
        val sectionDividerTotal = dpToPx(SECTION_BORDER_DP) * SECTION_DIVIDERS
        val availH     = h - sectionDividerTotal

        cellW = availW / totalCols
        // Narrow player columns: stack name and dice, at the cost of half a grid row more
        twoLineNames = CELLS_PER_PLAYER * cellW < dpToPx(TWO_LINE_NAME_BELOW_DP)
        cellH = availH * 2 / portraitGridHalfRows()
    }

    /** Grid height in portrait, in half rows: the stacked name row is 1.5 rows high. */
    private fun portraitGridHalfRows(): Int = 2 * GRID_ROWS + if (twoLineNames) 1 else 0

    /** Height of the name row: 1.5 rows when name and dice are stacked. */
    private fun nameRowHeightPx(): Int = if (twoLineNames) cellH * 3 / 2 else cellH

    /** Stacked name row: height of the name line; the dice line gets the rest. */
    private fun stackedNameLineHeightPx(): Int = nameRowHeightPx() * 7 / 15

    // ─── Table ────────────────────────────────────────────────────────────────

    private fun tableHeightPx(): Int =
        (GRID_ROWS - 1) * cellH + nameRowHeightPx() + dpToPx(SECTION_BORDER_DP) * SECTION_DIVIDERS

    private fun buildTable() {
        if (cellW == 0 || cellH == 0) return
        val container = binding.scoreTableContainer
        container.removeAllViews()

        if (landscape) {
            container.addView(buildLandscapeTable())
            return
        }

        val mainRow = LinearLayout(this).apply {
            orientation  = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                tableHeightPx()
            )
        }

        // Thick left border before label column
        mainRow.addView(playerBorderView())
        mainRow.addView(buildLabelColumn())

        for (idx in gameState.players.indices) {
            // Thick border before each player column
            mainRow.addView(playerBorderView())
            mainRow.addView(buildPlayerColumn(idx))
        }

        // Thick right border after last player
        mainRow.addView(playerBorderView())

        container.addView(mainRow)
    }

    private fun playerBorderView() = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            dpToPx(PLAYER_BORDER_DP),
            LinearLayout.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(ContextCompat.getColor(this@QwixxGameActivity, R.color.header_cell_background))
    }

    // ─── Label column ─────────────────────────────────────────────────────────

    private fun buildLabelColumn(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation  = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(cellW, LinearLayout.LayoutParams.MATCH_PARENT)
        }

        col.addView(blankCell())   // name row

        listOf(
            ROW_COLOR_RED     to 4,
            ROW_COLOR_YELLOW  to 4,
            ROW_COLOR_GREEN   to 4,
            ROW_COLOR_BLUE    to 4,
            ROW_COLOR_PENALTY to 1
        ).forEachIndexed { i, (color, rows) ->
            if (i > 0) col.addView(sectionDivider())
            col.addView(colorSwatchCell(color, rows * cellH))
        }

        col.addView(sectionDivider())
        col.addView(totalLabelCell())
        return col
    }

    private fun blankCell() = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, nameRowHeightPx())
        setBackgroundColor(
            ContextCompat.getColor(this@QwixxGameActivity, R.color.header_cell_background))
    }

    private fun colorSwatchCell(color: Int, height: Int) = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height)
        setBackgroundColor(color)
    }

    private fun totalLabelCell() = TextView(this).apply {
        text = getString(R.string.total)
        gravity = Gravity.CENTER
        textSize = labelTextSize()
        setTypeface(null, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, cellH)
        setBackgroundColor(
            ContextCompat.getColor(this@QwixxGameActivity, R.color.cell_calculated_bg))
        setTextColor(
            ContextCompat.getColor(this@QwixxGameActivity, R.color.score_calculated_cell_text))
    }

    private fun sectionDivider() = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(SECTION_BORDER_DP))
        setBackgroundColor(ContextCompat.getColor(this@QwixxGameActivity, R.color.cell_border))
    }

    // ─── Player column ────────────────────────────────────────────────────────

    private fun buildPlayerColumn(playerIdx: Int): LinearLayout {
        val player   = gameState.players[playerIdx]
        val isActive = playerIdx == gameState.activePlayerIndex

        val col = LinearLayout(this).apply {
            orientation  = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                CELLS_PER_PLAYER * cellW, LinearLayout.LayoutParams.MATCH_PARENT)
        }

        col.addView(nameCell(player, isActive, playerIdx))

        listOf(
            Triple(QwixxColor.RED,    ASCENDING_GRID,  ROW_COLOR_RED),
            Triple(QwixxColor.YELLOW, ASCENDING_GRID,  ROW_COLOR_YELLOW),
            Triple(QwixxColor.GREEN,  DESCENDING_GRID, ROW_COLOR_GREEN),
            Triple(QwixxColor.BLUE,   DESCENDING_GRID, ROW_COLOR_BLUE)
        ).forEachIndexed { i, (color, grid, accent) ->
            if (i > 0) col.addView(sectionDivider())
            col.addView(buildColorRowGrid(playerIdx, color, grid, accent))
        }

        col.addView(sectionDivider())
        col.addView(buildPenaltyRow(playerIdx))
        col.addView(sectionDivider())
        col.addView(totalCell(player))
        return col
    }

    /**
     * Name cell: the name and the two dice (white, colored).
     *
     *   portrait, wide columns   : |-name-----------dice-|
     *   portrait, narrow columns : name centered on a first line, dice centered on a second one
     *   landscape                : |-name-----------dice-|------ rest of the header line ------|
     *
     * In landscape the block is only the first part of the wide header line, so the dice do not
     * end up far away from the name. The dice are separate image slots that keep their place
     * whether shown or not, so nothing moves as dice come and go.
     *  - white die   : the player can still check with the white dice (or pass)
     *  - colored die : the active player's second check is still open
     * The active player's name is bold, the others are dimmed. Tapping the cell passes the next die.
     */
    private fun nameCell(player: QwixxPlayerState, isActive: Boolean, playerIdx: Int): LinearLayout {
        val round = gameState.currentRound.takeUnless { gameState.isOver }
        val stacked = twoLineNames

        val name = TextView(this).apply {
            text = player.playerName
            setTypeface(null, if (isActive) Typeface.BOLD else Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
            // As large as the space for the name allows: short names are not tied to the small
            // cell-based label size, long names shrink before they get cut
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this, NAME_TEXT_MIN_SP, NAME_TEXT_MAX_SP, 1, TypedValue.COMPLEX_UNIT_SP)
            if (stacked) {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, stackedNameLineHeightPx())
            } else {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(dpToPx(NAME_PADDING_DP), 0, 0, 0)
                // Fills the block up to the two dice at its end
                layoutParams = LinearLayout.LayoutParams(
                    (nameBlockWidthPx() - DICE_PER_NAME * dieSlotWidthPx()).coerceAtLeast(0),
                    LinearLayout.LayoutParams.MATCH_PARENT)
            }
        }
        val whiteDie   = dieSlot(R.drawable.ic_qwixx_die_white, round?.hasWhiteDie(playerIdx) == true)
        val coloredDie = dieSlot(R.drawable.ic_qwixx_die_color, round?.hasColoredDie(playerIdx) == true)

        return LinearLayout(this).apply {
            isBaselineAligned = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, nameRowHeightPx())
            alpha = if (isActive) 1f else 0.75f
            setBackgroundColor(player.playerColor)
            setOnClickListener { onPlayerNameTapped(playerIdx) }

            if (stacked) {
                orientation = LinearLayout.VERTICAL
                addView(name)
                addView(LinearLayout(this@QwixxGameActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    isBaselineAligned = false
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        nameRowHeightPx() - stackedNameLineHeightPx())
                    addView(whiteDie)
                    addView(coloredDie)
                })
            } else {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                addView(name)
                addView(whiteDie)
                addView(coloredDie)
            }
        }
    }

    private fun dieSlot(iconRes: Int, shown: Boolean) = ImageView(this).apply {
        val size = dieSizePx()
        layoutParams = LinearLayout.LayoutParams(size, size).also {
            it.marginStart = dpToPx(DIE_MARGIN_DP)
            it.marginEnd = dpToPx(DIE_MARGIN_DP)
        }
        setImageResource(iconRes)
        visibility = if (shown) android.view.View.VISIBLE else android.view.View.INVISIBLE
    }

    /** Width taken by one die slot (icon + margins). */
    private fun dieSlotWidthPx(): Int = dieSizePx() + 2 * dpToPx(DIE_MARGIN_DP)

    /**
     * Width of the name + dice block: the whole player column in portrait, the first part of the
     * header line (sheet minus total) in landscape.
     */
    private fun nameBlockWidthPx(): Int =
        if (landscape) (landscapeSheetWidthPx() - LANDSCAPE_TOTAL_CELLS * cellW) / LANDSCAPE_NAME_BLOCK_DIVISOR
        else CELLS_PER_PLAYER * cellW

    /**
     * Die icon size: limited by the line height, and in portrait by the name cell width — less
     * so when the dice have a line of their own.
     */
    private fun dieSizePx(): Int {
        val byHeight = cellH * 6 / 10
        return when {
            landscape    -> byHeight
            twoLineNames -> minOf(byHeight, CELLS_PER_PLAYER * cellW / 3)
            else         -> minOf(byHeight, CELLS_PER_PLAYER * cellW / 5)
        }
    }

    // ─── Color row grid ───────────────────────────────────────────────────────

    private fun buildColorRowGrid(
        playerIdx: Int,
        color: QwixxColor,
        grid: List<List<Int?>>,
        accentColor: Int
    ): LinearLayout {
        val player         = gameState.players[playerIdx]
        val rowState       = player.rowState(color)
        val globallyLocked = isColorLockedForPlayer(playerIdx, color)

        val gridLayout = LinearLayout(this).apply {
            orientation  = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 4 * cellH)
        }

        for (gridRow in grid) {
            val rowLayout = LinearLayout(this).apply {
                orientation  = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, cellH)
            }
            for (number in gridRow) {
                if (number == null) rowLayout.addView(lockCell(rowState, globallyLocked, accentColor))
                else rowLayout.addView(numberCell(
                    playerIdx, color, number, rowState, globallyLocked, accentColor))
            }
            gridLayout.addView(rowLayout)
        }
        return gridLayout
    }

    /**
     * A color is locked for a player when:
     * - their own row is locked (they checked the last number), OR
     * - the global lock was set in a PREVIOUS turn, OR
     * - the global lock was set THIS turn but it's no longer this player's turn to act.
     *
     * During the ALL phase: if a player just locked a color this turn,
     * other players who haven't acted yet can still check the last number.
     */
    private fun isColorLockedForPlayer(playerIdx: Int, color: QwixxColor): Boolean {
        val player = gameState.players[playerIdx]
        if (player.rowState(color).locked) return true
        if (!gameState.lockState.isLocked(color)) return false
        val round = gameState.currentRound ?: return true
        // If locked this turn, allow the player to still act if it's their turn
        if (round.colorsLockedThisTurn.contains(color)) {
            return !canPlayerInteract(playerIdx, color)
        }
        return true  // locked in a previous turn
    }

    private fun numberCell(
        playerIdx: Int,
        color: QwixxColor,
        number: Int,
        rowState: QwixxRowState,
        globallyLocked: Boolean,
        accentColor: Int
    ): TextView {
        val isChecked = rowState.checked.contains(number)
        val canCheck  = !globallyLocked && rowState.canCheck(number) &&
                canPlayerInteract(playerIdx, color)
        val isSkipped = !isChecked && !globallyLocked && !rowState.locked && run {
            val seq     = rowState.numbers
            val lastIdx = rowState.checked
                .mapNotNull { seq.indexOf(it).takeIf { i -> i >= 0 } }
                .maxOrNull() ?: -1
            val myIdx = seq.indexOf(number)
            myIdx in 0 until lastIdx
        }

        val bgColor = when {
            isChecked -> accentColor
            isSkipped -> blendColor(accentColor, 0.12f)
            canCheck  -> ContextCompat.getColor(this, R.color.cell_editable_bg)
            else      -> ContextCompat.getColor(this, R.color.score_cell_background)
        }

        return TextView(this).apply {
            text = number.toString()
            gravity = Gravity.CENTER
            textSize = cellTextSize()
            setTypeface(null, if (isChecked) Typeface.BOLD else Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(cellW, cellH)
            background = bottomBorderOnly(bgColor)
            setTextColor(when {
                isChecked -> Color.WHITE
                isSkipped -> blendColor(
                    ContextCompat.getColor(this@QwixxGameActivity, R.color.score_cell_text), 0.3f)
                else      -> ContextCompat.getColor(this@QwixxGameActivity, R.color.score_cell_text)
            })
            alpha = if (isSkipped) 0.4f else 1f
            if (canCheck) setOnClickListener { onNumberChecked(playerIdx, color, number) }
            setCorrectionLongClick { gameState.toggleNumber(playerIdx, color, number) }
        }
    }

    /**
     * Lock box at the end of a color row (padlock icon, tinted):
     *  - row locked by this player              : white on the row color, like a checked number
     *  - checking the last number would lock it : green — the lock is within reach
     *  - otherwise                              : text color, dimmed
     * Display only: the lock follows the row's last number and has no tap or long press of its own.
     */
    private fun lockCell(rowState: QwixxRowState, globallyLocked: Boolean, accentColor: Int) =
        ImageView(this).apply {
            val lockable = !globallyLocked && rowState.canCheck(rowState.lastNumber)
            layoutParams = LinearLayout.LayoutParams(cellW, cellH)
            background = bottomBorderOnly(
                if (rowState.locked) accentColor
                else ContextCompat.getColor(this@QwixxGameActivity, R.color.score_cell_background))

            val iconSize = minOf(cellW, cellH) * LOCK_ICON_PERCENT / 100
            setPadding((cellW - iconSize) / 2, (cellH - iconSize) / 2,
                (cellW - iconSize) / 2, (cellH - iconSize) / 2)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(R.drawable.ic_lock)
            setColorFilter(when {
                rowState.locked -> Color.WHITE
                lockable        -> ContextCompat.getColor(this@QwixxGameActivity, R.color.score_text_best)
                else            -> ContextCompat.getColor(this@QwixxGameActivity, R.color.score_cell_text)
            })
            imageAlpha = if (rowState.locked || lockable) 255 else LOCK_DIMMED_ALPHA
        }

    // ─── Penalty row ──────────────────────────────────────────────────────────

    private fun buildPenaltyRow(playerIdx: Int): LinearLayout {
        val player       = gameState.players[playerIdx]
        val penaltyCount = player.penalties
        val canAdd       = canPlayerAddPenalty(playerIdx)

        // 4 cells evenly filling 3*cellW
        val penaltyW = (CELLS_PER_PLAYER * cellW) / 4

        val rowLayout = LinearLayout(this).apply {
            orientation  = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, cellH)
        }

        for (penaltyIdx in PENALTY_ROW) {
            rowLayout.addView(penaltyCell(playerIdx, penaltyIdx, penaltyCount, canAdd, penaltyW))
        }
        return rowLayout
    }

    private fun penaltyCell(
        playerIdx: Int,
        penaltyIdx: Int,
        penaltyCount: Int,
        canAdd: Boolean,
        width: Int
    ): TextView {
        val isChecked = penaltyIdx < penaltyCount
        val canCheck  = canAdd && penaltyIdx == penaltyCount
        val bgColor   = when {
            isChecked -> ROW_COLOR_PENALTY
            canCheck  -> ContextCompat.getColor(this, R.color.cell_editable_bg)
            else      -> ContextCompat.getColor(this, R.color.score_cell_background)
        }
        return TextView(this).apply {
            text = "✗"
            gravity = Gravity.CENTER
            textSize = cellTextSize()
            setTypeface(null, if (isChecked) Typeface.BOLD else Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(width, cellH)
            background = bottomBorderOnly(bgColor)
            setTextColor(
                if (isChecked) Color.WHITE
                else ContextCompat.getColor(this@QwixxGameActivity, R.color.score_cell_text))
            if (canCheck) setOnClickListener { onPenaltyChecked(playerIdx) }
            setCorrectionLongClick { gameState.players[playerIdx].togglePenalty(penaltyIdx) }
        }
    }

    // ─── Landscape: one sheet per player, every color on one line ─────────────

    /** Sheets side by side: one column up to 2 players, two columns above. */
    private fun landscapeSheetColumns(): Int =
        if (gameState.players.size <= LANDSCAPE_SINGLE_COLUMN_MAX_PLAYERS) 1 else 2

    private fun landscapeSheetRows(): Int =
        (gameState.players.size + landscapeSheetColumns() - 1) / landscapeSheetColumns()

    private fun landscapeSheetWidthPx(): Int =
        dpToPx(LANDSCAPE_SWATCH_DP) + LANDSCAPE_LINE_CELLS * cellW + dpToPx(SECTION_BORDER_DP)

    private fun buildLandscapeTable(): LinearLayout {
        val table = LinearLayout(this).apply {
            orientation  = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val columns = landscapeSheetColumns()
        val tableW  = columns * landscapeSheetWidthPx() + (columns + 1) * dpToPx(PLAYER_BORDER_DP)

        table.addView(horizontalPlayerBorderView(tableW))
        for (rowPlayers in gameState.players.indices.chunked(columns)) {
            val sheetRow = LinearLayout(this).apply {
                orientation  = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(tableW, LANDSCAPE_SHEET_LINES * cellH)
                isBaselineAligned = false
            }
            sheetRow.addView(playerBorderView())
            for (slot in 0 until columns) {
                val playerIdx = rowPlayers.getOrNull(slot)
                sheetRow.addView(
                    if (playerIdx != null) buildLandscapeSheet(playerIdx) else emptyLandscapeSheet())
                sheetRow.addView(playerBorderView())
            }
            table.addView(sheetRow)
            table.addView(horizontalPlayerBorderView(tableW))
        }
        return table
    }

    private fun horizontalPlayerBorderView(width: Int) = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(width, dpToPx(PLAYER_BORDER_DP))
        setBackgroundColor(ContextCompat.getColor(this@QwixxGameActivity, R.color.header_cell_background))
    }

    /** Placeholder for the unused slot of the last line (odd number of players). */
    private fun emptyLandscapeSheet() = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            landscapeSheetWidthPx(), LinearLayout.LayoutParams.MATCH_PARENT)
        setBackgroundColor(ContextCompat.getColor(this@QwixxGameActivity, R.color.header_cell_background))
    }

    /**
     * One player's sheet:
     *  - header line: name (tap = pass, as in portrait) and total
     *  - one line per color: color strip, the 11 numbers, the lock, then one penalty box
     *    (the 4 penalty boxes form the last column, top to bottom)
     */
    private fun buildLandscapeSheet(playerIdx: Int): LinearLayout {
        val player   = gameState.players[playerIdx]
        val isActive = playerIdx == gameState.activePlayerIndex
        val canAddPenalty = canPlayerAddPenalty(playerIdx)

        val sheet = LinearLayout(this).apply {
            orientation  = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                landscapeSheetWidthPx(), LinearLayout.LayoutParams.MATCH_PARENT)
        }

        val header = LinearLayout(this).apply {
            orientation  = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, cellH)
            isBaselineAligned = false
        }
        header.addView(nameCell(player, isActive, playerIdx).apply {
            layoutParams = LinearLayout.LayoutParams(0, cellH, 1f)
        })
        header.addView(totalCell(player).apply {
            layoutParams = LinearLayout.LayoutParams(LANDSCAPE_TOTAL_CELLS * cellW, cellH)
        })
        sheet.addView(header)

        listOf(
            QwixxColor.RED    to ROW_COLOR_RED,
            QwixxColor.YELLOW to ROW_COLOR_YELLOW,
            QwixxColor.GREEN  to ROW_COLOR_GREEN,
            QwixxColor.BLUE   to ROW_COLOR_BLUE
        ).forEachIndexed { lineIdx, (color, accent) ->
            val rowState       = player.rowState(color)
            val globallyLocked = isColorLockedForPlayer(playerIdx, color)

            val line = LinearLayout(this).apply {
                orientation  = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, cellH)
                isBaselineAligned = false
            }
            line.addView(android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dpToPx(LANDSCAPE_SWATCH_DP), cellH)
                setBackgroundColor(accent)
            })
            for (number in rowState.numbers) {
                line.addView(numberCell(playerIdx, color, number, rowState, globallyLocked, accent))
            }
            line.addView(lockCell(rowState, globallyLocked, accent))
            line.addView(android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dpToPx(SECTION_BORDER_DP), cellH)
                setBackgroundColor(ContextCompat.getColor(this@QwixxGameActivity, R.color.cell_border))
            })
            line.addView(penaltyCell(playerIdx, PENALTY_ROW[lineIdx], player.penalties, canAddPenalty, cellW))
            sheet.addView(line)
        }
        return sheet
    }

    // ─── Total cell ───────────────────────────────────────────────────────────

    private fun totalCell(player: QwixxPlayerState) = TextView(this).apply {
        text = player.totalScore().toString()
        gravity = Gravity.CENTER
        textSize = cellTextSize() + 1f
        setTypeface(null, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, cellH)
        setBackgroundColor(
            ContextCompat.getColor(this@QwixxGameActivity, R.color.cell_calculated_bg))
        setTextColor(
            ContextCompat.getColor(this@QwixxGameActivity, R.color.score_calculated_cell_text))
    }

    // ─── Interaction helpers ──────────────────────────────────────────────────

    private fun canPlayerInteract(playerIdx: Int,
                                  @Suppress("UNUSED_PARAMETER") color: QwixxColor): Boolean {
        if (gameState.isOver) return false
        val round = gameState.currentRound ?: return false
        return round.canCheckNumber(playerIdx)
    }

    /**
     * The active player may take a penalty as long as they have not checked any number this
     * turn — also as their very first action, which then uses up both of their dice.
     */
    private fun canPlayerAddPenalty(playerIdx: Int): Boolean {
        if (gameState.isOver) return false
        val round = gameState.currentRound ?: return false
        return round.canTakePenalty(playerIdx)
    }

    // ─── Corrections ──────────────────────────────────────────────────────────

    /**
     * Long press on a box = correction: [toggle] flips it regardless of the rules, and the turn
     * (dice, active player) is left as it is. The end condition is not evaluated here either — it
     * is checked as usual when the current turn completes. Disabled once the game is over.
     */
    private fun android.view.View.setCorrectionLongClick(toggle: () -> Unit) {
        if (gameState.isOver) return
        setOnLongClickListener {
            toggle()
            buildTable()
            true
        }
    }

    // ─── Event handlers ───────────────────────────────────────────────────────

    /** Tap on a name: pass that player's next die (white first, then the colored one). */
    private fun onPlayerNameTapped(playerIdx: Int) {
        if (gameState.isOver) return
        val round = gameState.currentRound ?: return
        if (round.pass(playerIdx)) afterAction()
    }

    private fun onNumberChecked(playerIdx: Int, color: QwixxColor, number: Int) {
        if (gameState.isOver) return
        val round  = gameState.currentRound ?: return
        val player = gameState.players[playerIdx]
        if (!round.canCheckNumber(playerIdx)) return

        val success = player.rowState(color).check(number)
        if (!success) { buildTable(); return }

        // If this player just locked their row, set the global lock for this turn.
        // Other players who haven't acted yet can still check the last number.
        if (player.rowState(color).locked) {
            gameState.lockState.lock(color)
            round.colorsLockedThisTurn.add(color)
        }

        round.onNumberChecked(playerIdx)
        afterAction()
    }

    private fun onPenaltyChecked(playerIdx: Int) {
        if (gameState.isOver) return
        val round = gameState.currentRound ?: return
        if (!round.takePenalty(playerIdx)) return

        gameState.players[playerIdx].penalties++
        afterAction()
    }

    /**
     * Called after any action (check, pass or penalty). The turn ends once no player has a die
     * left; the end condition is only evaluated THEN — after every player has had their chance
     * to act — so nobody is cut off by the action that ends the game.
     */
    private fun afterAction() {
        val round = gameState.currentRound ?: return
        if (!round.isComplete(gameState.players.size)) {
            buildTable()
            return
        }
        advanceToNextRound()
        if (gameState.checkEndCondition()) {
            endGame()
        } else {
            buildTable()
        }
    }

    private fun advanceToNextRound() {
        val round   = gameState.currentRound ?: return
        val nextIdx = (round.activePlayerIndex + 1) % gameState.players.size
        gameState.activePlayerIndex = nextIdx
        gameState.currentRound = QwixxRound(round.roundNumber + 1, nextIdx)
    }

    private fun endGame() {
        gameState.isOver = true
        buildTable()
        saveResultsAndShowSummary()
    }

    private fun saveResultsAndShowSummary() {
        val totals   = gameState.players.associate { it to it.totalScore() }
        val maxScore = totals.values.maxOrNull() ?: 0
        val winners  = totals.filter { it.value == maxScore }.keys
        val isDraw   = winners.size > 1
        val playedAt = System.currentTimeMillis()
        ScoreSheetManager.captureAndSave(this, GAME_TYPE, playedAt, binding.scoreTableContainer)
        lifecycleScope.launch {
            database.gameResultDao().insertGameResults(gameState.players.map { player ->
                GameResult(
                    gameType   = GAME_TYPE, playerId = player.playerId,
                    playerName = player.playerName, score = player.totalScore(),
                    isWinner   = !isDraw && player in winners,
                    isDraw     = isDraw && player in winners,
                    playedAt   = playedAt
                )
            })
            val sorted = totals.entries.sortedByDescending { it.value }
            var rank = 1
            val entries = sorted.mapIndexed { i, (p, s) ->
                val r = if (i > 0 && s == sorted[i - 1].value) rank else { rank = i + 1; rank }
                GameResultsDialog.PlayerResult(p.playerName, p.playerColor, s, r)
            }
            GameResultsDialog.show(this@QwixxGameActivity, entries, isDraw, " pts") { finish() }
        }
    }

    // ─── Drawing helpers ──────────────────────────────────────────────────────

    /** Bottom hairline only — no left/right/top borders, so siblings look seamless. */
    private fun bottomBorderOnly(bgColor: Int): LayerDrawable {
        val bg     = GradientDrawable().apply { setColor(bgColor) }
        val border = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(1, ContextCompat.getColor(this@QwixxGameActivity, R.color.cell_border))
        }
        return LayerDrawable(arrayOf(bg, border)).also {
            it.setLayerInset(1, 0, -dpToPx(4), 0, 0)
        }
    }

    private fun blendColor(color: Int, alpha: Float): Int {
        val bg = ContextCompat.getColor(this, R.color.score_cell_background)
        val r  = (Color.red(color)   * alpha + Color.red(bg)   * (1 - alpha)).toInt()
        val g  = (Color.green(color) * alpha + Color.green(bg) * (1 - alpha)).toInt()
        val b  = (Color.blue(color)  * alpha + Color.blue(bg)  * (1 - alpha)).toInt()
        return Color.argb(255, r, g, b)
    }

    /** Cell dimension the text sizes derive from: in landscape the flat cells limit them too. */
    private fun textBasisPx(): Int = if (landscape) minOf(cellW, cellH * 3 / 2) else cellW

    private fun cellTextSize(): Float =
        (textBasisPx() / resources.displayMetrics.density * 0.30f).coerceIn(7f, 14f)

    private fun labelTextSize(): Float =
        (textBasisPx() / resources.displayMetrics.density * 0.27f).coerceIn(6f, 12f)

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    private fun showQuitGameDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.quit_game)
            .setMessage(R.string.quit_game_message)
            .setPositiveButton(R.string.yes) { _, _ -> finish() }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    // ─── Menu ─────────────────────────────────────────────────────────────────

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_qwixx_game, menu); return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> { showQuitGameDialog(); true }
            R.id.action_fullscreen -> { setFullscreen(true); true }
            R.id.action_help -> { HelpDialogs.showAppHelp(this, GAME_TYPE); true }
            else -> super.onOptionsItemSelected(item)
        }
    }

    // ─── Full screen ──────────────────────────────────────────────────────────

    /**
     * Hides (or restores) the system bars and the toolbar. The grid is rebuilt for the new size
     * by the layout listener of the table container. Left with the back button/gesture.
     */
    private fun setFullscreen(enabled: Boolean) {
        fullscreen = enabled
        val controller = WindowCompat.getInsetsController(window, binding.root)
        if (enabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            binding.appBarLayout.visibility = android.view.View.GONE
            Toast.makeText(this, R.string.qwixx_fullscreen_exit_hint, Toast.LENGTH_SHORT).show()
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            binding.appBarLayout.visibility = android.view.View.VISIBLE
        }
    }
}
