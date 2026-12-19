# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
The project is versioned as a whole: the editor and the installer are released
together under the same tag.

## [Unreleased]

### Added

- Automatic X11 PRIMARY copy: every active selection (a completed left-button
  drag, double click, `Shift+arrow`/word/line selection, `Ctrl+A`) is published
  to PRIMARY automatically, so middle-click paste works at once in the editor
  or another X11 application without `Ctrl+C`. Clearing the selection keeps
  PRIMARY intact; `Ctrl+C`/`Ctrl+X` now update the system clipboard, not
  PRIMARY, while middle click still prefers PRIMARY, then the system
  clipboard, then the internal clip.
- `LOCK` / `UNLOCK` primary commands: a clean, non-empty EDIT tab can be
  locked read-only for the session (the same allowed and blocked operations
  as VIEW; `SAVE`/`SAVE AS` and every edit are refused with `Command not
  available while locked (read-only): <command>`). `LOCK` rejects a modified
  buffer (`File has unsaved changes - SAVE or UNDO before LOCK`) and an empty
  one (`Nothing to lock - empty buffer`); repeating `LOCK` or `UNLOCK` gives
  `Already locked` / `Not locked`; a VIEW cannot be locked or unlocked. A
  locked EDIT is distinguished from VIEW by orange line numbers (`#f28500`);
  with `HEX RW` the nibble rows stay read-only and turn orange (blue with
  `HEX RO`). The lock is session state of the tab: not persisted, not
  undoable, it keeps the modified flag, survives a reload of the same file
  and is cleared when another file is opened in the tab.

- Reduced DFSORT `INREC(...)`/`OUTREC(...)` operands for `SORT`: rebuild
  records from `start,length` column groups (1-based, overlapping allowed,
  concatenated in the written order, short rows blank-padded) and an optional
  zero-padded `SEQNUM,width` (width 1..10, starts at 1, anywhere in the list);
  spaces inside the parentheses are accepted. `INREC` transforms all rows of
  the label range in original order before sorting/filtering (its sequence is
  the original row number), requires `BOUNDS *` and replaces the sort area
  with its output width. `OUTREC` transforms all remaining rows in final order
  after sorting/filtering (its sequence is the final row number); without
  `INREC` the normal `BOUNDS` sort runs first. Source columns must fit the
  source record, sequence overflow and fixed outputs over LRECL are refused
  before any change; `X`/`NX` only choose the reordered rows, duplicate
  filters see records after `INREC` and before `OUTREC`. Text tabs update
  LRECL to the final output width, fixed tabs keep LRECL and stay zero-padded.
  The small path is one undo step; the external merge (disk EDIT or in memory)
  applies both transforms lazily and reports ` - too large for UNDO`.
- Reduced DFSORT `INCLUDE(...)`/`OMIT(...)` condition filters for `SORT`:
  one optional condition anywhere among the operands (refused with `X`/`NX`
  and unless the whole record is in the `BOUNDS`) filters the rows of the
  label range before `INREC`, sorting and the duplicate filters. A condition
  is `start_col,length,op,'literal'` comparisons (`op` `EQ`/`NE`/`LT`/`LE`/
  `GT`/`GE`) joined by `AND`/`OR` and parentheses (`AND` binds tighter, no
  `NOT`); keywords/operators are case-insensitive and spaces outside literals
  are ignored, the literal preserves spaces/commas/parentheses/case with
  `''` for an apostrophe and its length must equal `length`, columns are
  1-based on the original row with short fields/rows blank-padded, and
  comparisons use the `Charset Hex` byte collation. `INCLUDE` keeps rows
  where true, `OMIT` the others; rows outside the label range stay untouched.
  Omitting every row removes the range successfully (never a duplicate-filter
  empty-result error). `INREC` numbers the kept rows `1..K` in original order
  (sequence overflow checked against `K`), then sorting, duplicate filter and
  `OUTREC` follow. Status: `Sorted - N row(s) removed (INCLUDE|OMIT)` with any
  duplicate-filter count appended. The small path is one undo step; the
  external merge filters during planning/run generation (omitted rows never
  enter the encrypted runs), compacts the order and reports
  ` - too large for UNDO`; fixed tabs keep their LRECL, text tabs change it
  only through `INREC`/`OUTREC`. Esc interrupts the condition scan with
  `Sort interrupted` before any change.

### Changed

- `Help > Primary extensions` now shows a compact SORT syntax block (with
  localized hover tooltips on `INCLUDE`/`OMIT`, `INREC`, `OUTREC`, `UNIQUE`,
  `FIRSTDUP`, `LASTDUP`, `ALLDUPS` and `NODUPS`) instead of the long SORT
  paragraphs; the full explanation remains in `Help` / `README` / `README_it`
  and `help.txt`.
- `SORT` in an in-memory EDIT tab no longer refuses a range over the memory
  budget with `SORT: N rows too large for memory`: it automatically falls back
  to the same encrypted external merge used by EDIT on disk (temporary encrypted
  runs in the swap directory, plus an on-disk permutation when it does not fit
  in memory) and then reorders the rows in place, without converting the tab to
  EDIT on disk. `BOUNDS`, flags, `X`/`NX`, stability and the duplicate filters
  keep their semantics; the undo history is discarded with
  `Sorted - too large for UNDO`, `Esc` interrupts with `Sort interrupted`, and
  the temporary run/order files are deleted at the end.
- Project version raised to `1.0.0-B3-SNAPSHOT`: the editor jar is now
  `mvsedit-clone-1.0.0-B3-SNAPSHOT.jar` and the installer
  `install-mvsedit-1.0.0-B3-SNAPSHOT.jar`, with the embedded payload and the
  installed launcher paths updated accordingly.
- `Help > About` now gives the project repository link
  (`https://github.com/epi155/mvsedit`) with the sources and complete
  documentation, in both English and Italian.

## [1.0.0-B2] - 2026-12-16

### Added

- `File > Open Recent` lists the last ten files opened for EDIT (newest first)
  in a submenu, one entry per file labelled `name [directory] charset` — with
  the record length appended to the directory for fixed records
  (`data.bin [/tmp:250] IBM1047`). Clicking an entry reopens it with
  the stored charset and LRECL through the `Open Special` rules. The list is
  shared by all windows, a file that no longer exists is pruned and entries
  not opened for more than 90 days expire, while a temporarily unreadable file
  is only hidden; `Clear List` (after a separator) empties it for every
  window. VIEWs are not recorded.
- `CHANGE` expands regular-expression **capture groups** in `string2` when
  `string1` is `R'..'`/`RC'..'`: `$1`..`$n` is group n, `$0` the whole match
  and `$$` a literal `$`, so
  `CHANGE R'(\d{4})-(\d{2})-(\d{2})' '$3/$2/$1'` rewrites `2026-12-13` as
  `13/12/2026` (clone extension). A `$` followed by anything else stays
  literal (`\3` is not a group reference) and a group that did not participate
  expands to nothing; a reference beyond the pattern's groups is refused
  before the text is touched (`Invalid replacement group $3 (the regular
  expression has 2 groups)`). A non-regex `string1`, a `P'..'` picture and an
  `X'..'` string2 are unchanged, with `$1` still literal text.
