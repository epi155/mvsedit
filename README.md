# ISPF/PDF Editor — desktop clone

A Java/Swing desktop application that reproduces the IBM mainframe **ISPF/PDF
Editor** panel on a PC: the same fixed 3270 screen layout, the same
keyboard-centred interaction model, the same line and primary commands, the
hexadecimal display, the syntax highlighting, the read-only mode for very
large files and the session read-only lock (`LOCK`/`UNLOCK` on a clean EDIT).

The project is a Maven multi-module build:

| Module | What it is |
|---|---|
| [`mvsedit-clone/`](mvsedit-clone/) | the editor application (`mvsedit-clone-1.0.0-B3-SNAPSHOT.jar`, Java 11+, no runtime dependencies) |
| [`mvsedit-installer/`](mvsedit-installer/) | a generalised installer for Linux, macOS and Windows (`install-mvsedit-1.0.0-B3-SNAPSHOT.jar`) |

## Requirements

- Java 11 or newer (a JRE is enough to run; a JDK and Maven are needed to build)
- A graphical display (the editor is a Swing application)

## Quick start

```bash
mvn package
java -jar mvsedit-clone/target/mvsedit-clone-1.0.0-B3-SNAPSHOT.jar some-file.cbl
```

With no file argument the editor opens an empty new buffer labelled `noname`
(the same as `File > New Tab`); press `F1` (or type `HELP`) to see the quick
reference inside the window.

Optional command-line switches:

| Option | Meaning |
|---|---|
| `--view` | open the file read-only |
| `--edit-large` | edit a file too large for memory directly on disk (no prompt) |
| `--charset NAME` | charset of this tab: text takes any `Charset File` charset, fixed (`--lrecl`) a single-byte one |
| `--lrecl N` | read the file as fixed-length records of `N` bytes, `1..32760` (EDIT when the charset is one-to-one, otherwise VIEW with a notice) |
| `--model N\|CxR` | force the 3270 screen model for this window |
| `--at X Y` | place the window at these screen coordinates |

## Installer

```bash
mvn -pl mvsedit-installer -am package
java -jar mvsedit-installer/target/install-mvsedit-1.0.0-B3-SNAPSHOT.jar
```

The installer works for the current user on Linux, macOS and Windows, creates an
`mvsedit` launcher and can associate `.cbl`/`.cob`/`.rexx`/`.jcl`/`.bms` (and
optionally `.txt`) files with
the editor. On Windows it also adds an **ISPF Edit** entry with the icon to the
Start menu and offers the editor in *Open with* for common text and source
files. Reinstalling into the same directory upgrades in place and removes
the jar of the previous version.
See [`mvsedit-installer/README.md`](mvsedit-installer/README.md).

## Documentation

| File | Audience |
|---|---|
| [`mvsedit-clone/README.md`](mvsedit-clone/README.md) | user manual (English) |
| [`mvsedit-clone/README_it.md`](mvsedit-clone/README_it.md) | manuale utente (italiano) |
| `mvsedit-clone/src/main/resources/help.txt` | condensed quick reference (summary of the manual) |
| [`CHANGELOG.md`](CHANGELOG.md) | release history |
| [`AGENTS.md`](AGENTS.md) | developer/automation notes: build, architecture, invariants |

## Status

Version `1.0.0-B3-SNAPSHOT`. The editor implements the ISPF/PDF Editor panel as
described by IBM documentation, with the deliberate differences listed in the
user manual (for example the hexadecimal rows start read-only and are unlocked
with `HEX RW`).
