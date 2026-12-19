# AGENTS.md

Technical notes for developers and AI agents working on this repository. User
documentation lives elsewhere — see [Documentation](#documentation-map).

## What this repository is

A multi-module Maven project (Java 11) implementing a Swing desktop clone of the
IBM mainframe ISPF/PDF Editor panel. No runtime dependencies (JDK only); JUnit 5
for tests.

| Path | Module | Output |
|---|---|---|
| `pom.xml` | parent (`packaging: pom`) | — |
| `mvsedit-clone/` | the editor application | `target/mvsedit-clone-1.0.0-B3-SNAPSHOT.jar` |
| `mvsedit-installer/` | Linux/Windows installer | `target/install-mvsedit-1.0.0-B3-SNAPSHOT.jar` |

Package root `mvsedit`; entry points `mvsedit.App` (editor) and
`mvsedit.install.Installer` (installer).

Reference material in the working tree (screenshots, IBM documentation,
sample text and COBOL files, design notes) is **not** a build input and not part
of the project. Refer to it generically in code, tests and docs:
"screenshots provided", "IBM documentation", "reference examples". Do not add
file names of that material to the documentation. The only exceptions are the
three documentation images in `mvsedit-clone/docs/` (`screenshot_mvsedit.png`,
`screenshot_tree.png`, `screenshot_struct.png`): they are project assets,
referenced by the module READMEs with a relative path.

## Commands

Run from the repository root unless stated otherwise.

- `mvn test` — headless suite of both modules (about 20 s): `mvsedit-clone`
  ~2650 tests, `mvsedit-installer` 71 unit tests.
- `mvn verify` — adds the installer integration test (`InstallIntegrationIT`,
  failsafe): a full install/uninstall in a temporary directory.
- `mvn package` — both modules. The editor jar is **obfuscated** (R8): classes
  are renamed (`a/b.class`), `mvsedit.App` keeps its name (manifest and
  "Open in New Window"), resources are untouched.
- `mvn -Pplain package` (in `mvsedit-clone/`) — same jar **without**
  obfuscation (readable names, handy for debugging).
- `mvn -pl mvsedit-installer -am package` — installer only (embeds the editor
  jar and icon as resources).
- `mvsedit-clone/tools/smoke-jar.sh [jar]` — starts the built jar and checks it
  really comes up (process alive + EDT started + manifest/resources in place).
  The JUnit suite is headless and does **not** cover the Swing wiring, so this
  is the only guard against a broken package. It needs a display.
- `java -jar mvsedit-clone/target/mvsedit-clone-1.0.0-B3-SNAPSHOT.jar [file] [--view]
  [--edit-large] [--at x y] [--charset NAME] [--lrecl N] [--model N|CxR]` — runs
  the GUI (`--edit-large`: EDIT on disk without the three-way prompt).
- `java -jar mvsedit-installer/target/install-mvsedit-1.0.0-B3-SNAPSHOT.jar [options]` —
  installer (`--gui`, `--console`, `--uninstall`, `--yes`, `--dir PATH`,
  `--system`, `--assoc-txt`, `--no-associations`, `--no-path`).

CI (`.github/workflows/ci.yml`) runs `mvn -B test`; the release workflow runs on
`v*` tags, checks that the tag equals the POM version, builds both modules and
publishes the artifacts.

## Obfuscation gotchas

- **Do not switch back to ProGuard**: it rewrites the `StackMapTable` frames
  wrongly and the jar dies at startup with `VerifyError` (verified with 7.1.1
  and 7.10.0, the latest). R8 (`com.android.tools:r8`, from the Google
  repository) is its successor and handles them correctly; the rules file
  `proguard-rules.pro` uses ProGuard syntax.
- **R8 is pinned to the 8.x line** (`r8.version` in `mvsedit-clone/pom.xml`,
  now `8.13.25`, the last 8.x release): the build runs under Java 11 and this
  version is verified there. R8 9.x is the AGP 9 line (JDK 17 toolchain,
  Android-oriented behaviour changes); its jar also runs on Java 11, but it
  brings nothing to this desktop app. Any bump must be checked with
  `mvn clean verify` and `tools/smoke-jar.sh`, because the JUnit suite never
  exercises the obfuscated jar.
- The build needs the JDK classes as an analysis library: R8 cannot read
  `.jmod` files, so `mvsedit-clone/src/build/java/JmodLib.java` (run via the
  Java 11 single-file launcher) extracts them into `target/jdk-lib`.
- Anything reachable only by **reflection** or by **class name in a string**
  would break: the app has no reflection on its own classes, and the only class
  name in a string is `"mvsedit.App"` in `control/NewWindow.java` (covered by
  the `-keep` rule). If you add reflection, add a matching `-keep` to
  `proguard-rules.pro`.
- **Load bundled resources by absolute path**: R8 renames the packages of the
  classes (`a/b.class`) but leaves the resources untouched, so
  `CobolHighlighter.class.getResourceAsStream("cobol-keywords.txt")` would look
  next to the obfuscated class and fail. Use
  `getResourceAsStream("/cobol-keywords.txt")`, as `CobolKeywords` and
  `AppIcon` do.
- The jar plugin uses `<forceCreation>true</forceCreation>`: without it Maven
  keeps a stale jar when switching between the plain and obfuscated builds.
- Maven does not delete resources removed from the sources in
  `target/classes`: after moving or deleting a resource run `mvn clean
  package`, or the old copy still ends up in the jar (the smoke test checks
  this).

## Installer module

- `mvsedit.install` (`src/main/java/mvsedit/install/`): `Installer` (CLI +
  dispatch), `InstallerGui` (Swing wizard), `InstallLayout` (per-OS paths),
  `PayloadExtractor`, `ScriptWriter` (launcher `.sh`/`.bat`), `IcoWriter`
  (PNG → ICO), `IcnsWriter` (PNG → ICNS), `PathUpdater`/`LinuxPathUpdater`/
  `MacPathUpdater`/`WindowsPathUpdater`, `AssociationManager` +
  Linux/macOS/Windows implementations (`DesktopEntry`, `MacAppBundle`,
  `WindowsAssociationManager`), `InstallFiles` (atomic configuration writes),
  `ShellProfile` (the quoted PATH block), `StartMenuShortcut`, `Reg`,
  `Uninstaller`, `StaleInstall` (old jars of previous versions).
- The editor jar and `ispf-e-128.png` are copied into `target/classes/payload/`
  by the `maven-dependency-plugin` / `maven-antrun-plugin` before packaging.
- Default locations: user Linux `~/.local/share/mvsedit` + `~/.local/bin`;
  system Linux `/opt/mvsedit` + `/usr/local/bin`; user macOS
  `~/Library/Application Support/mvsedit` + `~/.local/bin` + `~/Applications/ISPF
  Edit.app`; system macOS `/opt/mvsedit` + `/usr/local/bin` +
  `/Applications/ISPF Edit.app`; user Windows `%LOCALAPPDATA%\mvsedit`; system
  Windows `%ProgramFiles%\mvsedit`. On Windows the Start menu entry is
  `%APPDATA%\…\Start Menu\Programs\ISPF Edit.lnk` (user) or
  `%ProgramData%\…\Start Menu\Programs\ISPF Edit.lnk` (system).
- The Linux `.desktop` entry is **ISPF Edit** / **ISPF/PDF Editor** and its
  `Exec` is the absolute launcher path: Plasma 6 and other desktops may not
  inherit the shell `PATH`, so a bare `mvsedit` is not reliable.
- macOS integration is the `ISPF Edit.app` bundle (`MacAppBundle` renders
  `Info.plist`, `IcnsWriter` writes the icon); the PATH block goes to
  `~/.zprofile`, not `~/.profile`.
- The macOS plist keeps the two Apple versions separate: a numeric
  `CFBundleShortVersionString` (`MacAppBundle.SHORT_VERSION`, at most three
  period-separated integers, never the Maven `-SNAPSHOT`/`-Bn` qualifier) and a
  monotonic `CFBundleVersion` build number (`MacAppBundle.BUILD_NUMBER`: B1
  starts at 100, B2 at 200, B3 at 300, the stable 1.0.0 at 400; increments
  within the same pilot are 101, 102, ...).
- File associations are shared by all platforms through `Associations`
  (`.cbl`, `.cob`, `.rexx`, `.jcl`, `.bms`; `.txt` with `--assoc-txt`). Linux
  maps them to `text/x-cobol`, `text/x-rexx`, `text/x-jcl` and `text/x-bms`.
  `Associations.OPEN_WITH_EXTENSIONS` is the Windows-only "offered, never
  default" list (data/configuration and source files, never `.bat`/`.cmd`/
  `.ps1`); `openWith(assocTxt)` merges it with the defaults and `.txt`.
- **Windows "Open with" is registered, not discovered**: Windows only lists
  applications that declared the extension. `WindowsAssociationManager` adds
  `Applications\mvsedit.bat` (`FriendlyAppName` = **ISPF Edit**, `DefaultIcon`,
  `shell\open\command`, `SupportedTypes`), the ProgID in
  `HKCU\…\Explorer\FileExts\.ext\OpenWithProgids` and
  `RegisteredApplications` + `Software\mvsedit\Capabilities`
  (`ApplicationName`, `ApplicationIcon`, `FileAssociations`) so the editor also
  appears in *Settings > Default apps*. The extra extensions **never** get a
  `HKCU\Software\Classes\.ext` key of their own: a class key without a default
  value would shadow the machine association, so they live in `FileExts` only;
  the default extensions keep the `Software\Classes\.ext` default value.
  Registration beyond the ProgID is best effort (a warning, never a failed
  install).
- **The icon in "Open with" is best effort because the launcher is a `.bat`**:
  Windows 11 takes the icon of the executable entries from the PE resources of
  the exe, which a batch file does not have. The friendly name and the
  registered entry are reliable; only a real `.exe` with an embedded icon would
  guarantee the icon. `WindowsAssociationManager.cleanupStaleOpenWithList`
  removes the stale `mvsedit.bat` values recorded in
  `FileExts\.ext\OpenWithList` (they are what Windows shows with the generic
  script icon).
- **The Start menu entry is a `.lnk` created with PowerShell**:
  `StartMenuShortcut` writes it with `WScript.Shell` (present on Windows
  10/11), target `javaw.exe` from the running JRE (no console, no `PATH`
  dependency) or the `.bat` when `javaw.exe` is missing, `IconLocation` the
  `.ico`, `WorkingDirectory` the install directory. `--no-shortcuts` (and the
  GUI checkbox) skips it; it is independent of `--no-associations`.
  `StartMenuShortcut.render`/`psQuote`/`javawExecutable` are pure and tested as
  strings, since CI is Linux. The uninstaller deletes the `.lnk`.
- `Reg` does not hand every value to `ProcessBuilder`: on Java 11 the legacy
  Windows quoting leaves an argument that starts and ends with `"` untouched
  and does not escape an embedded quote, so `"…\mvsedit.bat" "%1"` reached
  `reg.exe` as two tokens (`Invalid syntax`). Values containing a quote go
  through `cmd.exe /d /s /c` with a line quoted for cmd and for the CRT parser
  of `reg.exe` (`Reg.shellCommandLine`, pure and tested by string assertions,
  since no Windows machine is available in CI); values without quotes keep the
  direct `reg.exe` call, otherwise cmd would expand their `%VAR%` (`PATH`).
  A failing `reg` reports the exit code and the captured output.
- `WindowsAssociationManager.unregister` removes the ProgID, the
  `Applications\mvsedit.bat` entry and the extension default values only when
  they still point to `mvsedit`; the extension keys themselves are kept, so
  values written by the user or another program survive. It also deletes the
  `OpenWithProgids` values, the `RegisteredApplications`/`Capabilities`
  registration and the stale `OpenWithList` entries. `Uninstaller` logs a
  warning (instead of swallowing it) when the associations, the Start menu
  shortcut or the `PATH` cannot be cleaned up.
- `install.properties` in the install directory records the options and is read
  by the uninstaller. It is written through a temp file and an atomic move
  (`Installer.writeProperties`), and `PayloadExtractor.extract` does the same
  for the editor jar and the icon (temp in the target directory, 0644, atomic
  move), so an interrupted install never leaves a truncated file.
- **Every installer configuration write is atomic**: `InstallFiles` writes a
  temp file in the target directory, sets the mode (0644 for a new public file,
  0600 for `writePrivate`/shell profiles, the existing mode when overwriting),
  then moves it atomically; it resolves a symlinked target so the link
  survives. `DesktopEntry`, `mimeapps.list`, the MIME XML, the macOS
  `Info.plist`, both icon writers and the launchers go through it. `mimeapps`
  lines are added/removed by exact match (`LinuxAssociationManager.hasLine` /
  `removeMimeApps`), never by substring, so another program's
  `text/x-cobol=mvsedit.desktop.old` survives.
- **The shell `PATH` block is quoted and removable**: `ShellProfile` writes
  `# mvsedit-bin` ... `# mvsedit-bin end` with the directory in POSIX single
  quotes (`'` becomes `'\''`) and a `case ":$PATH:"` guard. The directory is
  kept in `mvsedit_bin`, so `$`, backticks and spaces are never expanded.
  `LinuxPathUpdater` uses `~/.profile`, `MacPathUpdater` uses `~/.zprofile`;
  removal deletes only the block for that directory and understands the legacy
  block without the end marker. A new profile is created 0600, an existing one
  keeps its mode.
- `DesktopEntry.execCommand` doubles a literal `%` to `%%` before appending
  `%F`; without it a path containing `%` would be read as a field code.
- **The macOS bundle uninstall deletes only what it created**:
  `MacAssociationManager.unregister` removes `Contents/Info.plist`,
  `Contents/MacOS/mvsedit`, `Contents/Resources/mvsedit.icns` and the empty
  directories; a user file inside `ISPF Edit.app` survives. Do not reintroduce
  a recursive delete of the `.app` tree. `MacAppBundle` XML-escapes every plist
  value (`&`, `<`, `>`, `"`, `'`).
- **The uninstaller deletes only what the installation created**: the editor
  jar and the older `mvsedit-clone-*.jar` (`StaleInstall`), the two icons, the
  launcher and `install.properties`. `Uninstaller.removeInstalledFiles` /
  `removeDirectoriesIfEmpty` (tested headless) never delete the install
  directory recursively: a user file left there survives, the directory (and
  the Windows `bin`) is removed only when empty, and a shared directory such as
  `~/.local/bin` is never removed. Do not bring back `deleteTree(installDir)`.
- **Installing over an older version cleans it up**: the install directory is
  fixed (not versioned), so `Installer.performInstall` first deletes every
  `mvsedit-clone-*.jar` other than `InstallLayout.APP_JAR_NAME`
  (`StaleInstall.staleJars`, pure and tested) and logs
  `Removed previous version: ...`. The launcher and icon are overwritten, user
  files in the directory are left alone, and an old jar still in use on Windows
  only produces a warning. Change `APP_JAR_NAME` together with the POM version.
- The Windows launcher (`ScriptWriter.renderBat`) is
  `start "" javaw -jar "…jar" %*`: a `.bat` is always run by `cmd.exe`, so a
  plain `java -jar` kept a console window open for the whole editor session
  (closing it closed the editor). `javaw` has no console and `start` detaches
  it, so cmd exits at once; the empty `""` is the title `start` expects. The
  editor's `File > Open in New Window` (`NewWindow.javaBin`) uses `javaw.exe`
  on Windows for the same reason.
- **The launcher path is quoted for its shell**: `ScriptWriter.quoteBash`
  single-quotes the jar path (`'` becomes `'\''`), so spaces, `$`, backticks
  and quotes are not interpreted by `sh`; `ScriptWriter.escapeBat` doubles `%`
  so `cmd` does not expand it as a variable. Keep both pure and tested.
- Pure helpers (`InstallLayout`, `ScriptWriter`, `IcoWriter`, `IcnsWriter`,
  `DesktopEntry`, `MacAppBundle`, `StartMenuShortcut.render/psQuote`,
  `Reg.parseValues`) are headless-testable; keep OS side effects out of them.

## Architecture (`mvsedit-clone/src/main/java/mvsedit/`)

- `model` — `Buffer`/`Line`/`Profile`/`ScrollMode`/`HexMode`/`HexEdit`/`TabStops`/
  `Mask`;
  the file model is plain text (one record per line, LRECL = longest line).
- `charset` — `CharsetContext` (HEX/FILE), `CharsetRules`
  (single-byte / line-safe / stateful / EBCDIC probes), `CharsetCatalog`
  (families + curated descriptions, tree filters), `CharsetSelection` (saved
  list + active charset), `CharsetPicker`, `EbcdicVariants` (static A/D
  classification), `BijectiveCharsets` (static one-to-one whitelist + cached
  probe), `EbcdicOneToOne` + `CustomCharsetProvider` (the 28 `-B`
  variants), `FixedCharsets` (`--charset`: `anyFromName` for text,
  `fromName` for single-byte, `fixedValue` for fixed records).
- The EBCDIC one-to-one variants are a **static** list (`EbcdicVariants`):
  group A (28) gets `<base>-B`, group D (`IBM1047`, `x-IBM1097`) is already
  bijective and stays without suffix; B/C/E have holes or extra collisions and
  get no variant. `CharsetCatalog.treeEntries` implements the two tree-only
  filters used by the picker (`showLegacy`, `showOneToOne`); the menu/list keep
  the full catalog, so a base and its `-B` variant can coexist.
- `io` — `FreeTextAdapter`, `FixedRecordAdapter` (binary fixed save), `Adapters`,
  `FixedPolicy` (EDIT/VIEW charset policy), `AtomicFile` (temp + atomic move,
  follows symlinks, no-replace hard-link commit), `StrictTextWriter` (encoder
  with `REPORT`, never `REPLACE`), `FileAttributes`.
- `io.view` — `FileLineReader`, `LineIndexer`, `LineIndex`, `RowCache`,
  `ViewSession`, `OpenPolicy`, `FixedLineReader` (fixed records, O(1)), `RowText`.
