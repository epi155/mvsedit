# ISPF/PDF Editor — desktop clone

A desktop reproduction of the IBM mainframe **ISPF/PDF Editor** panel, built in
Java/Swing. It keeps the mainframe interaction model:
a fixed 3270 screen, a keyboard that moves the cursor and not the text, a
six-cell line-command prefix, a `Command ===>` line, ISPF command syntax,
the hexadecimal display and the read-only mode for very large files.

It works on ordinary local text files; it does not connect to a mainframe.

![The editor with a COBOL source file open: line numbers, the =COLS>, =BNDS> and =TABS> service rows, the hexadecimal rows of an HX block and the status line](docs/screenshot_mvsedit.png)

*The ISPF Edit panel: COBOL highlighting, the six-cell line-command prefix,
the `=COLS>`/`=BNDS>`/`=TABS>` service rows and the hexadecimal rows of an `HX`
block. The status line shows the charsets, the insert/overwrite mode and the
current position.*

- Java 11 or newer, any desktop OS with a graphical display.
- Run `java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar [file]`, or install it with the
  supplied installer (`mvsedit` launcher, optional `.cbl`/`.cob`/`.rexx`/`.jcl`/`.bms`/`.txt`
  associations).
- Build instructions are in the project root `README.md`.

## Starting

```bash
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar                        # empty new buffer
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar myfile.cbl             # edit a file
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar --view myfile.txt      # force read-only
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar data.dat --charset IBM037 --lrecl 250
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar myfile.cbl --model 5   # 132x27 screen
```

| Option | Meaning |
|---|---|
| `--view` | open the file read-only (VIEW) |
| `--edit-large` | edit a file too large for memory directly on disk (no prompt); `FIND`, `CHANGE` and `SAVE` are slower |
| `--charset NAME` | charset of this tab: text (no `--lrecl`) takes any `Charset File` charset (`UTF-8`, `ISO-8859-1`/`latin1`, `windows-1252`, ...) for reading **and** writing; with `--lrecl` a single-byte charset (`IBM037` mapped to `IBM037-B`, `IBM280`, `IBM1047`, ...) used for records and `Charset Hex` |
| `--lrecl N` | read the file as fixed-length records of `N` bytes (`1..32760`); EDIT with a one-to-one charset (or its `-B` variant), otherwise VIEW with a notice |
| `--model N\|CxR` | force the 3270 screen model for this window (`2`=80x24, `3`=80x32, `4`=80x43, `5`=132x27, or `CxR` with 40..255 columns and 12..64 rows) |
| `--at X Y` | place the window at these screen coordinates |
| `--swap-dir DIR` | existing writable directory for the edit journal of EDIT on disk (default: `$MVSEDIT_SWAP_DIR`, else the system temporary directory, or `~/.mvsedit/swap` when that is a RAM disk); put it on a real disk when `/tmp` is a ramdisk |

Switches may appear before or after the file name. `--model` changes only this
window: the stored screen geometry is not overwritten (choose a
`Settings > Screen` entry to store it), but the menu check mark follows the
forced geometry. A `CxR` size that is not one of the four models appears as an
extra `Settings > Screen` entry, so the check mark always shows the geometry in
use. An invalid option, a
non-positive `--lrecl`, an unknown charset, an EBCDIC/multibyte charset in text
mode, a multibyte charset with `--lrecl` or an out-of-range model
is a usage error: message on standard error, usage line, exit status 2, no
window.

With no file argument the editor opens an empty new buffer labelled `noname`
(the same as `File > New Tab`): no data rows, only the `Top of Data` and
`Bottom of Data` markers. `SAVE` behaves like `Save As...` and remembers the
chosen file. To create the first line type
`I` (or `In`) in the six-cell command field of the `Top of Data` marker and
press `Enter`; `TE`/`TE[n]` opens a text-entry area at the same place. With
zero rows `DOWN`/`TAB` go straight to the `Bottom of Data`
marker.

A file named on the command line that exists but cannot be read (permissions,
I/O error, out of memory) leaves the window on an empty buffer that is **not**
bound to that path: the tab is `noname`, `SAVE` behaves like `Save As...`,
and the status line says that the empty buffer is not bound to the file. An
unreadable file is therefore never truncated by a later `SAVE`. A path that
did not exist yet is still bound to the empty buffer, so `SAVE` creates it.

A window always opens with the cursor on the **command line** (like `HOME`,
also in VIEW and with `--lrecl`): type the command at once, or press `Enter` on
the empty line to move into the text (on the `Top of Data` marker in an empty
file). When the window loses the focus the block cursor stays visible, frozen
where it was, so the screen still shows the terminal position.

## The screen

The window has a fixed 3270 geometry and is not resizable:

- 80x24 (default), 80x32, 80x43, 132x27 (3270 models 2-5), or a `CxR` size
  forced with `--model` (40..255 columns, 12..64 rows).
- The emulator menu bar, the tab bar, the status bar and the message row are
  **outside** the counted 3270 area: 80x24 gives 21 edit rows, 40x12 gives 9,
  255x64 gives 61.
- The command row is a full-width 3270 row; the tab bar above it belongs to the
  window, not to the terminal.
- The window is packed to its fixed size and cannot be resized: a very large
  custom geometry (for example 255x64 with a big terminal font) can be wider or
  taller than the display, so reduce the font size from `Settings > Fonts`.

Layout:

```
 Title bar   one tab per open file (red name when modified), Columns indicator
 Command     prefix area + Command ===> ... + Scroll ===> ...
 Marker      ****** Top of Data ******   (before row 1)
 Data rows   cols 2-7 prefix (6 cells) | separator | text area (72 cols on 80)
 Marker      ****** Bottom of Data ****** (after the last row)
 Status bar  charset | message in the centre | R/C, I/R, LRECL
```

- The tab bar above the terminal is part of the window, not of the 3270 screen.
  It shows the dataset name of every open file (truncated to 20 characters, the
  full path in the tooltip) in black, turning **red** when there are unsaved
  changes; no status icon is drawn. The `+` cell opens an empty tab. `F3`/`END`,
  `Ctrl+W` and the close icon of a tab close it; the last tab closes the
  application. The **window title** follows the active tab:
  `AWIXMP.cbl — ISPF/PDF Editor 80x24` (a long file name is shown in full
  there), `noname — ISPF/PDF Editor 80x24` for an empty tab. The `80x24` is the
  window geometry, the same `CxR` shown by `Settings > Screen`; it follows the
  Screen menu, the `MODEL` command and `--model`.

- The six prefix cells carry the row number or a line command; the separator
  protects the text from the prefix.
- The 72-column text area is a **window**, not a limit: F10/F11 scroll beyond
  column 72 up to the record length. Columns 1-7 of the file (in COBOL the six
  sequence columns plus the indicator) are file content, shown from terminal
  column 8; the prefix shows the generated row number, as on the mainframe.
- The **`Command ===>` value** is a window too: it accepts up to **512
  characters** and scrolls horizontally inside its fixed span, so the
  `Command ===>` / `Scroll ===>` labels never move. The cursor stays inside the
  span; left/right arrows scroll the text when something is hidden, `Home`
  returns to the start and `End` erases to the end of the whole command.
  `Ctrl+Home` has the same effect as `Home`; `Ctrl+End` goes just after the last
  character of the whole command (`Ctrl+Shift+End` selects up to there),
  scrolling the tail into view, while
  plain `End` keeps its ISPF erase-to-end. Typing
  past 512 locks the keyboard (`command field full`). The selection is logical:
  `Ctrl+A` selects the whole command (hidden part too) when the cursor is in the
  command field and only the real value in `Scroll ===>`; Shift+left/right
  extend it, `Shift+Home`/`Shift+End` select to the start/end of the command or
  of the real `Scroll ===>` value by caret area (the labels do nothing),
  `Ctrl+C`/`Ctrl+X` copy/cut it and typing or pasting replaces the
  whole selection, not just the visible part. A leading blank separates the
  command field from the `Scroll ===>` label.
- The **`Columns` indicator** in the tab bar always shows where you are; its
  two numbers are fixed five-digit fields (beyond 99999 only the low five
  digits show, like a 3270 numeric field). They are file columns, not pages or
  percentages.
- A modified file is marked by its tab name turning red and by a
  `File modified` message on the first change. Undoing back to the content
  that was loaded or last saved turns the name black again; redoing past it
  marks the file modified again. Once the original state has left the undo
  history (50 steps or the memory budget) the file correctly stays modified
  even after undoing everything.
- Messages appear only in the centre of the bottom status bar; the data area
  has no message row and stays full (21 data rows on 80x24, more on the larger
  models).
