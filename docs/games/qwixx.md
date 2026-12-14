# Qwixx

- **Players**: 2–5 (equipment: board box).
- Not round-based in the header/scroll sense: uses a full custom grid built from cell width/height computed from screen size (`computeCellSize()`), 4 color rows (Red/Yellow ascending, Green/Blue descending) + penalty row + total, per player.
- Row score = triangular sum of checked boxes (locking the last number of a row counts as one extra box).
- Turn structure (`QwixxRound`, tracked as the dice each player can still use — no phases):
  - every player has a **white die** (optional check with the white dice; used up by a check or a pass);
  - the active player also has a **colored die** (second check; used up by a check, by a pass — only
    after a check with the white die — or by a penalty);
  - players act in any order, the active player may use both dice before the others have acted;
  - a penalty is possible as long as the active player has checked nothing this turn (also as first
    action) and uses up both of their dice;
  - the turn ends when no die is left (`isComplete`); the end condition is evaluated only then.
- **Name cell**: the name and the two dice (white, colored). The dice are separate `ImageView` slots
  (`ic_qwixx_die_white`, `ic_qwixx_die_color`), invisible but still occupying their place when used up,
  so nothing moves. Tapping anywhere in the cell passes the next die. Three layouts:
  - portrait, wide columns: one line, `|-name-----------dice-|`;
  - portrait, narrow columns (`twoLineNames`: name cell under `TWO_LINE_NAME_BELOW_DP = 96` dp, i.e. from
    4 players on a typical phone): the name row is 1.5 rows high — name centered above, dice centered
    below — so all cells get slightly lower (`portraitGridHalfRows()`);
  - landscape: one line, the block takes the first third of the header line and the rest stays empty.
- Game ends when any player reaches 4 penalties, or 2 color rows are globally locked.
- **Landscape** (`landscape` flag set in `computeCellSize()`): one sheet per player with every color on a
  single unwrapped line, like the paper sheet. Sheet = header line (name — tap to pass — and total) +
  4 color lines (color strip, 11 numbers, lock, then one penalty box: the 4 penalty boxes form the last
  column). Sheets are stacked in one column up to 2 players and in two columns above; everything still
  fits the screen without scrolling. The table is rebuilt whenever the container size changes (rotation
  is handled by the activity itself, `configChanges`), so the game state survives a rotation.
- **Lock box**: tinted padlock icon (`ic_lock`), not an emoji. White on the row color once the player
  locked the row; green (`score_text_best`) while checking the last number would lock it (5 checks, row
  still open for the player); otherwise text color, dimmed, on the normal cell background.
- **Name text size**: auto-sized (`TextViewCompat`, 7–14sp) to the space the name has in its layout,
  independent of the cell-based label size used for "Total".
- **Active player**: bold name at full opacity (the others are dimmed), plus the colored die while their
  second check is open.
- **Full screen**: the game menu has a full-screen button next to help (the one exception to "game menus
  contain only the help item"). It hides the system bars and the toolbar so the grid gets the whole
  screen; back (button or gesture) leaves full screen again instead of opening the quit dialog.
- **Corrections**: a long press on a number or a penalty box flips it without touching the turn (dice,
  active player) and without rule checks: numbers (`QwixxGameState.toggleNumber`, the global color lock
  is re-derived from the players' rows) and penalty boxes (`QwixxPlayerState.togglePenalty`). The lock
  box is display only: it follows the row's last number, so correct that number instead. The last number
  keeps its rule under correction: it can only be switched on with 5 other checks in the row
  (`MIN_CHECKS_BEFORE_LAST`); once on, it is not reset when a later correction leaves fewer than 5. The end condition is still only evaluated when a turn completes.
  Disabled once the game is over.