- `io.disk` — `DiskEditSession` (piece table: `SrcBlock` rows of the original +
  `TxtBlock` cells; `SortBlock`/`SortSource` for the lazy external SORT; stable
  row ids; flags keyed by id; streaming save),
  `RowJournal` (append-only UTF-16BE journal, AES-128-GCM, in the swap directory),
  `DiskSpace` (swap/save free-space policy), `SwapLocation` (journal directory:
  `--swap-dir`, `MVSEDIT_SWAP_DIR`, default = `java.io.tmpdir` unless it is
  `tmpfs`/`ramfs`, then `~/.mvsedit/swap`). `control.OpenPrompt` is the
  three-way open (`[View]`/`[Edit]`/`[Cancel]`); `Adapters.loadDiskEdit` and
  `Adapters.loadDiskEditFixed` build the buffer (text or fixed records). The
  prompt is a `JDialog` built from a `JOptionPane`: it centres on
  the owner window when there is one, otherwise on the screen saved by
  `WindowPlace.screenFor` (the primary one is only the last fallback).
- `sort` — the external SORT temporary files: `SortFiles` (encrypted `run`/`ord`
  creation, permissions, stale cleanup), `SortRun` (block records), `Order` +
  `ArrayOrder`/`StoreOrder` (permutation in memory or on disk) and `SortLock`
  (one external SORT at a time).
- `scroll` (`ScrollEngine`/`WheelScroll`), `prefix`
  (`PrefixParser`/`PrefixEngine`/`ShiftOps`/`ClipPaste`),
  `primary` (`PrimaryParser`/`PrimaryEngine`/`Positions`/`ScanPump`/
  `StartSpec`/`TrimSpec`/`StructureSpec`/`RecordTransform`), `edit`
  (`RectBlock`, `RectMark`, `FlowBlock`, `FlowMark`, `Selection`,
  `SelectionBlock`, `DeleteResult`, `WordSelect`, `WordNav`, `SysClip`, `ClipStore`,
  `ClipService`, `CutSpec`, `PasteSpec`, `ClipCrypto`, `InstanceRegistry`,
  `ClipGc`, `ClipSession`, `OpenFiles`, `PathRef`, `EditSpec`, `CopySpec`,
  `CopyService`, `CreateSpec`, `CreateService`, `GridTyping`, `TrimText`).
- `highlight` — one `Highlighter` per language (`COBOL`, `BMS`, `JCL`, `REXX`,
  `ISPF_PANEL`, `C/C++`, `Java`, `XML`, `HTML`, `YAML`, `JSON`, `SQL`, `Bash`,
  `Batch`, `Properties`, `CSS`, `JavaScript`, `TypeScript`, `LaTeX`) plus
  `LanguageDetect`, `Language`, `Highlighters`, `BlockState`, `HighlightCache`.
  `LanguageDetect` also recognizes a pure copybook (a data level + a data
  clause, no DIVISION) for a file without a known extension.
  `CobolKeywords` loads the COBOL reserved-word list from `/cobol-keywords.txt`.
- `cobol` — `CobolTree`, `TreeText` (PERFORM/CALL/LINK tree), `CobolLayout`
  (fixed-format copybook parser + record layout), `StructureSelect` (record and
  boundary selection for STRUCT), `LayoutText` (the STRUCT table).
- `diff` — `Diff` (pure line alignment and unified rendering), `DiffSource`
  (disk side of Compare: text or fixed records, same charset/LRECL),
  `CompareSpec` (operand of the `COMPARE` command).
- `i18n` — `Messages`: localized popup text from the resource bundle `mvsedit`
  (English base + `mvsedit_it`), with `MessageFormat` parameters.
- `control` — `EditController` (keyboard dispatcher + 3270 cursor/lock state
  machine), `ScreenCursor`, `ViewPolicy`, `TreeLimit`, `StartDir`,
  `OpenPrompt`, `OpenSpecialOptions` (pure validation of View/Fixed/LRECL/
  charset and the merged charset list), `StartupPolicy` (the startup fallback
  path rule), `RecentFiles` (the `File > Open Recent` list: labels, prefs
  format, pruning).
- `view` — rendering: `EditFrame`, `EditPanel`, `BlockCaret`, `Fonts`,
  `ScreenGeometry`, `ScreenGrid`, `TreeWindow`, `StructureWindow`, `AppIcon`,
  `RowFlags`, `HighlightCache`, `PosReadout`, `RecordWidth`,
  `CharsetSelectDialog`, `HexView`, `MarkerRules`, `TabsRow`, `MaskRow`,
  `HelpText`, `HelpSize`, `HelpWindow`, `TabBar`, `TabModel`, `TabLabel`,
  `TabStripLayout`, `ColumnsIndicator`, `OpenSpecialDialog`, ...
- Resources: `help.txt`, `mvsedit.properties` / `mvsedit_it.properties`
  (popup text), `cobol-keywords.txt` (COBOL reserved words), `ispf-e-128.png`,
  `left-24.png`, `right-24.png`.

Put new logic in **pure, headless-testable helper classes** (e.g.
`ScreenCursor`, `PrefixField`, `MarkerRules`, `FontSpec`, `StartDir`), not inside
Swing components — the test suite never constructs a `JFrame`.

## Localization

- **Menus, command names and status-bar messages are always English** and are
  hard-coded/switched from the application; do not move them to the bundle.
- **Popup/dialog text is localized** from the Java resource bundles
  `mvsedit.properties` (English base) and `mvsedit_it.properties` (Italian),
  loaded by `mvsedit.i18n.Messages` with
  `ResourceBundle.getBundle("mvsedit", locale)`. The five Help pages
  (`HelpText`, keys `help.*`: keys, line commands, primary commands, primary
  extensions, about) follow the same rule: each body is one bundle
  value with `\n` line breaks, so the layout is part of the translation.
  The About page interpolates the version (`{0}`) read from the jar manifest
  by `mvsedit.AppVersion`, with `development` as the fallback outside a jar.
- **Every Help page is a content-sized panel** (`HelpWindow`): a read-only but
  selectable monospace `JTextArea` (`Fonts.help()`, the terminal family at the
  popup size, not the editor font) inside a scroll pane, sized by `HelpSize`:
  `columns(body)` is the widest line plus 2 cells, capped at `COLUMNS` = 78
  (the widest line is 76, checked by `HelpSizeTest`), and at most `MAX_ROWS` =
  28 rows, so a long page scrolls instead of growing. Do not go
  back to a plain string `JOptionPane` message: a `JLabel` is only as wide as
  its longest line and as tall as the whole page, which turned `Primary
  extensions` into a tall narrow column. `HelpWindow` keeps the page inside
  `AppIcon.message` (modal, icon on the window); `area`/`content` build
  without a display and are unit-tested headless.
- **The SORT syntax in `Primary extensions` has localized hover tooltips**:
  `HelpTooltips.keyAt(body, offset)` (pure, headless) finds the syntax block
  that starts at the `SORT [` line and runs to the next blank line and maps
  `INCLUDE`/`OMIT`/`INREC`/`OUTREC`/`UNIQUE`/`FIRSTDUP`/`LASTDUP`/`ALLDUPS`/
  `NODUPS` to the `help.extensions.tip.*` keys of both bundles; words outside
  that block (the prose of the page) never get a tooltip. `HelpWindow.area`
  overrides `JTextArea.getToolTipText(MouseEvent)` with `viewToModel2D` and
  registers the area with `ToolTipManager` only when a display exists, so the
  headless tests keep working. The detailed SORT documentation belongs in
  `help.txt`/the READMEs, not in the extensions page: that page shows only the
  compact syntax block with the footnotes ¹/².
- Use `Messages.get("key")` for plain text and `Messages.format("key", args)`
  for messages with parameters ({@code {0}}, {@code {1}}, ...). Add every new
  key to **both** bundles; `MessagesTest` checks that the key sets match.
- `Messages.get(key, Locale)` uses a no-fallback control, so `Locale.ENGLISH`
  really gives the base bundle even on an Italian JVM; tests must always pass
  an explicit locale instead of relying on the machine default.
- Do not put apostrophes in `MessageFormat` patterns without doubling them
  ({@code ''}); the plain `Messages.get` texts can keep them.
- The language follows the JVM locale (`-Duser.language=it` for Italian) and is
  not persisted in `mvsedit/clone`. English is the fallback.

## Behaviour invariants — do not "fix" these

- Strict 3270 semantics: arrows only move the cursor; **text moves only via
  F7/F8 (up/down) and F10/F11 (left/right)**. Writing on a protected cell locks
  the keyboard until Reset (Esc).
- **The block cursor is frozen, not hidden, when the window loses the focus**:
  `CursorVisibility.show` (pure) returns true for the focused component, and
  also for the last focused one while the whole window is inactive. The data
  panel and the command row are still exactly one cursor: focus moving between
  components of the same window hides the old one. `EditFrame` tracks
  `windowActive` with a `WindowFocusListener` and `lastFocus` with the focus
  adapter; `EditPanel.drawCursor` and `BlockCaret.setKeepWhenInactive` ask
  `showsInactiveCursor` on every paint, not once at focus loss.
- **The mouse wheel is a clone extension, not a cursor key**: it scrolls the
  text by `WheelScroll.ROWS` = 3 **data rows** per notch (positive rotation =
  down), independently of the `Scroll ===>` field, through
  `ScrollEngine` with a `FIXED` mode (`stepVisible`, so hidden rows are
  skipped) and `keepScreenPos`, exactly like a fine F7/F8: the cursor keeps its
  screen cell and nothing is selected. `WheelScroll.rows` clamps a pathological
  rotation to `MAX_ROWS` and ignores 0. Only vertical. `EditPanel` forwards the
  raw rotation (`setOnWheel`), `EditController.wheelScroll` decides: when the
  keyboard is locked the wheel does nothing (message like the other blocked
  keys). Do not map it to PAGE/HALF through the Scroll field and do not let it
  move the cursor.
- **The middle button is a paste, not a cursor key**: `EditPanel.MouseHandler`
  handles `BUTTON2` before the `BUTTON1` early return and only for
  `ClickArea.DATA`: it moves the grid cursor to the clicked cell (clearing the
  special-row flags and the selection) and fires `setOnMiddlePaste`, which
  `EditController.attachPanel` wires to `rectPaste(true)` behind
  `checkLocked()` on the active tab. `rectPaste(true)` reads the X11 PRIMARY
  first and the CLIPBOARD second (`SysClip.readPrimary`/`SysClip.pick`), then
  falls back to the internal `rectClip`; `Ctrl+V` reads only the CLIPBOARD
  (with the internal fallback). **Automatic PRIMARY copy**: every active
  selection is published to X11 PRIMARY through the `EditPanel` selection
  hook. `setOnSelectionChanged` is wired by `attachPanel` to
  `EditController.publishPrimarySelection` (active tab only), which checks
  `SysClip.primaryAvailable()`, builds the text with the pure
  `PrimarySelection.text(buf, sel, panel.isNullsOn())` (same encoding as copy,
  null for an empty selection/text or over `RectBlock.MAX_SELECTION_BYTES`)
  and calls `SysClip.writePrimary`. `setSelection` notifies on every non-empty
  selection (keyboard extension, double click, `Ctrl+A`, mode conversion);
  the mouse drag uses `setSelection(m, false)` while moving and notifies once
  in `mouseReleased` when the drag completed. `clearSelection` never notifies:
  deselecting keeps PRIMARY, while a new selection replaces it. `rectCopy` and
  `rectCut` write only the system CLIPBOARD (the internal `rectClip` stays the
  fallback), never PRIMARY, so an explicit copy cannot clobber the X11 mouse
  selection of another application. Everything downstream is
  the `Ctrl+V` path and must stay shared: VIEW denial, `Clipboard empty`, fixed
  LRECL refusal, bare-`I` pending rows, undo and the status message. Prefix,
  markers and virtual rows are not paste destinations (no cursor move, no
  paste). `Toolkit.getSystemSelection()` is absent/headless on some platforms:
  `SysClip` treats it as empty and never throws; the read stays on the EDT like
  the CLIPBOARD one, so a hung selection owner can delay it. `SysClip.pick` and
  `EditPanel`'s `BUTTON2` handling are covered headless by `SysClipTest` and
  `MiddleClickPasteTest`.
- **The selection is anchored to the file cells**: both `RectMark` and
  `FlowMark` keep `(row, col)` of the file, so scrolling (F7/F8, PgUp/PgDn, wheel,
  UP/DOWN, F10/F11) must **not** touch them — `keepScreenPos` moves only the
  cursor, never `withCaret` (that used to stretch the block with the cursor's
  new file row/column). A selection can scroll out of the window and still be
  copied. After a scroll the caret end is no longer under the cursor, so
  `EditController.startsNewSelection` makes the next Shift+arrow start a new
  block instead of extending the old anchor; before a scroll caret and cursor
  coincide and `applyCursor` extends. Clearing stays explicit (`Esc`, click,
  typing, non-shift arrows).
- **Anchor and caret are caret boundaries, not selected cells**: `RectMark.of` /
  `FlowMark.of` take insertion boundaries, so the selection is half-open. On a
  row `Shift+Right` on `W` of `WORD` selects only `W` and leaves the caret on
  the next cell; `Shift+Left` selects the previous cell; a pure vertical move
  (equal columns) is a real one-column block (Flow: the rest of the line plus
  the start of the next). `span()`/`normalized()`/`bounds()` still return
  **inclusive cells**, so paint, copy, cut and delete are unchanged. Use the
  inclusive factories `RectMark.cells` / `FlowMark.cells` (find marks, double
  click, mouse drag) to build the same mark from cell endpoints, preserving the
  anchor direction. `Selection.isEmpty()` means "anchor == caret boundary, no
  cell selected"; `isSingleCell()` is only the mouse-click test (one or zero
  cells). The mouse drag (`EditPanel.MouseHandler`) stores the anchor cell of
  the press and builds the selection with `SelectionMode.cells(anchor, mouse)`:
  the cell under the mouse is always selected, going forward the grid cursor
  moves to `followingColumn` (the cell after the mouse), going back it stays on
  the mouse cell.
- **Two selection models coexist**: `Selection` (interface) is implemented by
  `RectMark` (block: same columns on every row) and `FlowMark` (text stream:
  ordered anchor→caret, first/last row partial, either direction). The active
  selection carries its own kind, so extending it with Shift+arrows continues
  in the same model. `Settings > Selection` picks the kind of NEW selections
  (`SelectionMode.BLOCK`/`TEXT`, persisted in `selection.mode`, default Block,
  mnemonic L) and `SelectionMode.convert` transforms an active one on a real
  mode change (same anchor, caret, direction and Ctrl+A trim; selecting the
  current mode leaves it untouched). `EditPanel.setSelectionMode` applies the
  conversion to its `selection` and feeds the mouse and the controller,
  `selStart`/`applyCursor`/`textMove` call `Selection.withCaret`
  polymorphically. `SelectionBlock.copy/cut/
  selectionBytes/selectAll` dispatches to `RectBlock`/`FlowBlock`; the paint
  asks `Selection.span(row, text)` per row. `FlowBlock.cut` blanks the cells
  and never deletes rows (same rule as `RectBlock`); typing still clears the
  selection and writes at the cursor. Flow selections never include formal
  padding (span stops at the text), while the block keeps the NULLS OFF
  rectangle.
- **`Ctrl+X` blanks, `Delete`/`Backspace` really delete**: `SelectionBlock.
  delete` (`FlowBlock.delete` / `RectBlock.delete`, result in `DeleteResult`)
  is reached from `deleteAt`/`backspace` only when a non-empty selection exists
  (`!sel.isEmpty()` — a single selected character must be deleted, not the cell
  after the caret) and the cursor is on a data cell; the chrome branches
  (prefix, markers, `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>`, message rows) and the
  single-character path stay as before. Block removes the selected columns on
  every row and shifts the tail left (rows may shrink, never joined, never
  removed); Text joins the last row's tail to the first and removes the rows
  in between, working from the **painted** spans (a row with no span, e.g. an
  empty row past the text, is not part of the deletion). A Text selection that
  ends exactly at the start of the next row selects the line break: that row is
  not painted but its text survives, joined to the first
  (`FlowMark.orderedEndCol()` decides the case in `FlowBlock.delete`). Fixed
  records refuse a Text merge over LRECL
  (`DELETE would exceed FIXED record of N bytes`) without changing anything.
  `trimsTrailing` (Ctrl+A) also drops the trailing
  blanks, so a whole-file delete leaves the expected empty content. One undo
  step, cursor at the start of the selection; `Ctrl+X` never changes.
- **`Ctrl+A` / `Edit > Select All`** builds the whole-file selection of the
  current mode: `FlowMark.all(lastRow, lastCol, true)` for Text,
  `RectMark.all(lastRow, lastCol, trimTrailing)` for Block, through
  `SelectionBlock.selectAll(Buffer, textMode)`: the last column is the **first
  free column** (an exclusive caret boundary: `longest` for text, `LRECL` for
  fixed, beyond the terminal width), so the last character of the longest row
  is selected and trailing spaces are trimmed per row for text files. Fixed
  records **always** get the full LRECL rectangle
  (padding is real data), even in Text mode. `trimsTrailing` is honoured by
  copy/cut, by `selectionBytes` and by the paint (the block crop in
  `EditPanel`, the flow span in `FlowMark`); `withCaret` clears it, so
  extending the selection goes back to a normal range. `selectAll` returns
  `null` when the copy would exceed `RectBlock.MAX_SELECTION_BYTES` (8 MiB,
  the `ClipStore` limit): the controller reports `Selection too large` and
  keeps the previous state. The limit is checked while scanning, so a huge file
  is not materialized just to be refused. Select-all works in VIEW (copy is
  allowed); the menu entry is after a separator, mnemonic `A`.
