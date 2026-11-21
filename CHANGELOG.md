# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
The project is versioned as a whole: the editor and the installer are released
together under the same tag.

## [Unreleased]

### Added

- **Editing of very large files on disk.** When a file does not fit in memory
  but the disk has room, the open prompt (`Warning - Very large file`) offers
  `View` (selected by default) and `Edit`. `Edit` opens the file in EDIT on
  disk: the original is never copied and stays untouched, unmodified rows are read on demand, and only the changed
  or inserted rows are kept (in memory, then in a journal in the swap
  directory, deleted on close). Typing, line commands, `CHANGE`,
  `SORT`, `EXCLUDE`, `UNDO`/`REDO` and `SAVE` all work; `FIND`, `CHANGE` and
  `SAVE` are slower because they read/write the whole file, and the status bar
  says so (`EDIT (disk): N lines - FIND, CHANGE and SAVE are slower`). The save
  is still atomic: rows are streamed to a temporary file in the target
  directory that replaces the original only when complete. When neither memory
  nor disk can hold the edit the file opens in VIEW as before. New option
  `--edit-large` chooses EDIT on disk without the prompt; `--view` still
  forces VIEW. Fixed-length records (`--lrecl`) with a one-to-one charset (or
  its `-B` variant) are edited on disk too: see below.
- **Fixed-length records (`--lrecl`) can be edited on disk.** When the file is
  too large for the in-memory EDIT and the charset is one-to-one (or an EBCDIC
  group-A `-B` variant), the same prompt opens it in EDIT on disk: rows are
  read as records, an unmodified record is copied byte for byte on save, and a
  modified or inserted one is encoded with the read charset and padded to
  `LRECL` with `0x00`. The status bar says `EDIT (disk): N records ...`; a row
  that no longer fits or an unmappable character is an explicit save error that
  leaves the original file untouched. A charset that is not one-to-one still
  opens in VIEW.
- **The large-file prompt has a Cancel button.** `Warning - Very large file`
  now offers `View` / `Edit` / `Cancel`: `Cancel` (like `Esc` or closing the
  window) opens nothing, so from the command line no window appears and in a
  running editor the current file stays as it is. The button is localized
  (`Annulla` in Italian) while `View` and `Edit` stay English in every
  language.
- **The journal of the EDIT on disk can live on another disk, and its default
  follows the system temporary directory.** `--swap-dir DIR` (or
  `MVSEDIT_SWAP_DIR=DIR` when the option is absent) chooses the directory used
  for the modified rows, for machines where the home directory or `/tmp` is a
  RAM disk: the point of the journal is to exceed memory, so it must not consume
  it. The directory must already exist and be writable: a bad `--swap-dir` is a
  usage error (exit 2, no window), a bad `MVSEDIT_SWAP_DIR` is ignored with a
  warning on standard error. Without either, the default is
  `java.io.tmpdir` (`-Djava.io.tmpdir=DIR` overrides it), unless that filesystem
  is `tmpfs`/`ramfs`: then the default is `~/.mvsedit/swap`, so a ramdisk is
  never chosen automatically. The guard applies to the default only, an explicit
  option or variable always wins. Journals are created with a random
  `edit-<pid>-*.jrnl` name and `O_EXCL`, so a shared temporary directory cannot
  be used to pre-create a file or symlink.