- `SORT` accepts the DFSORT duplicate options `FIRSTDUP`, `LASTDUP`, `ALLDUPS`
  and `NODUPS`, plus the `UNIQUE [FIRST|LAST]` filter (clone extension):
  `UNIQUE` keeps one row per distinct key (the first by default, the last with
  `LAST`) and removes the duplicates; `FIRSTDUP`/`LASTDUP` keep the first or the
  last row of every group of equal keys, `ALLDUPS` the whole group and `NODUPS`
  none of them, so only the keys that occur once survive. The status bar reports
  the removed rows (`Sorted - N duplicate(s) removed`,
  `Sorted - N row(s) removed (FIRSTDUP|LASTDUP|ALLDUPS|NODUPS)`), the filter is
  stable and needs the whole record inside the bounds, cannot be combined with
  `X`/`NX`, and a filter that would keep no row (`SORT FIRSTDUP: no duplicate
  keys - nothing removed`, `SORT NODUPS: all records have duplicate keys -
  nothing removed`) is refused leaving the file untouched. In EDIT on disk the
  external merge applies the filter while merging.
- Case-conversion line commands follow the IBM reference: `UC[n]`/`LC[n]`
  convert the marked row and, with `n`, the following `n-1` rows, while
  `UCC`/`UCUC` and `LCC`/`LCLC` are the two spellings of the same block mark
  (they can also be mixed): the inclusive block between the first and the last
  mark is converted in one undo step. A lone block mark stays pending for its
  partner, like `CC`/`DD`, so the block also works across `F7`/`F8`, `LOCATE`
  and `FIND`; on the excluded-lines message row it converts the whole hidden
  group.
- Middle-click paste on the data grid (Unix convention): the middle button
  moves the cursor to the cell under the pointer and pastes there exactly like
  `Ctrl+V`. On X11 it reads the **PRIMARY** selection first and falls back to
  the system clipboard when the selection is empty; `Ctrl+C`/`Ctrl+X` publish
  the copied block to PRIMARY too, so a selection copied in the editor can be
  pasted back with the middle button. Outside the data area (prefix, markers,
  virtual rows) the button does nothing. Clone extension: ISPF has no mouse.
- `EDIT` and `VIEW` accept the `START` format operands: `V`/`VB` force text,
  `F`/`FB` open fixed records, and the LRECL can be attached or separate
  (`EDIT F1024 foo`, `VIEW F 1024 foo`), defaulting to 80 and capped at 32760;
  the `B` suffix has no effect. Without a format the file stays text, as
  before. The charset follows the resulting format: text accepts `Charset File`
  charsets only, fixed requires a single-byte one-to-one charset (a group-A
  EBCDIC base becomes its `-B` variant). Without `CHARSET` the inherited
  charset is revalidated and an invalid one is an error, never a silent
  fallback. With no path (or a directory) `Open Special` starts with `Fixed`
  and the LRECL preselected. A lone `F`/`V`/`FB`/`VB` remains a file name unless
  another operand is present, and a format token with digits is always a
  format, so a file called `f80` is opened as `EDIT 'f80'` (or `./f80`).
- Several primary commands can be chained on one `Command ===>` line, separated
  by `;` (for example `X ALL; F FOO ALL`). They run left to right on the same
  buffer, the pending line commands run once before the first one, and the
  status line shows the last message. The sequence stops at the first failing
  command and at a command that opens a window or switches tab (`TREE`,
  `JTREE`, `STRUCT`, `STRUCTURE`, `HELP`, `MODEL`, `START`, `EDIT`, `VIEW`,
  `COMPARE`, `END`, `CANCEL`). A `;` inside a quoted operand (`FIND 'A;B'`, a
  quoted path) is not a separator, and empty segments are ignored; the history
  keeps the whole line, so `RETRIEVE` and `=` give the sequence back. Clone
  extension: ISPF has no chained commands.
- The `Command ===>` field accepts up to **512 characters** and scrolls
  horizontally inside its fixed span: the `Command ===>` / `Scroll ===>` labels
  never move and the cursor stays in the span, instead of locking the keyboard
  when the visible space is full. Left/right arrows scroll the text when
  something is hidden, `Home` returns to the start, `End` erases to the end of
  the whole command and `RETRIEVE` shows the tail of a long command.
  `Ctrl+Home` behaves like `Home` and `Ctrl+End` puts the cursor just after the
  last character of the whole command (`CmdText.length()`, trailing blanks
  included); plain `End` keeps the ISPF erase-to-end. Growing
  past 512 characters locks the keyboard (`command field full`). `Ctrl+A`
  selects the whole logical command from the command field (hidden text
  included) and only the real value from `Scroll ===>`; Shift+left/right extend
  the selection, `Shift+Home`/`Shift+End` select to the start/end of the
  command text or of the real `Scroll ===>` value by caret area (the labels do
  nothing), `Ctrl+C`/`Ctrl+X` copy/cut it and typing or pasting replaces
  the whole selection atomically, restoring it and locking the keyboard when the
  result would pass 512. Plain arrows collapse the selection; `Home`,
  `RETRIEVE` and a geometry change clear it. The `Scroll ===>` label now starts
  with a separating blank, so a full command never touches it. Clone extension:
  ISPF has no scrolling command line.
- `Help > About` shows the running version (read from the jar manifest, with a
  `development` fallback when the classes are not packaged) and the credits:
  the editor aims to provide the same facilities as the mainframe ISPF/PDF
  editor, adapted to a PC environment, and the code was developed with the AI
  model DeepSeek V4.1 Flash and the opencode harness.
- `TRIM [labela labelb] [X|NX]` primary command (clone extension: ISPF has no
  equivalent): removes the trailing blanks (`0x20` only) from the selected rows,
  the whole file without operands. `X`/`NX` keep only the excluded/not-excluded
  rows. It is one undo step; the first pass counts the changes, so a command
  with nothing to trim does not open an undo step. Above 100,000 changed rows or
  about 64 MiB of undo pre-images the history is dropped (`Trimmed N lines -
  too large for UNDO`). The scan is interruptible with `Esc` (a stop in the
  first pass changes nothing, one in the second keeps the rows already
  trimmed), it is refused on fixed-record files and in VIEW.
- `STRUCTURE|STRUCT [group-01] [labela labelb]` primary command (clone
  extension): a read-only window with the record layout of a COBOL copybook
  (level, name, picture/clauses, type, start, end, length of one occurrence).
  Only a level-01 name is accepted: the first occurrence in the label range (or
  in the whole file) is verified, while a 05/77 name and an 88 are errors.
  Without a name the file, or the labels, must contain exactly one level-01
  record, otherwise the name is required. The labels only limit the search: the
  structure runs from the record to the next level 01, the next level 77, a
  `SECTION`/`DIVISION` header or the end of the file. The source is read in the
  COBOL fixed format (columns 1-6 ignored, column 7 indicator, columns 8-72
  code, 73+ ignored); a `COPY` inside the structure refuses the command while
  one before the record or after the next one does not matter. `OCCURS` appears
  in the clauses column and `END` reaches the last occurrence; `SYNC` is
  ignored with a warning and 66/88 entries are not shown. Works in VIEW and is
  limited like `TREE`.
- A pure COBOL copybook without a known extension is recognised by content (a
  data level together with a data clause) and highlighted as COBOL.
- `REDO` primary command (clone extension: ISPF has no redo): re-applies the
  last undone change, exactly like `Ctrl+Shift+Z` / `Edit > Redo`; it is
  refused in VIEW like `UNDO`.
