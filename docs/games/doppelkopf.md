# Doppelkopf

- **Players**: 4–5 (equipment: cards). `gameType = "doppelkopf"`. Only 4 players take part in a deal.
- ScoreHub does not compute the game value (card points, announcements, special points): only the
  round's outcome is entered — the **winners** and the agreed **game value**.
- **Scoring** (`DoppelkopfRound.computeScores`), zero-sum per round:
  - 2 winners: each winner `+value`, each loser `−value`.
  - 1 winner (won solo): soloist `+3 × value`, each opponent `−value`.
  - 3 winners (lost solo): soloist `−3 × value`, each opponent `+value`.
  - Game value: 0–999, entered **before** Bock doubling.
  - No winner: allowed only with a game value of 0 (undecided game); everybody scores 0. Such a round
    can still trigger Bock rounds.
- **Sitting out** (5 players): each round stores `sittingOutId`. A tap opens the round dialog with the
  dealer sitting out (`DoppelkopfScoring.defaultSittingOutId`: player 1 in round 1, then rotating), or
  with the stored player when editing. A **long press on a player's cell** (add-round row or existing
  round) opens the dialog with that player sitting out instead. There is no selector inside the dialog.
  The sitting-out player has no score for the round. Only the add-round row greys the default
  sitting-out player's cell (`cell_never_bg`); finished rounds keep the normal cell background.
- **Bock rounds**: a round can be flagged `triggersBock`. The next *N* rounds (N = number of players,
  4 or 5) are doubled. A trigger while Bock rounds are pending **adds** N rounds to the remaining ones
  (never ×4); the triggering round itself is not doubled by its own trigger.
  The Bock state is derived by `DoppelkopfScoring.computeResults(rounds, playerIds)`, which threads the
  remaining counter through the round list — always recompute from round 1, never store it standalone
  (editing or deleting an earlier round shifts the doubling of the following rounds).
- **No score limit**: the game ends with the fixed "Finish game" button (enabled once a round exists).
  Highest total wins.
- Single round dialog: Bock banner (when the round is doubled, with the number of Bock rounds left and
  a live "doubled value" preview), winner checkboxes, game value, Bock trigger checkbox.
  The sitting-out player's checkbox is disabled and labelled "(sitting out)". Validation keeps the dialog open (1 to 3 winners, or none for value 0; value required).
- **Round label cell**: round number, plus on a second line `GameSymbols.GOAT` 🐐 (round is doubled,
  cell tinted with the goat background) and `GameSymbols.HIGH_VOLTAGE` ⚡ (round triggers Bock rounds).
  The add-round row shows `🐐 n` (Bock rounds left) when the next round is doubled.
- **Dealer**: the add-round row marks the next dealer's cell with `GameSymbols.FLOWER_CARDS` 🎴
  (`DoppelkopfScoring.defaultDealerId`: player 1 in round 1, then rotating with the round number).
- Round cells: the round's signed points (bold; green = won, red = lost, neutral = 0) on the first line
  and the **running total** (`DoppelkopfRoundResult.totals`) on a smaller second line. The sitting-out
  player's cell has an empty first line and shows the carried-over total only (normal background). Tapping any cell of a
  round edits it.
- **Total row**: total on the first line and the current place (`(1)`, `(2)`…, `DoppelkopfScoring.computeRanks`,
  equal totals share a place) on a smaller second line, shown once a round exists. Same height as the
  round rows. The cell **background** is tinted by standing (`DoppelkopfScoring.computeStandings`):
  first = green, last = red, the places in between a lighter green/red, the middle place (and everybody
  while all totals are equal) untinted. The tints are `score_text_best`/`score_text_worst` blended into
  `score_cell_background` (70 % / 30 %), so no extra colour names. The text keeps the neutral colour.
  The row looks the same during the game and after "Finish game".
- Uses the fixed header / scrollable content pattern (header = player names, scroll = round rows +
  add-round row + total row) with `ROW_HEIGHT_DP = 48`.