- **SAVE shows its progress in the status bar**: an animated `| / - \` spinner
  with the file name and the percentage of rows written, updated every 250 ms
  (`| Saving data.txt 42%`). Works for both in-memory and on-disk editing; the
  final `Saved ...` message is unchanged.

### Changed

- The **`Warning - Very large file`** prompt is centred on the screen the
  application saved, instead of always on the primary screen, when the file is
  opened from the command line and no window exists yet. Opened from a running
  window the prompt stays centred on that window.
- **Undo no longer copies the whole file at every step.** It now records only
  the operations that changed (the old text of the edited rows, the removed or
  inserted rows), so memory no longer grows by up to 50 times the file and
  large files can be edited in memory as long as the file itself fits. The
  history keeps the same 50 levels and a 64 MiB budget on the saved pre-images
  (the oldest levels are dropped first); typing on one line still forms one
  level, and undoing a deleted line brings back its labels and row flags.
  Behaviour and messages are unchanged; the same delta log backs the new
  on-disk editing of very large files.
- On Windows the launcher now starts the editor with **`javaw`**, detached
  (`start "" javaw -jar … %*`): a `.bat` is always run by `cmd.exe`, so the old
  `java -jar` kept a console window open for the whole session (closing it
  closed the editor). cmd now exits immediately and no console stays behind.
  `File > Open in New Window` uses `javaw.exe` on Windows too, so each spawned
  window no longer opens a console either. Java startup errors that would have
  gone to the console are shown by Windows in the usual dialog.
- The terminal title row now starts with the **`EDIT`/`VIEW` tag** instead of
  the hostname: `EDIT  filename` for a writable file, `VIEW  filename` for a
  read-only one, two blanks between the tag and the name. The `VIEW` tag that
  used to follow the dataset name is gone, so the mode is always in the same
  place and the name keeps the whole width up to the `Columns` indicator.
- Custom terminal sizes now go up to **255 columns x 64 rows** (before
  160x48), so a `CxR` screen can hold up to 247 data columns and 60 data rows.
  This is a frame size only: nothing is sized by the geometry and a VIEW still
  reads just the visible rows, so memory and huge-file reading are unchanged.
  The non-resizable window is packed to that size, so a very large geometry can
  exceed the display; lower the terminal font in that case.
- The three Help popups (`F1`/`HELP`, `Help > Line commands`, `Help > Primary
  commands`) are now **localized** like the other dialogs: English base and
  Italian translation from the `mvsedit` bundle (`help.*` keys), following the
  JVM locale. The command names and mnemonics inside the text stay in English.
- `F3`/`END` (and the window `X`) on a modified file now asks whether to save
  before exiting, with **Yes** as the default button: *Yes* saves (`Save As` for
  an unnamed buffer) and exits, *No* exits discarding the changes, `Esc` or a
  closed popup stays in the editor. A clean file still closes silently. Before
  this, `F3` on a modified file only put `Unsaved changes - SAVE or CANCEL` in
  the status bar and did nothing.
- The `F1` keyboard help now lists **keys only**: the line-command and
  primary-command notes that were repeated there (prefix `HX`/`HXX`, `HEX
  RW/RO`, `TREE`, the `CHANGE`/`F5`/`F6` chain) have moved to the `Help > Line
  commands` and `Help > Primary commands` entries, which already document them.
  The primary-command help now also marks the commands that are clone
  extensions or differ from ISPF: `TREE`/`JTREE`, `LRECL`, `MODEL`,
  `HEX RW|RO` and the clone meaning of `NULLS ON|OFF`.
- Project version raised to `1.0.0-B2-SNAPSHOT`: the editor jar is now
  `mvsedit-clone-1.0.0-B2-SNAPSHOT.jar` and the installer
  `install-mvsedit-1.0.0-B2-SNAPSHOT.jar`, with the embedded payload and the
  installed launcher paths updated accordingly.
- The `PROFILE` status-bar report no longer shows `NUM ON|OFF` (the `NUM`
  commands are accepted for compatibility but have no effect) and now reports
  the hexadecimal mode as `HEX <display>/<edit>`, for example `HEX OFF/RO`,
  `HEX ON/RW` or `HEX DATA/RO`.
- `SORT` now compares with the **Charset Hex** instead of `String.compareTo`,
  always and even with `HEX OFF`: `ISO-8859-1` orders `0` before `A`, while
  `IBM037` orders `A` before `0`. The keys are precomputed once per row (no
  encoding inside the comparator) and a character the charset cannot represent
  sorts after every representable byte.
- Only one pending block is kept at a time: a new `I`, `I[n]`, `TS` or `TE`
  closes whatever block was still open (a bare `I`, an `I[n]`/`TS` batch or a
  `TE` area). Never-typed rows disappear, rows with text (a typed space
  included) become normal rows, and the new block then starts.

### Added

- A long `FIND`/`FIND ALL`/`CHANGE`/`CHANGE ALL`/`EXCLUDE ALL` can now be
  stopped with `Esc` at the next 1000-row check, without killing the window:
  the rows already read are kept (a partial `CHANGE ALL` keeps the
  replacements already made), the status bar reports the interruption (for
  example `1000 occurrences changed (interrupted)`) and the keys typed during
  the scan are ignored — only `Esc` is read.
- `TE[n]` is now accepted in the line-command field of the `Top of Data`
  marker, as an alternative to `I[n]`: it opens a text-entry area at the very
  top (a bare `TE` fills the visible data rows) instead of plain pending
  rows. Both `I[n]` and `TE[n]` close the pending block still open.
- The `Help` menu now has three entries: `Keys (F1)`, `Line commands` (all the
  prefix-area commands) and `Primary commands` (the `Command ===>` commands),
  each with its own quick-reference popup. `F1`, `HELP` and `?` still open the
  keyboard help.
- EBCDIC **one-to-one** variants for all 28 charsets whose JVM table collapses
  only `0x15`/`0x25`: `IBM037-B`, `IBM273-B`, ..., `x-IBM1166-B`. Every variant
  maps `0x25` to LF and `0x15` to NEL, keeps the other 254 bytes of the base and
  inherits its description. In `Charset Hex > Select...` the new `EBCDIC
  one-to-one` checkbox filters the tree only (off at every opening, not saved):
  it replaces the 28 bases with their `-B` variants and keeps the already
  one-to-one `IBM1047`/`x-IBM1097`. `--charset` accepts the `<base>B`,
  `<base>_B` and `<base>-B-one-to-one` spellings as well.
- `D`/`DELETE` in the line-command field of the virtual `=COLS>` and `=BNDS>`
  rows now removes them, like `=TABS>` and `=MASK>`: type the command, press
  `Enter`, and only the display row goes away (the data line below and the
  bounds definition are untouched; the ruler is display-only). Each service
  row keeps its own pending command, so several rows above the same data line
  can be edited independently.
- `NULLS ON|OFF` now has a real (display-only) effect: the **formal padding**
  from the end of the text to LRECL is painted as gray `•` (U+2022), so real
  trailing spaces can be told apart from the record padding. The flag is
  session-only (default `OFF`), never dirties the file, and is allowed in VIEW;
  in `HEX` the formal cells show blanks instead of nibbles (`VERT` and `DATA`).
  It is refused on fixed records (`--lrecl`, EDIT and VIEW): there the padding
  is `0x00`, not formal spaces
  (`NULLS ON is incompatible with fixed records (padding is 0x00)`).
- Fixed-length records (`--lrecl`) can now be **edited**, not only viewed.
  Without `--view` the charset decides the mode: a one-to-one charset opens in
  EDIT with that charset; an EBCDIC group-A charset opens in EDIT with its `-B`
  variant and a status notice (e.g. `IBM037` uses `IBM037-B`); any other
  single-byte charset opens in VIEW with the original charset and a notice.
  `--view` still forces VIEW with the original charset, and a file too large for
  EDIT falls back to VIEW with the original charset. A multibyte charset with
  `--lrecl` is a command-line error. Without `--charset`, `--lrecl` uses
  `ISO-8859-1`; `Charset Hex` keeps the persisted preference.
- Fixed-record EDIT keeps the text **logical** (a short record stays short) and
  only materialises the `0x00` padding in `Buffer.rowBytes()` and on save. Every
  on-disk record is exactly LRECL bytes with no line terminator, encoded with
  the read charset; an empty file has 0 records, and the first `I`/`Enter`
  creates one empty logical line saved as one record of LRECL zero bytes.
  `SAVE`/`SAVE AS` always write this binary fixed format; a too-long row or a
  character not encodable in the read charset is an explicit save error.
- Growing a fixed record past LRECL is refused without truncating: typing,
  `CHANGE`/F6 and rectangular paste validate the width first and lock the
  keyboard (or report the error) instead of silently cutting the text.
- `Charset File` on a fixed buffer (option A): selecting a charset updates the
  menu, the saved preference and the radio, but the buffer keeps its read
  charset, the status tag stays neutral and a message explains it. `Charset Hex`
  remains free: with another charset the nibbles are mapped from the logical
  text, while fixed EDIT padding always shows `0x00`.
- macOS installation: `~/Library/Application Support/mvsedit` (or
  `/opt/mvsedit`), a `~/.local/bin/mvsedit` launcher, an **ISPF Edit.app**
  bundle with `Info.plist`, icon and `.cbl`/`.txt` document types, and a
  `~/.zprofile` PATH block. `--system` uses `/Applications`.
- MASK line command: a virtual `=MASK>` row defines a session mask typed in
  its data area. `Enter` confirms it and the mask becomes the template of the
  lines created by `I`/`I[n]`, of a `TE` text-entry area, of a `TS` text split
  and of the first line of an empty data set; the caret moves to the first
  non-blank character of the mask. With `I` every continuation row is
  pre-filled with the mask; `Enter` on a row left untouched (still the mask, or
  erased to blanks) removes it and ends the insert, while a modified row is
  kept and opens the next masked row. `D` on the row removes it (the definition
  stays in the session profile), `RESET` removes it too; it is refused in VIEW.
- HIDE primary command (`HIDE [EXCLUDE|EXCLUDED|EXC|EX|X]`): removes the
  `N Line(s) not Displayed` message rows from the display, leaving the rows
  excluded, and underlines the line-number field of the line above each hidden
  run (the `Top of Data` marker for a run at the top). `RESET HIDE`
  redisplays the messages; the mode is session-only and allowed in VIEW.
- Full `RESET` primary command (`RESET`/`RES`) according to z/OS ISPF: the
  operands `CHANGE`, `COMMAND`, `ERROR`, `EXCLUDED`, `FIND`, `HIDE`, `LABEL`,
  `SOURCE`, `SPECIAL` and `ALL` can appear in any order, with an inclusive
  range of two labels or two line numbers. Bare `RESET` does everything except
  `LABEL`; `RESET ALL` also removes the labels. `RESET FIND` turns only the
  FIND highlight off, keeping the search and the CHANGE chain available.
- TABS line command (`TABS`/`TAB`): a virtual `=TABS>` row defines software
  tabs (`-`/`_`, consecutive marks form a field) and hardware tabs (`*`).
  `Enter` moves to the next software field, `Tab`/`Shift+Tab` (with `TABS ON`)
  to the next/previous hardware tab; `D` on the row removes it and `RESET`
  hides it, while the definitions stay in the session profile. The primary
  command `TABS ON|OFF|STD|ALL` sets the mode (default `TABS ON STD`).
- Localized popup dialogs through the Java resource bundles
  `mvsedit.properties` (English base) and `mvsedit_it.properties` (Italian):
  confirmations, the record-width field, the charset picker, the font chooser
  and the native file dialogs. The language follows the JVM locale.
- Keyboard shortcuts for the whole menu bar: `Alt+F`, `Alt+E`, `Alt+S`,
  `Alt+L`, `Alt+H`; inside `Settings` the letters `K`/`S`/`O`/`A`/`H`/`F`
  pick Keyboard/Screen/Fonts/Antialias/Charset Hex/Charset File.
- Primary command `LRECL n`: changes the record width exactly like the
  status-bar popup (`1..Integer.MAX_VALUE`, errors on the status bar); without
  an operand it reports the current value, and a fixed-record VIEW refuses it.
- `TE[n]` opens a text-entry area of `n` rows below the marked row: text wraps
  automatically at the right bound and `Enter` starts a new paragraph; `Enter`
  on an empty row closes the area and re-flows the paragraphs onto normal rows
  inside the `BOUNDS`. A word split by the display wrap is reconnected (`ch` +
  `e` becomes `che`) and the indentation before the left bound is kept. The
  pending rows of `TE` and `I` are painted yellow until `Enter` turns them into
  normal lines.

- The installer now associates `.cob`, `.rexx`, `.jcl` and `.bms` files in
  addition to `.cbl` on Linux, macOS and Windows (`.txt` remains optional with
  `--assoc-txt`).
- New primary command `MODEL [n|CxR]`: changes the terminal geometry after
  startup exactly like the `--model` option (3270 model 2..5 or a custom size
  inside 40..160 x 12..48), reports the current size without an operand and
  stores the choice. `Settings > Screen` shows at most one custom `CxR` entry:
  it replaces the previous one and disappears when a standard model is selected.

### Changed

- `--lrecl` no longer forces VIEW: fixed-record files open in EDIT when the
  charset can round-trip every byte (one-to-one, or an EBCDIC group-A `-B`
  variant), and only fall back to VIEW for the other charsets or a file too
  large for memory. `LRECL` remains a property of the file and cannot be
  changed.
- A line command typed in the prefix area stays where it was written while the
  cursor moves with the arrows, `TAB` or the mouse. It is right-aligned only
  when `Enter` or a PF key closes the typing phase; previously any cursor move
  aligned it to the right.
- The `Screen` and `Fonts` entries moved into `Settings`, between `Keyboard`
  and `Antialias`; the bar is now `File`, `Edit`, `Settings`, `Language`,
  `Help`.

- Linux desktop entry renamed to **ISPF Edit** with comment **ISPF/PDF Editor**;
  its `Exec` now uses the absolute launcher path, so it also starts from
  desktop environments (e.g. Plasma 6) that do not inherit the shell `PATH`.
- Menus, command names and status-bar messages are now consistently English,
  including the status-bar tooltips and the record-width message.
- COBOL highlighting also recognises `USAGE`, `PROGRAM`, `INDEX`, `GIVING`,
  `OVERFLOW`, `REMAINDER`, `ROUNDED`, `END-DIVIDE`, `ERROR`, `GOBACK`,
  `END-MULTIPLY`, `END-ADD`, `END-SUBTRACT`, `DELIMITER`, `COUNT`, `WITH`,
  `END-UNSTRING`, `NEXT`, `SENTENCE`, `END-SEARCH`, `EQUAL`, `INVALID`,
  `END-REWRITE`, `FUNCTION`, `ZEROS`, `BINARY`, `REPLACING`, `NULL`,
  `CONTINUE`, `TALLY` and `INSPECT` as reserved words.

### Fixed

- Windows installer: the file associations no longer fail with
  `java.io.IOException: reg failed`. `ProcessBuilder` does not escape an
  argument that begins and ends with a double quote, so the open command
  `"…\mvsedit.bat" "%1"` reached `reg.exe` as two arguments (`Invalid syntax`).
  Values that contain a quote now travel through `cmd.exe /d /s /c` with a
  command line quoted for cmd and for the CRT parser of `reg.exe`; plain values
  (`PATH`) still go straight to `reg.exe`, so their `%VAR%` is not expanded.
  The `DefaultIcon` value, which lost its quotes for the same reason, is fixed
  too. When `reg` fails the exception now reports the exit code and the output
  of `reg` instead of only the arguments. Uninstall deletes a ProgID or an
  extension association only when it still points to `mvsedit`, and reports a
  warning when the associations or the `PATH` cannot be cleaned up.
- `FIND`/`RFIND`, `CHANGE`, `EXCLUDE` and `LOCATE` now scroll the view when the
  hit line is just below the last painted line but still inside the page
  capacity. The visibility test ignored the extra **service rows**: a record
  shown in hex (`HX`/`HXX`) costs three screen rows and the virtual
  `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows cost one each, so a page of 20 data
  lines can end at line 19/21. The editor said `Found at line 22` while line 22
  was not on screen and the caret was invisible; now it uses the same window
  the paint builds and scrolls the hit into view.
