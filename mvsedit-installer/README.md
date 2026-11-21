# mvsedit installer

A small Java installer (JDK 11+, no dependencies) that installs the ISPF/PDF
Editor clone on **Linux**, **macOS** and **Windows**, either for the current
user or for all users.

The application jar and its icon are embedded in the installer, so a single
`install-mvsedit-1.0.0-B2-SNAPSHOT.jar` is enough.

## Build

From the repository root:

```bash
mvn -pl mvsedit-installer -am package
```

Output: `mvsedit-installer/target/install-mvsedit-1.0.0-B2-SNAPSHOT.jar`.

## Run

```bash
java -jar install-mvsedit-1.0.0-B2-SNAPSHOT.jar          # GUI when a display is available
java -jar install-mvsedit-1.0.0-B2-SNAPSHOT.jar --yes    # unattended, default answers
java -jar install-mvsedit-1.0.0-B2-SNAPSHOT.jar --console  # force the console wizard
java -jar install-mvsedit-1.0.0-B2-SNAPSHOT.jar --gui      # force the graphical wizard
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

The installation directory contains the application jar, the icon and an
`install.properties` file that records the chosen options (used by the
uninstaller). The launcher script starts the editor with the jar.

On Windows the launcher is a `.bat` that runs `start "" javaw -jar … %*`:
`javaw` has no console and `start` detaches it, so `cmd` exits at once and no
console window stays open while the editor runs (the editor is a GUI
application, its startup errors appear in a Windows dialog).

## What it sets up

- **PATH**: adds the `bin` directory (new shells only on Linux; on macOS it
  writes `~/.zprofile`; a new `cmd`/Explorer session on Windows).
- **Associations** (unless `--no-associations`):
  - Linux: a `.desktop` entry named **ISPF Edit** (`Comment=ISPF/PDF Editor`)
    whose `Exec` uses the **absolute launcher path**, because some desktop
    environments (Plasma 6 in particular) do not inherit the shell `PATH`; a
    MIME package for the COBOL, REXX, JCL and BMS sources
    (`text/x-cobol`, `text/x-rexx`, `text/x-jcl`, `text/x-bms`), the icon under
    `~/.local/share/icons/hicolor` (or the system equivalents) and an entry in
    `mimeapps.list`.
  - macOS: `~/Applications/ISPF Edit.app` (or `/Applications/ISPF Edit.app`)
    with `Info.plist`, the launcher, the `.icns` icon and the document types;
    Launch Services is refreshed on a best-effort basis. The plist uses the
    numeric marketing version `1.0.0` and a separate build number (`100` for
    B1, `200` for B2, `300` for the stable release).
  - Windows: the current-user (or machine) registry keys for the same
    extensions, with `mvsedit` as the open command and the application icon.

  The extensions associated by default are `.cbl`, `.cob`, `.rexx`, `.jcl` and
  `.bms`.
- With `--assoc-txt`, `.txt` files are associated with the editor as well.

## Uninstall

```bash
java -jar install-mvsedit-1.0.0-B2-SNAPSHOT.jar --uninstall
```

The uninstaller reads `install.properties` from the install directory, removes
the launcher, the associations, the icon and the application files, and asks
for confirmation unless `--yes` is given. On Windows it removes the ProgID and
the extension associations only while they still point to `mvsedit` (so an
association taken over by another program is left alone) and reports a warning,
without failing the uninstall, when the associations or the `PATH` entry
cannot be cleaned up.

## Tests

```bash
mvn -pl mvsedit-installer -am verify
```

33 unit tests cover the command line, the install layout (Linux, macOS and
Windows), the launcher script, the Linux `.desktop` entry, the macOS bundle,
the icon writers and the Windows `reg.exe` command line (quoting for
`cmd.exe`/`reg.exe`, checked as strings because the tests run on Linux); one
integration test (`InstallIntegrationIT`, failsafe) runs a full Linux
install/uninstall in a temporary directory.
