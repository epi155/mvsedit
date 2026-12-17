# mvsedit installer

A small Java installer (JDK 11+, no dependencies) that installs the ISPF/PDF
Editor clone on **Linux**, **macOS** and **Windows**, either for the current
user or for all users.

The application jar and its icon are embedded in the installer, so a single
`install-mvsedit-1.0.0-B3-SNAPSHOT.jar` is enough.

## Build

From the repository root:

```bash
mvn -pl mvsedit-installer -am package
```

Output: `mvsedit-installer/target/install-mvsedit-1.0.0-B3-SNAPSHOT.jar`.

## Run

```bash
java -jar install-mvsedit-1.0.0-B3-SNAPSHOT.jar          # GUI when a display is available
java -jar install-mvsedit-1.0.0-B3-SNAPSHOT.jar --yes    # unattended, default answers
java -jar install-mvsedit-1.0.0-B3-SNAPSHOT.jar --console  # force the console wizard
java -jar install-mvsedit-1.0.0-B3-SNAPSHOT.jar --gui      # force the graphical wizard
```

Options:

| Option | Meaning |
|---|---|
| `--dir PATH` | install directory (defaults in the table below) |
| `--system` | install for all users (needs the appropriate privileges) |
| `--yes` | non-interactive: accept the defaults |
| `--assoc-txt` | also associate `.txt` files, besides `.cbl`/`.cob`/`.rexx`/`.jcl`/`.bms` |
| `--no-associations` | do not register file associations |
| `--no-path` | do not update `PATH` |
| `--no-shortcuts` | do not create the Windows Start menu shortcut |
| `--uninstall` | remove the installation |
| `--gui` / `--console` | choose the interface explicitly |

## Where it installs

| OS | Mode | Application | Launcher |
|---|---|---|---|
| Linux | user | `~/.local/share/mvsedit` | `~/.local/bin/mvsedit` |
| Linux | system | `/opt/mvsedit` | `/usr/local/bin/mvsedit` |
| macOS | user | `~/Library/Application Support/mvsedit` | `~/.local/bin/mvsedit` |
| macOS | system | `/opt/mvsedit` | `/usr/local/bin/mvsedit` |
| Windows | user | `%LOCALAPPDATA%\mvsedit` | `%LOCALAPPDATA%\mvsedit\bin\mvsedit.bat` |
| Windows | system | `%ProgramFiles%\mvsedit` | `%ProgramFiles%\mvsedit\bin\mvsedit.bat` |

On Windows the installer also adds **ISPF Edit** to the Start menu: a `.lnk`
in `%APPDATA%\Microsoft\Windows\Start Menu\Programs` (or
`%ProgramData%\Microsoft\Windows\Start Menu\Programs` for a system install)
that runs `javaw -jar …` with the application icon, so the editor appears as an
application with its icon instead of a bare terminal command. `--no-shortcuts`
skips it.

The installation directory contains the application jar, the icon and an
`install.properties` file that records the chosen options (used by the
uninstaller). The launcher script starts the editor with the jar.