- The `LRECL` input popup (double click on the status-bar value, `LRECL` on
  the command line) now draws a **ten-character** text field, one column per
  allowed digit, instead of stretching it to the width of the longer prompt
  label above (it looked as if it accepted 20 digits).
- The `| / - \` spinner of the long `FIND`/`CHANGE` progress in the status bar
  now really cycles through all four characters. `flushStatus` paints the whole
  status panel (background included) and ends with `Toolkit.sync()`: without
  that sync the EDT never returns to the event loop during the scan, the
  intermediate frames stay in the graphics queue and the compositor shows only
  some of them, so the animation looked frozen on two alternating glyphs
  (`|-`, `\/`). Painting only the label could also leave the previous glyph
  visible next to the new one.
- The cursor no longer lands on the technical blank (the "tappo" of column 1)
  after the last blank pending line of an empty data set is removed (open a new
  file, type `I` on `Top of Data`, press `Enter` without typing): it parks on
  the first prefix cell of the `Top of Data` marker. A caret on a special row
  (markers, `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>`, excluded-lines messages, blank
  rows below `Bottom of Data`) can never sit on the tappo any more, whatever
  the path (typing `I` there, closing an empty text-entry area, the mouse).
- The macOS `Info.plist` no longer puts the Maven pilot/snapshot qualifier in
  `CFBundleShortVersionString`: it uses the numeric marketing version `1.0.0`
  and a separate monotonic `CFBundleVersion` build number (`100` for B1, `200`
  for B2, `300` for the stable release).
- A UTF-8 4-byte character (a Java surrogate pair) now occupies **one cell**:
  the text after it stays aligned with the cursor, and `HEX`/`HX` show a single
  `-` per row instead of two. Arrows, click, backspace, delete, overwrite and
  the rectangular paste treat the pair as one character (they never stop or cut
  between its two halves).
- A blank pending line of a single `I` is no longer committed as an empty
  row: `Enter` on it removes it and ends the insert sequence. A pending line
  that holds only a typed space counts as content, so it is consolidated as a
  real (blank) line instead of being removed; the same rule applies to the
  batches of `I[n]`/`TS`, to the rows of a `TE` area and to a pending `I`
  superseded by a new one.
- A second `I` typed on another row while a single-`I` line is still pending
  now supersedes it: the old blank pending row is removed, a row with text is
  consolidated as a normal line, and the caret moves to the new pending row.
- With software tabs defined, a single `I` now places the caret on the first tab
  of the pending row and each `Enter` moves it to the next tab of that same row
  (no wrap-around); only `Enter` on the last tab commits the row and opens the
  next pending one, or removes it when nothing was typed.
- `Enter` now handles a single pending `I` row even when the caret has been
  moved off it with the arrows: the row is committed (or removed when blank) as
  if `Enter` were pressed on its last tab, and the caret stays on its own line.
- `PAGE`/`HALF` (F7/F8) now count **screen rows**, not raw data lines: the
  virtual `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows, the two hex rows of an `HX`
  record and the collapsed `N Line(s) not Displayed` placeholder consume page
  space, so a page down no longer overshoots by the number of service rows on
  screen (`DOWN MAX` walks back the same way).
