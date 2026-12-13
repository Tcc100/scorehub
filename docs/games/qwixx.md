# Qwixx

- **Players**: 2–5 (equipment: board box).
- Not round-based in the header/scroll sense: uses a full custom grid built from cell width/height computed from screen size (`computeCellSize()`), 4 color rows (Red/Yellow ascending, Green/Blue descending) + penalty row + total, per player.
- Row score = triangular sum of checked boxes (locking the last number of a row counts as one extra box).
- Turn structure: `ALL` phase (every player may check one number or pass) → `ACTIVE_SECOND` phase (active player's mandatory/optional second action).
- Game ends when any player reaches 4 penalties, or 2 color rows are globally locked.
- **Landscape** (`landscape` flag set in `computeCellSize()`): one sheet per player with every color on a
  single unwrapped line, like the paper sheet. Sheet = header line (name — tap to pass — and total) +
  4 color lines (color strip, 11 numbers, lock, then one penalty box: the 4 penalty boxes form the last
  column). Sheets are stacked in one column up to 2 players and in two columns above; everything still
  fits the screen without scrolling. The table is rebuilt whenever the container size changes (rotation
  is handled by the activity itself, `configChanges`), so the game state survives a rotation.
- **Full screen**: the game menu has a full-screen button next to help (the one exception to "game menus
  contain only the help item"). It hides the system bars and the toolbar so the grid gets the whole
  screen; back (button or gesture) leaves full screen again instead of opening the quit dialog.