- Window geometry is fixed (`ScreenGeometry`, default 80x24; 3270 models 2-5 or
  `CxR` in 40..255 columns x 12..64 rows). 3270 counted rows = command
  + data + markers; the emulator
  menu bar, tab bar, status bar and message row live **outside** the counted
  area. The geometry belongs to the **window**, not to a tab: `applyGeometry`
  applies it to every `EditPanel` in the `CardLayout` (and `showPanel` re-applies
  it defensively), or a tab opened before the change would show the old size.
  Row accounting (`dataLines = rows - chrome - markers`) has been a
  recurring bug source — check `ScreenGeometry`/`MarkerRules` before touching
  layout. The limits are only about the frame size: nothing is sized by the
  geometry, and a VIEW still materializes only the visible rows, so 255x64
  changes the page (61 data rows) but not the memory or the file reading. The
  frame is non-resizable and `pack()`ed to the preferred size, so a large custom
  geometry can exceed the display (the user lowers the font).
- **The tab bar replaces the old title row** and lives above the command row,
  outside the counted 3270 area (`SCREEN_CHROME_ROWS = 1`): its width follows
  the frame, it must be rebuilt/revalidated on a geometry change so the window
  really shrinks or grows and the `Columns` indicator stays right. Each tab
  shows the dataset name (black normally, red when modified — no status icon,
  `TabLabel` truncation at 20 code points), the full path in the tooltip, the
  `em-close` icon on the right to close it, and a `+` cell (`em-new`) opens an
  empty tab; the `EDIT`/`VIEW` tag is gone (the prefix line-number colour still
  tells the mode). The **window title** follows the active tab and the window
  geometry: `name — ISPF/PDF Editor 80x24` (Unicode em dash U+2014, then a
  single space before the `CxR` label of `ScreenGeometry`), `noname` for an
  empty tab; a long name is not truncated there, unlike the tab label (20 code
  points). `WindowTitle.of(name, geometry)` is the only builder; the Screen
  menu, `MODEL` and `--model` reach it through `applyGeometry` →
  `refreshTabBar`.
- **Tab identity is `EditPanel` + a monotonic `CardLayout` key**: `EditFrame`
  names a panel with `CardKeySequence` (`p1`, `p2`, ...), never with
  `"p" + panels.size()`. Reusing the size after a closure overwrote the card of
  a tab still open, so two tabs displayed the same content. Closing a
  background tab must also keep the current tab active:
  `closeTabWithSave` switches to the tab being closed only for the save dialogs
  and then restores the previous one (`closeTab(index, restore)`); when the
  active tab itself closes, the neighbour rule of `TabModel.remove` decides.
- **`START` is a window command handled by the controller, like `MODEL`**:
  `EditController.doCommandEnter` intercepts `START` before `PrimaryEngine`
  because it opens a tab, not a buffer operation. `StartSpec` (pure, in
  `mvsedit.primary`) parses `START [FB [n]] [charset]`: no operands inherit
  charset + LRECL + fixed from the current tab (`charsetSave` for text,
  `buf.getReadCharset()` for fixed), `V`/`VB` force text and `F`/`FB` fixed
  with LRECL 80 when `n` is omitted (the `B` suffix is a no-op). A charset
  alone keeps the current format and LRECL; text requires
  `CharsetRules.selectable(FILE)` (no EBCDIC/UTF-16/stateful), fixed requires
  `FixedCharsets.fixedValue` (single-byte one-to-one, group-A EBCDIC gets
  `-B`), and the **inherited** charset is revalidated the same way (an error
  in the status bar and no tab, e.g. `START F` from a UTF-8 tab). The new tab
  is empty (`addTab`), then `applyOpeningCharset(cs, fixed ? cs : null)` runs
  even without an explicit charset, because `addTab` starts from the global
  preferences and would not inherit the current tab's charset; for fixed it
  also aligns `Charset Hex`, `FIND X'..'` and the hex nibbles. The tab's
  LRECL/format are set on the fresh `Buffer` (`setFixedLrecl` for fixed, which
  makes it a file attribute that `setLrecl`/`LRECL` refuse to change later).
- **`EDIT`/`VIEW` are window commands handled by the controller**: like
  `START`, `EditController.doCommandEnter` intercepts them before
  `PrimaryEngine`. `EditSpec` (pure, in `mvsedit.edit`) parses
  `[path] [V|VB|F|FB][n] [CHARSET nome]` with the same format/LRECL grammar as
  `START` (`n` attached or separate, `B` no-op, fixed default 80, cap
  `Buffer.MAX_FIXED_LRECL`). The default format is **text**, not the active
  tab's: `EDIT foo` behaves as before. A format token with digits is always a
  format; a bare `F`/`V`/`FB`/`VB` is a file name unless another operand is
  present (a path or `CHARSET`), so a file called `f80` needs `EDIT 'f80'` or
  `./f80`. `EditSpec.resolve(textDefault, fixedDefault)` validates the charset
  after the format is known: text requires `CharsetRules.selectable(FILE)`,
  fixed `FixedCharsets.fixedValue` (group-A EBCDIC gets `-B`); the inherited
  charset is revalidated (`fixedOpenCharset()` is `buf.getReadCharset()` in a
  fixed tab, else `charsetSave`; text uses `textOpenCharset()`), and an invalid
  one is a status-bar error, never a silent fallback. `PathRef` (pure) strips
  paired quotes, expands `~`/`~/...`, resolves a relative path against the
  active tab's directory (`baseFor(file)`, home when the tab has none) and
  normalizes; a path of blanks is null. An operand that is a directory opens
  `OpenSpecialDialog` on it with `View` preselected for `VIEW` and
  `Fixed`/LRECL preselected for `F`/`FB` (the 8-argument `show`; the plain
  overloads keep the old behaviour). A missing path only reports `File not
  found` and opens no tab. `EditController.replaceableTab(Buffer, Path)` is the
  tab rule: no file, not dirty, and no row with text (a row of spaces counts, a
  single empty row does not). The same file cannot be open twice in the same
  mode: a second EDIT switches to the EDIT tab and a second VIEW to the VIEW
  tab, both with an error message (`Already open for EDIT`/`Already open in
  VIEW - switched to its tab`). A VIEW of a file open in EDIT is allowed and
  opens a new read-only tab with a non-red warning in the open message, so the
  two modes coexist; an EDIT of a VIEW tab is a normal new EDIT tab. The
  resolved charset is applied to the new tab through `OpenSpecialOptions`;
  fixed opens through `OpenPrompt.openFixed`, text through `OpenPrompt.open`.
  No operation is allowed in VIEW, where `ViewPolicy` lists `EDIT`/`VIEW` as
  read-only-safe.
- **`LOCK`/`UNLOCK` are a per-tab session read-only lock on a clean, non-empty
  EDIT**: `Buffer.locked` is not persisted, not undoable, and does not touch
  `dirty`; `isEdit()` still means "not VIEW" (storage, `Line` identity, caches,
  open-files registry and Recent remember EDIT tabs), while
  `isLocked()`/`isReadOnly()`/`isEditable()` answer permission. `PrimaryEngine.
  exec` intercepts `LOCK`/`UNLOCK` before the `ViewPolicy` whitelist and before
  `applyCaps`: no operands (`Invalid LOCK operand`), VIEW is refused and never
  becomes locked (`LOCK is only available in EDIT (VIEW is already
  read-only)` / `Cannot UNLOCK a VIEW buffer (read-only)`), a dirty or empty
  buffer is refused (`File has unsaved changes - SAVE or UNDO before LOCK` /
  `Nothing to lock - empty buffer`), and repeating is an informative no-op
  (`Already locked` / `Not locked`). `LOCK` only sets the flag and `UNLOCK`
  only clears it. Every mutation gate uses `isEditable()`: primary whitelist,
  `locateChange`, `applyCaps`, `PrefixEngine.apply`/`applyMarkers` (and
  `closePendingBlocks` returns early so a pending block is not closed by a
  refused command), `ClipService` (`CUT` with `M`/`MM` marks only copies,
  `PASTE` refuses), `CopyService` and `EditController.denyIfReadOnly` /
  `readOnlyDenied`; the refusal message and keyboard-lock reason differ from
  VIEW (`Command not available while locked (read-only): ...`, `file locked`
  instead of `... in VIEW (read-only): ...`, `read-only VIEW`). `reloadTab`
  keeps the lock when the reloaded tab is still EDIT (a fallback to VIEW drops
  it); opening another file in the same tab clears it because the new
  `Buffer` is unlocked. `FileConflict.options` sees a locked buffer as
  read-only.
- **The lock colours are part of the visual distinction from VIEW**:
  `ColorTheme3270.NUM_LOCKED` is exactly `#f28500`; `EditPanel.prefixColor`
  takes `(full, hasEdit, language, view, locked)` (white edited, blue VIEW,
  orange locked, green EDIT) and keeps the 3/4-argument overloads.
  `EditPanel.hexColor(rw, view, locked)` is blue for `HEX RO`/VIEW, orange
  `#f28500` for `HEX RW` in a locked EDIT, green for editable `HEX RW`;
  `isHexEditable`/`paintHexRow` treat a locked EDIT as read-only so the
  nibble rows stay protected even with `HEX RW`. `HighlightCache` keeps
  `viewMode = !buf.isEdit()` (a locked EDIT still highlights like EDIT).
- **The paint must stay O(visible rows), not O(file)**: read row flags from the
  line (`RowFlags`, never a whole-buffer `boolean[]`) and let `HighlightCache`
  keep the highlighter state per line. A repaint on a 100k-line file cost 30 ms
  (4 snapshots of the flags + re-lexing from line 0 + counting the pending
  rows); it is now ~0.9 ms. Do not reintroduce a per-paint scan of the buffer.
  **Each painted row is read once**: `EditPanel.paintComponent` builds a
  `paintTexts` map for the duration of the pass and `rowText(row)` serves the
  data line, the two hex rows of the same record and the highlighter from it (a
  disk EDIT decrypts the journal at every `buf.text(row)`, so the same record
  used to cost three reads). `HighlightCache.tokens` takes an optional
  `IntFunction<String>` for exactly this; rows outside the window are still read
  from the buffer to carry the block state and are **not** retained, so the map
  (and the memory) stays bound to the visible page. Outside the paint
  `paintTexts` is null and `rowText` falls back to `buf.text`.
- **Undo is a delta log, not a buffer snapshot**: `Buffer.snapshot()` opens a
  step; `undo()`/`redo()` apply the recorded inverse/forward operations.
  Structural changes are recorded by the list returned by `Buffer.getLines()`
  (a `RowList`), text changes **must** go through `Buffer.setText` /
  `setTextSilent` (a `Line` taken from `line(i)` does not know its buffer).
  What is loaded or built before the first `snapshot()` is the baseline and is
  not undoable, as before. The history keeps `MAX_UNDO_FRAMES` = 50 steps and
  `DEFAULT_UNDO_BUDGET` = 64 MiB of pre-images (the oldest steps fall out;
  the newest always survives). The budget is enforced on the **open** step
  too: `capFrame()` runs after every `record*` and a step that alone exceeds
  it is dropped, because keeping a prefix of a `CHANGE ALL`/in-memory `SORT`
  step would let undo revert only part of the change. `undoDropped()` (reset
  by `snapshot()`) lets `doChangeAll`, the in-memory `SORT`, `TRIM` and
  `PrefixEngine.apply` append `- too large for UNDO`. Consecutive `SET`s on
  the same row in one step coalesce, so typing a line stores one pre-image.
  Row flags (excluded, ruler, bnds, tabs, mask, hex, label, `==CHG>`, pending)
  are session state, not part of plain-text undo; removed/inserted/replaced
  rows are cloned, so they come
  back with their flags. `undoBytes()` is the memory of the history only
  (tests assert it stays small on a huge buffer). In-memory EDIT keeps the whole
  file; EDIT on disk keeps the untouched rows in the original file and only the
  changed ones in the piece table/journal.
- **`REDO` is a clone extension**: ISPF has no redo, so the primary command
  `REDO` (and `Ctrl+Shift+Z` / `Edit > Redo`) re-applies the last undone change
  through the same `doRedo()` path (`denyIfReadOnly`, `Buffer.redo()`,
  `afterUndoRedo`). `PrimaryEngine` also recognizes it as a fallback so it can
  be tested headless; it is not in the VIEW whitelist, so in a VIEW it blocks
  the keyboard like the other editing commands.
- **Bulk deletes go through `Buffer.removeRows(from, count)`**: DD..DD, D[n],
  `DELETE`, a CUT/MOVE block, the Text-mode `FlowBlock.delete`, the empty rows
  of an `I[n]`/`TS` batch (`InsertPending.finalizeMulti`), the unused rows of a
  `TE` area (`TextEntry.finish`/`finishMasked`), the rows left over by a `TF`
  flow (`TextFlow.flow`) and the `M`/`MM` sources removed by a copy/move
  (`PrefixEngine.applyCopyMove`) remove a whole range in one undo op and one
  piece-table drop
  (`DiskEditSession.removeRange` removes the covering blocks, so deleting
  millions of original rows costs one block, not one remove per row). Never
  loop `getLines().remove` over a range: `PrefixEngine.applyDelete` used to do
  that (plus `rows.contains(i)`, O(n²)) and a 10M-row DD froze the editor at
  100% CPU. A single remove keeps up to `MAX_UNDO_DELETE_ROWS` = 100 000
  pre-images, and the same drop happens when their estimated bytes
  (`48 + 2 * length` per row) exceed the undo budget. In disk EDIT the clone
  loop stops as soon as the budget is crossed, **before** `removeRange`:
  without the check a 100k-row delete of 32760-byte fixed records would clone
  several GB and OOM. `removeRows` returns `false`, the history is dropped
  (`discardUndoForLargeChange()`: buffer stays dirty, status
  `- too large for UNDO`), because a step from before the deletion could no
  longer reach the saved content.
- **A lone `DD` is pending, like `CC`/`MM`**: the first `Enter` keeps it in the
  prefix area, so the block works when the two marks are screens apart (F7/F8)
  or when a `LOCATE`/`FIND` runs on the same `Enter` (prefix commands run
  first). `D` is the single-row delete. Repeating the same lone `DD` does not
  delete a line; `RESET COMMAND` drops it.
- **Case conversion has a single-row and a block form**: `UC`/`LC` convert the
  marked row; a count converts the row and the following `n-1` rows
  (`applyCase`, clamped to the buffer). `UCC`/`UCUC` and `LCC`/`LCLC` are the
  two spellings of the same block mark (parsed to `UCC`/`LCC` with
  `Parsed.block = true`): the block needs **two** marks, pairs them in file
  order like `CC`/`RR`, converts the inclusive range in one undo step, and a
  lone mark stays pending (`Incomplete UCC block - mark two lines`) so it works
  across `F7`/`F8`/`LOCATE`/`FIND`. On the excluded-lines message row both
  block spellings expand to a per-row `UC`/`LC` for the whole hidden group.
  Neither op is in `ViewPolicy.PREFIX`, so VIEW keeps the mark and locks.
- **The modified flag follows the undo timeline, not just the last edit**: each
  closed step gets a monotonic `state` id (`0` = loaded content), `currentState`
  is the state on screen, `cleanState` the one written by SAVE
  (`setDirty(false)` closes the open step first, so saving keeps the undo
  history), and `floorState` the oldest state still reachable when `trimUndo`
  drops steps on `MAX_UNDO_FRAMES`/the memory budget. `refreshDirty` marks the
  buffer modified when `currentState != cleanState`, when an open step has
  changes, when a change happened outside any step (`stateLost`, not undoable),
  or when `cleanState` is no longer reachable: undoing back to the
  loaded/saved content clears the flag (the tab name goes black again), redoing
  past it sets it again, and N+1 edits with an N-step history keep it set even
  after undoing everything. `clearUndo` (open another file, `adopt`) restarts
  the ids and keeps an already-modified buffer modified (`stateLost`).
  `onBecameDirty` still fires only on the clean → dirty transition.
- The COBOL highlighter is fixed-format: cols 1-6 yellow, col 7 indicator
  (`*`/`/` ⇒ comment line), cols 73-80 yellow. The loader also tolerates the
  screenshot-style numbered records (cols 1-6 sequence + col 7 indicator).
  Its reserved-word list is **data**, `cobol-keywords.txt` in
  `src/main/resources` (one word per line, `#` comments), loaded by
  `CobolKeywords`; it can be extended without touching Java. Keep it separate
  from `CobolTree.KEYWORDS`, which are the words that may start a statement and
  belong to the parser, not to the palette. The resource is loaded by absolute
  path (see the obfuscation note) and a missing resource only disables keyword
  colouring with a stderr warning, never the editor.
- **TREE/JTREE follow the editor font and the content**: `TreeWindow` uses
  `Fonts.tree(FontSpec)` — the terminal family at the menu size
  (`FontSpec.treeSize()`, at least 10 px) — and sizes the window from
  `TreeWindow.columns` (the longest `TreeText` line for `TREE`, `depth *
  TREE_INDENT_CELLS` plus the node text for `JTREE`), clamped by
  `windowWidth` between `MIN_WIDTH` and `MAX_WIDTH`. The old fixed 900x600 and
  `Fonts.grid()` ignored the user's font choice; do not reintroduce them.
  `columns` and `windowWidth` are pure and tested headless.
  `CobolTree.build` and `TreeText.render` are **iterative** (explicit stack),
  and the built tree stops at `CobolTree.MAX_DEPTH` = 1000 levels:
  `TreeText.render` also stops there with a `... (tree truncated)` line. A
  deep PERFORM chain must never throw `StackOverflowError` nor build an
  unbounded prefix string. `MAX_NODES` = 20000 still caps the number of calls.
  The rendered text is also capped at `TreeText.MAX_CHARS` and
  `LayoutText.MAX_CHARS` = 4 MiB (`... (output truncated)` / `... (table
  truncated)`), because the prefix of a deep tree grows with the level and a
  pathological copybook would otherwise build a multi-megabyte string that the
  read-only window keeps in memory. The caps are applied while rendering, so
  the text is never materialized past the limit.
  `TREE`/`JTREE` and `STRUCT`/`STRUCTURE` read the whole program into a
  `List<String>`, so `TreeLimit.refusal` refuses above 200,000 rows and, when
  the text is not already in memory (VIEW **or EDIT on disk**), above about
  256 MB estimated as `rows * LRECL`. `EditController.tryTree`/`tryStructure`
  pass `buf.isView() || buf.isDiskEdit()`; an in-memory EDIT keeps only the row
  limit. Do not drop the disk-edit case: a large EDIT-on-disk COBOL program
  would otherwise be materialized a second time and could exhaust the heap.
  `CobolLayout` uses saturating arithmetic (`addSat`/`mulSat`) so a
  pathological picture or `OCCURS` cannot wrap to a negative size.