- When F8 has scrolled to the end so that only `Bottom of Data` remains, F7 now
  scrolls back a full page instead of doing nothing: the blank rows below the
  marker count as page rows. `TAB`, `Shift+Tab`, `Enter` and the arrows also
  stay on visible stops there (command row, scroll field, bottom marker) and no
  longer move the caret to an invisible data row.
- The `Scroll ===>` value field accepts at most 4 characters, and a valid
  partial (`P`, `H`, `C`, `D`, `M`, ...) is completed to its full value when
  the field is confirmed by `Enter`, a PF key or leaving the command row, not
  only after the F7/F8/F10/F11 scroll keys.
- A blank prefix cell is no longer treated as a line command: typing a space
  or erasing a command to blanks removes it automatically, so `Enter` does not
  report `Invalid prefix ''` and the valid commands on the other rows still
  run.
- The rectangular selection now follows `NULLS`: with `NULLS OFF` it stays
  rectangular past the end of short lines and copies those cells as real
  spaces; with `NULLS ON` it stops at the end of the text, both on screen and
  in the copy/cut buffer, so the formal padding is never materialized.
- Cancelling the record-width input (Cancel, Esc or the window X) no longer
  returns the value currently in the field.
- Insert (`I`/`I[n]`) auto-scroll now reveals the new pending line from the
  real painted window: hidden/excluded runs and the service rows (`=COLS>`,
  `=BNDS>`, `=TABS>`, `=MASK>`, hex) are accounted for, and the text scrolls up
  one visible row at a time only when the caret would leave the screen.