- The virtual system labels accept the ISPF aliases `.ZF`/`.ZL` for
  `.ZFIRST`/`.ZLAST`, in every command that resolves a label or a position
  (`CUT`/`PASTE`, `FIND`/`CHANGE`/`EXCLUDE`, `SORT`, `LOCATE`, `DELETE`, ...).
- `EDIT [path] [CHARSET name]` and `VIEW [path] [CHARSET name]`: open another
  file in a tab, like the nested ISPF session (read-only for `VIEW`). Without
  a path, or with a directory, the `Open Special` panel starts there (the
  active tab's directory, the home when the tab is empty) with `View`
  preselected for `VIEW`. A relative path starts from the active tab's
  directory, `~`/`~/...` expand to the home and spaces need quotes. The
  charset is text-only; without it the active tab's charset is inherited when
  still valid for text, otherwise the active `Charset File`. A missing file
  opens no tab; an empty clean tab is replaced, otherwise a new tab is added.
  The same file cannot be open twice in the same mode: a second `EDIT` switches
  to the `EDIT` tab and a second `VIEW` to the `VIEW` tab, both with an error
  message. A `VIEW` of a file open for `EDIT` is allowed and opens a new
  read-only tab with a warning, so the file can be edited and viewed at once.
- Protection against external changes: a file already open for **EDIT** in
  another tab of the same window is not opened a second time (the editor
  switches to that tab; `VIEW` tabs stay unlimited), and an open file is
  checked on disk every two seconds. If it changes or disappears outside the
  editor, a dialog offers `Reload` (re-read the file, keeping the cursor
  position, the text/fixed/VIEW format and the tab's charsets), `Keep` (accept
  the current disk state so `SAVE` writes over it, but a further change asks
  again), `Save As...` and `Cancel`. `Keep` and `Cancel` differ: `Keep` accepts
  the current disk state, so the next `SAVE` writes over it, while `Cancel`
  leaves the conflict pending and the next `SAVE` asks again. `SAVE` also
  re-checks the file stamp
  before writing, so a change the monitor missed still opens the dialog
  instead of overwriting the file. The popup text is localized.
- Cross-window safety: a live window publishes its EDIT tabs in
  `~/.mvsedit/open` (liveness through the same `FileLock` registry as the
  clipboard); opening a file that another live window is modifying asks
  `Open Anyway`/`Cancel` (default `Cancel`, `VIEW` requests are not checked).
  The registry is advisory and best effort: if the home is not writable the
  in-window guard still works. Orphaned entries left by a crashed window are
  collected at start-up and at exit (dead instances of this host and stale
  temporary files; entries of another host sharing the home are never touched).
- `Compare` in the external-change dialog: a read-only unified diff between the
  editor content and the file on disk (line numbers, `@@` hunks, added/removed
  counts, the editor font, `Esc` closes). It uses the tab's read charset and,
  for fixed records, the same LRECL; comparing never resolves the conflict by
  itself, the dialog is shown again afterwards.
- `COMPARE [path]` primary command: a read-only unified diff between the
  current tab and a file, like the nested ISPF `COMPARE`. The comparison is
  homogeneous with the active tab (a text tab reads the file as text with the
  tab's read charset, a fixed-record tab reads records of the same LRECL with
  the trailing `0x00` stripped); there are no `TEXT`/`FIXED` operands. Without
  a path a file chooser opens. The path follows the `EDIT`/`VIEW` rules
  (relative to the active tab's directory, `~`, quotes for spaces). Identical
  files only report `No differences with <name>`; a missing or unreadable
  file, or one too large for a line-by-line diff, is a status message. The
  window is selectable, uses the terminal font and closes with `Esc`; the
  command never changes the buffer or the file.
- `COPY [path] [AFTER|BEFORE label] [CHARSET name]` primary command: copies a
  file **into** the current tab, like the ISPF `COPY` (it is not a save). The
  destination is the labeled line or an `A`/`B` line command; an empty tab
  needs no destination. Without a path a file chooser opens; the path follows
  the `EDIT`/`VIEW` rules and a missing or non-regular file is a status
  message. The file is read as text with the tab's read charset or the explicit
  `CHARSET`. In a fixed-record tab a single source line longer than the LRECL
  refuses the whole command (no truncation). `COPY` is refused in VIEW, is one
  undo step, and consumes the marks only when it succeeds.
- `CREATE [path] [labela labelb] [CHARSET name]` and `REPLACE ...` primary
  commands: write the selected rows to a file. The selection is a label range,
  the `C`/`CC` or `M`/`MM` marked rows, or the whole buffer when there is
  neither; `M` moves the rows (removed only after a successful write).
  `CREATE` fails when the target already exists, `REPLACE` overwrites it or
  creates it. Without a path the Save dialog opens; a file open for EDIT in
  another tab or another window is refused, and so is the current file ("use
  SAVE"). A text tab writes text with its Charset File or the explicit
  `CHARSET`; a fixed-record tab writes LRECL-byte records and refuses a row
  that does not fit. The write is atomic, so a failure leaves the target
  untouched. In VIEW `C`/`CC`, a label range and the whole buffer are
  accepted; `M`/`MM` are refused.
- `START [FB [n]] [charset]` (clone extension, not ISPF) opens a new empty tab
  in the current window. Without operands the tab inherits the charset, the
  LRECL and the fixed-record format of the current tab; `V`/`VB` make a text
  tab and `F`/`FB` a fixed-record tab with LRECL `n` (80 when omitted, and not
  changeable later), a charset alone keeps the current format and LRECL, and
  the `B` suffix has no effect. The explicit charset follows the rules of the
  format (text: `Charset File` charsets only, no EBCDIC/UTF-16/stateful;
  fixed: single-byte one-to-one, a group-A EBCDIC base becomes its `-B`
  variant); the inherited charset is revalidated, so `START F` in a UTF-8 tab
  is refused with a red status message instead of opening an unusable tab.
  Examples: `START`, `START V 80`, `START FB 1024 ibm1047`.
- Windows: the installer now creates the **ISPF Edit** entry in the Start menu
  (a `.lnk` with the application icon, targeting `javaw -jar`, in the per-user
  or machine Programs folder) and registers the editor in *Open with* for text
  files that are not associated by default (`.xml`, `.csv`, `.json`, `.yaml`,
  `.properties`, `.log`, `.sql`, `.java`, `.c`, `.h`, `.cpp`, `.sh`, `.py`,
  `.js`, `.css`, `.html`, ...) without changing the default handler. The
  application is also registered in *Settings > Default apps*
  (`RegisteredApplications` + `Capabilities`) with a friendly name and icon.
  `--no-shortcuts` (and a GUI checkbox) skips the Start menu entry. The icon in
  *Open with* is best effort: Windows 11 takes it from the executable's PE
  resources, and the launcher is a `.bat`, which has none; the name and the
  registered entry are reliable, the icon is not guaranteed.
- `File > Open Special...` opens a file chooser with a full-width row carrying
  `Fixed`, `LRECL`, `View` and `Charset`. `View` forces read-only. Without
  `Fixed` the charset list is the `Charset File` list, the chosen charset is
  used to read and write that tab, and a single-byte non-one-to-one choice gets
  a status-bar warning (multibyte text charsets such as UTF-8 do not). With
  `Fixed` the file is read as records of `LRECL` bytes (default 80) and the
  list keeps only single-byte one-to-one charsets from `Charset File` +
  `Charset Hex`, replacing an EBCDIC base with its `-B` variant; reading and
  writing use the same charset. A chosen charset missing from the saved lists
  becomes a selected temporary entry valid for that tab, never saved. The
  standard large-file protections (swap/EDIT on disk/VIEW) still apply.
- `Delete`/`Backspace` on an active selection remove the selected text for
  real: in `Block` mode the rest of each row shifts left (rows may get
  shorter; no row is deleted), in `Text` mode the last row's tail joins the
  first row and the middle rows disappear, in either direction. A `Block`
  selection never joins rows. On fixed records a `Text` merge that would
  exceed LRECL is refused. `Ctrl+X` keeps the ISPF cut (copy and blank the
  cells, never move text). With no selection both keys still erase one
  character, and the operation is a single undo step.
- `Settings > Selection` chooses the selection model: `Block` (default, the
  same columns on every row, mainframe-style) or `Text` (the standard
  text-editor stream, from the anchor to the caret with partial first and last
  rows, in either direction). The choice is remembered across sessions and
  applies to `Shift+arrows` and mouse dragging. Switching the mode converts an
  active selection to the new kind, keeping the same anchor and endpoints (the
  next `Shift+arrow` therefore continues in the new model). `Ctrl+C`/`Ctrl+X`
  work the same in both models; cut still blanks the cells and never deletes
  rows.
- `Ctrl+A` / `Edit > Select All` selects the whole file, columns beyond the
  terminal width included, and `Ctrl+C`/`Ctrl+X` use it as usual. Trailing
  spaces are not selected (the copied rows stop at the last written character);
  with fixed records (`--lrecl`) the rectangle covers the whole LRECL, padding
  included. A selection over 8 MiB is refused with `Selection too large`.
- The mouse wheel scrolls the text by three data rows per notch (vertical only,
  three rows is fixed and independent of the `Scroll ===>` field, which keeps
  driving `F7`/`F8`/`F10`/`F11`). The cursor stays on its screen cell, hidden
  rows are skipped, and the wheel is ignored while the keyboard is locked, like
  any other input.
- `CUT` and `PASTE` now follow the z/OS ISPF operands. `CUT` accepts a range
  (`.ZFIRST .ZLAST`, two labels or two line numbers), `X`/`NX` to keep only the
  excluded or not-excluded rows, `APPEND`/`REPLACE` and, with no marks and no
  range, the whole file (excluded rows included). `M`/`MM` remove only the rows
  actually copied. `PASTE` accepts `AFTER`/`BEFORE label` (the token after the
  keyword is always the label), pastes into an empty file without a label, and
  `DELETE` removes the clipboard after a successful paste. `KEEP` is the
  default. On fixed records (`--lrecl`) inserted rows are truncated to LRECL by
  code point and the message reports `K truncated`; an overlay that would
  exceed the record is still refused.
- Named internal clipboards are now session data: up to 50 names plus
  `DEFAULT`, 8 MiB each, shared across windows. A per-instance file lock
  proves liveness; a clipboard is removed when no live window can read it
  (checked at start-up and at exit) and `PASTE ... DELETE` removes one on
  request. A window started after the clip was written is not a recipient and
  `PASTE` refuses it until a window that can read it re-saves it with
  `CUT name APPEND` (or `REPLACE`). `~/.mvsedit/clip` and `~/.mvsedit/inst`
  are `0700`, the clip files `0600`.
- COBOL highlighting now treats `END-CALL` as a reserved word, like the other
  scope terminators.
- The installer removes the jar of a previous version when installing into the
  same directory: `~/.local/share/mvsedit` (and the per-OS equivalents) no
  longer accumulates `mvsedit-clone-*.jar` files while the launcher points to
  the newest one. Only the editor jars are deleted; other files in the
  installation directory are left alone, and an old jar still in use on Windows
  only produces a warning.

### Changed

- `CREATE`/`REPLACE` on a tab that is not bound to a file (`noname`) now name
  the tab when they write the whole buffer (no labels, no line commands): the
  tab label, the window title, `Ctrl+S` and the name proposed by `Save As` use
  the new file, the buffer becomes clean (the disk holds its content, the undo
  history is kept) and the `CHARSET` used by the command becomes the tab
  `Charset File`, so a later save keeps the encoding. A tab that already edits
  a file is never renamed, and a partial selection does not bind either.
- `SORT` sort fields follow a strict grammar: the `A`/`D` order is written
  only **before** the columns of its field, it is optional and a field without
  it is ascending, so `SORT 65 70 D 30 50` is two fields (65-70 ascending,
  30-50 descending) and `SORT 1 10 A 20 20` is valid. A direction with no
  columns after it is refused (`SORT 65 70 A`), so a mixed or partial order is
  no longer an error and the previous `Specify A or D for every sort field`
  message is gone. Overlapping fields are still refused. This accepts the
  composite form `SORT .A .B A 65 70 D 30 50` and the documented
  `[A|D] start [end]` form only as a prefix, since a trailing order made a
  partial omission ambiguous.
- The Help pages (`F1` and `Help > ...`) open in a read-only, monospace,
  selectable panel: each page is as wide as its longest line (up to a fixed
  maximum) and the height is capped, so a short page such as `About` does not
  stretch and a long one such as `Primary extensions` scrolls instead of opening
  as a tall narrow column. The text can still be selected and copied.
- Opening the same file twice in the same mode is now an error with an explicit
  message: a second `EDIT` switches to the `EDIT` tab and a second `VIEW` to
  the `VIEW` tab (previously a duplicate `VIEW` was silently accepted as a
  switch). A `VIEW` of a file already open for `EDIT` is allowed and opens a
  new read-only tab with a warning, so one file can be edited and viewed at the
  same time; `VIEW path` now really opens read-only (an explicit path used to
  be opened as `EDIT` because the command's view flag was dropped).
  The status message of a successful open is no longer shown in the error
  colour.
- The data-area selection now uses **caret boundaries**, like a PC text editor:
  `Shift+Right` on `W` of `WORD` selects only `W` and leaves the cursor on the
  next cell, `Shift+Left` selects the character before the cursor, and a pure
  vertical `Shift+Down`/`Shift+Up` is a real one-column block (Text mode selects
  the rest of the line plus the start of the next one). `Ctrl+A` covers the first
  free column, so the last character of the longest row is always selected.
  `Ctrl+End` goes just after the last character of the current row (trailing
  blanks included, no longer to the last non-blank one) and `Shift+Ctrl+End`
  selects up to that position. A `Delete`/`Backspace` with a one-character
  selection really deletes that character; the gate now uses the new
  `Selection.isEmpty()` instead of `isSingleCell()`. In Text mode a selection
  that ends at the start of a row selects the line break: copy keeps the empty
  row and `Delete` joins the rows without losing the next row's text.
- Mouse dragging includes the cell under the mouse: going forward the cursor
  stops on the following cell, going back it stays on the cell under the mouse
  (before, the end cell was excluded).
- `STRUCT`/`STRUCTURE` no longer treats a level-01 `REDEFINES` as a second
  record: the redefinition is another view of the same memory area, so a record
  and its redefinitions count as one. Without a name the layout window shows
  the base record followed by its redefinitions (each with its own header, the
  redefining one marked `REDEFINES <target>`) and the structure runs through
  them, to the first level 01 that is not a redefinition of the area. A
  copybook with `01 CTSZFUNZ.` and `01 FILLER REDEFINES CTSZFUNZ.` now works
  with a bare `STRUCT` (before it asked for a name because of the two level-01
  entries), and `STRUCT .a .b` behaves the same inside the label range.
- An explicit **fixed LRECL** (`--lrecl`, `File > Open Special...`, `START F`)
  is limited to **1..32760**, the ISPF record limit: before any positive `int`
  was accepted, and a huge record could make every row a giant allocation. The
  LRECL of a text file is still the longest line and has no such cap.
- `CREATE`/`REPLACE` streams the selected rows to the target instead of
  building a list of all their texts, so writing millions of rows no longer
  doubles the memory, and `CREATE` commits with an atomic no-replace move, so
  an existing target is never overwritten. `CUT` of a range that passes the
  8 MiB clipboard limit aborts as soon as the limit is crossed instead of
  reading the whole buffer first.
- The 3270 block cursor no longer disappears when the whole window loses the
  focus: the component that had it (the data area or the command row) keeps
  painting it in place, so the terminal still shows where the cursor is. A focus
  move between components of the same window still shows only one cursor.
- A rectangular paste (`Ctrl+V`) that starts on a pending `I` row keeps the
  whole pasted block pending (yellow, six apostrophes, no line numbers) instead
  of leaving only the first row pending; `Enter` consolidates every pasted row
  and opens the next pending row below the block.
- `Help > Primary commands` is split in two pages: `Primary commands` lists
  the ISPF commands (with their usage) and `Primary extensions` holds the clone
  extensions (`TREE`/`JTREE`, `STRUCT`/`STRUCTURE`, `TRIM`, `START`, `REDO`,
  `LRECL`, `MODEL`, `HEX RW|RO`, `NULLS ON|OFF`) and the commands that behave
  differently from ISPF (`EDIT`/`VIEW`, `COMPARE`, `COPY`, `CREATE`/`REPLACE`,
  the internal CUT/PASTE buffers). The shorter pages no longer need one long
  popup.
- `STRUCT`/`STRUCTURE` shows the `TYPE` column with the File Manager style
  codes instead of `GROUP`/`ALPHANUMERIC`/`NUMERIC`: `AN` alphanumeric,
  `ZD` zoned decimal, `BI` binary, `PD` packed decimal, `FP` floating point,
  `DB` DBCS, `NA` national, `GR` group, `PT` pointer, `IX` index and `??` for
  an unsupported or unknown item. `DISPLAY-1` is now kept distinct from
  `NATIONAL` (`DB` vs `NA`) and `PIC G` is a real DBCS item (two bytes per
  position, `G(10)` is 20 bytes).
- `STRUCT`/`STRUCTURE` and `TREE`/`JTREE` read the COBOL fixed format the same
  way (`CobolFormat`): columns 1-6 and 73+ are ignored, column 7 is the
  indicator (blank = code, `D`/`d` = debugging line, still code, `*`/`/` =
  comment, `-` = continuation, any other character = compilation error and the
  line is ignored). `TREE` now skips a continuation line instead of treating it
  as a statement, keeps reading free-format programs, and no longer finds a
  label, `PERFORM`, `CALL`, `PROGRAM-ID` or `PROCEDURE DIVISION` in columns
  73+. `STRUCT` no longer treats a `*` in columns 1-6 as a comment (only
  column 7 does) and ignores a line with an invalid indicator.
- `STRUCT`/`STRUCTURE` shows `PIC` in the parenthesized notation when possible
  and drops the non-significant leading zeros of the repeat counts:
  `PIC 9999999999999V99` and `PIC 9(00013)V9(00002)` both become `9(13)V9(2)`.
  An edited picture keeps its symbols and separators as written
  (`9,999,999,999,999.99` and `9.999.999.999.999,99` do not change) while its
  counts are normalized too (`9(03),999` → `9(3),999`).
- `SORT` now estimates the keys, the sortable rows and the undo pre-images it
  needs before starting. A range over the memory budget in **EDIT on disk** is
  sorted with an external merge: the rows are read in blocks, each block is
  written to an encrypted run (AES-128-GCM, in the swap directory) and the
  runs are merged into a permutation that the piece table applies lazily, so
  the text is never copied row by row and a file of millions of rows does not
  run out of memory. The undo history is discarded for this path (the status
  bar says `Sorted - too large for UNDO`, `Esc` interrupts with
  `Sort interrupted`), and the temporary files are deleted when the sorted
  range is closed or the tab closes. An in-memory tab whose range is over the
  budget is still refused with `SORT: N rows too large for memory` instead of
  risking an out-of-memory; a range that fits keeps its single undo step as
  before.
- Performance: a regular expression in `FIND`/`CHANGE`/`EXCLUDE` is now
  compiled once per command instead of once per row and per match; the paint
  reads the text of each visible row once per pass (the two hexadecimal rows of
  a record and the highlighter share it instead of decrypting the journal three
  times in **EDIT on disk**); and the external-change monitor starts its
  periodic check with the first open file and stops it when the last one is
  closed, so a window with no tabs no longer wakes a thread every two seconds.
- COBOL highlighting now covers the missing figurative constants `ZERO`,
  `HIGH-VALUE`, `HIGH-VALUES`, `QUOTE`, `QUOTES` and `NULLS`. The reserved-word
  list has moved out of `CobolHighlighter` into the bundled resource
  `cobol-keywords.txt` (one word per line, comments allowed), so it can be
  maintained without touching Java; the end user always gets the list shipped
  with the jar. The list was deduplicated (it had `DISPLAY` and
  `WORKING-STORAGE` twice), and a missing/corrupt resource now only disables
  keyword colouring with a warning instead of failing the editor.
- `--charset` now follows the same text/fixed split as `File > Open Special...`.
  Without `--lrecl` it takes any `Charset File` charset (UTF-8 and the multibyte
  text charsets included, EBCDIC refused) and sets the tab's read **and** write
  charset without touching `Charset Hex`, which stays on the stored preference.
  With `--lrecl` it still takes a single-byte charset, and the effective one
  (an EBCDIC group-A base normalized to its `-B` variant) is used for reading,
  writing and `Charset Hex`. A charset missing from the saved lists becomes a
  selected temporary entry, never persisted. A fixed single-byte charset that is
  not one-to-one now opens in VIEW with a notice; `--view` keeps the
  byte-faithful charset, so an EBCDIC group-A base still uses `-B` in VIEW, and a
  file too large for EDIT falls back to VIEW with the same charset. This removes
  the old divergence where `--charset` was single-byte even for text.
- Switching `Settings > Selection` with a selection in progress now converts
  that selection to the chosen model: `Block` → `Text` turns the rectangle into
  a stream, `Text` → `Block` turns the stream into a rectangle, keeping the
  same anchor, caret and direction, so the next `Shift+arrow` extends it in the
  new model. Selecting the mode already in use leaves the selection alone.
- Clipboard bodies are now encrypted at rest. Each window generates an
  ephemeral EC P-256 key pair at start-up (the private key never touches the
  disk) and publishes only its public key; a clipboard body is AES-128-GCM with
  a random per-save key, wrapped for every live window with ECDH-ES. The header
  (creator, host, recipients) is authenticated as additional data, so editing
  it makes the clipboard unreadable instead of silently accepted. A window that
  was not open at the time of the `CUT` cannot read the clipboard. Clips in the
  old plain-text format (`ISRCLIP` v1/v2) are removed at the first start.
- Clipboard names are now `[A-Z0-9_]{1,32}` and cannot be Windows device names
  (`CON`, `NUL`, `COM1`, ...); a name with dots or dashes is invalid.
  `CUT DISPLAY` answers that it is not supported; `ASCII`, `EBCDIC`, `UTF8`,
  `EDITSET` and `ASIS` are accepted and ignored. A failed `CUT`/`PASTE` now
  keeps the typed marks so they can be corrected instead of clearing them.
- The `TREE`/`JTREE` window no longer uses a fixed 900x600 size and the
  default font: it follows the editor font family at the menu size (never below
  10 px) and is only as wide as the deepest line of the tree (a COBOL label
  plus its nesting), clamped so a very deep tree still opens at a usable
  width. `JTREE` keeps the 600 px height and scrolls.
- The hexadecimal rows now stop at LRECL: when the record is narrower than the
  window, the cells to the right of the record show no nibbles, like the formal
  padding of `NULLS ON`. The bytes inside the record are unchanged (a short
  fixed record still pads to LRECL with the space byte in VIEW and `0x00` in
  EDIT), and `HEX DATA` leaves two blanks per cell past the record.
- Project version raised to `1.0.0-B2`: the editor jar is now
  `mvsedit-clone-1.0.0-B2.jar` and the installer
  `install-mvsedit-1.0.0-B2.jar`, with the embedded payload and the
  installed launcher paths updated accordingly.
- The in-memory EDIT threshold is now shared by the open tabs: a new file can
  still use only the free part of the 55% heap budget, after the memory already
  taken by the other tabs (in-memory text and undo, VIEW caches, EDIT-on-disk
  text). Two large files no longer both pass the old per-file check, and the
  VIEW row caches are divided among the tabs instead of being 64 MiB each. The
  disk-edit prompt now says `Not enough memory` instead of `Very large file`,
  because the file itself may be small.
- The active tab is now clearly distinguished by its background: light blue
  `#C8DDF2` for the active tab, light grey `#EEEEEE` for the inactive ones.
- The old **title row is now a tab bar** outside the counted 3270 area: it
  shows one tab per open file, with the name in black (red when the file has
  unsaved changes) and keeps the `Columns` indicator on the right. The tab bar
  does not belong to the terminal, so an `80x24` screen now has 21 data rows
  instead of 20, and the `EDIT`/`VIEW` tag is gone (the prefix line-number
  colour, green or blue, still tells the mode). `File > New Tab` (`Ctrl+T`) or
  the `+` cell opens an empty tab; `F9`/`Shift+F9` cycle through the tabs,
  `Open...` and a dropped file go to a new tab, and `F3`/`Ctrl+W` close the
  active one (the last tab closes the application).
- The window title now shows the active tab and the 3270 geometry:
  `AWIXMP.cbl — ISPF/PDF Editor 80x24` (Unicode em dash U+2014, then a single
  space before the `CxR` size), or `noname — ISPF/PDF Editor 80x24` for an
  empty tab. It follows tab switches, Save As, the Screen menu and the `MODEL`
  command; a long file name is not truncated in the title, unlike the
  20-character tab label.
- The tab status icon on the left is gone: a modified file is shown by its
  **name turning red** (`#C00000`, black when saved). The close button uses the
  `em-close` icon on the right and the `+` cell uses `em-new`. The Help pages
  (`F1` keys, `help.txt`, the module README) now describe the new tab keys, the
  close icon and the red name instead of the old `*` marker.
- The `TREE`/`JTREE` and `STRUCT`/`STRUCTURE` sections of the manual show a
  screenshot of the window; the documentation images live in
  `mvsedit-clone/docs/`.

### Removed

- The `File > Replace...` menu entry has been removed: with tabs it is
  redundant, since `Open...` opens a new tab or reuses the current one when it
  is empty (a non-empty tab is closed with `Cancel`/`F3`). The `REPLACE`
  primary command is unchanged.

### Fixed

- A window started without a file labels its tab and title `noname`, exactly
  like `File > New Tab`, instead of `noname.txt`; the same name is used for the
  empty buffer left by an unreadable startup file and by the quit prompt.
  `Save As` no longer proposes `noname.txt` for a buffer that is not bound to
  a file.
- After `START`, `File > New Tab`, the `+` cell or the replacement tab of a
  failed disk EDIT the caret now starts at the beginning of the command line,
  like `HOME`, with the `Top of Data` marker selected; it used to sit on the
  non-addressable column 0 of the marker and was not visible. An empty file
  opened in the tab behaves the same way.
- A command executed by **F5** (a `FIND`/`CHANGE` typed on the command line and
  consumed by the PF key, the documented `CHANGE` workflow) is now recorded in
  the command history: `F12`/`RETRIEVE` and `=` propose it again instead of
  answering `No command history`. A plain `RFIND` on an empty line still
  records nothing.
- Typing in **insert mode** no longer stops one column before the end of the
  record and no longer leaves an unwritten blank after the cursor: the padding
  now stops at the caret cell, so the whole record (all LRECL columns) can be
  typed and `record full` is reported only when the record is really full.
- `STRUCT` no longer reports `PIC X(39)`/`PIC A(9)` as zoned decimal (`ZD`):
  the type was decided by looking for the digit `9` anywhere in the picture,
  including the repeat count, so an alphanumeric `FILLER` with a count of 39
  became `ZD`. The type now ignores everything inside `(...)`, so `X(39)` stays
  `AN` while `9(39)` is still `ZD`.
- `File > Open Special...` accepts a file name typed or pasted into the
  chooser's *File Name* field without selecting it in the list: the custom
  *Open* button used to read only the list selection and reported `Choose a
  file to open` even though the file existed. The typed name now wins, exactly
  like the standard `JFileChooser` button, and a relative name is resolved
  against the current directory (`~` expands to the home).
- `STRUCT` reads a `PIC` that contains spaces: `PIC 9(   5)`, `PIC 9(5)`,
  `PIC 9(005)` and `PIC 9 (  5  )` are the same picture (length 5, not 1), and
  the space before a following clause (`VALUE`, `COMP-3`, `OCCURS`, ...) never
  swallows it into the picture.
- The external `SORT` of an **EDIT on disk** file now takes a swap lock for the
  whole merge, so two SORTs (two tabs or two windows) can no longer plan the
  same free space and fill the disk together: the second one reports `SORT:
  swap space busy (another SORT is running) - try again later` and changes
  nothing. The space check now counts only the participating rows (`X`/`NX`)
  plus the final order file when it lives on disk, and a write failure on a
  full disk reports `SORT: not enough swap space (disk full)` instead of a
  generic temporary-file error. The lock file stays in the swap directory on
  purpose: deleting it would let a waiter on the old file and a new process
  hold two different locks.
- An undo step that alone exceeds the 64 MiB budget is now dropped instead of
  growing without a limit: a `CHANGE ALL`, a block copy/repeat or an in-memory
  `SORT` over a very large range used to store every pre-image of the open step
  until the heap ran out, because the budget was checked only when the step was
  closed. The edit is kept, the history is discarded and the status bar says
  `- too large for UNDO` (like a bulk delete over the limit).
- A bulk delete is checked against the undo budget by **bytes**, not only by
  the 100,000-row cap: in **EDIT on disk** the removed rows are no longer
  cloned once the pre-images pass the budget, so deleting 100,000 wide fixed
  records (several GB of clones) drops the history cleanly instead of
  exhausting the heap. The command reports `- too large for UNDO` too.
- `SAVE AS` refuses a target that is a directory or is already open for EDIT
  in another tab or another window, exactly like `CREATE`/`REPLACE`: before,
  writing it left that other copy with a content different from the disk (and
  its external-change monitor asked for a reload). The check runs before the
  tab is rebound to the new path, so a refusal changes nothing.
- A text save refuses a row that contains an embedded line terminator
  (`line N contains an embedded line break - a text file cannot store it`) and
  leaves the target untouched, instead of writing a record that would split in
  two on reload. Such a row can only come from a binary-safe clipboard cut from
  a fixed record: `PASTE` now refuses it up front in a text tab (with the
  clipboard line number) while a fixed tab keeps the bytes.
- `TREE`/`JTREE` and `STRUCT`/`STRUCTURE` cap the rendered text at 4 MiB
  (`... (output truncated)` / `... (table truncated)`): a deep PERFORM chain
  grows the branch prefix at every level and a pathological copybook can make
  the table very wide, so the read-only window could otherwise hold a
  multi-megabyte string built just for the display.
- The instance registry creates its `<id>.lock` with an atomic `CREATE_NEW`
  and retries another id on a collision; the old `exists()`-then-open could
  lose the race with another starting window and fail the start-up instead of
  picking a free id.
- **A text save never replaces an unmappable character with `?`**: saving a
  text file with a charset that cannot represent a character now fails with
  `character not representable in NAME` and leaves the target untouched
  (`SAVE`, `SAVE AS`, `CREATE`/`REPLACE` and the EDIT-on-disk save all use the
  strict encoder). Before, `OutputStreamWriter` silently substituted `?`, so a
  charset mismatch corrupted the file without a warning.
- A save now follows a **symlink** to the file it points to instead of
  replacing the link with a regular file.
- A failed `SAVE AS` restores the previous file path, the tab name and the
  external-change tracking instead of leaving the tab bound to the path that
  was never written.
- A **damaged external SORT scratch file** blocks the save (`a sorted row could
  not be read (the sort order is damaged)`) and leaves the target untouched,
  instead of writing blank or duplicated rows.
- `TREE`/`JTREE` and `STRUCT`/`STRUCTURE` on an **EDIT on disk** tab now apply
  the same 256 MB estimate as in VIEW: before only the 200,000-row limit
  applied, so a large disk-edit program could be read into memory just for the
  tree and exhaust the heap. A pathological COBOL picture or `OCCURS` count no
  longer overflows to a negative size in the STRUCT table.
- The uninstaller removes only the files the installation created (editor jar
  and older versions, icons, launcher, `install.properties`): a user file left
  in the install directory survives, the directory is deleted only when empty
  and a shared directory such as `~/.local/bin` is never removed.
- The installer extracts the payload and writes the launcher and
  `install.properties` through a temporary file and an atomic move, so an
  interrupted install never leaves a truncated jar or launcher. The launcher
  quotes the path for its shell (spaces, `$` and quotes in bash, `%` in a
  Windows `.bat`).
- `STRUCT`/`STRUCTURE` sizes the IBM `COMPUTATIONAL-1`, `COMPUTATIONAL-2` and
  `COMPUTATIONAL-3` aliases like `COMP-1`, `COMP-2` and `COMP-3` (before they
  were treated as display items). The `SIGN` clause is now read in full:
  `SIGN LEADING SEPARATE` and `SIGN TRAILING SEPARATE` add the sign byte in
  either position, an embedded `SIGN LEADING`/`SIGN TRAILING` (overpunch) adds
  none, and the normalized clause appears in the `PICTURE / CLAUSES` column.
  `BIT` and `OBJECT REFERENCE` are marked unsupported (`??`) instead of
  guessing a size.
- `SORT` in **EDIT on disk** keeps the session flags of a line that stays in
  place or is swapped: the exclusion, label, `=CHG>` and the other flags are
  copied before the old cell is discarded, and the line is read eagerly so a
  cycle (for example `b,a`) no longer loses the flags of the row it overwrites.
  Rows rewritten in bulk also spill to the encrypted journal as soon as the
  text budget is exceeded, instead of keeping the whole new text in memory
  until the next text change.
- A stale external-change event no longer produces a dialog for a file that is
  already what the editor knows (for example the event was captured before the
  user's own `SAVE`): the decision is taken on the file's state at delivery
  time, not on the stamp carried by the event. A real change is still reported,
  a deleted file included.
- Cancelling `Save As` from the external-change dialog (or during a `SAVE`) is
  now reported as a cancellation (`the file was not written`) and never as a
  successful save; cancelling `Reload` at the same point leaves the change
  pending and aborts the save with an explicit message instead of saying
  nothing.
- A corrupt or truncated EDIT-on-disk swap journal no longer puts empty rows
  into the saved file: the affected row reads as empty and the save is refused
  with `edit journal read failed`, leaving the original file untouched.
- An **EDIT on disk** whose index fails at open, or whose original file can no
  longer be read while saving (an I/O error on a row, a lost reader), is now
  fail-closed: `SAVE` refuses to write and leaves the target untouched, instead
  of writing the rows it could not read as empty (fixed records as zero-filled
  records). A fixed record that cannot be read is an explicit error, never a
  record of `0x00`; a rebase that cannot reopen the saved file keeps the buffer
  unchanged and asks for a reopen. The failed open closes its tab (replaced by
  an empty tab when it was the only one), so no writable buffer stays bound to
  the file. The same sticky read-failure flag covers VIEW reads.
- On a home directory shared by several machines, the lock and public key of an
  instance running on another host are never deleted as if the process were
  dead, and the instance still counts as alive when deciding whether a
  clipboard can be collected. The host is recorded in `<id>.lock` and
  `<id>.pub`; files written by the previous version stay readable.
- The open-files cleanup no longer removes the registry entry of a window that
  started while the scan was running: the alive list is re-read before deleting
  an entry, both in `collect` and in the cross-window check.
- Saving a large file in **EDIT on disk** no longer loses the text when the
  atomic rename fails (a file locked by another program, a read-only directory):
  only the rename is retried, and only when the target is the session's own
  file; the same temp file is moved with the reader closed, and if the second
  attempt fails the reader is reopened so the original rows stay readable
  instead of appearing empty. The exception reported is the real one (the
  second, with the first as suppressed), a write or attribute error is no
  longer retried, saving to another path never rebases the session on the new
  file, and the temp file is created with a unique name and the target's
  attributes. The same applies to fixed records (`--lrecl`).
- After a save that had to close the reader (Windows rename path), the
  per-row session state now follows the text: exclusions, `=COLS>`/`=BNDS>`/
  `=TABS>`/`=MASK>` markers, `HEX`, `TE`, pending `I`/`I[n]`, labels and
  `=CHG>` are migrated to the new row ids. Before, they stayed on the old ids,
  so after the save they pointed at the wrong rows (and the stale positive
  ids could be inherited by a later insert).
- The per-window memory estimate now counts the **undo/redo history** of an
  EDIT-on-disk tab (removed rows live in its undo frames) and the redo deck of
  an in-memory tab: before, a tab with a large history looked small, so the
  next file could be opened in memory and exhaust the heap.
- `Compare` on a huge tab no longer risks running out of memory: the editor
  side is read with the same row/byte limits as the disk side (a tab with
  millions of rows is refused before its text is copied into a list) and the
  diff window shows at most the first 20,000 lines / 4 MiB of text, with a
  localized `diff truncated` note when it cuts something. The added/removed
  summary is still computed on the full diff.
- `CUT`/`PASTE` no longer turn the characters U+000A/U+000D into spaces: the
  internal clipboard writes every row on one physical line with `\\`, `\n` and
  `\r` escaped (format v4), so a fixed record keeps its 0x0A/0x0D bytes. A
  `CC`/`CC` block cut and pasted into a fixed binary file now comes back byte
  for byte; the same holds for a literal backslash and for NUL. Clips of the
  previous format (v3) are refused and collected. `MAX_BYTES` now counts the
  escaped body.
- A `DD..DD` block on a huge file (millions of rows) no longer freezes the
  editor with the CPU at 100%: the block is now computed from the sorted marks
  (the old code did `rows.contains(i)` for every row, O(n²)) and removed in
  bulk (`Buffer.removeRows` → one piece-table drop in EDIT on disk) instead of
  one `remove` per row. A deletion larger than the undo history keeps the work
  and reports `- too large for UNDO`; a `D[n]`, `DELETE`, a CUT/MOVE block and
  the Text-mode delete use the same bulk path.
- The external `SORT` of an **EDIT on disk** file can no longer allocate a
  block larger than its memory budget: a block now holds
  `budget / (4 * key width + 96)` rows, without the old 1,000-row floor, so a
  very wide key (the whole fixed record, up to 32,760 columns) no longer asks
  for hundreds of megabytes and risks an out-of-memory. The encrypted run files
  open their read channel only when the merge reaches them, so a sort that
  produces many small runs does not exhaust the file descriptors.
- `I[n]`/`TS` consolidation, `TE`/`TF` finalization and the `M`/`MM` removal of
  a copy/move no longer scan the whole buffer nor call `getLines().remove` once
  per row: they use the cached pending-row index and remove contiguous ranges
  with `Buffer.removeRows`. A pending block in a multi-million-row EDIT-on-disk
  tab no longer freezes on `Enter`, `CUT`/`PASTE` or a `TF`.
- A lone `DD` now waits for its second mark (like `CC`/`MM`), so a block can be
  set across `F7`/`F8` or across a `LOCATE`/`FIND` typed on the same `Enter`
  (prefix commands run before the primary command); before, the first `Enter`
  deleted one line and the block deleted much less than marked. Use `D` for a
  single row.

- Closing a background tab no longer changes the active tab: with `A`, `B`, `C`
  open and `C` active, closing `A` keeps `C` active (the save dialog still
  works on the tab being closed, then the previous tab is restored). The
  `CardLayout` keys are now monotonic, so a tab opened after a closure no
  longer overwrites the card of a tab still open (two tabs showed the same
  content).
- `PASTE` now honours `A` on `Top of Data` and `B` on `Bottom of Data` as paste
  targets instead of complaining `PASTE: mark A/B/O/OO lines or specify
  AFTER/BEFORE label`. The marker targets are folded after the pending block is
  closed, so the boundary index is correct, and the marker edit is kept when
  the paste fails.
- A rectangular selection is no longer stretched to the cursor while scrolling:
  the block is anchored to the file cells, so `F7`/`F8`, `PgUp`/`PgDn`, the
  mouse wheel and `UP`/`DOWN` leave it exactly as it was (it moves with the
  text and may leave the window; `Ctrl+C`/`Ctrl+X` still use it). After a
  scroll the next `Shift+arrow` starts a new selection instead of extending the
  old one from a far-away anchor.
- **Undoing back to the original content clears the modified flag**: the tab
  name goes black again (and `END`/`CANCEL` no longer ask to save) when the undo
  history reaches the state that was loaded or last saved. Redoing past it
  marks the file modified again. If the original state has already fallen out
  of the undo history (a step limit or the memory budget), the file stays
  modified even after undoing everything, because it really is not the
  original any more. Saving closes the current undo step instead of discarding
  the history, so undo/redo keep working across a save.
- Saving an EDIT-on-disk file with fixed records (`--lrecl`) now clears the
  modified flag like the other save paths.
- Changing the terminal model (`Settings > Screen`, `MODEL`) now resizes **all**
  the open tabs: before, only the active panel adopted the new geometry, so
  switching back to a tab opened earlier showed the old number of rows.
- The manual, the quick help and the help pages no longer contradict the
  editor: `Selection` and `About` appear in the menu lists, only `Cancel`
  leaves the large-file prompt without opening a file (`Esc` and closing the
  window count as `View`), `RENUM` is documented as accepted without effect,
  `LRECL`/`COPY` are in the right VIEW lists, and the obsolete note about
  `0x0A` in the internal clip buffers (escaped since format v4) is gone.
- **An unreadable file at startup is never left bound to an empty buffer**: if
  the requested file existed and the open failed, the tab is now `noname`
  with no path, so `SAVE` behaves like `Save As...` instead of truncating the
  file the editor could not read. A file that did not exist (a new path) is
  still bound to the empty buffer, so `SAVE` creates it.
- Every atomic save now forces the temporary file to stable storage before the
  rename and the directory after it (best effort), so a reported save survives
  a power loss. A target name close to the file-system limit no longer makes
  the temporary name exceed `NAME_MAX` and fail the save.
- The installer writes the desktop entry, the MIME database, `mimeapps.list`,
  the macOS `Info.plist`, the icons and the launchers through a temporary file
  and an atomic move too, so an interrupted install cannot leave a truncated
  configuration. The shell `PATH` block is quoted with POSIX single quotes
  (spaces, `$`, backticks and apostrophes in the install directory work) and
  has explicit `# mvsedit-bin` / `# mvsedit-bin end` markers, so it can be
  removed exactly; a profile created by the installer is private (0600). The
  macOS `Info.plist` escapes XML characters, and `mimeapps.list` entries are
  added and removed by exact line match: another program's
  `text/x-cobol=mvsedit.desktop.old` survives. A literal `%` in the launcher
  path is doubled in the desktop entry instead of being read as a field code.
  The macOS uninstaller removes only the files it created and leaves any user
  file inside `ISPF Edit.app` alone.
- In the external-change dialog, a dirty buffer labels the reload button
  `Reload (discard changes)`, so the click that loses the editor content is
  explicit. A listener that throws on one changed file no longer hides the
  changes of the other open files (the monitor stays alive).
- `TREE`/`JTREE` no longer risk a `StackOverflowError` on a deeply nested
  `PERFORM` chain: the tree and its rendering are built iteratively and stop at
  1,000 levels, where `TREE` shows a `... (tree truncated)` line.
- The per-instance public key used by the internal clipboard is published
  through a temporary file and an atomic move, so a window starting while
  another one reads the registry never sees a truncated key.
- `TF`/`TE` no longer read past the line on a degenerate width 0 or 1 bounds
  window.

## [1.0.0-B1] - 2026-11-21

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
- Project version raised to `1.0.0-B1-SNAPSHOT`: the editor jar is now
  `mvsedit-clone-1.0.0-B1-SNAPSHOT.jar` and the installer
  `install-mvsedit-1.0.0-B1-SNAPSHOT.jar`, with the embedded payload and the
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