- **COBOL fixed-format reading is shared**: `CobolFormat` classifies every
  line for `CobolLayout` (STRUCT) and `CobolTree` (TREE/JTREE). Columns 1-6 and
  73+ are ignored; column 7 is the indicator: blank = code, `D`/`d` = debugging
  line (still code), `*`/`/` = comment, `-` = continuation, any other character
  = compilation error (the whole line is ignored). `CobolLayout.codeArea` is
  the fixed-only extraction used by STRUCT: never free format (a level at
  column 1 is not code) and a `*` in columns 1-6 is sequence area, not a
  comment. `CobolTree` also reads free-format programs: a line is fixed when
  columns 1-6 hold only blanks/digits or column 7 holds an indicator, otherwise
  it is free (a `*` in column 1 is a free-format comment), and every scan is
  limited to column 72 in the fixed format (`stmtStart`, `wordAt`,
  `programOperand`, `literalContent`, `programId`, `procedureDivision`).
  `TREE` skips a continuation line (it is not an independent statement);
  `STRUCT` appends its segment to the previous logical statement without a
  space.
- **`STRUCT`/`STRUCTURE` are the COBOL layout of a copybook, not a GOTO**:
  `EditController.tryStructure` intercepts them like `TREE` (so they work in
  VIEW); `StructureSpec` (pure) parses `[group-01] [labela labelb]`,
  `StructureSelect` (pure) selects the record and its boundaries, `CobolLayout`
  parses the data entries, `LayoutText` renders the table and
  `StructureWindow` shows it read-only. Only a **level-01** name is accepted (a
  05/77 name and an 88 are errors); the first occurrence in the label range
  (the whole file without labels) is used. Without a name the range must
  contain exactly one level-01 record, otherwise the command reports
  `STRUCT: name required (N level-01 records)`. A level-01 entry that
  `REDEFINES` a previous level 01 is **not** a second record: it is another
  view of the same memory area (`StructureSelect.areas`), so a record and its
  redefinitions count as one, and without a name `LayoutText.renderAll` prints
  the base record followed by its redefinitions (each block with its own
  header, the redefining one marked `REDEFINES <target>`). A chain
  (`B REDEFINES A`, `C REDEFINES B`) is one area; a level-01 entry that does
  not redefine the area starts a new record. The labels only limit the
  search: the structure runs from the record to the next level 01 (one that
  does not redefine the area: `StructureSelect.areaStop` reads the following
  level-01 lines, so a redefinition just outside the label range still belongs
  to the area), the next
  level 77, a `SECTION`/`DIVISION` header or the end of the file, and only that
  half-open range is parsed (`CobolLayout.parseRange`), so a `COPY` before the
  record or after the next one does not matter while a `COPY` inside the
  structure refuses the command. The source is read in the **fixed format**
  (see the shared bullet above): columns 1-6 are ignored, column 7 is the
  indicator, columns 8-72 are the code and columns 73+ are ignored
  (`CobolLayout.codeArea` is the only extraction). Do not reintroduce
  free-format parsing: a level at column 1 is not code. Pictures are normalized
  by `CobolLayout.normalizePicture`, the only normalization point: the repeat
  counts always lose their non-significant leading zeros (`9(00013)` →
  `9(13)`) and a plain picture (`S 9 X A N G V P` only) is compressed to the
  parenthesized form (`9999999999999V99` → `9(13)V9(2)`); an edited picture
  keeps its symbols and separators and only its counts are normalized. Spaces
  inside a picture are separators to ignore: `PIC 9(   5)`, `PIC 9(5)` and
  `PIC 9 (  5  )` are the same picture, while the space before the next clause
  (`VALUE`, `COMP-3`, `OCCURS`, ...) never swallows it into the picture
  (`CobolLayout.readPicture` stops at a token that is not made only of picture
  symbols). Sizes
  are computed from the normalized picture. `OCCURS` goes in the
  clauses column, `LEN` is one occurrence and `END` is the last byte of all the
  occurrences. `SYNC` is reported and never applied; 66/88 entries are not
  storage (an 88 name has its own message). `CobolLayout` sizes `COMP` 2/4/8,
  `COMP-3` (digits+2)/2, `COMP-1`/`COMP-2` 4/8 (the `COMPUTATIONAL-1/2/3`
  aliases are equivalent), `BINARY-*` 1/2/4/8, `NATIONAL`/`DISPLAY-1` and
  `PIC G` two bytes per position, `SIGN LEADING SEPARATE`/`SIGN TRAILING
  SEPARATE` one more (embedded overpunch none) and `POINTER`/`INDEX` 4. `BIT`
  and `OBJECT REFERENCE` are explicitly unsupported (`??`, zero length), never
  a guessed size. The `TYPE` column uses the **File Manager codes**:
  `AN` alphanumeric (`PIC X`/`A`), `ZD` zoned decimal (`PIC 9`/`S9`, edited
  pictures), `BI` binary (`COMP`/`COMP-4`/`COMP-5`/`BINARY-*`), `PD` packed
  decimal (`COMP-3`/`PACKED-DECIMAL`), `FP` floating point (`COMP-1`/`COMP-2`),
  `DB` DBCS (`PIC G`/`DISPLAY-1`), `NA` national (`PIC N`/`NATIONAL`), `GR`
  group, `PT` pointer, `IX` index and `??` unsupported/unknown. `DISPLAY-1` is
  kept separate from `NATIONAL` in `usageOf` so the two codes stay distinct.
  The code is decided by the picture **symbols outside the repeat counts**
  (`X(39)` is `AN`, not `ZD`; `9(39)` is `ZD`): a bare `indexOf('9')` on the
  normalized picture is wrong because the count is made of digits.
  Do not reintroduce a fixed 900x600 window:
  `StructureWindow.columns` sizes the frame like `TreeWindow`.
- VIEW keeps memory constant: only the shown rows are in memory (plus a bounded
  record cache and a window of highlighter states). A jump into a never-read
  area beyond 20000 rows restarts from a neutral state instead of reading the
  file from the top.
- **EDIT on disk is not VIEW**: `Buffer.disk` keeps `isView() == false`, so
  typing, line commands, `CHANGE`, `SORT`, `UNDO` and `SAVE` all work; only the
  storage changes. The original file stays untouched and is read through the
  same `ViewSession` as VIEW; modified/inserted rows live in a `TxtBlock` (in
  memory, or spilled to `RowJournal` when `memoryBytes()` exceeds the budget
  `min(64 MiB, heap/16)`). `Buffer.getLines()` returns the `DiskRowList`, whose
  structural operations go to the session and are recorded by the delta undo;
  every `Buffer.line(i)` is a **new** `DiskLine` whose identity is
  `(session, id)`, never object identity — use `Buffer.indexOf(Line)` /
  `pendingRows()` / `pendingMultiRows()`, never `getLines().indexOf` or a full
  scan, in disk mode. Row flags are session state keyed by the stable id
  (`< 0` = original row index, `> 0` = inserted row), so inserts and deletes do
  not shift millions of bits. Fixed records (`--lrecl`) use it too when the
  charset is one-to-one (or a group-A `-B` variant) and the file is too large
  for the in-memory EDIT; a row over `DiskEditSession.MAX_EDIT_LINE_BYTES`
  falls back to VIEW after indexing (`EditController.diskReady`). The swap
  journal is deleted on close; `save` writes every row into a temp file in the
  target's directory (`FileAttributes.tempFile`), checks the size and the
  attributes and only then moves it atomically. Only a **move** failure is
  retried, and only when the target is the session's own file
  (`Files.isSameFile`): the reader is closed and the **same** temp is moved
  again (Windows keeps the file busy). If the second move also fails the reader
  is reopened, so the original rows stay readable, and the second exception is
  thrown with the first as suppressed; a write/size/attribute error is never
  retried and leaves the reader open. Saving to another path never closes the
  reader and never rebases. A successful retry rebases the session on the saved
  file: the new baseline is opened first, then every per-id row state
  (excluded, ruler/bnds/tabs/mask/hex, `TE`, pending `I`/`I[n]`, labels,
  `=CHG>`) is migrated from the old row order to `enc(row)` and only then are
  the piece table and `nextId` reset, so flags follow the text and the old
  positive ids are not inherited by later inserts.
  If the journal cap or the disk runs out, the text simply stays in memory: the
  edit is never lost. The journal is **encrypted**: every record is
  AES-128-GCM with a random 16-byte key generated per session, never persisted,
  so the text never lies in clear on disk — not even after a crash (the stale
  journal is removed at the next open, but until then it is unreadable). The
  nonce (12 bytes) is the record offset: the file is append-only and truncated
  at open with a new key, so a nonce is never reused and needs no bytes on
  disk; the clear header (`id` + length) is the AAD, so a record moved to
  another position or edited fails the tag and reads as a truncated record.
  Cipher and its init cost ~1–2 µs per spilled row (AES-NI/PMULL on x86-64 and
  aarch64); a cached read `FileChannel` keeps a journal read cheaper than the
  old open-per-row. The file is `0600` and its directory `0700`
  (best effort; Windows has no POSIX mode and `%USERPROFILE%` is already
  private). In a shared directory (`/tmp`) the journal is created with
  `Files.createTempFile` (`O_EXCL`, random `edit-<pid>-*.jrnl`), so another
  user cannot pre-create a file or symlink with that name. No AES/GCM provider
  means no journal (text stays in memory), never plaintext. A read that fails
  (corrupt/truncated record, failed tag) is **not** an exception thrown at the
  editor: the row reads as empty and the session sets `textLost`, and
  `save`/`saveFixed` then refuse to write (`edit journal read failed`) and
  delete the temp file, so a damaged journal can never replace real text with
  blank rows in the target. The flag is sticky: the lost text does not come
  back.
- **A failed read blocks the save (fail-closed)**: `ViewSession` keeps the first
  row `IOException` in a sticky `readFailure` (`hasReadFailure()`, set by
  `text`, `rowBytes`, `rowRaw` and `logicalText` instead of only returning an
  empty/null row). `DiskEditSession` captures the text/fixed mode and LRECL at
  construction (never from a missing reader), tracks `readLost`, `readerLost`
  and `needsReload`, and `canSave()`/`saveBlockedReason()` gate
  `save`/`saveFixed` **before** creating the temp file and again after the row
  loop: a row that read as empty is never moved over the target.
  `fixedRecord`/`originalRecord` throw on a `rowRaw` that returns null (a short
  last record is still zero-padded), `adoptReader` requires a ready reader and
  leaves the piece table untouched when the rebase fails, and `restoreReader`
  sets `needsReload` when it cannot reopen the file.
  `EditController.attachDisk().failed` closes the failed tab (replacing it with
  a fresh empty tab when it was the only one), so no writable buffer stays
  bound to a path whose session cannot be read; an open that already failed
  (`isFailed()`) is refused the same way. `ViewSession.startWithReader` and
  `DiskEditSession.forTest` are the test hooks used to simulate a read error
  mid-file. The same fail-closed rule covers a **damaged external SORT order**:
  `DiskEditSession` has a sticky `sortLost`, set by `SortSource.orderAt` when a
  page yields an out-of-range position, and `saveBlockedReason` reports `a
  sorted row could not be read (the sort order is damaged)`.
  A text save uses `StrictTextWriter` (the encoder reports an unmappable
  character, never `REPLACE`), so a charset error is a failed save that leaves
  the target untouched, and `AtomicFile.resolved` follows a symlink so a save
  writes the file the link points to. **A text row may not contain a line
  terminator**: `AtomicFile.writeText` and `DiskEditSession.save` call
  `TextRows.check` on every row and refuse the save (`line N contains an
  embedded line break - a text file cannot store it`) instead of writing a
  record that would split in two on reload. Such a row cannot come from typing
  (Enter is a command); it comes from a binary-safe clipboard cut from a fixed
  record, which `ClipPaste` refuses up front in a text tab (see the CUT/PASTE
  bullet) while a fixed tab keeps the bytes. A failed `SAVE AS` in
  `EditController` restores the previous path, dataset name and file tracking,
  and `SAVE AS` refuses a target that is a directory or is already open for
  EDIT in another tab (`editingTab`) or another live window
  (`OpenFiles.otherOwners`), exactly like `CREATE`/`REPLACE`: writing it would
  leave that copy with content different from the disk. Every atomic save
  calls `FileAttributes.force(tmp)` before the move and
  `FileAttributes.forceDirectory(target)` after it (best effort: a filesystem
  that cannot fsync does not fail the save), so a reported save is on stable
  storage. `FileAttributes.tempPrefix` caps the temp prefix at 32 code points:
  a target name near `NAME_MAX` must not make `createTempFile` fail with
  `ENAMETOOLONG`.
- **A startup fallback never binds an empty buffer to an existing file**:
  `App.main` captures whether the requested file existed before the open; if
  `OpenPrompt.open/openFixed` throws, `StartupPolicy.fallbackPath(file,
  existedBefore, existsAfter)` returns the path only when the file was absent
  and is still absent. In that case the empty buffer stays bound, so `SAVE`
  creates the new file. Otherwise the path is unbound (`file = null`, empty
  dataset name, so tab and title read `noname`) and the open note says
  `... opened an empty buffer not bound to the file`; `SAVE` becomes Save As.
  The no-argument startup buffer also has an empty dataset name: the same
  label as `File > New Tab`, and `Save As` proposes no file name.
  Never restore the old behavior of keeping `file` for an unreadable existing
  file: `SAVE` would truncate it. The `Error` path (OOM) is not caught into an
  empty buffer.
- **The large-file prompt has three outcomes**: `OpenPrompt.Choice`
  (`VIEW`, `EDIT`, `CANCEL`) with `open.disk.view`/`open.disk.edit`/
  `open.disk.cancel`; `View` and `Edit` stay English in every locale, only
  `Cancel` is translated. A window close or `Esc` counts as VIEW (as before);
  an explicit Cancel makes `open`/`openFixed` return `null`, so `App.main`
  opens no window and `EditController.openInThisWindow` returns its
  `OPEN_CANCELLED` sentinel without touching the current buffer. In a headless
  environment `askChoice` returns VIEW without building a dialog.
- **`File > Open Special...` chooses the charset and optional fixed records per
  tab**: `OpenSpecialOptions` (pure) owns the two charset lists and the
  validation. Without `Fixed` the combo is the `Charset File` list and the
  chosen charset reads/writes that tab; a single-byte non-one-to-one choice
  gets a text warning in the status bar (multibyte text charsets do not). With
  `Fixed` the combo is the union of `Charset File` then `Charset Hex`
  sanitized to single-byte **one-to-one** charsets: multibyte and
  non-bijective names are dropped, an EBCDIC group-A base becomes its `-B`
  variant, duplicates disappear; `LRECL` is an integer > 0 (default 80) and
  reading/writing use the same charset. The default is the active
  `Charset File` when still eligible, otherwise the first sanitized entry. The
  row (`Fixed`, `LRECL`, `View`, `Charset`) is inserted full width above the
  chooser's file-name panel, not as an accessory. Fixed opens through
  `OpenPrompt.openFixed`; text through `OpenPrompt.open`; the standard
  large-file protections are unchanged. The chosen charset becomes the tab's
  `charsetSave` (and, for fixed, its `Charset Hex`); if absent from a saved
  list it is a transient selected entry (`Tab.charsetSaveExtra`/
  `charsetFindExtra`) never written to the preferences and dropped when it is
  no longer active. `FixedPolicy.chooseExact`/`OpenPrompt.openFixedExact` no
  longer exist.
- **`File > Open Recent` is one pure `RecentFiles`, shared by every window**:
  `mvsedit.control.RecentFiles` (headless; `Preferences` node and clock
  injected) owns the list, the labels and the persistence. `Entry.label()`
  shows `name [directory] charset`, with the LRECL appended to the directory
  for fixed records (`data.bin [/tmp:250] IBM1047`): the full path is not
  repeated, and a file in the root shows `[/]`. At most
  `MAX` = 10 entries, newest first, one per file by `FileStamp.identity` (a
  reopen moves it to the top with the latest charset/LRECL); an entry older
  than `MAX_AGE_DAYS` = 90 days is dropped by `trim`, and `removeMissing`
  deletes the files that really disappeared. `EditController.recordRecent`
  stores only **EDIT** opens (`buf.isView()` is skipped, a VIEW must not turn
  into an edit on click) with `buf.isFixedLrecl() ? buf.getReadCharset() :
  charsetSave` and the LRECL (`0` for text); it runs in the constructor (the
  command-line file), at the end of `openInThisWindow`/`openInNewTab` and
  never on a failed open. `refreshRecentMenu` runs on every File menu opening
  (`EditFrame.setOnFileMenuShowing`): `reload()` (`prefs.sync()`) brings in
  the entries of the other windows, `removeMissing(Files::notExists)` persists
  the deletions while `Files.isRegularFile` only hides a temporarily
  unreadable file (an offline mount reappears), and `recentShown` keeps the
  submenu indices aligned with `frame.setRecentEntries`. A click goes through
  `openPathSpecial` with `OpenSpecialOptions.of(false, fixed, lrecl, charset)`,
  so the duplicate-tab, cross-window and large-file rules stay the same; a
  format that is no longer valid is the localized `OpenSpecialOptions` error
  and the entry is kept. A missing file reports `File not found` and is
  pruned. `Clear List` (after a separator, mnemonic `L`) is `recent.clear()`
  for all windows, with no confirmation. Persistence uses one key per entry
  (`recent.0`..`recent.9`, so a long path cannot exceed the 8 KB value limit)
  with four tab-separated fields and `\\`, tab, LF, CR escaped. `EditFrame`
  keeps the `Open Recent` entry itself (mnemonic `L`) because it is a `JMenu`,
  not a plain item; `fileItemNames`/`fileItemMnemonics` still list it, and the
  submenu is disabled when the list is empty. Never bind a recent entry to a
  path without re-validating the format at click time.