- COBOL paragraph names that start with digits are highlighted as definitions
  (`000-Main-Logic.` is valid COBOL), and a plain level number or numeric
  literal is still a number.
- Typing a character that would grow a row past LRECL no longer truncates the
  row in silence: the keystroke is refused and the keyboard locks (Reset with
  `Esc`), so no typed text is lost. Overwriting cells inside a row already
  longer than a reduced LRECL still works, as long as it does not grow further.
- A line command typed on `Top of Data`/`Bottom of Data`, on the
  excluded-lines message field and on the `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>`
  rows now stays left-aligned where it was written while the cursor moves,
  exactly like a data-row prefix command: only `Enter` or a PF key right-aligns
  it. Previously those fields right-aligned as soon as the cursor left them.
- `RESET FIND` (and `RESET`/`RESET ALL`) now really turns the FIND highlight
  off, including the red mark of a pending `CHANGE`: the search string and the
  CHANGE chain stay armed, so the next `FIND`/`F5`/`F6` lights the next
  occurrence again.
- The FIND highlight now follows its text: inserting or deleting rows above the
  found line moves the mark to the new position, and it disappears when the
  found line is deleted.

### Security

- **The swap journal of an EDIT on disk is encrypted.** The rows that do not
  fit in memory are written to `~/.mvsedit/swap` with AES-128-GCM and a random
  key generated for the session and never stored: the text never lies in clear
  on disk, so a crash (the journal is deleted at the next open, but until then
  it stays) cannot leave readable data behind. Every record is authenticated,
  so a corrupt or altered journal is rejected instead of being shown as text.
  The file is created `0600` inside a `0700` directory (the journal used to
  follow the umask and the directory could be world-readable). The protection
  covers local users, backups and freed disk blocks; it does not stop root or a
  process of the same user reading the editor's memory. If the JVM has no
  AES/GCM provider the journal is not used and the text stays in memory, never
  in plaintext. Cost: about 1–2 µs per spilled row (hardware-accelerated AES),
  below the cost of the file read it replaces.

