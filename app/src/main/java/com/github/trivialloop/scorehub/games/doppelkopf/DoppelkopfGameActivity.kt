package com.github.trivialloop.scorehub.games.doppelkopf

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.github.trivialloop.scorehub.R
import com.github.trivialloop.scorehub.data.AppDatabase
import com.github.trivialloop.scorehub.data.GameResult
import com.github.trivialloop.scorehub.databinding.ActivityDoppelkopfGameBinding
import com.github.trivialloop.scorehub.ui.GameResultsDialog
import com.github.trivialloop.scorehub.ui.HelpDialogs
import com.github.trivialloop.scorehub.utils.GameSymbols
import com.github.trivialloop.scorehub.utils.LocaleHelper
import com.github.trivialloop.scorehub.utils.ScoreSheetManager
import kotlinx.coroutines.launch

class DoppelkopfGameActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDoppelkopfGameBinding
    private lateinit var database: AppDatabase
    private lateinit var players: List<DoppelkopfPlayerState>
    private lateinit var playerIdList: List<Long>

    private val rounds = mutableListOf<DoppelkopfRound>()
    private var gameOver = false

    companion object {
        const val GAME_TYPE = "doppelkopf"
        private const val LABEL_COL_DP = 65   // uniform with all other round-based games
        private const val HEADER_HEIGHT_DP = 36
        private const val ROW_HEIGHT_DP = 48
        // Share of the green/red blended into the cell background of the total row
        private const val STANDING_TINT_STRONG = 0.7f
        private const val STANDING_TINT_LIGHT = 0.3f
        private const val TOTAL_TEXT_SCALE = 0.75f   // second cell line, relative to the first one
    }

    private val cellTextSize: Float get() = if (players.size <= 4) 13f else 12f

    override fun attachBaseContext(newBase: Context) {
        val language = LocaleHelper.getPersistedLocale(newBase)
        super.attachBaseContext(LocaleHelper.setLocale(newBase, language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDoppelkopfGameBinding.inflate(layoutInflater)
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

        database = AppDatabase.getDatabase(this)
        val playerIds    = intent.getLongArrayExtra("PLAYER_IDS")     ?: longArrayOf()
        val playerNames  = intent.getStringArrayExtra("PLAYER_NAMES") ?: arrayOf()
        val playerColors = intent.getIntArrayExtra("PLAYER_COLORS")   ?: intArrayOf()

        players = playerIds.indices.map { i ->
            DoppelkopfPlayerState(playerIds[i], playerNames[i], playerColors[i])
        }
        playerIdList = players.map { it.playerId }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.doppelkopf_game)

        binding.btnFinishGame.setOnClickListener { confirmFinishGame() }

        buildTable()

        onBackPressedDispatcher.addCallback(this) {
            showQuitGameDialog()
        }
    }

    // ─── Table ────────────────────────────────────────────────────────────────

    private fun buildTable() {
        val results = DoppelkopfScoring.computeResults(rounds, playerIdList)

        // Fixed header
        binding.headerContainer.removeAllViews()
        binding.headerContainer.addView(buildHeaderRow())

        // Scrollable: rounds + add row + total
        binding.tableContainer.removeAllViews()
        results.forEach { binding.tableContainer.addView(buildRoundRow(it)) }
        if (!gameOver) {
            binding.tableContainer.addView(buildAddRoundRow(results.lastOrNull()?.bockRemainingAfter ?: 0))
        }
        binding.tableContainer.addView(buildTotalRow(results))

        val canFinish = !gameOver && rounds.isNotEmpty()
        binding.btnFinishGame.isEnabled = canFinish
        binding.btnFinishGame.alpha = if (canFinish) 1f else 0.5f

        binding.scrollView.post { binding.scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun buildHeaderRow(): LinearLayout {
        val row = makeRow(HEADER_HEIGHT_DP)
        row.addView(makeLabelCell("", HEADER_HEIGHT_DP))
        for (player in players) {
            val cell = makeCell(player.playerName, bold = true, heightDp = HEADER_HEIGHT_DP)
            cell.background = cellDrawable(player.playerColor)
            cell.setTextColor(Color.WHITE)
            row.addView(cell)
        }
        return row
    }

    private fun buildRoundRow(result: DoppelkopfRoundResult): LinearLayout {
        val round = result.round
        val row = makeRow(ROW_HEIGHT_DP)

        // Label: round number, plus the Bock symbols of this round on a second line
        val symbols = buildString {
            if (result.isBock) append(GameSymbols.GOAT.emoji)
            if (round.triggersBock) append(GameSymbols.HIGH_VOLTAGE.emoji)
        }
        val labelText = if (symbols.isEmpty()) round.roundNumber.toString() else "${round.roundNumber}\n$symbols"
        val labelCell = makeLabelCell(labelText, ROW_HEIGHT_DP)
        if (result.isBock) {
            labelCell.background = cellDrawable(GameSymbols.GOAT.color)
            labelCell.setTextColor(Color.WHITE)
        }
        if (!gameOver) labelCell.setOnClickListener { showRoundDialog(round) }
        row.addView(labelCell)

        for (player in players) {
            val score = result.scores[player.playerId]
            val total = (result.totals[player.playerId] ?: 0).toString()
            // First line: points of this round. Second, smaller line: running total.
            val cell = makeCell("", heightDp = ROW_HEIGHT_DP).apply {
                maxLines = 2
                textSize = cellTextSize + 2f
            }
            // Sitting out this round: no points, total carried over on the second line
            val delta = when {
                score == null -> ""
                score > 0 -> "+$score"
                else -> "$score"
            }
            cell.text = SpannableStringBuilder(delta).apply {
                if (isNotEmpty()) setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val deltaColor = when {
                    score == null || score == 0 -> null
                    score > 0 -> R.color.score_text_best
                    else -> R.color.score_text_worst
                }
                if (deltaColor != null) setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(this@DoppelkopfGameActivity, deltaColor)),
                    0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                val totalStart = length + 1
                append("\n").append(total)
                setSpan(RelativeSizeSpan(TOTAL_TEXT_SCALE), totalStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (!gameOver) {
                cell.setOnClickListener { showRoundDialog(round) }
                cell.setSittingOutLongClick(round, player)
            }
            row.addView(cell)
        }
        return row
    }

    private fun buildAddRoundRow(pendingBockRounds: Int): LinearLayout {
        val nextNum = rounds.size + 1
        val row = makeRow(ROW_HEIGHT_DP)

        // Upcoming Bock round: show the number of Bock rounds still to play
        val labelText = if (pendingBockRounds > 0)
            "$nextNum\n${GameSymbols.GOAT.emoji} $pendingBockRounds" else nextNum.toString()
        val labelCell = makeLabelCell(labelText, ROW_HEIGHT_DP)
        if (pendingBockRounds > 0) {
            labelCell.background = cellDrawable(GameSymbols.GOAT.color)
            labelCell.setTextColor(Color.WHITE)
        }
        labelCell.alpha = 0.4f
        labelCell.setOnClickListener { showRoundDialog(null) }
        row.addView(labelCell)

        val dealerId = DoppelkopfScoring.defaultDealerId(nextNum, playerIdList)
        val sittingOutId = DoppelkopfScoring.defaultSittingOutId(nextNum, playerIdList)
        for (player in players) {
            val dealerMark = if (player.playerId == dealerId) GameSymbols.FLOWER_CARDS.emoji else ""
            val cell = makeCell(dealerMark, heightDp = ROW_HEIGHT_DP)
            val bgColor = if (player.playerId == sittingOutId) R.color.cell_never_bg else R.color.cell_editable_bg
            cell.background = cellDrawable(ContextCompat.getColor(this, bgColor))
            cell.setOnClickListener { showRoundDialog(null) }
            cell.setSittingOutLongClick(null, player)
            row.addView(cell)
        }
        return row
    }

    private fun buildTotalRow(results: List<DoppelkopfRoundResult>): LinearLayout {
        val row = makeRow(ROW_HEIGHT_DP)
        row.addView(makeLabelCell(getString(R.string.total), ROW_HEIGHT_DP))
        val totalsById = results.lastOrNull()?.totals ?: playerIdList.associateWith { 0 }
        val totals = players.map { totalsById[it.playerId] ?: 0 }
        // Places are only meaningful once a round has been played
        val ranks = if (results.isEmpty()) emptyMap() else DoppelkopfScoring.computeRanks(totalsById)
        val standings = DoppelkopfScoring.computeStandings(totalsById)
        players.forEachIndexed { i, player ->
            val cell = makeCell("", bold = true, heightDp = ROW_HEIGHT_DP)
            cell.maxLines = 2
            // First line: total. Second, smaller line: current place.
            cell.text = SpannableStringBuilder(totals[i].toString()).apply {
                val rank = ranks[player.playerId] ?: return@apply
                val rankStart = length + 1
                append("\n").append(getString(R.string.doppelkopf_place, rank))
                setSpan(RelativeSizeSpan(TOTAL_TEXT_SCALE), rankStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            // Cell tint by standing: green/red for first/last, lighter shades for the others,
            // nothing for the middle. Same during the game and once it is over.
            val tint = when (standings[player.playerId]) {
                DoppelkopfStanding.FIRST -> R.color.score_text_best to STANDING_TINT_STRONG
                DoppelkopfStanding.UPPER -> R.color.score_text_best to STANDING_TINT_LIGHT
                DoppelkopfStanding.LOWER -> R.color.score_text_worst to STANDING_TINT_LIGHT
                DoppelkopfStanding.LAST -> R.color.score_text_worst to STANDING_TINT_STRONG
                DoppelkopfStanding.MIDDLE, null -> null
            }
            if (tint != null) {
                cell.background = cellDrawable(ColorUtils.blendARGB(
                    ContextCompat.getColor(this, R.color.score_cell_background),
                    ContextCompat.getColor(this, tint.first),
                    tint.second
                ))
            }
            row.addView(cell)
        }
        return row
    }

    /** 5 players: a long press on a player's cell opens the round with that player sitting out. */
    private fun TextView.setSittingOutLongClick(round: DoppelkopfRound?, player: DoppelkopfPlayerState) {
        if (players.size <= DoppelkopfRound.ACTIVE_PLAYERS) return
        setOnLongClickListener {
            showRoundDialog(round, sittingOutOverride = player.playerId)
            true
        }
    }

    // ─── Round dialog ─────────────────────────────────────────────────────────

    /**
     * @param sittingOutOverride 5 players only: player sitting out this round (long press on
     *                           their cell). Null keeps the round's sitting-out player, or the
     *                           dealer for a new round.
     */
    private fun showRoundDialog(existingRound: DoppelkopfRound?, sittingOutOverride: Long? = null) {
        val results = DoppelkopfScoring.computeResults(rounds, playerIdList)
        val existingIndex = existingRound?.let { rounds.indexOf(it) } ?: -1
        val roundNumber = existingRound?.roundNumber ?: (rounds.size + 1)
        val sittingOutId =
            if (players.size <= DoppelkopfRound.ACTIVE_PLAYERS) null
            else sittingOutOverride
                ?: existingRound?.sittingOutId
                ?: DoppelkopfScoring.defaultSittingOutId(roundNumber, playerIdList)
        // Bock rounds left when this round is played (this round included)
        val bockRemaining =
            if (existingIndex >= 0) results[existingIndex].bockRemainingBefore
            else results.lastOrNull()?.bockRemainingAfter ?: 0
        val isBock = bockRemaining > 0

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(24), dpToPx(8), dpToPx(24), dpToPx(8))
        }

        // Active doubling banner
        if (isBock) {
            content.addView(TextView(this).apply {
                text = getString(R.string.doppelkopf_bock_active, bockRemaining)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8))
                background = GradientDrawable().apply {
                    setColor(GameSymbols.GOAT.color)
                    cornerRadius = dpToPx(6).toFloat()
                }
            })
        }

        // Winners
        content.addView(makeDialogLabel(getString(R.string.doppelkopf_winners)))
        val winnerBoxes = players.map { player ->
            CheckBox(this).apply {
                if (player.playerId == sittingOutId) {
                    // Sitting out: cannot be a winner
                    text = getString(R.string.doppelkopf_sitting_out_player, player.playerName)
                    isEnabled = false
                } else {
                    text = player.playerName
                    isChecked = existingRound?.winnerIds?.contains(player.playerId) == true
                }
                content.addView(this)
            }
        }
        // Game value
        content.addView(makeDialogLabel(getString(R.string.doppelkopf_game_value)))
        val valueEdit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.doppelkopf_game_value_hint)
            gravity = Gravity.CENTER
            textSize = 20f
            filters = arrayOf(InputFilter.LengthFilter(DoppelkopfRound.MAX_GAME_VALUE.toString().length))
            existingRound?.let { setText(it.gameValue.toString()) }
        }
        content.addView(valueEdit)

        // Doubled value preview (Bock rounds only)
        if (isBock) {
            val doubledView = TextView(this).apply {
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@DoppelkopfGameActivity, R.color.score_cell_text))
            }
            fun updateDoubled() {
                val value = valueEdit.text.toString().trim().toIntOrNull()
                doubledView.text = if (value == null) "" else
                    getString(R.string.doppelkopf_bock_doubled_value, value * DoppelkopfRound.BOCK_MULTIPLIER)
            }
            valueEdit.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = updateDoubled()
            })
            updateDoubled()
            content.addView(doubledView)
        }

        // Bock trigger
        val bockBox = CheckBox(this).apply {
            text = getString(R.string.doppelkopf_triggers_bock)
            isChecked = existingRound?.triggersBock == true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.topMargin = dpToPx(8) }
        }
        content.addView(bockBox)

        val baseTitle = getString(R.string.round_title, roundNumber)
        val builder = AlertDialog.Builder(this)
            .setTitle(if (existingRound != null) "✏️ $baseTitle" else baseTitle)
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton(getString(R.string.ok), null)
            .setNegativeButton(getString(R.string.cancel), null)
        if (existingRound != null) {
            builder.setNeutralButton(getString(R.string.delete)) { _, _ -> deleteRound(existingRound) }
        }

        val dialog = builder.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        valueEdit.requestFocus()

        // Validate before closing: keep the dialog (and what was entered) open on error
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = valueEdit.text.toString().trim().toIntOrNull()
            val newRound = DoppelkopfRound(
                roundNumber  = roundNumber,
                winnerIds    = players.filterIndexed { i, _ -> winnerBoxes[i].isChecked }
                    .map { it.playerId }.toSet(),
                gameValue    = value ?: 0,
                triggersBock = bockBox.isChecked,
                sittingOutId = sittingOutId
            )
            when {
                value == null ->
                    Toast.makeText(this, R.string.doppelkopf_value_error, Toast.LENGTH_SHORT).show()
                !newRound.isValid(playerIdList) ->
                    Toast.makeText(this, R.string.doppelkopf_winners_error, Toast.LENGTH_SHORT).show()
                else -> {
                    if (existingIndex >= 0) rounds[existingIndex] = newRound else rounds.add(newRound)
                    dialog.dismiss()
                    buildTable()
                }
            }
        }
    }

    private fun makeDialogLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setPadding(0, dpToPx(12), 0, dpToPx(4))
    }

    private fun deleteRound(round: DoppelkopfRound) {
        rounds.remove(round)
        rounds.forEachIndexed { idx, r -> rounds[idx] = r.copy(roundNumber = idx + 1) }
        buildTable()
    }

    // ─── Game logic ───────────────────────────────────────────────────────────

    private fun confirmFinishGame() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.finish_game_title))
            .setMessage(getString(R.string.finish_game_message))
            .setPositiveButton(getString(R.string.yes)) { _, _ ->
                gameOver = true
                buildTable()
                saveResultsAndShowSummary()
            }
            .setNegativeButton(getString(R.string.no), null)
            .show()
    }

    private fun saveResultsAndShowSummary() {
        val totalsById = DoppelkopfScoring.computeTotals(rounds, playerIdList)
        val totals   = players.associateWith { totalsById[it.playerId] ?: 0 }
        val maxScore = totals.values.maxOrNull() ?: 0
        val winners  = totals.filter { it.value == maxScore }.keys
        val isDraw   = winners.size > 1
        val playedAt = System.currentTimeMillis()   // computed ONCE
        ScoreSheetManager.captureAndSave(this, GAME_TYPE, playedAt, binding.headerContainer, binding.tableContainer)
        lifecycleScope.launch {
            database.gameResultDao().insertGameResults(players.map { player ->
                GameResult(
                    gameType   = GAME_TYPE,
                    playerId   = player.playerId,
                    playerName = player.playerName,
                    score      = totals[player] ?: 0,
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
            GameResultsDialog.show(this@DoppelkopfGameActivity, entries, isDraw, " pts") { finish() }
        }
    }

    // ─── Cell builders ────────────────────────────────────────────────────────

    private fun makeRow(heightDp: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(heightDp))
        isBaselineAligned = false
    }

    private fun makeLabelCell(text: String, heightDp: Int): TextView = TextView(this).apply {
        this.text = text
        gravity = Gravity.CENTER
        textSize = cellTextSize - 1f
        setTypeface(null, Typeface.BOLD)
        maxLines = 2
        layoutParams = LinearLayout.LayoutParams(dpToPx(LABEL_COL_DP), LinearLayout.LayoutParams.MATCH_PARENT)
        background = cellDrawable(ContextCompat.getColor(this@DoppelkopfGameActivity, R.color.header_cell_background))
        setTextColor(ContextCompat.getColor(this@DoppelkopfGameActivity, R.color.header_cell_text))
        minimumHeight = dpToPx(heightDp)
    }

    private fun makeCell(text: String, bold: Boolean = false, heightDp: Int): TextView =
        TextView(this).apply {
            this.text = text
            gravity = Gravity.CENTER
            textSize = cellTextSize
            if (bold) setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(heightDp), 1f)
            background = cellDrawable(ContextCompat.getColor(this@DoppelkopfGameActivity, R.color.score_cell_background))
            setTextColor(ContextCompat.getColor(this@DoppelkopfGameActivity, R.color.score_cell_text))
        }

    private fun cellDrawable(bgColor: Int): GradientDrawable = GradientDrawable().apply {
        setColor(bgColor)
        setStroke(1, ContextCompat.getColor(this@DoppelkopfGameActivity, R.color.cell_border))
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    private fun showQuitGameDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.quit_game)
            .setMessage(R.string.quit_game_message)
            .setPositiveButton(R.string.yes) { _, _ -> finish() }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_doppelkopf_game, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> { showQuitGameDialog(); true }
            R.id.action_help -> { HelpDialogs.showAppHelp(this, GAME_TYPE); true }
            else -> super.onOptionsItemSelected(item)
        }
    }
}