- **The in-memory EDIT budget is per window, not per file**: with tabs
  `OpenPolicy` subtracts `Buffer.memoryBytes()` of the other tabs (in-memory
  text + undo/redo, VIEW cache budgets, disk-edit text + its undo/redo) from
  the 55% heap before
  applying the `1.2 * size + 1800 * lines + 64 MiB` formula. `memoryBytes()` is
  a conservative estimate, not an exact count; `OpenPrompt.open/openFixed` and
  `Adapters.loadAsync` take `usedBytes` and `openTabs`, and the controller
  computes them (the buffer about to be discarded is excluded). The
  undo estimate (`undoBytes`) counts the redo deck too, because after an undo
  the step still holds its pre-images — that is where an EDIT-on-disk deletion
  keeps the removed rows. VIEW
  caches are also split: `OpenPolicy.viewCacheBytes` gives
  `min(64 MiB, heap/16)/tabs`, at least 4 MiB. This is what keeps N tabs from
  each assuming 55% of the heap and from caching 64 MiB apiece.
- **An open file is tracked against external changes, never overwritten
  silently**: two pure helpers own the logic. `FileStamp` captures identity
  (`toRealPath`, falling back to the absolute normalized path for a file that
  does not exist yet), `fileKey`, size and `mtime`, and `FileStamp.compare`
  returns `UNCHANGED`/`MODIFIED`/`DELETED`/`UNREADABLE` (two missing or two
  unreadable stamps count as unchanged, so polling does not spam). `FileWatch`
  keeps the last stamp per canonical identity and `poll()` emits one event per
  file that really changed. `FileMonitor` (daemon, `DEFAULT_INTERVAL_MS` = 2000)
  polls off the EDT, refcounts each identity (two tabs on one file share a
  single `stat`), delivers on the EDT and is closed in `shutdown`. The periodic
  task is **lazy**: it is created by the first `track` (`ensureRunning`) and
  cancelled by the last `untrack` (`stopWhenIdle`), so a window with no tab does
  not wake the thread every interval for an empty list (`isPolling` exposes the
  state to the tests); `pollNow` still works while idle. Polling is
  preferred to `WatchService`: it works on NFS/SMB and does not miss the inode
  replacement of the atomic save. Each `EditController.Tab` keeps `identity`,
  `stamp`, `ignoredStamp` (last state accepted with Keep), `promptedStamp`
  (already shown), `diskChanged` and the `restoreTop/Left/Row/Col` of a reload;
  `trackTab` runs after the first `switchTab` and in `addTab`, `retrackTab` on
  Open/EDIT/Save As and `markSaved` after every successful save path.
  `FileConflict` (pure) builds the action list: `RELOAD` first for a clean
  buffer, `KEEP` first for a dirty one, no `Reload` for a deleted/unreadable
  file, then `SAVE_AS` and `CANCEL`; labels and messages come from the
  `file.conflict.*` keys. A dirty buffer labels the Reload button
  `Reload (discard changes)` (`FileConflict.labels(options, dirty)` and the
  `file.conflict.reloadDirty` key), so a click that loses the editor content is
  explicit. `FileMonitor.dispatch` catches `Throwable` per event: a listener
  that fails on one file must not hide the change of the others, and the
  daemon must stay alive. `checkBeforeSave` re-captures the stamp before every
  write and prompts when it differs from `ignoredStamp` (else `stamp`), so a
  change the monitor missed cannot be destroyed; `Keep` only allows that one
  save, a later change prompts again. The stamp carried by a `FileMonitor` event
  is only an indication: it was captured off the EDT and a `SAVE` may have
  aligned the tab in the meantime, so `onDiskChanged` calls the pure
  `freshDiskChange` (same `sameStamp` rules as the comparison) and **re-captures**
  the file, prompting only if the current state differs from `ignoredStamp` and
  `stamp`. `reloadTab` reopens the file with the tab's read charset, format and
  VIEW/EDIT mode (`editLarge=true`, no large-file prompt), keeps the position
  and restarts undo from the reloaded baseline; it reports `DONE`/`CANCELLED`/
  `FAILED`, so a cancelled reload is never mistaken for a successful one (the
  caller says the change stays pending / the save is aborted, and a failed
  reload keeps its own message).
  Only the active tab prompts; a background change is stored and asked on
  `switchTab`. Inside one window the duplicate guard (`editingTab`, canonical
  identity + `fileKey`, VIEW tabs excluded) blocks a second EDIT of the same
  file, and the same guard with `viewTab` blocks a second VIEW; a VIEW of a
  file open in EDIT is allowed (new read-only tab, warning), so one file can be
  edited and viewed at once.