## [1.0-M1] - 2026-11-06

First milestone. The editor and the installer are released together.

### Added

- **Editor (`mvsedit-clone`)**
  - ISPF/PDF Editor panel clone for the desktop: fixed 3270 screen
    (models 2-5 or a forced `CxR` size), title row, command row, six-cell
    prefix field, `Top of Data`/`Bottom of Data` markers and status bar outside
    the counted screen.
  - Keyboard-centred 3270 interaction: arrows move only the cursor, text moves
    with `F7`/`F8` and `F10`/`F11`, writing on a protected cell locks the
    keyboard until Reset (`Esc`), `NEWLINE`/`TAB`/`HOME`/`End`/`Insert` and the
    `PC`/`HOST` keymaps.
  - Line commands: `I`, `D`, `C`, `M`, `A`, `B`, `O`, `R`, `X`, `S`, `F`, `L`,
    `UC`, `LC`, data and column shifts, `TE`, `TF`, `TS`, `COLS`, `BNDS`,
    `HX`/`HXX`, labels and excluded-row placeholders.
  - Primary commands: `FIND`, `CHANGE`/`RCHANGE`, `EXCLUDE`, `FLIP`, `SHOW`,
    `LOCATE`, `DELETE`, `SORT`, scrolling commands, `RESET`, `LABEL`, `CAPS`,
    `NUM`, `BOUNDS`, `RENUM`, `HEX`, `NULLS`, `TABS`, `MASK`, `PROFILE`,
    `UNDO`/`REDO`, `SAVE`, `END`, `CANCEL`, `CUT`/`PASTE`, `RETRIEVE`, `TREE`/
    `JTREE`, `HELP` and `HILITE`.
  - `FIND`/`CHANGE` string kinds: text (case-insensitive), `C'..'`, `X'..'`,
    picture `P'..'` and Java regular expressions `R'..'`/`RC'..'`, with word,
    prefix/suffix, column-window and excluded/non-excluded filters.
  - Hexadecimal display: per-row `HX`/`HXX` and window-wide `HEX ON|VERT|DATA`,
    editable nibbles with `HEX RW` (read-only by default, unlike ISPF),
    control characters drawn as `□`.
  - Syntax highlighting for COBOL, BMS, JCL, REXX, ISPF panels, C/C++, Java,
    XML, HTML, YAML, JSON, SQL, Bash, Batch, Properties/INI, CSS, JavaScript,
    TypeScript and LaTeX; language detection from extension and content, or
    forced from the `Language` menu / `HILITE`.
  - COBOL `PERFORM`/`CALL`/`LINK` call tree as text (`TREE`) or as a Swing tree
    (`JTREE`).
  - VIEW mode for very large files: on-demand reads, background index, constant
    memory, automatic fallback on out-of-memory, read-only navigation and
    copy-only `CUT`.
  - Fixed-length record reading with `--charset NAME --lrecl N`: any single-byte
    JVM charset (EBCDIC included, plus the `IBM037-B` provider with
    `0x25 = NEL`), padding with the charset space byte, instant random access.
  - Character-set selection: independent `Charset Hex` (single-byte, for
    `X'..'` and hex rows) and `Charset File` (ASCII line terminators, for
    reading/writing), with a picker by family, per-user saved lists and a
    temporary entry for the `--charset` of the window.
  - Free-text file model, atomic saves with size check and attribute
    preservation, internal named CUT/PASTE buffers shared across windows.
  - Rectangular selection, word/line moves, system clipboard and undo/redo.
  - Command-line options `--view`, `--charset`, `--lrecl`, `--model`, `--at`.
  - Persistent preferences under `mvsedit/clone` for geometry, font, scroll
    mode, highlighting language, keymap, antialias, window place and the two
    charset lists.
  - In-app quick help (`F1`/`HELP`/`?`).
