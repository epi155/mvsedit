package mvsedit.control;

import mvsedit.io.view.ViewSession;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.prefix.PrefixEngine;
import mvsedit.primary.PrimaryEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LOCK/UNLOCK: un EDIT pulito e non vuoto diventa di sola lettura con lo stesso
 * elenco bianco di VIEW, ma resta un EDIT (non si riapre da VIEW). I comandi di
 * modifica sono rifiutati con il messaggio "while locked" e non toccano il file.
 */
public class LockModeTest {
  @TempDir Path dir;

  private final PrimaryEngine engine = new PrimaryEngine();

  private static Buffer edit(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private PrimaryEngine.Outcome exec(Buffer b, String cmd) {
    return engine.exec(b, cmd, 10, 72);
  }

  private Buffer viewBuffer() throws Exception {
    Path p = dir.resolve("view.txt");
    Files.writeString(p, "alpha\nfoo bar\nbeta\nfoo baz\n", StandardCharsets.UTF_8);
    return Buffer.view(ViewSession.startSync(p, StandardCharsets.UTF_8), "view.txt");
  }

  // ---- LOCK / UNLOCK del comando primario ----------------------------------

  @Test public void lockNeedsACleanNonEmptyEdit() {
    Buffer clean = edit("A", "B");
    PrimaryEngine.Outcome o = exec(clean, "LOCK");
    assertTrue(o.ok, o.message);
    assertFalse(o.locked);
    assertTrue(clean.isLocked());
    assertFalse(clean.isDirty());
    assertEquals("Locked (read-only until UNLOCK)", o.message);

    Buffer dirty = edit("A");
    dirty.setDirty(true);
    o = exec(dirty, "LOCK");
    assertFalse(o.ok);
    assertFalse(o.locked);
    assertFalse(dirty.isLocked());
    assertTrue(o.message.contains("unsaved changes"), o.message);

    Buffer empty = edit();
    o = exec(empty, "LOCK");
    assertFalse(o.ok);
    assertFalse(o.locked);
    assertFalse(empty.isLocked());
    assertTrue(o.message.contains("empty buffer"), o.message);
  }

  @Test public void lockAndUnlockAreIdempotent() {
    Buffer b = edit("A");
    assertTrue(exec(b, "LOCK").ok);
    PrimaryEngine.Outcome again = exec(b, "LOCK");
    assertTrue(again.ok, again.message);
    assertTrue(b.isLocked());
    assertEquals("Already locked", again.message);

    PrimaryEngine.Outcome unlock = exec(b, "UNLOCK");
    assertTrue(unlock.ok, unlock.message);
    assertFalse(b.isLocked());
    assertEquals("Unlocked", unlock.message);

    PrimaryEngine.Outcome againUnlock = exec(b, "UNLOCK");
    assertTrue(againUnlock.ok, againUnlock.message);
    assertFalse(b.isLocked());
    assertEquals("Not locked", againUnlock.message);
  }

  @Test public void operandsAreRejected() {
    Buffer b = edit("A");
    PrimaryEngine.Outcome l = exec(b, "LOCK 1");
    assertFalse(l.ok);
    assertFalse(l.locked);
    assertFalse(b.isLocked());
    assertTrue(l.message.contains("Invalid LOCK operand"), l.message);

    exec(b, "LOCK");
    PrimaryEngine.Outcome u = exec(b, "UNLOCK X");
    assertFalse(u.ok);
    assertFalse(u.locked);
    assertTrue(b.isLocked());
    assertTrue(u.message.contains("Invalid UNLOCK operand"), u.message);
  }

  @Test public void aViewCannotBeLockedOrUnlocked() throws Exception {
    Buffer b = viewBuffer();
    PrimaryEngine.Outcome l = exec(b, "LOCK");
    assertFalse(l.ok);
    assertTrue(l.locked, "rifiuto in VIEW: la tastiera si blocca");
    assertFalse(b.isLocked());
    assertTrue(l.message.contains("only available in EDIT"), l.message);

    PrimaryEngine.Outcome u = exec(b, "UNLOCK");
    assertFalse(u.ok);
    assertTrue(u.locked);
    assertFalse(b.isLocked());
    assertTrue(u.message.contains("Cannot UNLOCK a VIEW buffer"), u.message);
  }

  @Test public void lockDoesNotTouchDirtyOrUndo() {
    Buffer b = edit("A", "B");
    b.snapshot();
    b.setText(0, "X");
    b.setDirty(false); // come dopo SAVE
    assertTrue(exec(b, "LOCK").ok);
    assertFalse(b.isDirty());
    assertTrue(exec(b, "UNLOCK").ok);
    assertTrue(b.undo());
    assertEquals("A", b.text(0));
  }

  @Test public void deniedLockedMessageIsTheOneUsedByThePolicy() {
    assertEquals("Command not available while locked (read-only): CHANGE",
        ViewPolicy.deniedLocked("CHANGE"));
    assertEquals("Command not available while locked (read-only): operation",
        ViewPolicy.deniedLocked(null));
  }

  // ---- elenco bianco sul buffer bloccato -----------------------------------

  @Test public void lockedEditingCommandsAreDeniedAndChangeNothing() {
    String before = "alpha\nfoo bar\nbeta\nfoo baz\n";
    for (String cmd : new String[] { "CHANGE foo bar", "DELETE ALL", "SORT", "TRIM",
        "UNDO", "REDO", "CAPS ON", "MASK x", "SAVE", "PASTE", "CUT", "COPY a.txt",
        "RCHANGE" }) {
      Buffer b = edit("alpha", "foo bar", "beta", "foo baz");
      b.setLocked(true);
      PrimaryEngine.Outcome o = exec(b, cmd);
      assertFalse(o.ok, "deve essere rifiutato: " + cmd);
      assertTrue(o.locked, "deve bloccare la tastiera: " + cmd);
      assertTrue(o.message.contains("while locked"), cmd + " -> " + o.message);
      assertEquals(4, b.size(), "nessuna riga persa: " + cmd);
      assertEquals(before, String.join("\n", b.text(0), b.text(1), b.text(2), b.text(3)) + "\n",
          "contenuto intatto: " + cmd);
      assertTrue(b.isLocked(), "resta bloccato: " + cmd);
    }
  }

  @Test public void lockedReadOnlyAndDisplayCommandsStillRun() {
    Buffer b = edit("alpha", "foo bar", "beta", "foo baz");
    b.setLocked(true);
    PrimaryEngine.Outcome f = exec(b, "FIND foo");
    assertFalse(f.locked, f.message);
    assertTrue(f.ok, f.message);
    assertEquals(1, b.getCursorRow());
    assertTrue(exec(b, "EXCLUDE foo").ok);
    assertTrue(b.isExcluded(1));
    assertTrue(exec(b, "RESET").ok);
    assertFalse(b.isExcluded(1));
    assertTrue(exec(b, "NUM OFF").ok);
    assertFalse(b.getProfile().numbers);
    assertTrue(exec(b, "HEX ON").ok);
    assertTrue(b.getProfile().hexMode.isOn());
    assertTrue(exec(b, "HEX OFF").ok);
    assertFalse(b.getProfile().hexMode.isOn());
    assertTrue(exec(b, "PROFILE").ok);
    assertTrue(exec(b, "LOCATE 3").ok);
    assertEquals(2, b.getCursorRow());
    assertTrue(b.isLocked());
    assertEquals(4, b.size());
  }

  @Test public void aLockedChangeLocateIsDenied() {
    Buffer b = edit("alpha", "foo bar");
    b.setLocked(true);
    PrimaryEngine.Outcome o = engine.locateChange(b, "CHANGE foo bar", 10);
    assertFalse(o.ok);
    assertTrue(o.locked);
    assertTrue(o.message.contains("while locked"), o.message);
    assertFalse(engine.isChangeArmed());
    assertFalse(engine.isChangePending());
    assertEquals("foo bar", b.text(1));
  }

  // ---- prefissi -------------------------------------------------------------

  private PrefixEngine.Result prefix(Buffer b, Map<Integer, String> marks) {
    return new PrefixEngine().apply(b, marks, 0, 0);
  }

  @Test public void lockedEditingPrefixesAreRefusedWithMarksKept() {
    Buffer b = edit("A", "B", "C", "D");
    b.setLocked(true);
    for (String op : new String[] { "D", "DD", "I", "M", "MM", "R", "RR", "A", "B", "O",
        "OO", "UC", "LC", "UCC", "LCC", "TS", "TE" }) {
      Map<Integer, String> m = new HashMap<>();
      m.put(1, op);
      PrefixEngine.Result r = prefix(b, m);
      assertFalse(r.ok, "deve essere bloccato: " + op);
      assertTrue(r.locked, "deve bloccare la tastiera: " + op);
      assertTrue(r.message.contains("while locked"), op + " -> " + r.message);
      assertTrue(r.pending.containsKey(1), "marca lasciata per la correzione: " + op);
      assertEquals(4, b.size(), "nessuna riga persa: " + op);
      assertNull(b.changeFlag(1));
    }
  }

  @Test public void lockedDisplayPrefixesStillRun() {
    Buffer b = edit("A", "B", "C");
    b.setLocked(true);
    Map<Integer, String> m = new HashMap<>();
    m.put(1, "X");
    PrefixEngine.Result r = prefix(b, m);
    assertTrue(r.ok, r.message);
    assertFalse(r.locked);
    assertTrue(b.isExcluded(1));

    Map<Integer, String> hex = new HashMap<>();
    hex.put(2, "HX");
    assertTrue(prefix(b, hex).ok);
    assertTrue(b.isHex(2));

    Map<Integer, String> copy = new HashMap<>();
    copy.put(0, "CC");
    PrefixEngine.Result c = prefix(b, copy);
    assertFalse(c.ok, "un CC in attesa non e' un comando eseguito");
    assertFalse(c.locked, "in LOCK il CC resta permesso come in VIEW");
    assertTrue(c.pending.containsKey(0));
    assertEquals("MOVE/COPY pending", c.message);
  }

  @Test public void lockedMarkerInsertIsRefused() {
    Buffer b = edit("A", "B");
    b.setLocked(true);
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "I3", "");
    assertFalse(r.ok);
    assertTrue(r.locked);
    assertTrue(r.message.contains("while locked"), r.message);
    assertEquals(2, b.size());
    assertEquals("A", b.text(0));
  }

  @Test public void lockedCopyCommandsDoNotClosePendingBlocks() {
    Buffer b = edit("A", "B");
    Line pending = new Line("");
    pending.setPendingInsert(true);
    b.getLines().add(1, pending);
    b.setLocked(true);
    Map<Integer, String> marks = new HashMap<>();
    marks.put(0, "D");
    Map<Integer, String> remapped = PrefixEngine.closePendingAndRemap(b, marks);
    assertEquals(3, b.size(), "la riga pendente non viene toccata");
    assertTrue(b.line(1).isPendingInsert());
    assertEquals("D", remapped.get(0));
  }
}