- **Cross-window coordination is advisory, through `~/.mvsedit/open`**:
  `OpenFiles` (`mvsedit.edit`, headless-testable with an injected directory and
  liveness supplier) keeps one `<instanceId>.files` per window with the
  canonical paths of its EDIT tabs (VIEW tabs are not registered: they cannot
  overwrite anything). Each write is a temp file + `ATOMIC_MOVE`, `0600` in a
  `0700` directory, one path per line with `\\`, `\n`, `\r` escaped; the header
  carries the host, so two machines sharing a home do not warn each other.
  Liveness is the `FileLock` of `InstanceRegistry` (the same one as the
  clipboard), never a PID: `otherOwners` deletes the files of dead instances
  and stray `.tmp` files on every scan. Because a window can start while a scan
  is running, neither `collectIn` nor `otherOwners` deletes an entry without
  re-reading the alive list once: a fresh window must not lose its own
  `<id>.files`. `OpenFiles.collect()` is the explicit
  GC of the directory: it runs when the registry is created (`get()`) and in
  `close()`, removing the `.files` of dead instances **of this host** (a crash
  leaves them behind) and `.tmp` files older than `TMP_MAX_AGE_MS` = 1 h (a
  fresh one may be another window's atomic write in progress). Files whose
  header names another host are never touched: local liveness says nothing
  about them. `EditController.trackTab`/`retrackTab`/
  `closeTab`/`shutdown` keep the entry in sync (Open, EDIT, Save As, reload),
  and `crossWindowOk` asks `OpenElsewhere` before an EDIT open when another live
  window has the file; since the other window is another JVM it cannot be
  brought forward, so the dialog offers `Open Anyway`/`Cancel` and defaults to
  Cancel. `VIEW` requests skip the check. The clipboard session provides the
  registry (`ClipSession.baseDir()`, `ClipSession.registry()`); if it is
  unavailable the registry is null and only the in-window guard remains.
- **Compare is a read-only diff, never a merge**: `FileConflict.Action.COMPARE`
  sits after Reload/Keep (only for a modified file), and
  `askConflictDecision` opens `DiffWindow` and re-asks, so comparing never
  resolves the conflict by itself. `DiffSource.read` reads the disk side with
  the tab's read charset (fixed: same LRECL, records without trailing `0x00`)
  up to 32 MiB, and `DiffSource.fromBuffer` reads the editor side with the same
  limits: it refuses more than `MAX_LINES` rows **before** materializing them
  and stops after the same 32 MiB of characters, so a 10M-row EDIT-on-disk tab
  is refused instead of being copied into a list. `Diff` aligns the rows with an
  exact Hirschberg LCS up to `MAX_CELLS` = 40M (positional fallback above it),
  refuses more than `MAX_LINES` = 200k rows, and `render` produces a unified
  diff with line numbers and `@@` hunks (3 lines of context). `DiffWindow` is a
  read-only `JTextArea` with the editor font, selectable/copyable, `Esc` closes;
  its body goes through `DiffWindow.cap` (20k lines, 4 MiB of characters) so
  the `StringBuilder` + `String` + `Document` copies stay bounded, with the
  localized `diff.truncated` note from the controller when it really cut
  something (the summary is computed on the full diff). `Diff.rows`/`summary`/
  `render`, `DiffSource.fromBuffer` and `DiffWindow.cap/width/height/columns`
  are pure and unit-tested.
- **The `COMPARE` primary command is the same diff, editor vs a chosen file**:
  `EditController.doCommandEnter` intercepts it before `PrimaryEngine` (like
  `EDIT`/`VIEW`). `CompareSpec` (pure) parses `COMPARE [path]` (one path,
  quoted paths allowed; no `TEXT`/`FIXED` operands). Without a path the
  controller opens a native file chooser from `startDir()`; with a path it uses
  `PathRef` (active tab directory, `~`, quotes) and refuses a missing or
  non-regular file. The comparison is homogeneous with the active tab: text
  uses the tab's `getReadCharset()` and `lrecl = 0`; fixed uses the same LRECL
  and strips trailing `0x00` (`DiffSource.read`). The editor side goes through
  `DiffSource.fromBuffer` first, so an oversized buffer is refused without
  reading the target. The result is shown in `DiffWindow` (read-only, `Esc`);
  identical files only report `No differences with <name>`, and a read error or
  the line/byte cap is a status message. The command never changes the buffer
  or the file; `ViewPolicy` already lists it as read-only-safe.
- **`COPY` puts an external file into the buffer** (ISPF semantics: it is not a
  save and not `SAVE AS`): `EditController.doCommandEnter` intercepts it like
  `CUT`/`PASTE`, because it consumes the `A`/`B` line commands, and refuses it
  in VIEW. `CopySpec` (pure) parses `COPY [path] [AFTER|BEFORE label]
  [CHARSET name]`: one path (quotes for spaces), one destination, and a
  text-only charset (`CharsetRules.selectable(FILE)`); `ASCII`/`EBCDIC`/`UTF8`
  are refused because they are families, not charsets. Without a path the
  controller opens a native chooser from `startDir()`; a path goes through
  `PathRef` (active tab directory, `~`, quotes). The file is read as text with
  the explicit charset or the tab's `getReadCharset()` (`DiffSource.read(...,
  lrecl = 0)`, same 32 MiB / 200k-row cap), so a fixed tab still copies text
  lines. `CopyService` (pure) validates everything before touching the buffer:
  a source line that does not fit a fixed tab's LRECL refuses the whole command
  (`COPY would exceed FIXED record of N bytes`, never a truncation), and the
  destination is a label (`.ZF`/`.ZL` included) or `A`/`B`/`A[n]`/`B[n]` marks
  (only A/B: `O`/`OO` belong to PASTE); an empty buffer (`size() == 0`) needs no
  destination, a non-empty one without one is an error. Label and marks
  together are an error, like PASTE. A successful COPY is one undo step and
  consumes the marks; a failed one keeps them for correction. Pending
  `I[n]`/`TS`/`TE` blocks are closed first with `closePendingAndRemap`,
  exactly like CUT/PASTE.
- **`CREATE`/`REPLACE` write a file from a selection; a tab without a file is
  bound to the new file, a tab that already has one is never changed**:
  `EditController.doCommandEnter` intercepts them before
  `PrimaryEngine`. `CreateSpec` (pure) parses `CREATE|REPLACE [path] [labela
  labelb] [CHARSET name]`; `CreateService.select` (pure) resolves the inclusive
  label range, the `C`/`CC`/`M`/`MM` marks through `PrefixEngine.cutSource`, or
  the whole buffer when there is neither (like CUT). Range and marks together
  are an error; an `M` selection is a move, so the rows are removed from the
  buffer as one undo step **only after** a successful write. `CreateService.
  write` is atomic (`AtomicFile.writeText`, or `writeRecords` with
  `FixedRecordAdapter` for a fixed tab) and `replace=false` throws
  `FileAlreadyExistsException` when the target exists. Rows are streamed from a
  lazy `Iterable` (a range is a `RangeRows` view, never a list of millions of
  `Integer`), so a huge selection is not materialized twice, and the no-replace
  commit is an atomic hard link (`AtomicFile.commit`), so `CREATE` cannot
  overwrite a file that appears between check and write. A target equal to the
  current file is refused with "use SAVE", a file open for EDIT in another tab
  (`editingTab`) or in another live window (`OpenFiles.otherOwners`) is refused
  too; a VIEW tab of the same file does not block. The explicit `CHARSET` is a
  text charset for a text tab (`CharsetRules.selectable(FILE)`) and a fixed
  one-to-one name for a fixed tab (`FixedCharsets.fixedValue`); without it the
  tab's Charset File (text) or read charset (fixed) is used. `ViewPolicy` allows
  CREATE/REPLACE in VIEW for a `C`/range selection; the controller refuses
  `M`/`MM` there. A failed command keeps the marks for correction, a successful
  one consumes them; pending `I[n]`/`TS`/`TE` blocks are closed first with
  `closePendingAndRemap`. After a successful write of the **whole** buffer
  (`CreateService.bindsTab`, pure: `file == null` and `Selection.wholeFile`) a
  tab without a file is bound to the target: `file`/`active.file`/dataset
  name, `retrackTab` (identity, stamp, `FileMonitor`, `OpenFiles`), every line
  `markSaved()` + `setDirty(false)` (the disk holds exactly the buffer, as
  after SAVE, and the undo history is kept), the charset used by the command
  becomes the tab's (`setReadCharset` + `applyOpeningCharset`, so a later SAVE
  keeps the encoding) and `syncTabBar` updates label and tooltip. A partial
  selection (labels, `C`/`M` marks) never binds, because SAVE would then
  overwrite the file with content it does not contain; a tab that already has
  a file keeps its name and the name `Save As` proposes.
- In a VIEW a row is materialized up to 4 MB; beyond that the head is shown and
  the open message says so.
- Fixed records (`--lrecl`) are independent of VIEW: `Buffer.fixedLrecl > 0`
  is EDIT, a fixed `ViewSession` is VIEW. `--lrecl` without `--view` opens in
  EDIT when the charset is one-to-one (or an EBCDIC group-A `-B` variant),
  otherwise in VIEW with the requested charset; a file too large for the
  in-memory EDIT goes to **EDIT on disk** with a one-to-one charset when the
  swap has room, otherwise to VIEW with the byte-faithful charset; an OOM while
  loading falls back to VIEW. `--view` always forces VIEW but keeps the
  byte-faithful charset (`FixedPolicy.choose` normalizes an EBCDIC group-A base
  to its `-B` variant even with `forceView`, and `forFile` uses `readCharset`).
  Rows are `ceil(size / LRECL)`; in VIEW the last short record is displayed
  padded with
  the charset space byte (0x40 EBCDIC, 0x20 Latin-1), while in EDIT the text is
  **logical** (a short record stays short). LRECL is never recomputed and cannot
  be changed. An explicit fixed LRECL (`--lrecl`, `File > Open Special...`,
  `START F`) is limited to `Buffer.MAX_FIXED_LRECL` = 32760 (the ISPF record
  limit); the LRECL of a text file is the longest line and has no cap.
- **`--charset` follows the same text/fixed split as `Open Special`**:
  `FixedCharsets.anyFromName` resolves any JVM name/alias (plus the `-B`
  spellings) and text mode then requires `CharsetRules.selectable(FILE)` (so
  UTF-8/multibyte yes, EBCDIC no); it sets the tab's `charsetSave` (read and
  write) and leaves `Charset Hex` on the stored preference. Fixed mode uses
  `FixedCharsets.fromName` (single-byte) and `FixedPolicy`/`fixedValue` normalize
  an EBCDIC group-A base to `-B`; the effective charset drives reading, writing
  and `Charset Hex`. A missing name becomes a transient selected entry via
  `EditController.applyOpeningCharset`, never persisted. A single-byte text
  charset that is not one-to-one gets `OpenSpecialOptions.textWarning` as the
  open note; a fixed non-one-to-one charset opens in VIEW with a notice.
- **Fixed disk EDIT** reuses the piece table: `DiskEditSession.openFixed` opens
  the reader with `ViewSession.startFixed` (no index, row `i` at `i * LRECL`),
  `srcText` uses `ViewSession.logicalText` (real bytes, no synthetic padding,
  trailing `0x00` stripped) and `Buffer.rowBytes` asks `DiskEditSession.rowBytes`
  for an untouched record. `saveFixed` streams the records through
  `FixedRecordAdapter.record` and the same temp/attributes/size/move path as
  `save` (including the close-retry and the state-migrating rebase): an
  untouched `SrcBlock` record is copied byte for byte (a short last record is
  zero-padded), a `TxtBlock` row is encoded and padded to LRECL, and a row that
  no longer fits or an unmappable character is an explicit error that leaves
  the original file untouched. The rename-failure path (Windows) reopens the
  reader on failure and rebases on success with `ViewSession.startFixed`
  (`rebaseOnFixed`). The status message says
  `N records`.
- **Fixed EDIT is binary**: each on-disk record is exactly LRECL bytes, encoded
  with the read charset and padded with `0x00`, with no line terminator;
  `FixedRecordAdapter` + `AtomicFile.writeRecords` do it (never
  `FreeTextAdapter`), also from `DiskEditSession.saveFixed` for fixed disk
  EDIT. A too-long row or an unmappable character is an explicit
  save error. An empty file has 0 records; the first `I` creates one empty
  logical line, saved as one zero record. Growth past LRECL is refused
  (`Buffer.fitsRecord`): typing, `CHANGE`/F6, paste (`RectBlock`, `ClipPaste`).
  `BijectiveCharsets` has a static whitelist plus a cached runtime probe;
  `FixedPolicy` owns the EDIT/VIEW decision. `Charset File` keeps its menu
  (option A) but a fixed buffer keeps its read charset; the status tag stays
  neutral. `Charset Hex` is free; fixed EDIT padding nibbles are `0x00`.
- **One character = one cell**: the model keeps `char` indices (`gridCol`,
  `leftCol`, FIND, highlighter tokens, `RectMark`), but the grid counts **code
  points**: a UTF-8 4-byte character is a Java surrogate pair and occupies one
  cell. `TextColumns` is the only conversion point (`cellOf`/`charIndex`,
  `cellOfColumn`/`charColumn`, `next`/`prev`, `normalize`/`ceil`); `GridText`
  emits a pair as a single piece and `HexView` scans the text one code point per
  cell (one `-` per row for a multibyte character). The cursor never sits
  between the halves: arrows/click use `EditPanel.cellOffsetOf`/`charColAtCell`,
  and backspace, delete, overwrite and paste remove/advance whole code points.
- **Typing never truncates**: `GridTyping.type` (pure) returns `null` when the
  keystroke would grow the row past LRECL; `EditController` then calls
  `keyboardLock("record full")` and leaves the text untouched. In insert mode
  the blanks are padded only **up to the caret** (`sb.length() < at`): the
  character takes the caret cell and shifts the rest right, so no blank that
  was never typed trails the caret and the last record column is writable
  (padding to `at + 1` used to lock at LRECL-1 with a phantom blank).
  Overwrite inside a row already longer than LRECL (reduced record width) is
  allowed while the row does not grow further. The hex nibble editor applies
  the same rule.
- **Charset Hex and fixed records**: the hex rows show the raw file bytes only
  while `Charset Hex` equals the read charset (`HexView.rawBytes` /
  `HexView.sameCharset`). With another charset the nibbles are mapped from the
  logical text (lossy by construction); in EDIT fixed the padding past the text
  is always `0x00` (`HexView.fixedNibbles`/`fixedDataRows`), in VIEW it is the
  space byte of the chosen charset, and a character that is not one byte shows
  `-`. Past LRECL there is no padding to show: the cells to the right of the
  record have no nibbles (`HexView.isBeyondRecord`), in `VERT` and in `DATA`,
  both for the raw-byte path and for the text path (`lrecl` overloads). The
  decision lives in one place, used by both the paint and the cursor glyph
  (`EditPanel.hexBytes(int row)`).
- The `mvsedit/clone` preferences are remembered across sessions; a stale or
  wrong node is the first thing to clear when the app opens blank / wrong size /
  wrong language.
- **Virtual rows keep one order**: above a data line the `=COLS>` ruler comes
  first, then `=BNDS>`, then `=TABS>`, then `=MASK>`, then the line; the cursor
  walks them in that order (`ScreenCursor.firstVirtual`). All four accept
  `D`/`DELETE` in their line-command field (folded on Enter: `foldRuler`,
  `foldBnds`, `foldTabs`, `foldMask`), which removes only the display row, never
  the data line below; the definitions stay in the profile (tabs, mask, bounds)
  and the ruler has none. Each type has its own edit map (`rulerEdits`,
  `bndsEdits`, `tabsEdits`, `maskEdits`), keyed by the data row, because more
  service rows can sit above the same data line. `=TABS>` and `=MASK>`
  are display-only and never dirty the file: the marks live in `Profile.tabs`
  (`TabStops`) and the mask in `Profile.mask` (`Mask`), so `D` on the row or
  `RESET` hides it but keeps the definitions. No attribute bytes and no
  logical tab character: `TABS STD` and `TABS ALL` differ only in the message/
  `PROFILE` report. Software tabs are always active for `Enter`; hardware tabs
  only with `TABS ON`. On the pending row of a bare `I` they drive the Enter
  sequence too: `I` + Enter puts the caret on the first tab, each later Enter on
  the next field strictly right of the caret (`InsertPending.nextTabColumn`, no
  wrap) and only Enter on the last tab commits or removes the row.
  `InsertPending.firstTabColumn`/`initialCaret` place the caret of every fresh
  pending row (including the top-of-data insert) on its first tab; the tabs win
  over the mask. Enter also handles a single pending row when the caret has been
  moved off it with the arrows (`InsertPending.singlePendingRow`): the row is
  committed/removed as from its last tab and the caret keeps its own logical
  line (`InsertPending.awayCaretRow`, which accounts for the removed row or the
  new pending row opened below). The MASK row applies the confirmed mask to the
  rows of
  `I`/`I[n]`, `TE`, `TS` (the tail keeps its columns, `Mask.applyOver`) and to
  the first line of an empty data set; a draft typed on the row becomes the
  mask only on `Enter` (without it, `D`/`RESET` discard the draft). A bare `I`
  keeps pre-filling every continuation row with the mask; `Enter` on a row left
  untouched (`InsertPending.untouched`: empty text or exactly the mask template)
  removes it and ends the sequence (`InsertPending.commit`), and
  `finalizeMulti` drops untouched template rows of `I[n]`/`TS` batches. A
  rectangular paste (`Ctrl+V`) that starts on a bare `I` row marks the whole
  pasted block as bare pending rows (`InsertPending.markPasted`), so the block
  is yellow and unnumbered; `InsertPending.bareBlock` finds the contiguous run
  and `commitBlock` makes the next `Enter` consolidate every pasted row and
  open a new pending line **after** the block (unlike `I[n]`, which opens none).
  A typed
  space is content: it makes the text non-empty, so the row is consolidated and
  numbered instead of removed. **A single pending block at a time**: a batch
  containing `I`, `I[n]`, `TS` or `TE` first closes the block still open
  (`PrefixEngine.closePendingBlocks`: `TE` area with `TextEntry.finish` first,
  since its rows are `pendingMulti` too; then `InsertPending.finalizeMulti`;
  then the bare `I` rows by `InsertPending.untouched`). A never-typed pending
  row is removed, a row with text (a typed space included) loses the mark and
  becomes normal, and only then the new block starts. The closure shifts rows,
  so `PrefixEngine.apply` re-anchors every command to its `Line` and calls
  `remapRows` before deriving the index lists; `splitRow` follows the same
  remap. The tab and
  mask definitions are session state, not in `Preferences`.
- **Marker line commands are few**: `Top of Data` accepts `I`/`I[n]` (insert
  before row 1) and `TE`/`TE[n]` (a text-entry area at the top; a bare `TE`
  uses the `teRows` argument of `applyMarkers`, the visible data rows), plus
  `A` as a copy/move target folded by `foldMarkerTargets`; `Bottom of Data`
  accepts only `B` as a target. `foldMarkerTargets` maps them to the sentinel
  keys `-1` (B before line 1) and `size` (A after the last line); the sentinels
  never enter `panel.getPrefixEdits()` (they are not rows) but `runClip`
  folds them into the PASTE marks **after** `closePendingAndRemap` and using the
  consolidated `buf.size()`, so `PASTE` with `A` on Top or `B` on Bottom works
  and a failed paste keeps the marker edit for correction. Both marker inserts
  call `closePendingBlocks` first, so the single-pending-block rule holds across
  row prefixes and markers. `TextEntry.start(b, -1, n)` is what puts the area
  before line 1.
- **TE re-flow**: `TextEntry.finish` joins every paragraph with
  `TextFlow.joinWrapped(segments, width)`, which reconnects a word split by the
  display wrap (a segment that fills the whole BOUNDS window and ends on a
  non-blank continues on the next row), then rebuilds each flowed row with
  `TextFlow.rebuild(content, paragraphSource, left, right)` so the indentation
  before the left bound (and the tail after the right bound) survive. Without
  the rebuild the flowed text starts at column 1. A `TE` area row with empty
  text is a paragraph separator and is never typed; a row holding only typed
  spaces is content and is flushed as one real empty line (`TextEntry.flush`),
  so it is consolidated rather than discarded. The rows of an open `TE` (and
  of `I`/`I[n]`) are painted yellow by `EditPanel.dataColor(pending, ...)`,
  bypassing the highlighter until `Enter` makes them normal lines. The same
  `finish` runs when a new `I`/`I[n]`/`TS`/`TE` closes an open area.
  `TextEntry.area` and `PrefixEngine.closePendingBlocks` search
  `Buffer.pendingRows()` (the cached index) instead of scanning from row 0, and
  the empty rows they drop are removed as contiguous ranges with
  `Buffer.removeRows`: a pending block in a multi-million-row EDIT-on-disk tab
  no longer pays a full-file scan and a per-row `getLines().remove`.
- **PAGE/HALF/MAX scroll by screen rows**: `ScrollEngine.stepScreen` counts the
  service rows, the two hex rows of an `HX`/`HEX` record and the collapsed
  excluded-run placeholder, so the page before and after a scroll holds the
  same number of painted rows. `FIXED` amounts stay a number of data rows.
  When F8 ends on the marker-only page (`topLine == size`) `up` starts from the
  last data row and walks back a full page: the spare rows below `Bottom of
  Data` count like text rows, so F7 is not a no-op.
  `ScrollEngine.bottom` reserves one row for `Bottom of Data` (none with
  `HIDE`) and walks back the same way.
- **No data row on screen**: when `topLine == size` only `Bottom of Data` is
  painted. `ScreenCursor.View.hasVisibleData()` is false, and TAB/Shift+Tab,
  Enter and the arrows stop on the command row / scroll field / visible marker
  instead of a data row that is not drawn.
- **The tappo is never a caret position**: on every special row whose
  addressable field is the prefix area (`Top of Data`, `Bottom of Data`, the
  `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>` rows, the excluded-lines messages and the
  blank rows below `Bottom of Data`) the caret column goes through
  `ScreenGrid.addressableCol`, so a column before the prefix field snaps to
  `PREFIX_X0` (screen col 2). `EditPanel` setters, `ScreenCursor.atTopMarker` /
  `atBotMarker` and `EditController.parkOnTopMarker` all use it: a caret on the
  tappo would refuse typing (`protected position`) and arrow-left would wrap to
  the far right. An empty data set parks on the first prefix cell of
  `Top of Data` (`syncGridCursor` falls back to `parkOnTopMarker` when
  `buf.size() == 0`). A freshly created empty tab (`START`, `New Tab`, the `+`
  cell, the replacement tab of a failed disk EDIT) and an empty file opened in
  this tab start like the application: `focusCommandStart` parks the marker
  there and puts the caret at the start of the command row (like `HOME`), so
  the caret is never on the non-addressable column 0 of the marker.
- **Caret reveal scrolls by screen rows**: `VisibleLines.revealTop` decides the
  new `topLine` from the real painted window, so hidden runs and the
  `=COLS>`/`=BNDS>`/`=TABS>`/`=MASK>`/hex rows count. A row already visible
  does not move the view; a row below the last painted row scrolls one visible
  data row at a time (`nextData`, hidden rows skipped), never `target - 2`.
  `EditController.syncGridCursor` uses it after `I`/`In`, `TS`, `TE` and the
  prefix commands. The same rule applies to `PrimaryEngine.isVisible` (FIND /
  CHANGE / EXCLUDE / LOCATE): it asks `VisibleLines.window` — the window the
  paint builds — not a count of buffer rows, because a record in hex costs
  three screen rows and a virtual row costs one, so the page can end before the
  page capacity. Counting only buffer rows left a found line just below the
  last painted one "visible" (message "Found at line N" with no scroll).
- **Prefix typing phase**: a line command typed in the 6-cell prefix stays
  left-aligned exactly where it was written (`EditPanel.prefixRaw`, a set of
  row indices). Arrows, TAB, click, `setPrefixCol` and `setInPrefix` do **not**
  close the phase, so the text never jumps while the cursor moves. Only Enter
  (`execPendingPrefixes`) and the PF keys (`bindPF`) call
  `setPrefixTyping(false)`, which clears the set and right-aligns every typed
  command. `prefixTyping` is the phase flag, not "the row under the cursor".
  The same rule covers the writable prefix fields of the virtual rows:
  `placeTyping` (excluded-run message rows), `markerTyping` (`Top of Data`/
  `Bottom of Data`) and the `rulerTyping`/`bndsTyping`/`tabsTyping`/
  `maskTyping` flags (`=COLS>`, `=BNDS>`, `=TABS>`, `=MASK>`). Their text is
  left-aligned while the phase is open and right-aligned only on Enter/PF;
  cursor moves never re-align it.
  A blank prefix cell is not a command: `setPrefixEdit` drops it (empty or
  spaces) and `PrefixEngine.withoutEmpty` filters it again before parsing, so
  it never produces `Invalid prefix ''` nor halts the other rows; `cutSource`
  applies the same filter.
- **HIDE is display-only**: `Profile.hideExcluded` (session state, never
  persisted) makes `VisibleLines.window(..., hideGaps)` skip the `Item.gap`
  placeholder rows; the excluded rows stay hidden and `RESET HIDE` brings the
  messages back. The only cue is the 3270 underscore on the 6-cell prefix field
  of the line above the run (`VisibleLines.underlinesLineNumber`); a run
  starting at row 0 underlines the `Top of Data` marker
  (`underlinesTopMarker`). The cursor/click windows and `ScrollEngine.bottom`
  use the same flag.
- **NULLS ON is display-only**: `Profile.nulls` (session state, default OFF,
  never persisted) makes the cells from `text.length()` to `LRECL` show a gray
  `•` (`FormalPadding`, `ColorTheme3270.NULLS_GRAY`). The boundary is the text
  length, so real trailing spaces stay spaces; an empty line is all bullets
  and the run is clipped to the visible columns. The flag never touches the
  file (`FIND`/`CHANGE`/`SAVE` read the raw text), and it is allowed in
  VIEW. In `HEX` the formal cells show blanks instead of nibbles, for both
  `VERT` and `DATA` (`HexView` overloads with `formalFrom`/`lrecl`); the cells
  past LRECL always show blanks too, whatever `NULLS` says (a narrow record in
  a wider window). The byte path of a fixed VIEW is untouched inside LRECL.
  `NULLS ON` is refused on fixed records
  (`--lrecl`, EDIT and VIEW): the padding is `0x00`, not formal spaces
  (`NULLS ON is incompatible with fixed records (padding is 0x00)`).
- **Rectangular selection follows NULLS**: with `NULLS OFF` it stays a
  rectangle past the end of short lines (`EditPanel.selectionRight`) and
  `RectBlock.copy(..., false)` pads those cells with real spaces; with
  `NULLS ON` the painted selection stops at `text.length() - 1` and
  `RectBlock.copy/cut(..., true)` never materializes the formal cells. The
  controller decides once from `EditPanel.isNullsOn()`.
- **SORT collation is byte-based**: `PrimaryEngine.doSort` builds the keys with
  `SortKey` and the **Charset Hex** (always, even with `HEX OFF`), then sorts
  the precomputed keys. The Charset Hex is single-byte, so
  `ISO-8859-1` orders `0` before `A` while `IBM037` orders `A` before `0`. A
  character the charset cannot encode gets the value
  `SortKey.UNMAPPABLE + codePoint` (> `0xFF`), so it follows every real byte
  and distinct unmappable characters keep a deterministic order. Keys are
  computed once per row per field before the O(n log n) sort; the comparator
  never encodes. `SortKey` is pure and headless-testable.
- **A SORT field's order is a prefix and is optional per field**:
  `SortSpec.parse` binds an `A`/`D` token to the field that follows it, so the
  grammar is `[A|D] start [end]` only; the IBM manual's "may precede or follow
  the columns" is deliberately not followed, because a trailing order makes a
  partial omission ambiguous (`65 70 D 30 50 D`). A direction closes the field
  under construction (with its own order, default ascending) and sets the
  order of the next one; a second `A`/`D` before columns, or a direction left
  at the end of the command that already closed some fields, is
  `Invalid SORT operand`. A field without an order is ascending even when
  another field is descending (`SORT 65 70 D 30 50` is valid), so there is no
  "order for every field" rule. `Field.orderGiven` is informational only, and
  `SortSpec.validate` still refuses more than five fields, an incomplete
  range with several fields, `end < start` and **overlapping** ranges
  (`SORT A 60 70 D 55 65`). Each field must also lie inside `leftBound`/
  `rightBound`: `PrimaryEngine.doSort` maps a missing `end` to `rightBound`
  and reports `Sort field must be within the boundaries (L-R)`. The per-field
  direction is already honoured by both comparators (in memory and
  `ExternalSort`), so the parser is the only place to change.
- **A large `SORT` is an external merge, never a rewritten buffer**:
  `SortPolicy.decide` returns `IN_MEMORY` or `EXTERNAL` for both disk EDIT and
  in-memory buffers (over the memory budget always means external, never a
  refusal); `PrimaryEngine.sortExternal` reads the range through
  `ExternalSort.Rows` (`b.text`, `b.isExcluded` for X/NX) in `chunkRows`
  blocks, writes each block to an encrypted `SortRun` in the swap directory
  and k-way merges them (`MAX_FANIN` 32). The swap directory is
  `disk.swapDir()` for EDIT on disk, otherwise `SwapLocation.resolve()`
  (injectable as `PrimaryEngine.sortSwapDir` in tests) and created if missing.
  On disk the result is applied lazily by the piece table (next bullet); in
  memory `SortApply.apply` validates the whole order before touching the
  buffer, discards undo and reorders the rows in place without converting the
  tab to disk EDIT: it builds an inverse `int[]` and a `BitSet`, clones the
  source `Line` into each destination slot so unvisited source text and flags
  stay intact, composes the `BOUNDS` prefix/suffix per output slot, and for a
  compacted filter order moves the kept rows to the head then removes the tail
  with one `Buffer.removeRows`; the `Order` is always closed in a `finally`.
  Both paths report `Sorted - too large for UNDO`. **The memory budget wins**:
  `chunkRows` is `memoryBudget / chunkRowBytes(keyWidth)` with no fixed row
  floor (only at least one row and `MAX_CHUNK` 2M), so a whole-record key of a
  fixed file (up to ~128 KB per row) cannot allocate hundreds of megabytes
  behind the caller's back; a wide key simply produces more, smaller runs.
  `SortRun.finishWriting` does not open the read channel: `cursor()` opens it
  lazily at merge time, so even thousands of run files do not exhaust the
  descriptors (a group never holds more than `MAX_FANIN`). The permutation is
  an `Order`:
  `ArrayOrder` (`int[]`, 4 byte/row) while it fits `orderBudget`, otherwise
  `StoreOrder` (pages of 1024 `int`, AES-128-GCM, nonce = page offset, AAD =
  page index, small LRU cache; `indexOf` is O(n)). `SortSpace.plan` decides
  between runs with keys and runs with only `pos` (keys recomputed during the
  merge); the plan counts the bytes of the **participating** rows (`X`/`NX`)
  for the runs and, when `Order.storedOnDisk` says the permutation will not
  fit the order budget, also the pages of its order file
  (`SortSpace.orderBytes`, 4 bytes per entry plus the GCM tag per 1024-int
  page). When neither fits it reports `SortSpace.NO_SPACE`
  (`SortSpace.RESERVE` 64 MiB, `FACTOR` 2.5). Before creating any file the
  merge takes `SortLock.tryAcquire(swapDir)`: a `FileLock` on
  `sort-space.lck`, held for the whole merge, so **only one external SORT at a
  time** (this JVM or another process/window); a second one reports
  `SortSpace.BUSY` (`SORT: swap space busy (another SORT is running) - try
  again later`) and changes nothing. Inside one JVM a static set of the real
  swap path short-circuits the second attempt **before** opening the file,
  because on POSIX closing a second descriptor of the same file can release the
  process-wide `fcntl` lock. The lock file is deliberately **not
  deleted** on release: deleting it would let a waiter that already opened the
  old inode and a new process lock two different files, breaking the mutual
  exclusion. A stale file left by a crash is reused because the OS released
  the lock; the fixed name is opened with `NOFOLLOW_LINKS`, so a symlink in a
  shared swap directory is never truncated. A write failure is reported as
  `SortSpace.DISK_FULL` (`SORT: not enough swap space (disk full)`) when the
  free space probed **before** closing the runs is under `RESERVE`, otherwise
  as `SortSpace.TEMP_ERROR`; a plan refusal stays `SortSpace.NO_SPACE`. The
  temporary files
  (`sort-<pid>-*.run/.ord`, `0600` in a `0700` dir, `Files.createTempFile`)
  carry no clear text; `SortFiles.cleanStale` removes the files of dead
  processes at open and `close`/release deletes the live ones. Do not
  reintroduce plaintext runs or a `byte[]` per row.
- **On disk, the external SORT result is applied lazily by the piece table**:
  `DiskEditSession.installSort(from, to, order, left, right)` replaces the
  range with one `SortBlock`, which composes each output row
  `prefisso(base[o]) + medio(base[order[o]]) + suffisso(base[o])` exactly like
  the in-memory BOUNDS path; the text is never written into the journal and
  the ids/flags of a row are those of the middle row (`idAt`). BOUNDS can be
  partial: prefix and suffix stay with the output slot, only the middle moves.
  A `SortBlock` is split/removed like any block and `SortSource` refcounts it;
  the last unref closes the `Order`, frees the source cells (only the
  never-materialized ones clear their flags — a materialized row has a real
  cell with the same id) and lets the nested `SortBlock`s of a previous SORT
  release their own sources. `setText` on a sorted row materializes that one
  row into a normal cell (`materializeSortRow`) and marks the source position
  `taken`. `adoptReader`/`close` close the orders without touching the flags
  (the save path remaps them); `memoryBytes()` includes the order. The
  disk external path calls `Buffer.discardUndo()` (the SORT is not recorded
  row by row); `SortApply` does the same in memory, and both report
  `Sorted - too large for UNDO`. Esc reports `Sort interrupted` and leaves the
  buffer untouched. Saving to another path
  does not rebase, so the block (and its temp file) lives until the range is
  removed or the tab closes; that is by design.
- **`INREC`/`OUTREC` are reduced DFSORT record transforms of `SORT`**:
  `RecordTransform` (pure, in `mvsedit.primary`) parses
  `INREC|OUTREC(start,length,...,SEQNUM,width,...)`: 1-based column groups
  (overlapping allowed), groups concatenated in written order, short rows
  blank-padded, `SEQNUM` width `1..10` with at most one per operand and
  zero-padded from 1. `SortSpec` owns the optional `inrec`/`outrec` fields;
  `tokens` joins a split `INREC (`/`OUTREC (` operand across spaces while its
  parentheses are open and strips all whitespace, so spaces inside the
  parentheses and around the commas are tolerated; the operands may appear
  anywhere among the operands and duplicate ones are refused
  (`SORT INREC can only be used once`). `PrimaryEngine.doSort` validates
  before any buffer change: `INREC` requires the whole record in the bounds
  (`leftBound == 1 && rightBound >= LRECL`), `RecordTransform.sourceError`
  checks every group against the source record width (`LRECL` without
  `INREC`, `INREC.width` for `OUTREC`), fixed tabs use
  `RecordTransform.fixedOutputError` (`width > LRECL` refused),
  `INREC.hasSequence` checks overflow against the whole range length `N`,
  and `OUTREC.hasSequence` checks the kept count (actual filter result) or
  `N` without filter. `INREC` runs on **every row of the label range** in
  original order (`seq = local offset + 1`) before sorting and filtering; its
  width becomes the effective sort area (`sortLeft = 1`, `sortRight =
  inrec.width`) and the sort fields refer to its output. `OUTREC` runs after
  sorting/filtering on every remaining row in final order (`seq = output
  index + 1`); without `INREC` the normal `BOUNDS` composition happens first
  and `OUTREC` rebuilds the final rows. `X`/`NX` still only select the rows
  that participate; duplicate filters see `INREC` output before `OUTREC`.
  Text tabs update LRECL to `OUTREC.width` or `INREC.width` (not undoable,
  like the other LRECL changes); fixed tabs never change LRECL and save fixed
  records zero-padded to it. The small in-memory/small-disk path
  `PrimaryEngine.sortTransformSmall` computes keys/filter and all overflow
  checks first, then opens one snapshot and moves lines and applies the final
  text in one undo step (disk rows are cloned because their flags live in the
  session). The external path `sortExternal` computes keys on the `INREC`
  output (`Rows.text`) and applies transforms lazily: on disk through
  `DiskEditSession.installSort(..., inrec, outrec)` and `SortSource.textAt`
  (`baseText(pos)` with `INREC` sequence `pos + 1`, no BOUNDS prefix/suffix
  for `INREC`; `OUTREC` sequence `o + 1`), in memory after `SortApply.apply`
  (whole-record swap for `INREC` via bounds `1..Integer.MAX_VALUE`, then a
  text pass with `src = order.get(k)`, `INREC` seq `src + 1`, `OUTREC` seq
  `k + 1`). `SortSource` disables the raw-byte/fixed fast paths and reports
  `baseChanged`/`changedAt` true when transformed; nested `SortBlock`s
  compose through `baseText` and release normally. The guard uses `rangeN`
  (not only the participant count) when a transform is present and the
  maximum text width of source/transform outputs; failures leave the buffer
  untouched, and both external paths still discard undo with ` - too large
  for UNDO` / `Sort interrupted`.
- **`SORT UNIQUE` and the DFSORT duplicate options filter the sorted rows
  after the key order**:
  `SortSpec` (pure) parses `UNIQUE [FIRST|LAST]` and the DFSORT options
  `FIRSTDUP`/`LASTDUP`/`ALLDUPS`/`NODUPS` (one filter per command; `FIRST` and
  `LAST` only with `UNIQUE`). Internally a duplicate option is
  `Filter.DUPS` + `Policy.FIRST|LAST|ALL|DROP`, so the token and the internal
  switch stay separate; `SortSpec.token()` gives the DFSORT name for messages.
  The tokens may appear anywhere among the operands. `SortFilter` (pure) is
  the single implementation of the six behaviours: it walks the rows in sorted
  order with a one-row lookahead and keeps one row per distinct key
  (`UNIQUE FIRST|LAST`), one row per duplicated key (`FIRSTDUP`/`LASTDUP`), the
  whole duplicated block (`ALLDUPS`) or only the keys that occur once
  (`NODUPS`, every duplicated group removed whole). `same`
  compares every field key with `SortKey.compare`, so the filter key is exactly
  the sort key (the whole bounded area without fields). The filter is stable
  because the sort is, so `FIRST`/`LAST` follow the original order of equal
  keys even with `D`. A filter needs the whole record inside the bounds
  (`leftBound == 1 && rightBound >= LRECL` and no row longer than
  `rightBound`), because a removed row cannot keep text outside the bounds; it
  is refused with `X`/`NX`, and a `FIRSTDUP`/`LASTDUP`/`ALLDUPS` that keeps no
  row (`SortSpec.noDuplicates(token)`) or a `NODUPS` whose keys are all
  duplicated (`SortSpec.allDuplicates(token)`) is
  refused, before the snapshot, leaving the buffer untouched and clean. The in-memory path
  (`PrimaryEngine.applySortFilter`) writes the kept lines into the first slots
  of the range and removes the tail with one `Buffer.removeRows` (one undo
  step). The external path passes the filter to `ExternalSort`, whose
  `finalMerge` drains the merge queue through `SortFilter.Stream` into
  `Order.Writer.finish(actualSize)` (the writer is created with the range
  capacity but published with the kept rows); an empty result closes the order
  and returns the same refusal without calling `installSort`. Otherwise
  `installSort(..., whole=true)`
  then accepts a shorter order, shrinks the range (`SortBlock.count =
  order.size()`) and `SortSource.whole` maps output `o` directly to the kept
  base row `order.get(o)`. The fixed-record save fast path requires
  `orderAt(o) == o && !baseChanged(o)`, so a compacted order re-encodes the
  text instead of copying a wrong original record. Messages:
  `Sorted - N duplicate(s) removed` / `Sorted - N row(s) removed
  (FIRSTDUP|LASTDUP|ALLDUPS|NODUPS)`, with the usual
  ` - too large for UNDO` suffix on the external path (disk or in memory).
- **`INCLUDE(...)`/`OMIT(...)` are the pre-`INREC` condition filter of
  `SORT`**: `RecordCondition` (pure, in `mvsedit.primary`) parses and
  evaluates the condition grammar `or := and (OR and)*`, `and := atom (AND
  atom)*`, `atom := '(' or ')' | start,len,op,'literal'`, ops
  `EQ|NE|LT|LE|GT|GE`, no `COND` wrapper and no format token (always `CH`
  with `Charset Hex`); `AND` binds tighter than `OR`, there is no `NOT`,
  keywords/operators are case-insensitive and whitespace outside literals is
  ignored. A literal keeps spaces, commas, parentheses and case; `''` is an
  apostrophe and its length must equal `len`. Columns are 1-based on the
  original record, a short field or row is blank-padded to `len`, and the
  comparison is byte-based via `SortKey.encode`/`compare` with `Charset Hex`
  (literal keys cached per command in `RecordCondition.Compiled`).
  `RecordCondition.sourceError` checks columns against the original LRECL
  before any change. `SortSpec` owns the optional `condition`; its `tokens`
  collects condition operands quote-aware across split arguments while
  preserving case/spaces (unlike `INREC`/`OUTREC`, never uppercase the
  literal), allows any position among the operands, and refuses a second one
  (`Specify only one INCLUDE or OMIT`), `X`/`NX`
  (`SortSpec.xnxRefusal(condition.token())`) and bounds that do not cover the
  whole original record (`SortSpec.boundsRefusal(condition.token())`).
  `PrimaryEngine.sortWithCondition` compiles the condition once and scans the
  range into `KeptRows` (pure bitset plus per-word prefix counts: O(1)
  `kept(pos)` and 1-based `rank(pos)` among kept rows), pumping every
  `SCAN_PUMP_ROWS`; an interruption returns `Sort interrupted` before any
  change. `keptCount == 0` calls `removeConditionRange`, which removes the
  whole range successfully in one undo step instead of feeding the duplicate
  filter an empty result. `INREC` sequence overflow is checked against the
  kept count and its `SEQNUM` is `KeptRows.rank(pos)` (not the original
  offset); `OUTREC` without a duplicate filter is checked against the kept
  count too. The small path `sortConditionSmall` reads only kept rows,
  composes their keys/filter and writes the selected rows before removing the
  tail in one snapshot; it **clones every destination `Line`** because the
  source rows remain in the removed tail as undo pre-images (mutating them
  corrupts undo). `sortTransformSmall`'s filtered branch clones its
  destination lines for the same reason. Messages come from
  `sortConditionMessage`: `Sorted - N row(s) removed (INCLUDE|OMIT)`, with
  the duplicate-filter count appended when both apply, and the usual
  ` - too large for UNDO` from the external path.
  The external path passes `KeptRows` to `ExternalSort`: `Rows.included(local)`
  defaults to true, planning/space/order capacity count included rows and run
  generation/merge skip omitted rows, so omitted text never enters the
  encrypted runs. With a condition (or duplicate filter) `whole=true` compacts
  the order; `DiskEditSession.installSort(..., kept)` stores `KeptRows` in
  `SortSource` for the `INREC` rank, removes the range and closes the order
  when the order is empty, marks `sortLost` when an order position is out of
  range or names an omitted row (save refuses) and skips the fixed-record raw
  fast path. In memory `SortApply.applyWhole` relies on `discardUndo()` being
  called first. Text tabs change LRECL only from `INREC`/`OUTREC`; fixed tabs
  keep it. Temporary runs/order files are cleaned on errors and cancellation.
- **`TRIM` is a two-pass command over the logical text**: `TrimSpec` (pure)
  parses `TRIM [labela labelb] [X|NX]` (whole file without operands, hyphenated
  ranges, `.ZFIRST`/`.ZLAST`), and `TrimText` (pure) decides the trailing
  blanks. Only `0x20` counts: a tab is content, and `NULLS ON` formal padding
  is not text, so it is never touched. The first pass counts the rows that
  change and estimates the undo pre-images; with nothing to change the command
  reports `No trailing blanks` **without** opening an undo step, so a pending
  redo survives. Above `PrimaryEngine.MAX_UNDO_TRIM_ROWS` = 100 000 changed
  rows or the undo budget the history is dropped before applying
  (`discardUndo`, `... - too large for UNDO`), like the external SORT. The
  apply pass goes through `Buffer.setText` (one undo step, delta log), so the
  row flags and the pending `I[n]`/`TS`/`TE` blocks stay valid. The scan pump
  makes it interruptible: an Esc in the first pass changes nothing, one in the
  second keeps the rows already trimmed and says `(interrupted)`. Fixed
  records are refused (the padding is `0x00`, the record length is fixed) and
  VIEW blocks the command through `ViewPolicy`.
- **RESET operands**: `ResetSpec` (pure) parses `RESET`/`RES` in any operand
  order (`CHANGE`, `COMMAND`, `ERROR`, `EXCLUDED`, `FIND`, `HIDE`, `LABEL`,
  `SOURCE`, `SPECIAL`, `ALL`) plus an inclusive range of two labels or two
  line numbers (order ignored). Bare `RESET` does everything **except**
  `LABEL`; `RESET ALL` also removes the labels. `CHANGE`/`ERROR` touch only
  their own `==CHG>`/`==ERR>` flag, `COMMAND` drops the pending line commands
  (`EditController.clearPendingMarksIfReset`), `EXCLUDED` clears the excluded
  rows, `SPECIAL` removes only the clone's virtual rows (`=COLS>`, `=BNDS>`,
  `=TABS>`, `=MASK>`; `=====`, `==MSG>`, `=NOTE=`, `=PROF>` are untouched),
  `SOURCE` is accepted and ignored (mainframe only). `RESET FIND` sets
  `Outcome.findHighlightOff`: it turns the highlight off — the red pending-CHANGE
  mark included — but keeps `lastFind`/`lastArgs` and the CHANGE chain armed (a
  fresh `FIND`/`EXCLUDE`/`SHOW` is what disarms it; the next FIND/F5/F6 lights
  the highlight again). The mark is anchored to the `Line` object
  (`PrimaryEngine.hitRow(Buffer)`), so inserting/deleting rows above the hit
  moves the highlight with the text; `EditController.repositionFindMark`
  reapplies it after line commands and primary commands. An invalid operand or
  an incomplete range must set
  `o.ok=false` and leave the typed line commands in place. The range limits the
  row operations, never FIND.
- **CUT/PASTE are session buffers, not the system clipboard**: `CutSpec` and
  `PasteSpec` (pure) parse the operands; `ClipService` (pure, headless) is the
  only place that decides the selection and mutates the buffer, `ClipPaste`
  only applies A/B/O/OO marks or an explicit position. `Positions` is the
  single label/position resolver (also used by `PrimaryEngine`); `.ZFIRST`/
  `.ZLAST` are positions (the ISPF aliases `.ZF`/`.ZL` work too), `.ZCSR` is
  not supported. A `CUT` with no marks and
  no range copies the whole file, excluded rows included; `X`/`NX` filter the
  selection; a move (`M/MM`) removes only the rows actually copied. The 8 MiB
  limit is checked row by row while the selection is read (`ClipStore.
  bodyBytesOf`), so a `CUT` of a huge file aborts as soon as it is crossed
  instead of materializing every row first. `APPEND`
  re-snapshots the recipients so a late joiner can read the clip after a
  rewrite; the limit is 50 custom names plus `DEFAULT`, 8 MiB per clip.
  `PASTE` needs `AFTER/BEFORE label` or A/B/O/OO marks unless the file is
  empty; label and marks together is an error. The token after `AFTER`/
  `BEFORE` is always the label. On fixed records inserted rows are truncated
  to LRECL by code point (reported as `K truncated`); an overlay that would
  exceed LRECL is refused because cutting the merge would drop the target
  tail. **A text tab refuses a clip row that contains a line terminator**
  (`ClipPaste.textRowsOk`, before any mutation): the text save could never
  store it without splitting the row on reload, so it is rejected at paste
  time with the clipboard line number. A fixed tab keeps the bytes (the clip
  body is binary-safe). `closePendingAndRemap` runs before CUT/PASTE (pending
  `I[n]`/`TE` rows are consolidated and marks follow their `Line`), and on
  error the marks are kept for correction. `PASTE DELETE` deletes only after a
  successful paste and reports a failed delete explicitly.
- **Clipboard lifetime is per session and the body is encrypted**:
  `InstanceRegistry` proves liveness with a `FileLock` per instance
  (`~/.mvsedit/inst/<pid>-<random>.lock`) and publishes the instance public
  key in `<id>.pub`, not with a PID (reuse would be wrong). The key is published
  atomically (temp file in the registry directory, fsync, `ATOMIC_MOVE`), so a
  reader never sees a truncated `.pub` while another instance starts. Both
  files start with `MVSINST 1 <host>`: a shared home may be mounted on several
  machines, and
  the liveness of a foreign instance cannot be checked here, so a foreign lock
  is **never** deleted and its id counts as alive (prudent: clips naming it are
  not collected) and a foreign `.pub` is left alone. Files without the header
  (previous version) are treated as local; `publicKeyB64` still reads their bare
  key. The `<id>.lock` is created with `CREATE_NEW` and an id collision simply
  retries another id: the old `exists()`-then-open could lose the race and fail
  the start-up instead of picking a new id. Every instance
  generates an ephemeral EC P-256 key pair at start-up; the private key never
  touches the disk. `ClipStore` writes a v4 header
  (`ISRCLIP 4 <lines> <creator> <host> <recipientCount>`) followed by one
  `R <id> <ephemeralPub> <wrapIv> <wrappedKey>` line per recipient, an `IV`
  line and the AES-128-GCM body (`D` Base64 chunks). The content key is random
  per save and wrapped for each recipient with ECDH-ES (ephemeral key + SHA-256
  KDF + AES-GCM); the header is the body AAD, so a metadata edit fails the
  tag. The recipients are the instances alive at save time.
  **The body is binary-safe per row**: each logical row is written on one
  physical line with `\\`, `\n` and `\r` escaped (`ClipStore.encodeRow`), so a
  fixed record keeps its 0x0A/0x0D bytes. It used to replace them with spaces
  (`clean`), which silently corrupted `CUT`/`PASTE` on fixed records; never
  reintroduce a line-based cleaning. `bodyBytes` counts the escaped form.
  `ClipStore.readableBySession` refuses a clip whose recipients do not include
  the current instance: a window opened after the CUT is a late joiner and
  cannot read it until a window that can (i.e. one of the recipients) re-saves
  it with `CUT ... APPEND`/`REPLACE`, which refreshes the recipient list.
  `ClipGc` deletes a clip whose recipients are all dead (or that has no
  recipients), skips clips whose host differs, and removes v1/v2/v3/corrupt
  files (older versions, whose v3 body lost the control bytes). `ClipSession` is
  the process singleton: it runs the GC at start-up and at exit, releasing its
  own lock before the exit pass (otherwise it would keep its own clips alive
  forever). The singleton does not keep a closed session: `close()` releases
  lock and key, removes its shutdown hook and clears the static, so a later
  request opens a fresh one (two windows in one JVM, tests); `openAt` closes the
  registry if start-up fails halfway. A crash skips the hook; the next
  start-up GC removes the orphans.
  If the registry cannot be created (read-only home) `ClipStore.defaultStore`
  falls back to a per-process key pair, so clips are still encrypted but not
  shared and are collected at the next start.
- **Long scans are cooperatively cancellable**: `FIND`, `FIND ALL`,
  `CHANGE ALL` and `EXCLUDE ALL` call the injected `PrimaryEngine.Pump` every
  `SCAN_PUMP_ROWS` (1000) rows; `true` means "Esc pressed, stop here like at
  end of file". `EditController.pumpScanEvents` (EDT only, no-op elsewhere)
  feeds `ScanPump.drain` (pure, headless-testable): it consumes `Esc`, drops the
  other key events typed during the scan and re-posts the non-key events for
  after the scan, so no command can re-enter while the buffer is half-scanned.
  The queue is drained **without dispatching** and **without blocking**:
  `EventQueue.peekEvent()` blocks on an empty queue, so the EDT pump posts a
  private sentinel event and reads until it meets it. Never replace this with a
  background thread or a `Timer`. Partial work is
  kept: `FIND ALL` highlights the first hit and reports the count so far,
  `CHANGE ALL` aborts with no change when stopped in the locate pass and keeps
  the replacements already made in the second pass, `EXCLUDE ALL` keeps the
  rows already hidden; the messages end with `interrupted` /
  `(interrupted)`. Tests install no pump, so the scan runs to the end.
- **A regular expression is compiled once per command**: `FindSpec.regexPattern`
  caches the compiled `Pattern` (invalid ones stay a parse error), so
  `FIND R'..'`/`RC'..'` no longer recompiles it for every row or every match
  (`FindMatcher.lengthAt` is called per hit and used to pay `Pattern.compile`
  each time). A new `FIND`/`RFIND` parses a new spec, so the cache cannot go
  stale across commands; `readNeedle` resets it when the string changes.
  **Known limit**: Java's regex engine has no timeout, so a user-written
  pattern with catastrophic backtracking (for example nested `.*`) can freeze
  the EDT on a long row. The scan pump cannot interrupt the regex engine
  itself. Do not try to add a watchdog thread around `Matcher`; document the
  limit rather than pretending to cap it.
- **A regex `CHANGE` expands `$n` group references in one place**:
  `RegexTemplate` (pure) scans and expands them; `ChangeSpec.parse` validates
  the references against `regexPattern().matcher("").groupCount()` and sets
  `toGroups` only for a regex `string1` with a text/`C'..'` `string2`, so
  `X'..'` bytes, `P'..'` pictures and every non-regex `string1` keep `$1` as
  literal text. `PrimaryEngine.replacement(cs, text, at, len)` rebuilds the
  `Matcher` on the whole row (same context as `RegexMatcher.lengthAt`,
  lookbehind included) and is the only expansion point: `applyLocatedChange`,
  `changeAllInLine` and the first hit of `doChangeAll` all go through it, so
  the cursor and the mark length use the expanded text, not the template.
  `$$` is a literal `$`, `$0` the whole match, `$x`/a trailing `$`/`\n` stay
  literal, a group that did not participate is empty, and an out-of-range `$n`
  is a parse error (`Invalid replacement group $N ...`) before the buffer is
  touched. `error`, `hasRefs` and `apply` share the same `refEnd` decision;
  change all three together. The status message keeps the typed template,
  like a picture.
- **The scan progress is flushed, not just repainted**: the scan owns the EDT,
  so an asynchronous `repaint()` would only be painted after it ends. The
  `PrimaryEngine` progress callback calls `EditFrame.setStatus` +
  `flushStatus`; `flushStatus` paints the **whole** `statusPanel` (the `JLabel`
  is not opaque: painting only its text can leave the previous glyph visible)
  and ends with `Toolkit.getDefaultToolkit().sync()`. Without the sync the
  intermediate frames stay in the graphics queue and the compositor shows only
  some of them, so the `| / - \` spinner of `ScanProgress` looks frozen on two
  alternating glyphs. `flushStatus` returns early when the label is not
  showing, so it is headless-safe.
- **SAVE has the same status feedback**: `FreeTextAdapter.save(Buffer, Path,
  SaveListener)` (and `DiskEditSession.save(..., SaveListener)` /
  `saveFixed(..., SaveListener)`) report the rows written; `EditController.doSave`
  turns them into `| Saving name NN%`
  with `SaveProgress` (the `| / - \` animation every
  `SaveProgress.INTERVAL_MS` = 250 ms, percentage capped at 99 until the final
  "Saved" message), and flushes the status bar the same way as a scan — the
  save also runs on the EDT, so a Swing `Timer` would never fire. The listener
  is throttled by time, not by row count; the old two-argument `save` overloads
  use `SaveListener.NONE`.

## Persisted state

All user choices live in the Java `Preferences` node **`mvsedit/clone`**:
screen geometry, font (`font.family`/`font.size`), scroll mode (`scroll`,
default `PAGE`), highlight language, keymap (`PC`/`HOST`, default PC),
selection mode (`selection.mode`: `Block`/`Text`, default Block),
antialias (default `HRGB`), window place, `charset.find` (Charset Hex, default
`ISO-8859-1`), `charset.save` (Charset File, default `UTF-8`), the two menu
lists (`charset.hex.list`, `charset.file.list`) and the recent open files
(`recent.0`..`recent.9`, see `RecentFiles`). The `LOCK`/`UNLOCK` state is
session state of a tab (like `HEX RW`/`RO`, see `Buffer.locked`): never
written to the preferences and not shared between windows; a reload of the
same file preserves it, opening another file in the tab clears it.

- Not preferences, but user state written outside the preferences: the
  internal CUT/PASTE buffers in `~/.mvsedit/clip/`, the open-files registry in
  `~/.mvsedit/open/` (one `<instanceId>.files` per live window, EDIT tabs only;
  removed on exit, dead entries and stale `.tmp` files collected by
  `OpenFiles.collect()` at startup and exit), and the
  EDIT-on-disk journal
  in the swap directory (one `edit-*.jrnl` per open buffer, deleted on close;
  stale journals of dead processes are removed when a new one is opened, both
  in the current directory and in `~/.mvsedit/swap` when that is not the one in
  use). The journal text is encrypted (AES-128-GCM, random session key) and the
  file is `0600` inside a `0700` directory. The directory is **not** fixed:
  `--swap-dir DIR` (validated at parse time: must exist and be writable, invalid
  = usage error) wins over the `MVSEDIT_SWAP_DIR` environment variable (invalid
  value ignored with a stderr warning), which wins over the default. The
  default is `System.getProperty("java.io.tmpdir")` when it is usable and its
  `FileStore.type()` is not `tmpfs`/`ramfs`; otherwise `~/.mvsedit/swap`. The
  RAM-disk guard applies to the default only: an explicit option or variable
  pointing at a tmpfs is obeyed. `OpenPrompt.swapDir()` delegates to
  `SwapLocation.resolve()`, the only place that applies this priority;
  `chooseDefault`/`ramBacked`/`storeType` are the pure, tested helpers.

- The `screen` key stores one geometry label. A custom `CxR` is therefore the
  only custom `Settings > Screen` entry and survives a restart only while it is
  the selected geometry; selecting a 3270 model overwrites the key with that
  label, so the custom entry disappears. `--model` forces the geometry without
  saving it; the `MODEL [n|CxR]` primary command applies and saves it live (the
  Screen submenu is rebuilt by `EditFrame.rebuildScreenMenu`).

- **The `Command ===>` value is a fixed-width window on a longer logical
  text**: `CmdText` keeps up to `CmdText.MAX` = 512 characters, `CmdRowFilter`
  always renders only the `cmdW(cols)` slice via `CmdRow.formatWindow`, so the
  labels never move and the document keeps its `cols` length. A document cell
  maps to `offset + cell`, so `ScreenCursor` keeps working on screen columns
  and `EditFrame.commandLeft/Right` scroll the window only when text is hidden
  on that side (at the real ends the caret still roams the labels as before).
  `Home` resets the offset; `End` (ERASE EOF) works on the whole logical text;
  `RETRIEVE` shows the tail with the caret at the end. `Ctrl+Home` is the same
  as `Home` and `Ctrl+End` puts the caret just after the last character
  (`CmdText.length()`, trailing blanks included), scrolling the tail into view;
  `Ctrl+Shift+End` selects the whole command up to that position (like
  `Shift+End`, which already targets `cmdText.length()`); neither goes native to
  the labels or padding. Growing past
  `CmdText.MAX` is refused and locks the keyboard with `command field full`
  (`CmdRowFilter.setOnFull`), while edits on labels keep `protected field`.

- **One `Command ===>` line may hold several primary commands, separated by
  `;`** (clone extension): `PrimaryParser.splitCommands` is the only splitter
  (pure, quote-aware: a `;` inside `'...'`/`"..."` is operand text, empty
  segments are dropped), and `EditController.doCommandEnter` splits, records
  the whole line in `lastCommand`/`history` (so `=` and `RETRIEVE n` give the
  sequence back) and runs each segment through `execCommandPart`. The pending
  line commands and the virtual-row/mask folds run only for the `first`
  segment; `clearPendingMarksIfReset` runs on every segment before the loop, so
  a `RESET` anywhere on the line drops the waiting commands. The loop stops
  when a segment returns false: a failed outcome (`o.ok == false`,
  `o.locked`), `END`/`CANCEL`, a VIEW denial, or a command that opens a window
  or changes the active buffer (`TREE`, `STRUCT`, `HELP`, `MODEL`, `START`,
  `EDIT`, `VIEW`, `COMPARE`); `CUT`/`PASTE`/`COPY`/`CREATE`/`REPLACE` continue
  only on success. Each segment keeps the normal status message, so the last
  one shown is the last command that ran. Do not split before quoting: a
  semicolon inside an operand must reach the command unchanged. A command
  **consumed by a PF key** (F5 running a typed `FIND`/`CHANGE` instead of
  `RFIND`) is recorded through `EditController.rememberConsumedCommand` exactly
  like Enter, so `F12`/`RETRIEVE` and `=` propose it again; a plain `RFIND` on
  an empty line records nothing.

- **The command selection is logical; the document selection is only its
  visible projection**: `CmdText` holds `selAnchor`/`selCaret` (`-1` = none),
  so the hidden part of a long command stays selectable. `CmdRowFilter`
  projects the visible slice (`CmdText.visibleSelection`). `Ctrl+A`
  (`selectAllByArea`) selects the whole logical command from the command field
  (the window scrolls to the tail), only the real characters of the value from
  the Scroll field, and does nothing on the labels; `CmdRow.inCmdArea`/
  `inScrollArea` decide by caret position (the cell right after the command is
  still command side, the first letter of the ` Scroll ===>` label is not).
  Shift+Left/Right extend the selection and scroll with it, clamped inside the
  command or the scroll value (never jumping into the Scroll field).
  Shift+Home/End (`selectToEdge`) select from the caret, or from the anchor of
  an existing selection, to the start/end of the logical command text or of the
  real Scroll value, scrolling the window there; the labels do nothing.
  `Ctrl+C`/`Ctrl+X` copy/cut the whole logical selection (`SysClip`, internal
  fallback); typing, Backspace/Delete and paste replace/delete the whole
  selection atomically, and a result over `CmdText.MAX` restores the text and
  the selection and locks the keyboard. Plain arrows collapse an active
  selection to its start/end instead of moving; `Home`, `RETRIEVE`,
  `setCmdRow`, a geometry change, a click or any caret move clear it. Mouse
  selection stays native (visible window only).

- **The ` Scroll ===>` label carries one separating blank**:
  `CmdRow.SCROLL_LABEL = " Scroll ===> "` (13 chars), so a full command never
  touches the word `Scroll`. On 80 columns the command field is cells 13..61,
  cell 62 is both the end-of-command caret position and the label's leading
  blank, the word `Scroll` begins at 63 and the value field is 75..79 (still
  flush with a one-cell margin on the right).

- The `Scroll ===>` value field is 5 cells wide but accepts at most
  `CmdRow.SCROLL_MAX` = 4 characters; `CmdRowFilter` clips the rest. A valid
  partial (`P`/`H`/`C`/`D`/`M`) is expanded by `ScrollMode.complete` on `Enter`
  (`doCommandEnter`, `execPendingPrefixes`), on any PF key (`bindPF`) and when
  the command row loses focus (`completeScrollField`); invalid text is left as
  typed and only the scroll keys report it.

- The two charsets are flushed **on change, not on exit** (with several windows
  the last modification wins) — unlike `KbdMode`, written on exit only when this
  window changed it. The transient entries of `--charset` / `Open Special`
  (`charsetFindExtra`/`charsetSaveExtra`) are **session state per tab** and are
  never written to the preferences.
- Separate windows are separate JVMs (File > Open in New Window).
- Internal CUT/PASTE buffers are per-user files under `~/.mvsedit/clip/*.clip`
  (atomic write, `0600` in a `0700` directory) precisely so they are shared
  across those separate JVMs; they are NOT the system clipboard and not part of
  the file. The v4 header records creator, host and the recipients; the body is
  AES-128-GCM with a per-save content key, wrapped for each recipient with
  ECDH-ES (EC P-256), and each row is escaped (`\\`, `\n`, `\r`) so a fixed
  record keeps its 0x0A/0x0D bytes. The instance locks and public keys live in
  `~/.mvsedit/inst/`. The files are session data, not preferences: `ClipGc`
  removes them when no live instance can read them (at start-up and exit) and
  `PASTE ... DELETE` removes one on request. v1/v2/v3 clips are removed at the
  first start of the new version.

## Testing conventions

- `mvn test` is the default check after any change; single test with
  `mvn -pl mvsedit-clone test -Dtest=ClassName` or
  `-Dtest=ClassName#method`.
- Tests are headless: no `JFrame`, no display, no user preferences (use the
  testable overloads that take a `Preferences` node).
- Pure helpers get unit tests for edge cases (empty input, `null`, unusual
  charsets, odd record lengths).
- After a packaging change run `mvn clean package` and `tools/smoke-jar.sh`.
- Do not write to the real `mvsedit/clone` preferences from tests or from GUI
  experiments: a user instance may be running and the values would leak
  between sessions.

## Documentation map

| File | Language | Audience | Content |
|---|---|---|---|
| `README.md` (root) | English | user | project overview, modules, quick start, docs index |
| `mvsedit-clone/README.md` | English | user | the editor: presentation and features, no internals |
| `mvsedit-clone/README_it.md` | Italian | user | translation of the module README |
| `mvsedit-clone/docs/` | — | user | documentation screenshots used by the module READMEs (editor, TREE, STRUCT) |
| `mvsedit-installer/README.md` | English | user | installer options and behaviour |
| `mvsedit-clone/src/main/resources/help.txt` | English | user | condensed quick reference (summary of the manual); the key, line-command, primary-command, primary-extension and About popup texts live in `view/HelpText.java` |
| `CHANGELOG.md` (root) | English | user/developer | release history (Keep a Changelog) |
| `AGENTS.md` (this file) | English | developer/AI | build, architecture, invariants, conventions |

Rules:

- Menus, command names and status-bar messages are in **English**; popup text
  is localized in the `mvsedit` resource bundle (English base, Italian
  translation). Code comments are in Italian.
- Keep the README and `help.txt` in sync when behaviour changes; technical
  details belong in `AGENTS.md`, not in the user manual.
- Update `CHANGELOG.md` for every user-visible change (Added / Changed /
  Fixed / Removed).
- Never reference the reference material in the working tree by file name.