- The bottom-right readout is the **true file position** of the cursor
  (`row/column`, 1-based, no leading zeros, thousands grouped with the system
  locale). It follows the scroll: the column changes with horizontal scrolling,
  the row with vertical scrolling. Outside the file text it shows `—/—` (command
  row, markers, virtual `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows, the
  `N Line(s) not Displayed` row). In the prefix and on the separator the row is
  known but not the column (`R/—`).
- The `Scroll ===>` value and the `Columns` indicator are right-aligned to the
  real window edge on every geometry.
- Colours follow the 3270 screenshots provided with the project: green row
  numbers (blue in VIEW, orange `#f28500` in a locked EDIT), cyan data, red
  keywords, white quoted strings, yellow sequence area in COBOL.

## Keyboard model

The keyboard behaves like a 3270 terminal.

- Arrows only move the cursor. Text moves only with `F7`/`F8` (up/down) and
  `F10`/`F11` (left/right), or the mouse wheel (three data rows per notch,
  vertical only, independent of the `Scroll ===>` field; blocked while the
  keyboard is locked).
- `DOWN` from the last file row goes to the `Bottom of Data` marker, then to the
  spare blank rows below it, then wraps to the top status row (same column).
  `UP` goes back the same way. `RIGHT` at the end of a row wraps to the start of
  the same row.
- Writing on a protected cell really locks the keyboard: only `Esc` (Reset)
  works until the lock is released — arrows, `Enter`, PF keys and menus are
  dead. This is intentional 3270 behaviour.
- `HOME` goes to the command line. `TAB` cycles command → scroll → first marker
  → data (prefix, then text, row by row) → bottom marker → command;
  `Shift+Tab` goes back.
- `End` erases from the cursor to the end of the field (text, marker, message,
  command/scroll values); on a protected field it locks the keyboard.
- `Insert` toggles Insert/Replace (status `I`/`R`, default Replace) for the data
  area and for the editable `Command`/`Scroll` values.
- `Enter` anywhere executes the pending line commands and then the primary
  command.
- **NEWLINE** (the mainframe Enter of the data area) moves the cursor to the
  first character of the prefix area of the next row; from the last row it goes
  to the command line, from the command line to the first prefix area. In the
  `HOST` keymap the plain `Enter` is NEWLINE; in the `PC` keymap it is
  `Shift+Enter` (plain `Enter` executes). Pending line commands run on `Enter`
  in both keymaps.
- In the `HOST` keymap `RightCtrl` is `Enter` and `LeftCtrl` is Reset when the
  keyboard is locked; with a free keyboard `LeftCtrl` works as a modifier like
  in the PC keymap.

### PF keys

| Key | Action |
|---|---|
| `F1` | quick help (same as `HELP`/`?`) |
| `F3` | end (a modified file asks whether to save first; Yes is the default) |
| `F5` | repeat the last search in its original direction; with a pending `CHANGE` it locates the next occurrence |
| `F6` | `RCHANGE`: replace the located occurrence |
| `F7` / `F8` | scroll up / down |
| `F10` / `F11` | scroll left / right |
| `F12` | retrieve the previous command onto the command line (not executed) |

### Scroll field

`Scroll ===>` accepts `CSR` (also `CURSOR`/`CRS`), `PAGE`, `HALF`, `DATA`,
`MAX`, or a number of lines. The value field accepts at most **4 characters**
(the longest real values); a valid partial (`P`, `H`, `C`, `D`, `M`) is
completed to its full value when the field is confirmed: `Enter`, a PF key or
leaving the command row. The value is persisted and restored at start-up
(default `PAGE`). `CSR` scrolls just enough to bring the cursor row/column to
the edge.

A bare number on the command line (for example `10`) takes precedence over the
field: `F7/F8/F10/F11` scroll by that amount until it is cleared. `M` (or
`MAX`) on the command line makes `F7/F8` go to the top/bottom of the data and
`F10/F11` to the first/last column. The mouse wheel is not affected by this
field: it always moves three data rows per notch.

Vertical scrolling works in whole pages (the capacity of the data area), so at
the end of the file `F7`/`F8` still move a page. The page is measured in
**screen rows**: the virtual `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows, the two
hexadecimal rows of an `HX` record and the collapsed `N Line(s) not Displayed`
placeholder count like data rows, so a page always shows and steps the same
number of painted rows (`HIDE` removes the placeholders from the count).
`DOWN MAX` shows the last page
with the `Bottom of Data` marker reserved below the last row; `DOWN` from there
shows the marker alone at the top (the view can go past the last row, like on a
3270).

### Shortcuts

| Key | Action |
|---|---|
| `Ctrl+W` | close the active tab, or `File > Cancel` on the last tab: exit discarding changes, with confirmation when modified |
| `Ctrl+S` | `File > Save` |
| `Ctrl+N` | `File > New Window` |
| `Ctrl+T` | `File > New Tab`: an empty tab in this window |
| `Ctrl+O` | `File > Open` (in a new tab) |
| `F9` / `Shift+F9` | next / previous tab (cyclic) |
| `F3` / `END` | close the active tab (on the last tab: exit, asking when modified) |
| `Ctrl+Q` | `File > Quit`: save, discard or stay, once per modified tab |
| `Ctrl+Z` / `Ctrl+Shift+Z` | undo / redo |
| `Ctrl+C` / `Ctrl+X` / `Ctrl+V` | copy / cut / paste (system clipboard) |
| `Ctrl+A` | select the whole file (same as `Edit > Select All`) |
| `Alt+F`, `Alt+E`, `Alt+S`, `Alt+L`, `Alt+H` | open the `File`, `Edit`, `Settings`, `Language`, `Help` menu |

`Alt+F` followed by a letter selects a menu item: `N` = New Window,
`T` = New Tab, `O` = Open..., `L` = Open Recent,
`P` = Open Special..., `S` = Save, `A` = Save As..., `E` = End, `C` = Cancel,
`Q` = Quit. `Alt+E` then `U`/`R`/`T`/`C`/`P`/`A` = Undo/Redo/Cut/
Copy/Paste/Select All. `Alt+S` then `K`/`S`/`O`/`A`/`H`/`F` = Keyboard/Screen/Fonts/
Antialias/Charset Hex/Charset File. The letter pressed with `Alt` never lands
in the text and does not lock the keyboard.

`Ctrl+Q` is the opposite of `Ctrl+W`: the first offers to save every modified
tab, the second throws the active buffer's work away. `Esc`/the popup `X`
leaves the editor as it is; if saving fails (or `Save As` is cancelled) the
editor stays open and the message explains what happened. A text save encodes
with the tab's `Charset File` and **fails, leaving the target untouched**, when
a character cannot be represented (it is never replaced by `?`); a save follows
a symlink to the file it points to. The window `X` closes
the whole application and asks once per modified tab (`No` discards, `Esc`
stays); use `Ctrl+Q` or `File > Quit` for the same choice from the keyboard.

`F4` does nothing: leaving with unsaved changes is `Ctrl+W` or the `CANCEL`
command.

### Mouse and text selection

In the data area:

- `Settings > Selection` chooses how a selection is built: `Block` (default,
  the same columns on every selected row, mainframe-style) or `Text` (the
  standard text-editor stream: from the anchor to the caret, first and last row
  partial). The mode applies to `Shift+arrows` and to mouse dragging; switching
  mode converts an active selection to the new kind, keeping the same anchor
  and endpoints (the next `Shift+arrow` continues in the new model).
- `Shift+arrows` selects (`Esc` clears it). Anchor and cursor are **caret
  boundaries**, like a PC text editor: `Shift+Right` on the first character of a
  word selects only that character and leaves the cursor on the next cell,
  `Shift+Left` selects the previous character, and a vertical `Shift+Down`/
  `Shift+Up` is a real one-column block (in `Text` mode it selects the rest of
  the line plus the start of the next). The selection
  is anchored to the file cells: scrolling (keys or mouse wheel, vertical or
  horizontal) never changes or clears it, it simply moves with the text and may
  leave the window; `Ctrl+C`/`Ctrl+X` still use it. After a scroll the cursor
  is over another cell, so the next `Shift+arrow` starts a new selection
  instead of stretching the old one.
- The mouse wheel scrolls the text by **three data rows per notch** (positive =
  down), like a fine `F7`/`F8`: the cursor stays on its screen cell and hidden
  rows are skipped. The amount is fixed and independent of `Scroll ===>`; only
  vertical, and the wheel is ignored while the keyboard is locked.
- A double click selects the word under the cursor (the cursor moves to the
  start of the word). Dragging with the left button selects from the press
  cell: the cell under the mouse is always included, the cursor stops on the
  following cell going forward and on the mouse cell going back.
- **The middle button pastes** at the cell under the pointer: the cursor moves
  there and the text is inserted exactly like `Ctrl+V`, so the overwrite mode,
  the pending `I` row and the fixed-record limits below still apply. On Unix
  the pasted text is the X11 **PRIMARY** selection, falling back to the system
  clipboard when PRIMARY is empty and then to the internal clipboard; `Ctrl+V`
  still reads only the system clipboard. Every active selection made in the
  editor (a left-button drag on release, double click, `Shift+arrow`/word/line
  edges, `Ctrl+A`) is published to PRIMARY automatically (up to the 8 MiB copy
  limit), so it can be pasted back with the middle button or into another X11
  application; clearing the selection leaves PRIMARY untouched, while
  `Ctrl+C`/`Ctrl+X` update the system clipboard, not PRIMARY. Outside the data
  area (prefix, markers, virtual rows) the middle button does nothing.
- `Ctrl+C` copies, `Ctrl+X` cuts (clears the cells), `Ctrl+V` pastes in
  overwrite mode (extending the file). The system clipboard is used both ways,
  with an internal fallback; cut/paste are undoable. When the paste starts on a
  pending `I` row the whole pasted block stays **pending** (yellow, no line
  numbers) and `Enter` consolidates every pasted row and opens the next pending
  row below the block.
- `Ctrl+A` (`Edit > Select All`) selects the whole file, columns beyond the
  terminal width included: the highlight and the copy reach the longest row.
  Trailing spaces are not selected, so the copied rows stop at their last
  written character; with fixed records (`--lrecl`) the rectangle covers the
  whole LRECL, padding included. A selection over 8 MiB is refused with
  `Selection too large`.
- The selection holds **file columns**: with horizontal scrolling the
  highlighted block moves with the text, so the copied/cut cells are always the
  file cells, even when they are not visible.
- `Ctrl+Home` goes to the first non-blank character of the row; `Ctrl+End` goes
  **just after the last character** (trailing blanks included).
  `Ctrl+Right`/`Ctrl+Left` go to the start of the next/current-or-previous word.
  With `Shift` the selection extends to the new cell
  (`Shift+Ctrl+Right` = to the start of the next word, `Shift+Ctrl+End` = to
  after the last character, and so on).
- What counts as a word depends on the language (`Language`): with `Off` it is
  the regular-expression `\w` (letters, digits, `_`); each language adds the
  punctuation its names allow — COBOL the hyphen (`W-DT-OGGI-MM` is one word),
  JCL the dots of datasets, Java/C the `$`, CSS/Properties/YAML the hyphen of
  keys, XML/HTML `-`, `:` and the dot.
- The `FIND` highlight is distinct from the selection: `FIND` does
  not create a selection, does not clear a custom one, and disappears on
  arrows/click/typing (`Esc`); it survives scrolling.

## Menus

| Menu | Items |
|---|---|
| `File` | New Window, New Tab, Open..., Open Recent, Open Special..., Save, Save As..., End, Cancel, Quit |
| `Edit` | Undo, Redo, Cut, Copy, Paste, Select All |
| `Settings` | Keyboard (`PC`/`HOST`), Screen (3270 models and forced `CxR` sizes), Fonts (monospaced fonts, live preview, size 12-26), Antialias (`Off`/`HRGB`/`GASP`), Selection (`Block`/`Text`), Charset Hex, Charset File |
| `Language` | Auto, Off, and the supported languages |
| `Help` | Keys (F1), Line commands, Primary commands, Primary extensions, About |

`File > New Window` starts an independent process with an empty buffer.
`File > New Tab` (`Ctrl+T`) opens an empty tab in the same window; a `+` cell
after the last tab does the same. `Open...` loads a file in a **new tab**,
except when this tab shows no file at all (launched without arguments, or a
fresh empty tab): then the file is loaded here, so no empty terminal is left
behind. Dragging files from the file manager behaves like `Open...`: the first
file goes into the active tab if it is empty and
unmodified, the others open one tab each. `Open Special...` uses the same
tab rule with a one-line chooser carrying `Fixed`, `LRECL`, `View` and
`Charset`. Without `Fixed` the combo is the `Charset File` list, the chosen
charset is used to read and write that tab, and a single-byte non-one-to-one
choice gets a status-bar warning. With `Fixed` the file is read as records of
`LRECL` bytes (default 80, valid range 1..32760) and the combo keeps only
single-byte **one-to-one**
charsets from `Charset File` + `Charset Hex`, replacing an EBCDIC base with its
`-B` variant; reading and writing use the same charset. A chosen charset
missing from the saved lists becomes a selected temporary entry for that tab,
never saved. `File > Open Recent` lists the last ten files opened for EDIT (the
newest on top; VIEWs are not recorded), one item per file labelled
`name [directory] charset` — with the record length appended to the directory
for fixed records, e.g. `data.bin [/tmp:250] IBM1047`. Clicking an item
reopens it with the stored charset and LRECL through the `Open Special` rules,
so the format survives. The list is shared by all windows, refreshed when the
menu opens; a file that no longer exists is dropped at once, while one that is
temporarily unreadable (an offline mount) is only hidden, and entries not
opened for more than 90 days expire. The submenu is disabled when empty;
`Clear List` (last item, after a separator) empties it for every window. `End`,
`Cancel` and the close icon
of a tab close that tab; the last one closes the application.

Opening a file that is already open in another tab of the same window in the
same mode is an error: the editor reports it and switches to that tab (`EDIT`
to the `EDIT` tab, `VIEW` to the `VIEW` tab). A `VIEW` of a file that is open
for **EDIT** is allowed and opens a new read-only tab, with a warning in the
status line; the same file can therefore be edited and viewed at the same
time, and an `EDIT` of a file shown in `VIEW` opens the editable copy. A file
already open for EDIT in **another window** (another process) is
detected through the per-user registry under `~/.mvsedit/open`: the editor asks
before opening a second editable copy (`Open Anyway` / `Cancel`, default
`Cancel`). While a file is open the editor checks it on disk every two seconds:
if it was changed or deleted outside the editor, a dialog offers `Reload`,
`Compare`, `Keep`, `Save As...` and `Cancel`. `Reload` replaces the tab content
with the file on disk, keeping the cursor position, the tab format
(text/fixed/VIEW) and its charsets; when the tab has unsaved changes the button
says `Reload (discard changes)`, so it is clear that the reload loses them.
`Compare` opens a read-only unified diff
between the editor content and the file on disk (line numbers, added/removed
counts, `Esc` closes) and then asks again — comparing never resolves the
conflict by itself. `Keep` accepts the current disk state so that `SAVE` writes
over it, but a further external change asks again; `Cancel` accepts nothing,
so the conflict stays pending and the next `SAVE` asks again. Nothing is ever overwritten
or reloaded silently: `SAVE` re-checks the file first, so a change the monitor
missed still opens the dialog instead of destroying it.

`Settings > Fonts` opens the system font chooser with the installed monospaced
fonts and a live preview; `Apply` shows immediately, `OK` confirms, `Cancel`
restores. Only the size follows the terminal font: the menu bar and the
drop-down menus keep the interface font and colours.

`Settings > Charset Hex` and `Settings > Charset File` are described in
[Character sets](#character-sets).

## Localization

The popup dialogs — confirmations, the LRECL field, the charset picker, the
font chooser, the five Help pages and the native file dialogs — are localized
through Java resource bundles. `mvsedit.properties` holds the English base text
and `mvsedit_it.properties` the Italian translation; the language follows the
JVM locale (`-Duser.language=it` for Italian), with English as the fallback.
Menus, command names and status-bar messages stay in English, like the
mainframe panel.

## Editing

Typing in the data area modifies the file. `Backspace`/`Delete` erase,
`Insert` toggles insert/overwrite, `Ctrl+Z`/`Ctrl+Shift+Z` undo/redo (typing and
cut/paste; the `Edit` menu has the same entries). With an active selection
`Delete`/`Backspace` remove the selected text for real: in `Block` mode the
rest of each row shifts left (rows may get shorter), in `Text` mode the last
row's tail is joined to the first and the middle rows disappear; on fixed
records a merge that would exceed LRECL is refused. `Ctrl+X` remains the ISPF
cut: it copies and blanks the cells, never moving text or deleting rows.

`SAVE` writes the rows (the status bar shows `| Saving name NN%`, refreshed
every 250 ms for both memory and disk edits), `END`/`F3` closes (a modified file
asks whether to save first, `Yes` being the default; `No` exits discarding the
changes), `CANCEL`/`Ctrl+W` closes discarding changes (with confirmation).

### Line commands (prefix)

Type a command in the six-cell prefix field and press `Enter`. Counts and
blocks are supported (`C3`, `I5`, `CC..CC`, `MM..MM`, ...).

| Command | Meaning |
|---|---|
| `I[n]` | insert `n` rows (one without a number) |
| `D[n]` | delete `n` rows |
| `DD..DD` | delete the block between the two marks |
| `C[n]` / `CC..CC` | copy `n` rows / the block |
| `M[n]` / `MM..MM` | move `n` rows / the block |
| `A[n]` / `B[n]` | copy/move after / before the marked row, repeated `n` times |
| `O[n]` / `OO..OO` | overlay onto `n` rows / the block |
| `R[n]` / `RR[n]` | repeat the row / the block `n` times immediately after |
| `X` / `XX..XX` | exclude rows from the display |
| `S` / `SS..SS` | show excluded rows |
| `F` / `L[n]` | show the first / last `n` rows of an excluded group |
| `UC[n]` / `UCC` / `UCUC` | upper case `n` rows, or the block between two marks |
| `LC[n]` / `LCC` / `LCLC` | lower case `n` rows, or the block between two marks |
| `<` / `>` / `<<` / `>>` | data shift left/right (body only) |
| `(` / `)` / `((` / `))` | column shift left/right (whole window) |
| `TE[n]` | text entry area below the row |
| `TF[n]` | text flow: re-flow the paragraph to column `n` |
| `TS[n]` | text split at the cursor column |
| `COLS` | insert a virtual `=COLS>` ruler row above |
| `BNDS`/`BOUNDS` | insert a virtual `=BNDS>` boundary row above |
| `TABS`/`TAB` | insert a virtual `=TABS>` tab-definition row above |
| `HX` / `HXX` | show the row/block in hexadecimal |
| `MASK` | insert a virtual `=MASK>` mask-definition row above |
| `.label` | set a label on the row |

Rules worth knowing:

- `R[n]` repeats the row immediately after it; `RR[n]` repeats the block
  between the two `RR` marks after the last row. `R`/`RR` only repeat: they are
  not a source for `A`/`B`/`O` (as in ISPF, `CC`/`MM` do the copying/moving).
- A lone `DD` waits for its second mark (like `CC`/`MM`): the first `Enter`
  keeps it in the prefix area, so the block also works when the two marks are
  screens apart (after `F7`/`F8`, `LOCATE`, `FIND`). Use `D` to delete a single
  row; a block of millions of rows is removed in bulk, and when it is too large
  for the undo history the status bar says `- too large for UNDO` (the check
  covers the bytes of the pre-images too, not only the row count).
- `A` = after, `B` = before, `O` = overlay. `A[n]`/`B[n]` insert the whole
  block `n` times; `O[n]` overlays `n` receiving rows; `OO..OO` overlays the
  block between the marks. Overlay behaves like ISPF: only the **empty cells**
  of the receiving rows are filled from the corresponding source columns, the
  existing text is never overwritten, and the operation works only inside the
  current `BOUNDS`. If there are more receiving rows the source repeats; if
  there are fewer, the excess source rows are not overlaid.
- The `Top of Data` marker accepts `I[n]` (insert before row 1) and `TE[n]`
  (text-entry area at the top, a bare `TE` fills the visible rows); both close
  the pending block still open. `A` on `Top of Data` is a copy/move target
  (after the top), and `B` on `Bottom of Data` is a target before the last row;
  no insert command is accepted on `Bottom of Data`.
- `UC[n]`/`LC[n]` convert the marked row (with `n`, the row and the following
  `n-1` rows). `UCC`/`UCUC` and `LCC`/`LCLC` are **block** commands: type the
  mark on the first and on the last row of the block and the whole inclusive
  block is converted on `Enter`; the two spellings are equivalent and can be
  mixed. A lone block mark waits for its partner, like `CC`/`DD`, so the block
  also works after `F7`/`F8`, `LOCATE` or `FIND`.
- `<`/`>` shift only the body of the statement (after the label, before an
  inline comment), leaving label and comments in place. The body moves rigidly
  (internal blanks are never changed) and a comment-only row never moves. Only
  the part inside `BOUNDS` participates. Right shift with no room in the bound
  marks the row `==ERR>`; a left shift stops at the left bound and can be
  partial (`==ERR>` says so).
- `(`/`)` shift the whole bound window and drop the characters that leave the
  opposite bound (they can cut text).
- Excluded rows collapse into a dashed `N Line(s) not Displayed` placeholder
  (one per group). The placeholder is a cursor stop: its six left cells are a
  line-command field with the same rules as the prefix; the message on the
  right is protected. A command typed on the placeholder applies to the whole
  hidden group (`D` deletes every row in the group, `S`/`SS` show it, `F[n]`/
  `L[n]` show its first/last `n` rows, `C`/`M` become `C[n]`/`M[n]`, `R[n]`
  becomes `RR[n]`, `UC`/`LC` (and the `UCC`/`LCC` block forms) and `<n`/`>n`
  repeat per row, `A`/`B`/`O` target the
  group; `I`, `TE`/`TF`/`TS`, `COLS`, `MASK`, `TABS`, `BOUNDS` and labels are
  refused with a red message).
- A line command waiting for its partner/target (`C/CC/M/MM` without
  `A/B/O`, `A/B/O/OO` without a source, unclosed `RR`/`SS`/`<<`/`>>`/`OO`
  blocks, a lone `UCC`/`LCC` mark) stays marked after `Enter`: the red `MOVE/COPY pending` warning
  appears (or `No source for A/B/O target` / `Incomplete ... block - mark two
  lines`) and the next row that completes the command executes it. In this
  state `FIND`/`LOCATE` work but `CHANGE` is refused
  (`CHANGE not allowed while MOVE/COPY pending`). `RESET` (any form) or `Esc`
  twice clears the pending marks.
- A line command typed in the prefix stays exactly where it was written: moving
  the cursor with the arrows, `TAB` or the mouse does not change its layout.
  It is right-aligned (like a 3270 field) only when `Enter` or a PF key closes
  the typing phase; that is also when the pending commands are executed. The
  writable fields of `Top of Data`, `Bottom of Data`, of the excluded-lines
  message rows and of the `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows follow the
  same rule. A
  blank prefix cell is not a command: typing a space or erasing a command to
  blanks drops it, so it never reports an invalid prefix nor blocks the other
  line commands.
- `I`, `X`/`XX`, `S`/`SS`, `COLS`, `MASK`, `TABS`, `BOUNDS`, `HX` are
  display-only where applicable: they never write to the file and never set
  the modified marker.
- A single `I` (no count) leaves the inserted row **pending**: six red
  apostrophes appear instead of the row number. With software tabs defined the
  caret starts on the first tab and every `Enter` moves it to the next tab of
  the same pending row (no wrap-around); only `Enter` on the last tab turns the
  row into a normal row (creating another pending row below) or, when nothing
  was typed, removes it and closes the sequence. Without tabs, typing on the
  row and pressing `Enter` turns it into a normal row at once; `Enter` on a
  never-typed pending row (empty, or still the mask template) removes it (an
  empty row is never inserted), while a typed space counts as content and keeps
  the row. `Enter` also
  handles the pending row when the caret has been moved to another line with the
  arrows: the row is committed or removed as if `Enter` were pressed on its last
  tab, and the caret stays on its own line. A new `I`, `I[n]`, `TS` or `TE`
  first closes the block still open, whichever it is (a bare `I`, an
  `I[n]`/`TS` batch or a `TE` area): the never-typed rows disappear, a row with
  text (a typed space included) becomes a normal row, and only then the new
  block starts. Only one pending block exists at a time. `I[n]` with `n>1`
  inserts `n` pending rows, and the first `Enter` removes the never-typed ones
  and turns the others into normal rows (no extra pending row is created); `I1`
  inserts a normal row. `RESET` closes a pending sequence. When the new pending
  row would fall below the screen, the text scrolls up one visible row at a
  time; hidden rows and the service rows (`=COLS>`, `=BNDS>`, `=TABS>`,
  `=MASK>`, hex) are taken into account.
- `TS[n]` splits the marked row at the cursor column and moves the second half
  to the next row, inserting `n` empty pending rows in between.
- `TE[n]` opens a text-entry area of `n` rows below the marked row: text wraps
  automatically at the right bound and `Enter` starts a new paragraph; `Enter`
  on a never-typed row closes the area and re-flows the paragraphs onto normal
  rows inside the `BOUNDS`. A row that holds only typed spaces counts as a
  paragraph: it becomes a real empty line instead of being discarded. A word
  split by the display wrap is reconnected (`ch` +
  `e` becomes `che`, not `ch e`) and the indentation before the left bound is
  kept on every flowed row. Opening a `TE` closes a `TE` area still open and,
  like a new `I`/`I[n]`/`TS`, any pending insert block (only one pending block
  at a time). The pending rows of `TE` (and of `I`/`I[n]`) are
  painted yellow until `Enter` makes them normal lines, then they take the
  highlighter colors.
- `TF[n]` re-flows the paragraph starting at the marked row (up to the first
  empty row, inside the `BOUNDS`) to final column `n` (default: the right
  bound).
- `COLS` inserts a virtual `=COLS>` ruler row **above** the marked row: a red
  label in the prefix and a white ruler in the data (column 5, 15, ... `+`;
  column 10, 20, ... the tens digit; otherwise `-`). It is not written to the
  file, scrolls with its row and is a cursor stop; `D` (`DELETE`/`DEL`) typed
  in its line-command field and confirmed with `Enter` removes the row, never
  the data line (the ruler itself is display-only), and `RESET` removes it too.
- `BNDS`/`BOUNDS` inserts a virtual `=BNDS>` row above the marked row with `<`
  on the left bound and `>` on the right bound (data columns, 1-based). It is
  not written to the file; the command toggles it, and the row is editable:
  typing `<` or `>` moves that bound to the column under the cursor, other
  characters are ignored. `<` must stay left of `>`. `D` (`DELETE`/`DEL`) typed
  in its line-command field and confirmed with `Enter` removes the row, never
  the data line (the bounds stay in the profile); `RESET` removes it too.
- `TABS`/`TAB` inserts a virtual `=TABS>` row above the marked row with the tab
  marks typed in its data area: `-` or `_` defines a software tab and `*` a
  hardware tab; a blank clears the mark under the cursor. Two or more
  consecutive software marks form a **software field**; `Enter` moves the
  caret to the first nonblank character of the next field (or to the start of
  the field when it is all blanks) even with tabs mode off; on the pending row
  of an `I` the tabs are visited left to right and the row is committed only
  after the last one. With tabs mode on
  (`TABS ON`), `Tab`/`Shift+Tab` move the caret one column right of the next/
  previous `*`. `D` (`DELETE`/`DEL`) typed in the line-command field of the row
  and confirmed with `Enter` removes the row, never the data line. The
  definitions live in the session profile: the row is not written to the file,
  `D`/`RESET` hide it but the marks are kept, so showing it again restores
  them. The clone has no attribute bytes, so `TABS STD` and `TABS ALL` differ
  only in the message and in `PROFILE`; the logical tab character is not used.
  `TABS ON|OFF|STD|ALL` on the command line sets the mode (the last operand
  wins; the default is `TABS ON STD`).
- `MASK` inserts a virtual `=MASK>` row above the marked row, with the mask
  typed in its data area. `Enter` confirms the text as the mask of the session;
  the mask is applied to every line created by `I`/`I[n]` (and to the first line
  of an empty data set), to the rows of a `TE` text-entry area and to the rows
  of a `TS` text split (the moved tail keeps its columns over the mask). After
  an insert the caret goes to the first non-blank character of the mask, ready
  to type over it. With `I` every continuation row is pre-filled with the mask
  too; `Enter` on a row that still holds only the mask (or was erased to
  blanks) removes it and ends the insert, while `Enter` after the row was
  modified keeps it and opens the next masked row. `D` (`DELETE`/`DEL`) typed in the line-command field and
  confirmed with `Enter` removes the row, never the data line; without `Enter`
  the pending text is discarded and the previous mask stays. The mask lives in
  the session profile: the row is never written to the file, and `D`/`RESET`
  hide it but keep the definition. Only one `=MASK>` row is shown at a time.
- `HX`/`HXX` show hexadecimal rows under the marked row/block; see
  [Hexadecimal display](#hexadecimal-display).

Labels: `.NAME` in the prefix sets a label; `LOCATE .NAME` (or `L .NAME`) goes
to it. `.ZFIRST`/`.ZLAST` are virtual system labels for the first/last data
row and work in every command that accepts labels.

### Virtual rows and BOUNDS

`BOUNDS a b` on the command line sets the left/right data columns used by
`FIND`, `CHANGE`, the shifts and `SORT`; `BOUNDS *` (or `MAX`) is the whole
record; without operands it reports the current value. The default is
`1 LRECL`. `BOUNDS`/`BNDS`/`BND`/`BOU` in the prefix inserts the editable
`=BNDS>` row described above.

`LRECL n` sets the record width (the maximum characters per line), exactly like
the double click on the status-bar label: `1 <= n <= 2147483647`, otherwise the
command is refused with a message on the status bar. Without an operand it
reports the current width. In fixed-record mode (`--lrecl`, EDIT or VIEW) the
width is a file attribute and cannot be changed.

`MODEL n|CxR` changes the terminal size while the editor is running, with the
same values as the `--model` option: a 3270 model number (`2` = 80x24,
`3` = 80x32, `4` = 80x43, `5` = 132x27) or a custom size such as `100x40`
(40..255 columns, 12..64 rows). Without an operand it reports the current size;
an invalid value keeps the screen and shows a red message. The chosen geometry
is remembered across sessions and the `Settings > Screen` submenu follows it:
next to the four models it shows **one** custom entry (the current `CxR` size),
which disappears as soon as a standard model is selected.

`START [FB [n]] [charset]` opens a new empty tab in the current window (the
same as `File > New Tab`, but with a chosen format). The syntax is
`START ([FV]B? (n)?)? (charset)?`: without operands the new tab inherits the
charset, the LRECL and the fixed-record format of the current tab. `V`/`VB`
make a text tab with LRECL `n` (80 when omitted) and `F`/`FB` a fixed-record tab
whose LRECL becomes a file attribute that cannot be changed later (80 when
omitted, valid range 1..32760); the `B` suffix has no effect (it comes from the mainframe file
definition syntax). A charset alone keeps the format and the LRECL of the
current tab. The explicit charset follows the rules of the format: for text it
must be a `Charset File` charset (no EBCDIC, UTF-16 or stateful charsets), for
fixed records it must be single-byte and one-to-one (a group-A EBCDIC base
becomes its `-B` variant). The inherited charset is revalidated the same way, so
`START F` inside a UTF-8 tab is refused with a red status message instead of
opening a fixed tab with an unusable charset. Examples: `START`,
`START V 80`, `START FB 1024 ibm1047`.

`EDIT [path] [V|VB|F|FB][n] [CHARSET name]` opens another file in this window,
like the nested ISPF session (the tab bar is the session stack); `VIEW` does the
same in read-only mode. The format follows `START`: without it the file is
text, `V`/`VB` force text and `F`/`FB` fixed records, with LRECL 80 when the
number is omitted. The number can be attached or separate (`F1024`, `F 1024`)
and the `B` suffix has no effect. For text the number is accepted for symmetry;
the width still follows the longest line. A format token with digits is always
a format; a lone `F`/`V`/`FB`/`VB` is a file name unless another operand is
present, so a file called `f80` needs `EDIT 'f80'` (or `./f80`). Without a
path, or with a directory, the `Open Special` panel starts there (the active
tab's directory, the home when the tab is empty); `View` is preselected for
`VIEW` and `Fixed`/LRECL for `F`/`FB`. A relative path starts from the active
tab's directory, `~`/`~/...` expand to the home, and spaces need quotes:
`EDIT 'my dir/my file.txt'`. The charset follows the resulting format: text
accepts `Charset File` charsets only (no EBCDIC, UTF-16 or stateful charsets);
fixed records require a single-byte one-to-one charset (a group-A EBCDIC base
becomes its `-B` variant). Without `CHARSET` the inherited charset is
revalidated: for text the active tab's charset when still valid, otherwise
`Charset File`; for fixed a fixed tab's read charset, otherwise `Charset File`.
An invalid inherited charset is an error, never a silent fallback. A missing
file is a red message and opens no tab; an empty clean tab is replaced,
otherwise a new tab is added. The same file cannot be open twice in the same
mode: a second `EDIT` or `VIEW` is an error and switches to that tab. A `VIEW`
of a file already open for `EDIT` is allowed: it opens a new read-only tab with
a warning.

`COMPARE [path]` shows a read-only unified diff between the current tab and a
file, using the tab's format and read charset: a text tab reads the file as
text, a fixed-record tab reads records of the same LRECL (trailing `0x00`
stripped). Without a path a file chooser opens. The window uses the terminal
font, is selectable and closes with `Esc`; a missing or unreadable file, or one
too large for a line-by-line diff, only produces a status message. `COMPARE`
never changes the buffer or the file.

`COPY [path] [AFTER|BEFORE label] [CHARSET name]` copies a file **into** the
current tab, like the ISPF `COPY`: the destination is the labeled line or the
`A`/`B` line commands, and an empty tab needs none. Without a path a file
chooser opens. The file is read as text with the tab's read charset or the
explicit `CHARSET`; in a fixed-record tab a single source line longer than the
LRECL refuses the whole command (nothing is truncated). `COPY` is refused in
VIEW and is a single undo step.

`CREATE [path] [labela labelb] [CHARSET name]` writes the selected rows to a
file and fails when the file already exists; `REPLACE` overwrites it (or
creates it). The selection is the label range, the `C`/`CC` or `M`/`MM` marked
rows, or the whole buffer when there is neither (like `CUT`); `M` moves the
rows, which are removed only after a successful write. Without a path the Save
dialog opens. The current file, a file open for EDIT in another tab and one
open for EDIT in another window are refused (name another file, or use SAVE /
SAVE AS). A text tab writes text lines with the tab's Charset File or the
explicit `CHARSET`; a fixed-record tab writes LRECL-byte records and a row
longer than LRECL refuses the whole command. The write is atomic, so a failure
leaves the target untouched. In VIEW `C`/`CC`, a label range and the whole
buffer are accepted (`M`/`MM` are refused).

A tab that is not bound to a file yet (`noname`) takes the new name when the
whole buffer is written (no labels, no line commands): the tab label, the
window title, `Ctrl+S` and the name proposed by `Save As` all use the target.
The buffer becomes clean (the disk holds exactly its content) without losing
the undo history, and the charset used by an explicit `CHARSET` becomes the tab
`Charset File`, so a later save keeps the same encoding. A tab that already
edits a file is never renamed by `CREATE`/`REPLACE`, and a partial selection
does not bind either (a later `SAVE` would overwrite the file with content it
does not contain).

## Primary commands

Type on the `Command ===>` line and press `Enter`:

`FIND`, `CHANGE`, `EXCLUDE`, `FLIP`, `SHOW`, `HIDE`, `LOCATE`, `UP`, `DOWN`,
`LEFT`, `RIGHT`, `TOP`, `BOTTOM`, `RESET`, `DELETE`/`DEL`, `SORT`, `TRIM`,
`LABEL`, `CAPS`, `NUM`, `BOUNDS`, `LRECL`, `MODEL`, `START`, `EDIT`, `VIEW`,
`LOCK`, `UNLOCK`, `COMPARE`, `COPY`, `CREATE`, `REPLACE`, `COLS`, `RENUM`,
`HEX`, `NULLS`, `TABS`, `PROFILE`, `UNDO`, `REDO`, `SAVE`, `END`, `CANCEL`,
`CUT`, `PASTE`, `RETRIEVE`, `TREE`, `JTREE`, `STRUCT`, `STRUCTURE`, `HELP`,
`HILITE`.

The Help menu splits this reference in two pages: `Help > Primary commands`
holds the ISPF commands and `Help > Primary extensions` the clone extensions
and the deliberate differences.

`TREE`, `JTREE`, `STRUCT`/`STRUCTURE`, `TRIM`, `LOCK`/`UNLOCK`, `LRECL`,
`MODEL` and `START` are **clone extensions**, not ISPF primary commands;
`HEX RW`/`HEX RO` and the `NULLS ON|OFF` meaning also differ from ISPF (see
[Known limits and deliberate differences from
ISPF](#known-limits-and-deliberate-differences-from-ispf)).

`MOVE` is recognised but not applicable locally; `COPY`, `CREATE` and
`REPLACE` are described above.

### Several commands on one line

A clone extension lets you chain primary commands on the `Command ===>` line,
separated by a semicolon:

```
X ALL; F FOO ALL
```

The commands run left to right on the same buffer, and the status line shows
the message of the command that ran last. The sequence **stops at the first
command that fails** (invalid command or operand, a VIEW refusal) and at a
command that opens a window or switches tab: `TREE`, `JTREE`, `STRUCT`,
`STRUCTURE`, `HELP`, `MODEL`, `START`, `EDIT`, `VIEW`, `COMPARE`, `END`,
`CANCEL`. The pending line commands run once, before the first command.

A semicolon inside a quoted operand is part of the operand, not a separator:
`FIND 'A;B'`, `EDIT 'dir;1/file.txt'`. Empty segments are ignored, so a
trailing `;` is harmless. The history keeps the whole line, so `RETRIEVE` and
`=` give the sequence back as it was typed.

### FIND

```
FIND string [.labela .labelb] [NEXT|ALL|FIRST|LAST|PREV]
                            [CHARS|PREFIX|SUFFIX|WORD] [X|NX]
                            [start_col | left_col right_col]
```

- Operands may appear in any position, even before the string (`FIND ALL MIMIC`
  searches for `MIMIC`). Keywords (`NEXT ALL FIRST LAST PREV CHARS PREFIX PRE
  SUFFIX SUF WORD CHAR X NX`) are always operands; to search for one as text,
  quote it (`FIND 'ALL'`). The first non-operand token is the string; an extra
  non-operand token gives `Invalid FIND operand`.
- String forms (the type letter may precede or follow the quotes):

  | Form | Meaning |
  |---|---|
  | `text` / `'text'` | case-insensitive search (default) |
  | `C'text'` | exact search, case-sensitive |
  | `X'hex'` | bytes, decoded with `Settings > Charset Hex` |
  | `P'picture'` | picture string (see below) |
  | `R'expr'` | Java regular expression, case-insensitive |
  | `RC'expr'` | Java regular expression, case-sensitive |

- `X'..'`: `X'40'` is a blank in `IBM037`/`IBM280`/`IBM1047` and `@` in
  `ISO-8859-1`; a byte that does not exist in the chosen charset is an error.
  Changing the charset also applies to `RFIND`.
- Picture strings: each position is a class — `=` any, `¬` not blank, `.`
  non-displayable, `#` digit 0-9, `-` not a digit, `@` letter, `<` lowercase,
  `>` uppercase, `$` non-alphanumeric; any other character stands for itself.
  The match length is the picture length.
- Regular expressions support `. * ? + | \ [] [^] {m} {m,u} {m,} ()` and can
  match a variable length; the whole match must fit the column window and the
  `BOUNDS`. An invalid expression gives `Invalid regular expression`; a regex
  is not allowed as `CHANGE` string2, but a text or `C'..'` string2 can
  reference its capture groups (`$1`, `$2`, ...) as described under `CHANGE`.
- Direction: a new command starts from the top (`NEXT`, default, `FIRST`) or
  from the bottom (`PREV`, `LAST`). `ALL` counts every occurrence and positions
  on the first. `RFIND`/`F5`/`=` continue from the cursor in the original
  direction; at the end they say `Bottom of data reached`/`Top of data
  reached`, and the next press restarts from the opposite end. `RESET FIND`
  turns the FIND highlight off (a pending `CHANGE` mark too): the search stays
  available to `RFIND`, and the next `FIND`/`F5`/`F6` lights it again.
- The highlight follows its text: inserting or deleting rows above the found
  line moves the mark to the new position (it disappears if that line is
  deleted).
- If the found row is already visible the cursor moves without scrolling;
  otherwise the text scrolls so that the found row becomes the second visible
  data row. This holds for `FIND`, `FIND ALL`, `CHANGE`/`RCHANGE` and
  `EXCLUDE`.
- Long scans announce themselves at once in the status bar
  (`FIND: | 12% (240000/2000000 lines)`) and update every 250 ms with a spinner,
  the percentage and, for `ALL`, the occurrences found/changed. At the end the
  usual result message returns.
- `Esc` stops a long `FIND`/`FIND ALL`/`CHANGE`/`CHANGE ALL`/`EXCLUDE ALL` at
  the next 1000-row check: the rows already read stay (a partial `CHANGE ALL`
  keeps the replacements already made) and the status bar says it was
  interrupted, for example `1000 occurrences changed (interrupted)`. Keys typed
  during the scan are ignored; only `Esc` is read.
- `PREFIX`/`SUFFIX`/`WORD` constrain the start or end of the word (a delimiter
  is any non-alphanumeric character); `CHARS` is the default.
- `X`/`NX` search only excluded/non-excluded rows; a found row becomes visible.
- Columns: one number = the string must start there; two numbers = a window
  `left right` in which the whole match must fall (the `BOUNDS` remain the
  tighter constraint). `3,72` is also accepted.
- `*` as the string repeats the last search string; without a previous search
  it says `No previous search string`. `FIND ALL` (or `FIND X`) with no string
  reuses the last one.
- Range: `.labela .labelb` on labelled rows; a single label extends to
  `.ZLAST`. A missing label gives `Label .X not found`.
- `EXCLUDE` and `SHOW` use the same syntax as `FIND`. `EXCLUDE ALL` (`X ALL`,
  `EXC ALL`, ...) needs no string: it hides every row (or the labelled range),
  as in ISPF. To search for the literal word `ALL`, quote it (`X C'ALL'`).
  `EXCLUDE` skips already excluded rows; `FIND` also searches them and every
  hit becomes visible, so a `CHANGE ALL` on excluded rows reveals them as it
  replaces.
- After an `EXCLUDE`, `F5`/`=` stay in exclusion mode and hide the next
  occurrence; the search resumes just after the hidden row. A `FIND`, `CHANGE`
  or `SHOW` (whole file) closes the exclusion chain and `F5` returns to
  searching.
- `RESET X`/`RESET EXCLUDED` shows the excluded rows again (`N reset`), like
  `RESET` without operands (which also clears `=COLS>` rows and `==CHG>`/
  `==ERR>` flags). The operands can be combined in any order and take an
  inclusive range of two labels or two line numbers; see the `RESET` entry
  below.
- `HIDE` (`HIDE EXCLUDE`, `HIDE EXCLUDED`, `HIDE EXC`, `HIDE EX`, `HIDE X`)
  removes the `N Line(s) not Displayed` message rows from the display: the rows
  stay excluded, and the line-number field of the line above each hidden run is
  underlined instead; a hidden run at the very top underlines the
  `Top of Data` marker. `RESET HIDE` redisplays the messages. The display mode
  is session state (not persisted) and is allowed in VIEW.
- `F5` first executes a command still on the command line (as in ISPF): with
  `CHANGE X Y` typed but not yet entered, `F5` locates the first `X` without
  changing it (red mark, `change pending`, the command line is consumed), then
  `F6` replaces it and another `F5` moves on. The consumed command is recorded
  like an entered one, so `F12`/`RETRIEVE` and `=` propose it again.

### CHANGE

```
CHANGE string1 string2 [.labela .labelb] [NEXT|ALL|FIRST|LAST|PREV]
                        [CHARS|PREFIX|SUFFIX|WORD] [X|NX]
                        [start_col | left_col right_col]
```

Short forms `C`, `CHA`, `CHG`. Both strings may come before or after the
operands (`CHANGE ALL XYZ ABC`). `string2` is decoded like `string1`
(`C'..'`, `X'..'`, `''` deletes the match); a keyword as `string2` must be
quoted.

- `Enter` replaces the **first** occurrence immediately: the cursor goes to the
  end of the new text, the changed text stays highlighted and the row becomes
  dirty (undoable). The change chain stays armed.
- `F5` (chain armed) locates the next occurrence without changing it, with a
  red mark and `Found at line N - change pending (F6 change, F5 next)`.
- `F6` (= `RCHANGE`) replaces the located target; without a pending target it
  repeats `CHANGE` on the next occurrence; with no chain it says
  `No change pending` in red. If the row changed after locating, `F6`
  re-locates before replacing.
- At the end of the data the `FIND` convention applies: first press reports
  `Bottom of data reached`, the next restarts from the top.
- The chain stays active until a `FIND`/`EXCLUDE`/`SHOW` arrives; `RESET FIND`
  turns the highlight off (the pending `CHANGE` mark included) and keeps the
  chain armed, so the next F5/F6 lights the next occurrence again.
- `CHANGE a b ALL` replaces every occurrence at once
  (`N occurrences changed`); each changed row gets a `==CHG>` flag instead of
  the row number, the cursor goes to the end of the first changed text, and the
  scan works on the original text (so a `string2` containing `string1` is not
  rewritten repeatedly). Rows that cannot be changed get `==ERR>`.
- `==CHG>`/`==ERR>` are session-only (never saved). `LOCATE CHG`/`LOCATE ERR`
  jumps to the first flagged row; `RESET CHANGE` and `RESET ERROR` clear their
  own flag, plain `RESET` clears both, and `RESET ALL` also removes the labels.
- `string2` may be a picture `P'..'` of the same length as `string1`: `=` copies
  the found character, `>` uppercases it, `<` lowercases it, other characters
  are literal. A regex is not allowed.
- When `string1` is a regular expression (`R'..'`/`RC'..'`) a text or `C'..'`
  `string2` may use its capture groups: `$1`..`$n` is group n (multi-digit
  numbers work), `$0` is the whole match and `$$` is a literal `$`. So
  `CHANGE R'(\d{4})-(\d{2})-(\d{2})' '$3/$2/$1'` rewrites `2026-12-13` as
  `13/12/2026`. A `$` followed by anything else (or ending the string) stays
  literal, so a path such as `C:\temp` or `$x` is safe, and `\3` is **not** a
  group reference. A group that did not participate in the match expands to
  nothing. A reference beyond the pattern's group count is an error before the
  buffer is touched (`Invalid replacement group $3 (the regular expression has
  2 groups)`). With a non-regex `string1`, `$1` is literal text as before;
  `X'..'` bytes and `P'..'` pictures are never expanded.
- Ranges, columns, `X`/`NX` and the word rule work as in `FIND`. Without
  `string2`: `CHANGE needs string1 and string2`.

### DELETE

```
DELETE | DEL [ALL] [labela labelb] [X | NX]
```

- `labela labelb` are inclusive; to delete a single row repeat the same label
  (`.A .A`). A single label is an error. `.ZFIRST`/`.ZLAST` are accepted, and as
  an extension row numbers may be used instead of labels (`DELETE 3 5`, even
  mixed: `DELETE .A 12`). The `labela-labelb` form is accepted too (`.A-.B`,
  `5-15`).
- Without a range the range would be the whole file (`.ZFIRST .ZLAST`), so
  `ALL` is required: `DELETE ALL` deletes everything, `DELETE ALL X` the
  excluded rows, `DELETE ALL .A .B NX` the non-excluded rows of the range. A
  bare `DELETE` is refused (`DELETE needs a range ... or ALL`).
- `X` deletes only excluded rows, `NX` only non-excluded ones; without `X`/`NX`
  every row of the range goes, excluded included. `X` and `NX` together are an
  error.
- `NEXT`, `FIRST`, `PREV`, `LAST` are not accepted (red error); a third operand
  is `Too many operands in DELETE`.
- Messages: `N deleted`. Unknown label, reversed range and row out of range are
  red errors that do not touch the buffer and create no undo step. If the
  `X`/`NX` filter finds nothing: `No lines to delete`, no change.
- All deleted rows are a single undo step; the remaining rows keep their flags
  (label, `==CHG>`, excluded) and the file stays modified. Blocked in VIEW.

### SORT

```
SORT [.ZFIRST | .ZLAST] [labela labelb] [X | NX] [field ...]
SORT [UNIQUE [FIRST|LAST]] [.ZFIRST | .ZLAST] [labela labelb] [field ...]
SORT [FIRSTDUP | LASTDUP | ALLDUPS | NODUPS] [.ZFIRST | .ZLAST]
     [labela labelb] [field ...]
SORT [...] [INCLUDE(cond) | OMIT(cond)] [...]
field := [A|D] start_col [end_col]
INREC/OUTREC := ( start_col,length | SEQNUM,width , ... )
cond := orExpr
orExpr := andExpr ( OR andExpr )*
andExpr := atom ( AND atom )*
atom := ( cond ) | start_col,length,op,'literal'
op := EQ | NE | LT | LE | GT | GE
```

- Without operands: one field = the whole part inside the `BOUNDS`, ascending;
  comparison byte by byte with the `Charset Hex` (single-byte), on the data
  inside the bounds.
- `A`/`D` = ascending/descending, written **before** the columns of its field;
  it is optional and a field without it is ascending, so
  `SORT 65 70 D 30 50` is two fields (65-70 ascending, 30-50 descending). A
  direction with no columns after it is an error (`SORT 65 70 A`).
- `start_col [end_col]` are data columns inside the bounds; without an end
  column the field reaches the right bound; with several fields both start and
  end are required, fields may not overlap, and at most five fields are
  allowed, compared in the order they are written (for example
  `SORT .A .B A 65 70 D 30 50` sorts by columns 65-70 ascending, then 30-50
  descending).
- `X` sorts only excluded rows, `NX` only non-excluded ones; without `X`/`NX`
  everything is sorted. `X`/`NX` are **not** accepted together with a filter
  (`UNIQUE`, `FIRSTDUP`, `LASTDUP`, `ALLDUPS`, `NODUPS`): the command is
  refused with `SORT <option> cannot be combined with X or NX` and the file
  stays untouched.
- `.ZFIRST`/`.ZLAST` = the whole file; `labela labelb` = the rows between the
  two labels.
- The collation always follows the `Charset Hex`, even with `HEX OFF`:
  `ISO-8859-1` gives `0` < `A`, while `IBM037` gives `A` < `0`. A
  character the charset cannot represent sorts after every representable
  character.
- The bounds matter: only the part of the row inside the bounds moves; columns
  outside stay where they are. With the default bounds (1..LRECL) the whole
  rows swap, as on the mainframe.
- Row flags (label, `==CHG>`, excluded) travel with the data.
- The sort is stable and `UNDO` restores the order. A range over the memory
  budget is sorted with an encrypted external merge: the rows are read in
  blocks, written to temporary runs in the swap directory and merged. In a
  file opened in **EDIT on disk** the piece table applies the resulting
  permutation lazily (nothing is copied row by row); in an **in-memory** tab
  the rows are reordered in place with the same merge, without converting the
  tab to EDIT on disk. Both paths discard the undo history and report
  `Sorted - too large for UNDO`; `Esc` interrupts the merge (`Sort interrupted`)
  and leaves the rows as they were. Only one external merge runs at a time in
  the swap directory: a second `SORT` reports `SORT: swap space busy (another
  SORT is running) - try again later` and changes nothing. The required space
  is checked on the rows that really take part in the sort and, when the final
  order lives on disk, on its file too; if the swap fills up during the merge
  the sort stops with `SORT: not enough swap space (disk full)` and the rows
  stay as they were.
- **`INCLUDE(...)` and `OMIT(...)` (reduced DFSORT extension)** filter the
  rows of the label range before `INREC`, sorting and the duplicate filters.
  The operand may appear anywhere among the `SORT` operands; only one is
  accepted (`Specify only one INCLUDE or OMIT`), and it cannot be combined
  with `X`/`NX` (`SORT INCLUDE cannot be combined with X or NX`) or used
  unless the whole record is inside the `BOUNDS` (`BOUNDS *`).
  - `INCLUDE(condition)` keeps the rows where the condition is true,
    `OMIT(condition)` drops them. The condition is a boolean expression:
    `OR` has lower precedence than `AND` (`AND` binds tighter), parentheses
    group, and there is no `NOT`. A comparison is
    `start_col,length,op,'literal'` with `op` one of `EQ`, `NE`, `LT`, `LE`,
    `GT`, `GE`. Keywords and operators are case-insensitive; spaces outside
    the quoted literal are ignored. There is no `COND` wrapper and no format
    token (`CH` is always implied, with the `Charset Hex`).
  - `start_col` and `length` are 1-based columns on the original record
    (`length > 0`, columns must fit the record or the command is refused
    before any change); a short field or a short row is blank-padded to
    `length`. The comparison is byte by byte with the same `Charset Hex`
    collation as the sort keys (even with `HEX OFF`).
  - The literal in single quotes preserves spaces, commas, parentheses and
    case; an apostrophe is written `''` and its length must equal `length`.
  - Only the rows of the selected label range are filtered; rows outside the
    range are not tested and stay untouched. Flags travel with the kept rows.
  - Every row omitted removes the whole range with its usual operation (one
    undo step on the small path), and the duplicate filters are not given an
    empty result to refuse. The status bar reports
    `Sorted - N row(s) removed (INCLUDE|OMIT)`; when a duplicate filter also
    removed rows its count is appended
    (` - M duplicate(s) removed` or ` - M row(s) removed (FIRSTDUP|...)`).
  - `INREC` runs on the kept rows only and sees them in original order:
    its `SEQNUM` numbers the kept rows `1..K` (not the omitted rows), then
    sorting, the duplicate filter and `OUTREC` (final row numbers) follow.
    `INREC` sequence overflow is checked against the kept count. `Esc`
    interrupts the condition scan with `Sort interrupted` before any change.
  - A small range is one undo step. The external merge (on disk or in
    memory) filters the rows while planning and generating the encrypted
    runs, so omitted rows never enter the runs, compacts the resulting order
    and reports ` - too large for UNDO`; fixed tabs keep their LRECL, text
    tabs change LRECL only through `INREC`/`OUTREC`.
- **`INREC(...)` and `OUTREC(...)` (reduced DFSORT extension)** rebuild a row
  from column groups and/or a zero-padded sequence number; the operand may
  appear anywhere among the `SORT` operands and spaces inside the parentheses
  are ignored. An item is `start_col,length` (1-based; columns may overlap) or
  `SEQNUM,width` (width 1..10, at most one per operand); groups are
  concatenated in written order, a short row is padded with blanks and
  `SEQNUM` starts at 1. Source columns must fit the source record length
  (`OUTREC` after `INREC` sees the `INREC` output), otherwise the command is
  refused before changing anything. `INREC` runs on **every row of the label
  range left by an `INCLUDE`/`OMIT` condition** in original order before
  sorting/filtering (its sequence is that original row number, or the kept-row
  rank `1..K` when a condition is present), requires the whole record in the
  `BOUNDS` (`BOUNDS *`) and its output width becomes the area sorted by
  default; sort fields refer to the `INREC` output. `OUTREC` runs after
  sorting/filtering on every row left in the range in final order (its
  sequence is the final row number, 1..M); without `INREC` the normal
  `BOUNDS` sort happens first, then `OUTREC` rebuilds the final rows.
  `X`/`NX` only choose who is reordered, not who is transformed; the
  duplicate filters see records after `INREC` and before `OUTREC`. Text tabs
  set the LRECL to the final output width; fixed tabs require every output to
  fit the LRECL (saved records are still zero-padded) and never change it.
  Sequence overflow (`SEQNUM` too narrow for the rows) is refused before any
  change; the in-memory/small path is one undo step, while the external merge
  applies both transforms lazily (on disk or in memory) and still reports
  ` - too large for UNDO`.
- **`UNIQUE` and the DFSORT duplicate options (clone extension)** filter the
  sorted rows by the same key (the sort fields, or the whole bounded area
  without fields):
  - `UNIQUE [FIRST|LAST]` keeps one row per distinct key: the first by default,
    the last with `LAST`. The status bar reports
    `Sorted - N duplicate(s) removed`.
  - `FIRSTDUP`, `LASTDUP`, `ALLDUPS` and `NODUPS` keep only the rows whose key
    is duplicated: `FIRSTDUP` the first row of each group, `LASTDUP` the last,
    `ALLDUPS` the whole block, `NODUPS` none of them, so only the keys that
    occur once survive. The status bar reports
    `Sorted - N row(s) removed (FIRSTDUP|LASTDUP|ALLDUPS|NODUPS)`. A result
    that would keep no row is refused (`SORT FIRSTDUP: no duplicate keys -
    nothing removed` for `FIRSTDUP`/`LASTDUP`/`ALLDUPS`, `SORT NODUPS: all
    records have duplicate keys - nothing removed` for `NODUPS`) and the file
    is left untouched.
  - One filter per command and `FIRST`/`LAST` are valid only with `UNIQUE`; the
    filter tokens may appear anywhere among the operands.
  - A filter needs the whole record inside the bounds (the default `BOUNDS *`):
    a removed row cannot keep columns outside the bounds, otherwise
    `SORT <option> needs the whole record in the bounds (BOUNDS *)`.
    It takes no `X`/`NX` (see above).
  - The filter is stable: `FIRST`/`LAST` follow the original order of the equal
    keys, even with `D`. When the range fits the memory budget it is one undo
    step; the external merge (on disk or in memory) applies the filter while
    merging and reports the same ` - too large for UNDO` suffix as a plain
    external `SORT`.

### TRIM

```
TRIM [labela labelb] [X | NX]
```

- Removes the trailing blanks (`0x20` only; tabs and other whitespace are not
  blanks of the model) from the text of the selected rows. Without operands it
  works on the whole file; a range is two labels (`.ZFIRST`/`.ZLAST` and
  `.ZF`/`.ZL` included) or two 1-based line numbers, and the hyphenated forms
  (`5-15`, `.A-.B`) are accepted. `X` limits it to the excluded rows, `NX` to
  the others.
- A row that is only blanks becomes empty; `NULLS ON` formal padding is not
  part of the text and is never touched.
- The whole command is one undo step. It first counts the rows that need a
  change, so `TRIM` with nothing to do reports `No trailing blanks` and does
  not open an undo step (a pending redo survives). Above 100,000 changed rows
  or about 64 MiB of undo pre-images the history is dropped and the status
  says `Trimmed N lines - too large for UNDO`.
- The status bar shows the progress; `Esc` stops the command. An interruption
  during the counting pass changes nothing (`Trim interrupted`), one during the
  applying pass keeps the rows already trimmed
  (`Trimmed N lines (interrupted)`).
- Refused on fixed-record files (`TRIM is incompatible with fixed records`)
  and in VIEW like the other editing commands. Row order and row flags are not
  changed, so pending `I[n]`/`TS`/`TE` blocks stay valid.

### FLIP

```
FLIP [.labela [.labelb]]
```

Without a range it flips the whole file; a single label flips only that row
(unlike `FIND`, where a single label opens a range). Labels may be written with
or without the dot; `.ZFIRST`/`.ZLAST` are accepted. Each row in the range
toggles between excluded and visible (`N lines flipped`): display only, never
sets the modified marker, no undo step. Unknown label or reversed range is a red
error and nothing changes.

### LOCATE and other useful commands

- `LOCATE .label` / `L .label` goes to a label; `LOCATE CHG` / `LOCATE ERR` to
  the first `==CHG>`/`==ERR>` row; `LOCATE` with a string uses the `FIND`
  result.
- `TOP`/`BOTTOM`, `UP`/`DOWN`/`LEFT`/`RIGHT` accept `MAX`; `UP MAX`/`DOWN MAX`
  go to the ends of the data.
- `RESET` / `RES` accepts `CHANGE`, `COMMAND`, `ERROR`, `EXCLUDED`, `FIND`,
  `HIDE`, `LABEL`, `SOURCE` (ignored), `SPECIAL` and `ALL` in any order, plus
  an inclusive range of two labels or two line numbers. Without operands it
  does everything except `LABEL`; `ALL` does everything, labels included.
  `CHANGE`/`ERROR` clear only their own flag, `COMMAND` drops the pending line
  commands, `EXCLUDED` shows the excluded rows, `FIND` only turns the highlight
  off, `HIDE` restores the excluded-lines messages, `LABEL` removes the labels
  and `SPECIAL` removes the `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows. It removes
  the rows but not the tab or mask definitions (they stay in the session
  profile).
- `CAPS ON|OFF` uppercases typed characters (a profile option). `NUM ON|OFF`
  (and its synonyms) is accepted for compatibility but has no effect: the line
  numbers are always shown. `PROFILE` reports `CAPS`, `BOUNDS`, `TABS`,
  `NULLS`, `HEX` (`display/edit`, e.g. `HEX OFF/RO`, `HEX ON/RW`,
  `HEX DATA/RO`) and `LRECL`.
  `NULLS ON|OFF` (session state, default `OFF`) shows the **formal padding**:
  the cells from the end of the text up to LRECL are painted as gray `•`
  (U+2022). Trailing spaces really stored in the line stay ordinary spaces;
  only the cells after the text are formal. In `HEX` the formal cells show
  blanks instead of nibbles (both `VERT` and `DATA`). The flag never changes
  the file, `FIND`/`CHANGE`/`SAVE` ignore the formal cells, and a line
  shorter than LRECL shows bullets up to the record width (an empty line is
  all bullets). The rectangular selection follows the flag: with `NULLS OFF`
  it stays rectangular and the cells past the text are copied as real spaces;
  with `NULLS ON` it stops at the end of the text, both on screen and in the
  copy/cut buffer (the formal cells are never materialized). `NULLS ON` is
  refused with `--lrecl`: a fixed record pads with `0x00`, not with formal
  spaces. `TABS ON|OFF|STD|ALL`
  sets the tabs mode (`STD`/`ALL` only change the `PROFILE` report).
- `LABEL name` sets a label on the current row; `RENUM` is accepted but has no
  effect (free text has no sequence area).
- `CUT [buffer]` / `PASTE [buffer]` use the internal named buffers (see below).
- `RETRIEVE [n]` puts the n-th previous command on the command line (not
  executed); `F12` does the same.
- `SAVE`, `END`, `CANCEL`, `UNDO`, `REDO`, `HELP`.
- `HILITE AUTO|COBOL|...|LATEX|OFF` sets the highlighting language (`HILITE`
  alone reports the current one).

### Internal CUT/PASTE buffers

`CUT` and `PASTE` use named internal buffers of the application (not the
system clipboard). `C/CC/M/MM` marks plus `CUT [name]` copy (`C/CC`) or move
(`M/MM`) the block; `CUT` without marks and without a range copies the whole
file (excluded rows included; `X`/`NX` keep only the excluded/not-excluded
rows). A range can be `.ZFIRST .ZLAST`, two labels or two line numbers.
`APPEND` adds to an existing clipboard, `REPLACE` is the default; `ASCII`,
`EBCDIC`, `UTF8` and `EDITSET` are accepted and ignored. `CUT DISPLAY` is not
supported. In VIEW, `CUT` only copies.

`PASTE [name]` pastes at the `A/B/O/OO` marks, after/before a label
(`AFTER`/`BEFORE label`) or into an empty file without a label; on a non-empty
file one of the two targets is required. `A` on `Top of Data` and `B` on
`Bottom of Data` count as marks too (insert after the top / before the bottom).
`KEEP` is the default, `DELETE`
removes the clipboard after a successful paste, `ASIS` is accepted and
ignored. `OO` checks that the row count matches, otherwise nothing changes;
`O`/`OO` fill only the empty cells inside the `BOUNDS`. On fixed records
(`--lrecl`) inserted rows are truncated to LRECL by character (reported as
`K truncated`) while an overlay that would exceed the record is refused. A
fixed record is a byte string: the clipboard keeps every character, so the bytes
0x0A/0x0D (U+000A/U+000D in the text) are data, not line breaks, and survive
`CUT`/`PASTE` unchanged. The same row pasted into a text tab is refused,
because a text file cannot store a line terminator inside a record without
splitting it in two; the message names the clipboard line.

The default name is `DEFAULT`; up to 50 more names are available, 8 MiB each.
Buffers are files under `~/.mvsedit/clip`, shared between windows, so `CUT` in
one window and `PASTE` in another work. They are session data: a clipboard is
deleted when no live window can read it any more (checked at start-up and at
exit), and `PASTE ... DELETE` removes it explicitly. The bodies are encrypted
on disk: each window keeps an ephemeral key pair in memory and only a clipboard
that window is a recipient of can be decrypted, so the text never lies in clear
on disk. Clipboards of an older format (v1/v2/v3) are removed at the first
start. A window started after the clipboard was written is not one of its
recipients and `PASTE` refuses it; a window that can read it re-saves it with
`CUT name APPEND` (or `REPLACE`) and then the new window can read it too.

### TREE / JTREE (COBOL call tree)

`TREE` (and `JTREE`) opens a new window with the tree of `PERFORM` calls of a
COBOL program. The program must be recognised or set as COBOL (`HILITE COBOL`),
otherwise the command answers in red. `TREE` starts from the first label of the
`PROCEDURE DIVISION`; `TREE label` starts from that label.

![The TREE window: the PERFORM tree of a COBOL program, with SECTION nodes, external >> calls and a loop marked with *](docs/screenshot_tree.png)

*The `TREE` window: `SECTION` nodes, external `>>` calls and the `*` marker
of a loop back to an ancestor.*

- Every `PERFORM label` becomes a child of the branch that contains it, in
  source order; a label's code ends at the first `EXIT` (or at the next label,
  if earlier).
- A `PERFORM` of a label missing from the file (it lives in a `COPY` of the
  procedure division) is shown in parentheses: `(FINE-DUMP)`.
- A `PERFORM` that jumps back to an ancestor (a loop) is marked with `*`
  (`A*`) and traversal stops there, so a cycle does not run forever.
- `SECTION`s have code that ends at the next `SECTION` (or end of file), not at
  the first `EXIT`; the section node is marked `(section)`.
- The first six columns (sequence area) and columns 73+ (identification area)
  are ignored when looking for labels; column 7 is the indicator: a blank is a
  standard code line, `D`/`d` a debugging line (still code), `*`/`/` a comment,
  `-` a continuation of the previous line (skipped: it is not a statement of its
  own) and any other character a compilation error (the line is ignored).
- A program written in free format (no indicator) is read too: there the
  statement starts at the first non-blank character and a line starting with
  `*` is a comment. Otherwise the label is in columns 8-11 (Area A).
- External calls appear as leaves with `>>`: `CALL 'PROG' USING ...` →
  `>> PROG (call)` (the literal content, without quotes; a variable shows the
  variable name), and `LINK PROGRAM(x)` inside `EXEC CICS ... END-EXEC` →
  `>> x (link)` (the `PROGRAM(...)` operand may span several lines). External
  programs are not expanded.
- A pathologically deep chain of `PERFORM`s stops after 1,000 levels: the tree
  is built and rendered without recursion, and `TREE` ends the branch with a
  `... (tree truncated)` line instead of failing or producing an unbounded
  text.

`TREE` opens a read-only text area (fixed font, selectable and copyable);
`JTREE` shows the same tree as a `JTree`, starting fully collapsed, with a
context menu (`Expand`, `Collapse`, `GOTO`). Both use the terminal font family
at the menu size (one step below the editor grid, never less than 10 px), and
the window is only as wide as the deepest line — a COBOL label plus its
nesting — instead of a fixed width. `GOTO` runs `L n` on the label of
the clicked node; it is disabled on external `>> ...` nodes and on `(LABEL)`
nodes not present in the file. `TREE` is allowed only below 200,000 rows (and,
when the text is not already in memory — VIEW or EDIT on disk — below about
256 MB estimated).

### STRUCT / STRUCTURE (COBOL record layout)

```
STRUCTURE|STRUCT [group-01] [labela labelb]
```

`STRUCT [group-01] [labela labelb]` (or `STRUCTURE`) opens a read-only window
with the record layout of a fixed-format COBOL copybook. It works in EDIT and
in VIEW.

![The STRUCT window: the record layout of a COBOL copybook with level, name, picture/clauses, type and byte positions](docs/screenshot_struct.png)

*The `STRUCT` window: level, name, picture/clauses, type and the 1-based byte
positions of a copybook record.*

- Only a **level-01** name is accepted: the first occurrence in the search range
  is used and verified. A level 05/77 name and an 88 condition are errors
  (`STRUCT: 'X' is not a level-01 name (line N)`,
  `STRUCT: 'X' is a condition name (88)`). Without a name the file, or the label
  range, must contain exactly one level-01 record: with more than one the
  command reports `STRUCT: name required (N level-01 records)`, with none
  `STRUCT: no level-01 record found`.
- A level-01 entry that **`REDEFINES`** a previous level 01 is another view of
  the same memory area, not a second record: it counts as part of the same
  record and, without a name, the window shows the base record followed by its
  redefinitions (each with its own header). A chain of redefinitions counts as
  one area too; a level-01 entry that does not redefine the area is a new
  record.
- The label range (two labels or line numbers, `.ZFIRST`/`.ZLAST` included)
  only limits the search for the record; it never cuts the layout. The structure
  runs from the selected level 01 to the next level 01 (one that does not
  redefine the area), the next level 77, a `SECTION`/`DIVISION` header or the
  end of the file.
- The source is read in the COBOL fixed format: columns 1-6 are ignored,
  column 7 is the indicator (blank = code, `D`/`d` = debugging line, still code,
  `*`/`/` = comment, `-` = continuation, any other character = compilation
  error, the line is ignored), columns 8-72 are the code and columns 73+ are
  ignored. A `COPY` inside the selected
  structure refuses the command (`STRUCT: COPY statement not expanded (line
  N)`); a `COPY` before the level 01 or after the next record is not part of the
  structure and does not matter.
- The table is monospaced: `LVL`, `NAME`, `PICTURE / CLAUSES`, `TYPE`,
  `START`, `END`, `LEN`. Positions are 1-based bytes, `LEN` is one occurrence
  and `END` is the last byte of all the occurrences; `OCCURS` is shown in the
  clauses column. The window uses the terminal font at the menu size, is
  selectable and copyable.
- `PIC` is shown in the parenthesized notation when possible and the repeat
  counts never keep non-significant leading zeros:
  `PIC 9999999999999V99` and `PIC 9(00013)V9(00002)` both become
  `9(13)V9(2)`. An edited picture keeps its symbols and separators as written
  (`9,999,999,999,999.99` and `9.999.999.999.999,99` do not change), but its
  counts are normalized too (`9(03),999` → `9(3),999`).
- The `TYPE` column uses the File Manager style codes: `AN` alphanumeric
  (`PIC X`/`A`), `ZD` zoned decimal (`PIC 9`/`S9`, edited pictures), `BI`
  binary (`COMP`/`COMP-4`/`COMP-5`/`BINARY-*`), `PD` packed decimal
  (`COMP-3`/`PACKED-DECIMAL`), `FP` floating point (`COMP-1`/`COMP-2`), `DB`
  DBCS (`PIC G`/`DISPLAY-1`), `NA` national (`PIC N`/`NATIONAL`), `GR` group,
  `PT` pointer, `IX` index and `??` unsupported or unknown.
- Lengths: `COMP`/`COMP-4`/`COMP-5` 2/4/8 bytes for 1-4/5-9/10-18 digits,
  `COMP-3` (digits + 2) / 2, `COMP-1` 4, `COMP-2` 8 (the `COMPUTATIONAL-1/2/3`
  aliases are equivalent), `BINARY-CHAR`/`BINARY-SHORT`/`BINARY-LONG`/
  `BINARY-DOUBLE` 1/2/4/8, `NATIONAL`, `DISPLAY-1` and `PIC G` two bytes per
  position, `SIGN LEADING SEPARATE`/`SIGN TRAILING SEPARATE` one extra byte
  (the sign byte, in either position), while an embedded
  `SIGN LEADING`/`SIGN TRAILING` (overpunch) takes none, `POINTER`/`INDEX` 4.
  Display pictures count one byte per position (`S`, `V` and `P` take none,
  `CR`/`DB` two), nested `OCCURS` multiply, `REDEFINES` restarts at the
  redefined item and does not advance the cursor.
- `BIT` and `OBJECT REFERENCE` are not supported: the row shows `??` and a zero
  length instead of a guessed size.
- `SYNC` is never applied: the table starts with
  `* SYNC ignored: offsets are unaligned`. Level 66 and 88 entries are not
  storage and are left out (an 88 name gets its own message). The row limit is
  the same as `TREE` (200,000 rows, and about 256 MB estimated in VIEW or in
  EDIT on disk).

## Hexadecimal display

- `HX` (prefix) shows the marked row in hexadecimal: two rows under the
  character row, the first with the high nibbles and the second with the low
  nibbles, one cell per character from column 9. `HXn` works on `n` rows;
  `HXX`/`HXX..HXX` on a block. Both toggle: if the first marked row is already
  hexadecimal, the command turns the display off for the group.
- `HEX` (primary) sets the hexadecimal mode of the whole window: `HEX ON`
  (`HEX VERT`) shows the nibbles under every row, `HEX DATA` shows a continuous
  hexadecimal string (two characters per byte, over two rows), `HEX OFF` turns
  the mode off and clears every `HX`/`HXX`. `HEX` without an operand toggles
  off/on. A hex block is closed by a thin white rule and occupies three rows
  (text, high nibbles, low nibbles). Character rows, the `=COLS>` ruler, the
  `=BNDS>`, `=TABS>` and `=MASK>` rows and the excluded-rows placeholder are never hexified.
- The displayed bytes come from `Settings > Charset Hex` (EBCDIC code pages on
  the mainframe; `ISO-8859-1` by default here). With a multibyte charset a
  character that does not fit one byte shows `-` (not editable) on both rows.
  Every character occupies **one cell**, including a UTF-8 4-byte character
  (a surrogate pair in Java): it shows a single `-` per row and the text after
  it stays aligned with the cursor. The character row is drawn cell by cell
  like a 3270: a `TAB`, a zero-width sign or a glyph with a different advance
  stays in its cell anyway, so the hex rows never shift relative to the text
  and the cursor.
- When the record is narrower than the window, the nibbles stop at LRECL: the
  cells to the right of the record show no digits, in both `VERT` and `DATA`
  (like the formal padding of `NULLS ON`). The padding inside the record is
  unchanged (the space byte in VIEW, `0x00` in EDIT); it is simply not drawn
  past the record's last column.
- `HEX RW` / `HEX RO` choose whether the nibble rows are editable fields
  (**session state**, not saved; a new window starts in `HEX RO`). This is a
  deliberate difference from ISPF, where hex rows are always editable: here they
  start read-only (blue nibbles, the cursor skips them) and are unlocked with
  `HEX RW` (green, the cursor enters with the arrows or a click). In a locked
  EDIT (`LOCK`) the nibble rows stay read-only whatever `RW`/`RO` says: they
  are blue with `HEX RO` and orange `#f28500` with `HEX RW`, and the cursor
  does not enter them. `TAB`/`Shift+Tab` skip the two rows. `HEX DATA` is
  never editable and is incompatible with `HEX RW` (`Error: HEX DATA is
  incompatible with HEX RW`, and vice versa).
- Typing a nibble rebuilds the byte and decodes it back with the *Charset Hex*;
  the character stays the source of truth, and changing the character
  recalculates the nibbles. A byte with no single character in the charset is
  refused (`Invalid hex value for current charset`); a non-hex key gives
  `Invalid hexadecimal digit` (red messages, the keyboard does not lock). After
  a valid nibble the cursor advances one cell. `HEX OFF` (or the `HEX` toggle)
  turns off the display and keeps `RW`/`RO`.
- Control characters (C0 `00`-`1F`, `DEL` `7F`, C1 `80`-`9F` and soft hyphen
  `AD`) are drawn as `□` (U+25A1) on screen, one character per cell; the file
  keeps the original value. Writing `0A`/`0D` with `HEX RW` is accepted but
  warns that the byte will split the record in two at the next load.
- In **fixed-length record** mode (`--lrecl`) the hex rows show the raw file
  bytes as long as `Charset Hex` is the same charset the file was read with.
  Choosing another `Charset Hex` makes the menu effective: the nibbles are
  mapped from the logical text with that charset and, in EDIT, the padding past
  the text is `0x00` (in VIEW it is the space byte of the chosen charset); a
  character that is not one byte shows `-`. The re-encoding is lossy by
  construction (two bytes that decode to the same character come back as one).
  The status message says which source is in use:
  `Charset Hex ... (fixed records: the file bytes)` or
  `... (fixed records: bytes mapped from the text)`.

## Syntax highlighting

The language is detected from the extension and the content, and can be forced
from the `Language` menu or with `HILITE`. Supported: COBOL, BMS, JCL, REXX,
ISPF panels, C/C++, Java, XML, HTML, YAML, JSON, SQL, Bash, Batch,
Properties/INI, CSS, JavaScript, TypeScript and LaTeX. All lexers are built in;
no external library is needed.

COBOL uses fixed format: columns 1-6 yellow, column 7 as the indicator (`*`/`/`
means a comment row, cyan from column 7), columns 73-80 yellow, quoted strings
white, normal text green, Area A blue, `EXEC..END-EXEC` dark cyan. Keywords are
red. Area A accepts paragraph names that start with digits
(`000-Main-Logic.`). The loader also tolerates screenshot-style numbered records
(six sequence columns plus the indicator). The reserved-word list (including the
figurative constants `ZERO`, `HIGH-VALUE`, `QUOTE`, `NULLS`, ...) is bundled
with the editor, so it is always the one shipped with the running version.

Other languages colour comments, strings, numbers, keywords, attributes, keys
and tags with the existing palette; for C-like languages `#include`/`#define`
directives are blue. JCL colours the name field, operators (`JOB EXEC DD PROC
PEND SET IF THEN ELSE INCLUDE JCLLIB`), operand names before `=` and quoted
strings. CSS colours selectors as sections, properties as keys, at-rules as
keywords, numbers with units and hex colours as numbers. JavaScript and
TypeScript share a lexer (ECMAScript keywords plus TypeScript types and
modifiers, backquoted template literals spanning rows). LaTeX colours commands
(`\section`, `\frac`, `\%`, `\\`) as keywords, environment names in
`\begin{...}`/`\end{...}` as sections, `%` comments to end of row, math
(`$...$`, `$$...$$`, `\(...\)`, `\[...\]` and math environments) as variables,
and the literal text of `\verb|...|` and of `verbatim`/`lstlisting`/`minted` as
strings; display math and verbatim can continue on following rows.

## VIEW and large files

A file can be opened in **VIEW** instead of EDIT. In VIEW the content stays on
disk and is read on demand; the buffer is read-only.

- VIEW is chosen at open time from an estimate of the memory needed (a sample of
  the first 256 KB), **minus the memory already used by the other open tabs**:
  the 55% of the heap is a budget for the whole window, not for each file, so a
  small file opened while a large EDIT tab is in memory can go to EDIT on disk
  or VIEW. If even an EDIT open runs out of memory, the file is
  reopened in VIEW with the note `Opened in VIEW: out of memory`. Force it with
  `--view` (no effect without a file). A fixed-record file (`--lrecl`) opens
  in VIEW when its charset is not one-to-one; when it is too large for the
  in-memory EDIT it goes to EDIT on disk or, if the disk is short, to VIEW;
  `--view` always forces it.
- When the file does not fit in memory but the disk has room for the edit
  journal and for the temporary save copy, a prompt offers
  **`View` / `Edit` / `Cancel`** (with `View` selected by default) and warns
  that `FIND`, `CHANGE` and `SAVE` are slower; the three buttons are localized
  except `View` and `Edit`, which stay English in every language. `Cancel`
  opens nothing: from the command line no window appears, in an open editor
  the current file stays as it is. Closing the window or `Esc` counts as
  `View`.
  `--edit-large` picks the on-disk edit without asking; `--view`
  still forces VIEW. When even the disk is short of space the file opens in
  VIEW with the usual note. On-disk editing is described below. The prompt is
  centred: on the window when there is one, otherwise on the screen the
  application saved (opening from the command line used to put it on the
  primary screen).
- The tab of a VIEW shows the same dataset name; the prefix
  row numbers are blue in VIEW (green in EDIT).
- The index is built in the background: the window appears immediately, the
  terminal stays locked (like a protected cell) and the status bar shows
  `VIEW: indexing NN%`; when done, `VIEW (read-only): N lines` (plus any open
  note). Every key during indexing is refused with
  `VIEW: indexing NN% - keyboard locked`, and the menus (Save, Open, End, ...)
  are disabled. `Esc` does not unlock anything until the index is ready.
- Allowed: reading and navigation (`FIND`/`RFIND`, `LOCATE`, `TOP`/`BOTTOM`,
  `UP`/`DOWN`/`LEFT`/`RIGHT`, mouse scroll, click/drag/double click,
  `Shift+arrows`, `Ctrl+C`), `EXCLUDE`/`FLIP`/`SHOW` and the `X`/`XX`/`S`/`SS`
  prefixes, `HEX`, `COLS`, `BOUNDS`, `PROFILE`, `TABS`, `LRECL`, `NUM`, `LABEL`, `NULLS`, `HX`/
  `HXX`, `C`/`CC`, `CUT` (copy only), `CREATE`/`REPLACE` (C/CC, a label range
  or all), `STRUCT`/`STRUCTURE`, `RESET`, `RETRIEVE`, `HILITE`, `HELP`,
  `END`, `CANCEL`.
- Blocked (keyboard locked, Reset = `Esc`): `CHANGE`/`RCHANGE`, `DELETE`,
  `SORT`, `TRIM`, `UNDO`/`REDO`, `CAPS`, `SAVE`/`SAVE AS`, `PASTE`, `COPY`,
  `CREATE`/`REPLACE` with `M`/`MM`,
  typing in the data, markers, `=BNDS>`/`=TABS>`/`=MASK>`
  rows and excluded-rows message; prefixes `M`/`MM`, `A`/`B`/`O`/`OO`, `I`/`In`, `D`, `R`/`RR`,
  `TE`/`TF`/`TS`, `UC`/`LC`, `<<`/`>>`/`((`/`)`. The attempt shows a red
  `Command not available in VIEW (read-only): <command>` and locks the
  keyboard; the prefix marks stay in place so they can be corrected.
- Memory use stays constant: only the shown rows are kept (read on demand),
  with a bounded cache of decoded rows and a window of highlighting states. A
  2 GB file (26.8 million records with `--lrecl`) opens, jumps to row 20,000,000
  and scrolls back and forth with a 96 MB heap. The price: a jump into a
  never-read area beyond 20,000 rows restarts from a neutral state, so a
  multi-line construct spanning the jump may be coloured approximately;
  scrolling or coming back restores the exact state.

### LOCK / UNLOCK (read-only EDIT)

`LOCK` turns a clean, non-empty EDIT tab read-only for the session; `UNLOCK`
makes it editable again. A locked EDIT keeps its memory/disk content and stays
an EDIT tab (it is not reopened, not re-indexed and not converted to VIEW); the
difference from VIEW is visible: the prefix line numbers turn orange
`#f28500` instead of blue.

- `LOCK` is refused on a modified buffer (`File has unsaved changes - SAVE or
  UNDO before LOCK`) and on an empty one (`Nothing to lock - empty buffer`),
  including an empty file opened from disk. `UNLOCK` works on any locked EDIT.
  `LOCK`/`UNLOCK` accept no operands (`Invalid LOCK operand`), do not change
  the modified flag and do not enter the undo history. Repeating the command
  is an informative no-op (`Already locked` / `Not locked`).
- A VIEW buffer cannot be locked or unlocked: `LOCK` reports `LOCK is only
  available in EDIT (VIEW is already read-only)` and `UNLOCK` reports `Cannot
  UNLOCK a VIEW buffer (read-only)`, locking the keyboard like any other VIEW
  refusal.
- The allowed and blocked operations are the same as in [VIEW and large
  files](#view-and-large-files): navigation, search, `EXCLUDE`/`FLIP`/`SHOW`,
  `HEX`, `COLS`, `BOUNDS`, `PROFILE`, `TABS`, `LRECL`, `NULLS`, `NUM`,
  `LABEL`, `HX`/`HXX`, `C`/`CC`, `CUT` (copy only), `CREATE`/`REPLACE` with
  `C`/`CC` or a label range, `STRUCT`/`STRUCTURE`, `RESET`, `RETRIEVE`,
  `HILITE`, `HELP`, `EDIT`/`VIEW`, `COMPARE`, `LOCK`/`UNLOCK` still work.
  Every change (`CHANGE`/`RCHANGE`, `DELETE`, `SORT`, `TRIM`, `UNDO`/`REDO`,
  `CAPS`, `SAVE`/`SAVE AS`, `PASTE`, `COPY`, `CREATE`/`REPLACE` with `M`/`MM`,
  typing, editing prefixes) is refused with `Command not available while
  locked (read-only): <command>` and locks the keyboard until `Esc`; the
  prefix marks stay for correction. `CUT` with `M`/`MM` marks only copies, as
  in VIEW.
- The lock belongs to the tab's session state: it is not saved in the
  preferences and not shared between windows. Opening another file in the same
  tab clears it; reloading the same file after an external change keeps it
  while the tab remains an EDIT. `END`/`CANCEL` and quitting do not need to
  unlock it first.

### Editing a very large file on disk

When the file does not fit in memory but the disk does, `[Edit]` (or
`--edit-large`) opens it in **EDIT on disk**: the file can be changed, but its
contents stay on disk.

- The original file is never copied: rows that are not modified are read on
  demand from it, and only the modified or inserted rows are kept in a journal
  (deleted when the buffer closes). Memory grows with the
  edited text, not with the file. The status bar reports
  `EDIT (disk): N lines - FIND, CHANGE and SAVE are slower` (`N records` for a
  `--lrecl` file).
- The index is built in the background like in VIEW (`EDIT: indexing NN%`);
  while it runs the keyboard is locked.
- Everything is editable: typing, line commands (`I`, `D`, `R`, `C`, `M`, `A`,
  `B`, `O`, `TE`/`TF`/`TS`, ...), `CHANGE`, `EXCLUDE`/`HIDE`, `SORT`, labels,
  `HEX`, `COLS`, `BOUNDS`, `TABS`, `MASK`, `UNDO`/`REDO`, `SAVE`/`SAVE AS`.
  The differences are speed and the absence of the in-memory shortcuts: a
  full scan (`FIND ALL`, `CHANGE ALL`, `EXCLUDE ALL`) reads the file, and a
  save streams every row to a temporary file that replaces the original only
  when complete (the same atomic save as a normal EDIT). For a fixed-record
  file the save streams binary records: an unmodified record is copied byte for
  byte, a modified or inserted one is encoded and padded to `LRECL` with
  `0x00`, and a row that no longer fits is an explicit save error that leaves
  the original untouched.
- `SAVE`/`SAVE AS` need room in the target directory for a temporary copy of
  the file. If the journal fills the available space, the remaining modified
  text stays in memory (the edit is never lost); when memory and journal are
  both exhausted the ordinary out-of-memory behaviour applies.
- `UNDO`/`REDO` keep the usual 50 levels and 64 MiB budget: only the changed
  rows are stored, never the whole file. A single step that alone exceeds the
  budget (a `CHANGE ALL`, a block copy/repeat or an in-memory `SORT` on a very
  large range) is dropped, not partially kept: the edit stays and the command
  says `- too large for UNDO`.
- The journal is **encrypted** (AES-128-GCM with a random key kept only in
  memory) and the file is `0600` inside a `0700` directory: the modified
  text never lies in clear on disk, not even after a crash, and a corrupt
  journal is rejected instead of being shown as text. This covers other users,
  backups and freed disk blocks, not root or a process of your own user reading
  the editor's memory.
- The journal directory is chosen in this order: `--swap-dir DIR` on the command
  line, `MVSEDIT_SWAP_DIR=DIR` in the environment when the option is absent, then
  the system temporary directory (`java.io.tmpdir`, which `-Djava.io.tmpdir=DIR`
  overrides; some JVMs also honour `$TMPDIR`).
  A default temporary directory on a **RAM disk** (`tmpfs`/`ramfs`) would make
  the journal consume memory instead of freeing it, so in that case the default
  becomes `~/.mvsedit/swap`; the guard applies to the default only, an explicit
  option or variable is always obeyed. The directory must already exist and be
  writable: a bad `--swap-dir` is a usage error, a bad `MVSEDIT_SWAP_DIR` is
  ignored with a warning and the default is used. Started from a desktop
  launcher, prefer `--swap-dir`: the launcher may not see the environment of your
  shell.
- Fixed-length records (`--lrecl`) can be edited on disk too when the charset
  is one-to-one (or its `-B` variant): the rows are read as records, the
  modified text is encoded with the read charset and every written record is
  exactly `LRECL` bytes, padded with `0x00`. The status bar says
  `EDIT (disk): N records ...`; `SAVE`/`SAVE AS` stream the records and replace
  the file atomically. A file with a row over 4 MB, or a charset that is not
  one-to-one, does not open in EDIT on disk and falls back to VIEW with a note.

### Fixed-length records (`--lrecl`)

A byte file can be read as a sequence of **records of `LRECL` bytes** instead of
text lines: the split is a byte step, so an EBCDIC file without line breaks (or
with 0x0A/0x0D bytes that are not line ends) still shows as a grid of records.

```bash
java -jar mvsedit-clone-1.0.0-B3-SNAPSHOT.jar --charset IBM037 --lrecl 250 data.dat
```

- With `--lrecl`, `--charset` accepts **any single-byte JVM charset** (the same
  rule as the `Charset Hex` menu: one byte = one character, EBCDIC included),
  not only the charsets already selected in the menu: `ISO-8859-1` (synonym
  `latin1`), `IBM037`, `IBM280`, `IBM1047`, `IBM037-B`, `IBM273-B`, but also
  `IBM500`, `IBM850`, `windows-1252`, `KOI8-R`, `TIS-620`, `x-MacRoman`, ... The
  name is the `Charset.forName` one (case-insensitive, aliases included). For
  the `-B` variants `--charset` also accepts the `<base>B`, `<base>_B` and
  `<base>-B-one-to-one` spellings (`ibm037b`, `ibm037_b`, ...), but only when
  the base really has a variant. Multibyte charsets (`UTF-8`, `UTF-16/32`, the
  CJK ones) and charsets without an encoder are refused: a byte would not be a
  character.
  Without `--lrecl` (text mode) `--charset` follows the whole `Charset File`
  catalog instead — UTF-8 and the multibyte text charsets included, EBCDIC
  refused because a text file is split on ASCII line terminators. In text mode
  it sets the tab's read **and** write charset and leaves `Charset Hex` on the
  stored preference. Without `--charset`, `ISO-8859-1` is used for fixed records.
  With `--lrecl` the chosen charset also becomes the `Charset Hex` **of that
  window** (the menu shows it, the stored preference is not rewritten), so the
  hex rows and `FIND X'..'` work on the real file bytes.
- The EBCDIC **one-to-one** variants (`IBM037-B`, `IBM273-B`, ... 28 in all)
  keep every byte distinct: the JVM EBCDIC tables send both 0x15 and 0x25 to
  U+000A and encode back only 0x15, so a 0x25 byte did not survive a round
  trip. The `-B` variant maps 0x25 to LF and 0x15 to NEL, and the reverse is
  just as exact; the other 254 bytes are those of the base. They are JVM
  charset providers, so they appear in `Charset Hex > Select...` and are
  accepted by `--charset`. `IBM1047` and `x-IBM1097` are already one-to-one
  and keep their Java mapping without a suffix.
- `--lrecl N` requires an integer between 1 and 32760 (the ISPF record limit).
  Without `--view` the charset decides
  the mode: a **one-to-one** charset opens in **EDIT** with that charset; an
  EBCDIC group-A charset opens in EDIT with its `-B` variant (for example
  `--charset IBM037` uses `IBM037-B`, with a status message); any other
  single-byte charset opens in **VIEW** with that charset, because a byte cannot
  be mapped back exactly. `--view` always forces VIEW, but keeps the
  byte-faithful charset (an EBCDIC group-A base still uses its `-B` variant); a
  file too large for EDIT opens in EDIT on disk when the charset is one-to-one
  (or its `-B` variant) and the swap has room, otherwise in VIEW with the same
  byte-faithful charset. The width has no
  artificial upper limit
  (it is an `int`); it is never recomputed from the content and cannot be
  changed. The status bar shows `FIXED n`, and a double click explains that the
  length comes from the file.
- In **EDIT** the text in memory is **logical**: a short record stays short
  (no synthetic padding), while `HEX` and the save materialise the record.
  On disk every record is always exactly `LRECL` bytes: the text is encoded
  with the read charset and padded with `0x00`, with no line terminator. So
  `SAVE`/`SAVE AS` always write binary fixed records. An empty file has 0
  records; the first `I`/`Enter` creates one empty logical line, saved as one
  record of `LRECL` bytes, all `0x00`. Typing, `CHANGE`/`F6`, paste or any operation
  that would grow a row past `LRECL` is refused (nothing is truncated
  silently); a character that the read charset cannot encode makes the save
  fail with an explicit message.
- `HEX` shows the raw file bytes over the whole record, padding `0x00`
  included, as long as `Charset Hex` equals the read charset (see
  [Hexadecimal display](#hexadecimal-display)); with another charset the
  nibbles are mapped from the logical text and the padding stays `0x00`.
  `NULLS ON` is refused on fixed records
  (`NULLS ON is incompatible with fixed records (padding is 0x00)`).
- **Charset File** keeps its menu active: changing it saves the preference and
  moves the radio, but a fixed buffer keeps its read charset (the status bar
  stays neutral and a message says so).
- In **VIEW** the behaviour is unchanged: rows = `ceil(size / LRECL)`, an empty
  file has 0 rows, the last shorter record is displayed padded with the charset
  space byte (0x40 in EBCDIC, 0x20 in Latin-1), the open is instant (row `n` is
  the block at `n × LRECL`) and the message is
  `FIXED record 250 byte, IBM037 - VIEW (read-only): N lines`.
- Drag & drop, `Open` and `New Window` always open **standard text**:
  fixed mode comes from `--lrecl` on the command line or from
  `File > Open Special...` with `Fixed` ticked. A fixed file saved and then
  reopened with `Open...` therefore comes back as text: this is intentional,
  there is no automatic format detection. `Open Special` with `Fixed` offers
  only single-byte one-to-one charsets (an EBCDIC base selects its `-B`
  variant); `--lrecl` also accepts a single-byte non-one-to-one charset, but
  opens it in VIEW with a notice. `--charset` follows the same split between
  text and fixed as `Open Special`: text accepts the whole `Charset File` list
  (UTF-8 included), fixed requires single-byte.
- Control bytes are shown as `□` on the character row, as everywhere: in EBCDIC
  the control range is 0x00-0x3F (0x40 is the space); in ASCII/Latin-1 it is
  0x00-0x1F plus 0x7F.

## Character sets

`Settings` offers two independent charsets:

- **Charset Hex** decodes the bytes of `FIND X'..'` and the `HX`/`HEX` rows.
  Only single-byte charsets are offered (a byte must be one character), EBCDIC
  included; the menu starts with `ISO-8859-1` and `IBM037`.
- **Charset File** is the encoding used to read and write files. Only charsets
  with ASCII line terminators are offered: EBCDIC, UTF-16/32 and the stateful
  `ISO-2022-*` ones never appear (an EBCDIC fixed-record file is opened with
  `--charset`/`--lrecl`, or with `Open Special` and `Fixed`). The menu starts
  with `UTF-8` and `ISO-8859-1`.

Both menus show only the chosen charsets; `Select...` opens the picker:

- Left: a tree of all JVM charsets grouped by family (`UNICODE`, `ISO`, `DOS`,
  `EBCDIC`, `WINDOWS`, `MAC`, `ASIA`, `OTHER`), collapsed at open, with the
  code and a short description when available.
- Right: the selected charsets in menu order, code only; the first is the
  fallback if the active charset is removed.
- Double click (or `Add`) appends; double click in the list (or `Del`) removes.
  The active charset (ticked) is bold and cannot be removed. `OK` applies and
  saves at once, `Cancel`/`Esc` leaves everything as it was. An empty list means
  the defaults. Two checkboxes filter the **tree only**, are off at every
  opening and are never saved: `Show legacy variants` also shows the legacy
  `x-*` variants (Mac charsets, which only exist as `x-Mac*`, are always
  visible), and `EBCDIC one-to-one` keeps only the EBCDIC charsets that map
  every byte one-to-one — the 28 base charsets are replaced by their `-B`
  variants, and `IBM1047`/`x-IBM1097` stay as they are. The menu and the
  selected list are not filtered, so they may contain both a base and its
  `-B` variant. The popup uses the default interface fonts, not the terminal
  font.

Both charsets are saved immediately on change (with several windows the last
change wins) and restored at start-up. Changing `Charset File` does **not**
re-read the open file: it applies from the next `OPEN`/`SAVE`.

Opening a **text** file with `--charset C` selects **C** in `Charset File`: if C
is already in the list its radio is selected, otherwise a temporary extra entry
appears (tooltip saying it is the opening charset), valid for that window and
never saved — the stored list and active charset stay as they were, and the
entry disappears when the window closes. `Charset Hex` is not touched.
Opening a **fixed** file with `--charset C` selects C in both `Charset Hex` and
`Charset File` (the same temporary rule), because the effective record charset
drives reading, writing and the hex rows.
`File > Open Special...` chooses the charset of one tab.
Without `Fixed` it is a `Charset File` value used for reading and writing; a
single-byte but not one-to-one charset gets a status-bar warning (UTF-8 and the
other multibyte text charsets do not). With `Fixed` the combo offers only
single-byte one-to-one charsets from `Charset File` + `Charset Hex` (an EBCDIC
base is replaced by its `-B` variant) and the chosen charset is used for
reading, writing and `Charset Hex`. A chosen charset missing from a saved list
becomes a selected temporary entry, valid for that tab and never saved.

Reading and writing use `Settings > Charset File`. With `UTF-8`, a file that is
not valid UTF-8 is read as `ISO-8859-1` with a warning (no empty buffer, no
replacement characters); with other charsets there is no validation, so a wrong
charset gives unreadable text (invalid bytes become U+FFFD) without errors.
Saving always uses the current setting, so after a fallback a `SAVE` rewrites
the file as UTF-8. The charset with which the current file was read appears in
bold on the left of the status bar (red + tooltip if it differs from the
setting).

## Files and saving

- Every file is **free text**: one file row = one record, kept whole (no
  truncation at 72 columns, no sequence numbering area). The old `FB80`
  dedicated layout is gone.
- **LRECL** is the maximum number of characters per row: it is the right limit
  of the horizontal scroll. On open it is the length of the longest row (80 for
  a new file). It is shown at the right of the status bar (`LRECL 80`); a double
  click opens a popup to change it. There is no artificial upper limit; the real
  limit is memory, and a row beyond the 4 MB VIEW cap shows only its first
  columns, with an open note. Reducing LRECL makes the window fit the record; it
  never truncates existing text. Typing that would grow a row past LRECL is
  refused: the keyboard locks (Reset with `Esc`), so the typed text is never
  lost to a silent truncation. Overwriting cells inside an already longer row
  still works, as long as the row does not grow further.
- `SAVE` writes the rows 1:1, without padding, atomically (temporary file in the
  same folder + rename) and checks the size: an interruption leaves the previous
  file intact, never a half-written file. While it runs the status bar shows
  `| Saving name NN%` (updated every 250 ms) for both a memory edit and an EDIT
  on disk. The buffer is marked saved only after
  a successful write; a failure shows `Save failed: ...` in red and `END` keeps
  warning. `SAVE` with no file (or a cancelled Save As) writes nothing and does
  not clear the modified flag.
- New files are created `0644` (`rw-r--r--`; the umask can only restrict it).
  Overwritten files keep their existing attributes: POSIX permissions, group
  and owner (where the system allows it), read-only/hidden/system/archive and
  Windows ACLs, ACLs where the view exists. The copy is best effort: a refused
  attribute never fails the save.

## Known limits and deliberate differences from ISPF

- The hexadecimal rows start **read-only** (`HEX RO`) and are unlocked with
  `HEX RW`; ISPF keeps them editable.
- `TREE`/`JTREE`, `STRUCT`/`STRUCTURE`, `TRIM`, `LOCK`/`UNLOCK`, `LRECL`,
  `MODEL` and `START` are clone extensions, not ISPF primary commands; the
  locked EDIT shows orange line numbers (`#f28500`).
- `NULLS ON|OFF` shows the formal padding up to LRECL as gray bullets (display
  only) and is refused on fixed records; ISPF `NULLS` concerns nulls in the
  data.
- In VIEW, `CUT` only copies: rows are never removed.
- The editor works on free text; the six-column sequence area and the column-7
  indicator are ordinary file content (the COBOL highlighter still recognises
  them).
- A row is materialised up to 4 MB in VIEW (and for fixed records): beyond that
  only the head is shown, with a note. EDIT has no such cap.
- `F4` is not bound.

## Documentation

- `README_it.md` — the same manual in Italian.
- `help.txt` (in the application resources) — a condensed summary of this manual.
- `F1` / `HELP` in the editor — a condensed quick reference; the `Help` menu
  also opens the line-command, primary-command and primary-extension
  references, and `About` shows the running version and the credits. Every
  page opens in a read-only, monospace, selectable panel as wide as its longest
  line (up to a fixed maximum) with a capped height, so a short page stays
  narrow and a long one scrolls instead of becoming a tall column.
- Project root `README.md` — how to build and install.