Installing a newer version into the same directory **replaces the previous
one**: the old `mvsedit-clone-*.jar` files are removed, the launcher is
rewritten to point to the new jar, and the other files (for example a note you
put there) are left alone. Uninstalling removes only the files the
installation created; a file you left in the directory survives and the
directory is removed only when it is empty (see [Uninstall](#uninstall)). The
payload and the launcher are extracted through a temporary file and an atomic
move, so an interrupted install never leaves a truncated jar or script. The
launcher quotes the jar path for its shell, so an install directory with a
space, `$` or (on Windows) `%` works.

On Windows the launcher is a `.bat` that runs `start "" javaw -jar … %*`:
`javaw` has no console and `start` detaches it, so `cmd` exits at once and no
console window stays open while the editor runs (the editor is a GUI
application, its startup errors appear in a Windows dialog).

## What it sets up

- **PATH**: adds the `bin` directory (new shells only on Linux; on macOS it
  writes `~/.zprofile`; a new `cmd`/Explorer session on Windows). The shell
  block is marked with `# mvsedit-bin` / `# mvsedit-bin end` and quotes the
  directory for the shell, so a path with spaces, `$`, backticks or an
  apostrophe works and the block can be removed exactly; a profile created by
  the installer is private (0600).
- **Associations** (unless `--no-associations`):
  - Linux: a `.desktop` entry named **ISPF Edit** (`Comment=ISPF/PDF Editor`)
    whose `Exec` uses the **absolute launcher path**, because some desktop
    environments (Plasma 6 in particular) do not inherit the shell `PATH`; a
    MIME package for the COBOL, REXX, JCL and BMS sources
    (`text/x-cobol`, `text/x-rexx`, `text/x-jcl`, `text/x-bms`), the icon under
    `~/.local/share/icons/hicolor` (or the system equivalents) and an entry in
    `mimeapps.list`. The desktop entry, the MIME XML, `mimeapps.list` and the
    icon are written through a temporary file and an atomic move, and the
    `mimeapps.list` lines are added/removed by exact match, so another
    program's entry is never disturbed.
  - macOS: `~/Applications/ISPF Edit.app` (or `/Applications/ISPF Edit.app`)
    with `Info.plist`, the launcher, the `.icns` icon and the document types;
    Launch Services is refreshed on a best-effort basis. The plist uses the
    numeric marketing version `1.0.0` and a separate build number (`100` for
    B1, `200` for B2, `300` for B3, `400` for the stable release).
  - Windows: the current-user (or machine) registry keys for the default
    extensions, with the `mvsedit` ProgID as the open command and the
    application icon. The editor is also registered as an application
    (`Applications\mvsedit.bat`, with the friendly name **ISPF Edit**, the icon
    and the supported types), added to the per-user `OpenWithProgids` list of
    the extensions it can open, and declared in *Settings > Default apps*
    (`RegisteredApplications` + `Capabilities`) without changing the current
    choice. Besides the default extensions it is therefore offered in *Open
    with* for `.xml`, `.csv`, `.json`, `.yaml`/`.yml`, `.properties`, `.ini`,
    `.conf`, `.cfg`, `.log`, `.md`, `.sql`, `.java`, `.c`, `.h`, `.cpp`,
    `.hpp`, `.sh`, `.ksh`, `.pl`, `.py`, `.js`, `.ts`, `.css`, `.html` and
    `.htm`. A `.bat` has no icon in its PE
    resources, so Windows 11 may still show a generic icon in *Open with*: the
    entry and the friendly name are reliable, the icon is only best effort.

  The extensions associated by default are `.cbl`, `.cob`, `.rexx`, `.jcl` and
  `.bms`.
- With `--assoc-txt`, `.txt` files are associated with the editor as well.

## Uninstall

```bash
java -jar install-mvsedit-1.0.0-B3-SNAPSHOT.jar --uninstall
```

The uninstaller reads `install.properties` from the install directory, removes
the launcher, the Start menu shortcut, the associations, the icon, the editor
jar (and the older versions) and `install.properties`, and asks for
confirmation unless `--yes` is given. It never deletes the install directory
recursively: any other file you left there survives and the directory (and the
Windows `bin` subdirectory) is removed only when it is empty, while a shared
directory such as `~/.local/bin` is never removed. On Windows
it removes the ProgID, the application entry, the `OpenWithProgids` values, the
*Default apps* registration and the extension associations only while they
still point to `mvsedit` (so an association taken over by another program is
left alone) and reports a warning, without failing the uninstall, when the
associations or the `PATH` entry cannot be cleaned up. On macOS it removes only
the files the bundle installation created (`Info.plist`, the launcher and the
`.icns` icon) and the empty directories: a file you put inside
`ISPF Edit.app` survives.

## Tests

```bash
mvn -pl mvsedit-installer -am verify
```

71 unit tests cover the command line, the install layout (Linux, macOS and
Windows), the launcher script, the Linux `.desktop` entry and `mimeapps.list`
handling, the macOS bundle, the icon writers, the cleanup of the old version
jars, the Windows application registration and Start menu shortcut (checked as
strings because the tests run on Linux) and the Windows `reg.exe` command line
(quoting for `cmd.exe`/`reg.exe`); one integration test (`InstallIntegrationIT`,
failsafe) runs a full Linux install/uninstall in a temporary directory,
including the upgrade over an older version.