- **Installer (`mvsedit-installer`)**
  - Graphical and console installer for Linux and Windows, per-user or
    system-wide, with the editor jar embedded in the installer.
  - Launcher script, optional `PATH` update, `.cbl` (and optionally `.txt`)
    associations, icon installation, `install.properties` record and
    uninstaller.

### Changed

- The project is a Maven multi-module build: parent `mvsedit-parent` with the
  `mvsedit-clone` and `mvsedit-installer` modules.
- The editor jar is obfuscated with R8 (`-Pplain` for an unobfuscated build);
  `mvsedit.App` is kept for the manifest and "Open in New Window".
- Documentation reorganised around the module `README` files, the in-app
  `help.txt`, `AGENTS.md` for developers and this changelog.
- `--charset` accepts any single-byte JVM charset, not only the charsets already
  selected in the `Charset Hex` menu; multibyte charsets and charsets without an
  encoder are rejected.
- `--model` changes only the current window; the stored screen geometry is not
  overwritten.

### Fixed

- Fixed records with `--lrecl`: the `Charset Hex` menu is now effective. Raw
  file bytes are used while `Charset Hex` equals the read charset; with another
  charset the nibbles are mapped from the decoded text, the padding follows the
  chosen charset and a non-single-byte character shows `-`. The status message
  names the source in use.
- `IBM037-B` keeps `0x25` distinct from `0x15`, so every byte survives a
  read/write round trip on an EBCDIC file.
- The paint cost is O(visible rows), not O(file): row flags come from the line
  and the highlighter state is cached per line.
- Screen geometry changes rebuild the title row, so the window really shrinks or
  grows and the `Columns` indicator stays correct.
- LaTeX highlighting covers commands, environment names, comments, math,
  verbatim and multi-row constructs.

