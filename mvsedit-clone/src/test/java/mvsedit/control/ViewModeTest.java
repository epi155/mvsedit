package mvsedit.control;

import mvsedit.io.view.ViewSession;
import mvsedit.model.Buffer;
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
 * VIEW: elenco bianco dei comandi (primari e di prefisso). Un comando di
 * modifica non tocca il buffer e blocca la tastiera; uno di lettura funziona.
 */
public class ViewModeTest {
  @TempDir Path dir;

  private static final String CONTENT = "alpha\nfoo bar\nbeta\nfoo baz\n";

  private Buffer viewBuffer() throws Exception {
    Path p = dir.resolve("view.txt");
    Files.writeString(p, CONTENT, StandardCharsets.UTF_8);
    ViewSession s = ViewSession.startSync(p, StandardCharsets.UTF_8);
    return Buffer.view(s, "view.txt");
  }

  private final PrimaryEngine engine = new PrimaryEngine();

  private PrimaryEngine.Outcome exec(Buffer b, String cmd) {
    return engine.exec(b, cmd, 10, 72);
  }

  // ---- elenco bianco primario ---------------------------------------------

  @Test public void readOnlyAndNavigationCommandsAreAllowed() {
    for (String v : new String[] {
        "FIND foo", "RFIND", "EXCLUDE foo", "EXCLUDED", "FLIP", "SHOW", "HIDE", "HIDE X", "UP", "DOWN",
        "LEFT", "RIGHT", "TOP", "BOTTOM", "LOCATE 3", "RESET", "RETRIEVE", "NUM OFF",
        "NUMBERS ON", "BOUNDS 1 60", "COLS", "HEX OFF", "PROFILE", "TABS", "LABEL 2 .X",
        "NULLS ON", "NULLS OFF",
        "END", "CANCEL", "COMPARE", "SUBMIT", "PRINT", "MOVE", "CREATE", "REPLACE",
        "EDIT other.txt", "VIEW other.txt", "RENUM", "HELP",
        "STRUCT REC", "STRUCTURE REC" }) {
      String verb = v.split(" ")[0];
      assertTrue(ViewPolicy.allowsPrimary(verb), "permesso in VIEW: " + v);
    }
  }

  @Test public void editingCommandsAreDenied() {
    for (String v : new String[] {
        "CHANGE foo bar", "RCHANGE", "DELETE", "SORT", "TRIM", "UNDO", "REDO", "CAPS ON", "MASK x",
        "SAVE", "PASTE", "CUT", "COPY a.txt", "INVALID" }) {
      String verb = v.split(" ")[0];
      assertFalse(ViewPolicy.allowsPrimary(verb), "bloccato in VIEW: " + v);
    }
  }

  @Test public void policyIsCaseInsensitive() {
    assertTrue(ViewPolicy.allowsPrimary("find"));
    assertTrue(ViewPolicy.allowsPrimary("Top"));
    assertFalse(ViewPolicy.allowsPrimary("change"));
    assertFalse(ViewPolicy.allowsPrimary(null));
  }

  // ---- i comandi primari sul buffer VIEW ----------------------------------

  @Test public void findAndExcludeRunOnTheFile() throws Exception {
    Buffer b = viewBuffer();
    PrimaryEngine.Outcome f = exec(b, "FIND foo");
    assertFalse(f.locked, "FIND deve funzionare in VIEW");
    assertEquals(1, b.getCursorRow()); // la prima riga che contiene foo

    PrimaryEngine.Outcome x = exec(b, "EXCLUDE foo");
    assertFalse(x.locked);
    assertTrue(b.isExcluded(1));
    assertFalse(b.isExcluded(3)); // EXCLUDE senza ALL nasconde la prima occorrenza
    exec(b, "RFIND");             // la ripetizione nasconde la successiva
    assertTrue(b.isExcluded(3));
    assertEquals(4, b.size());    // il file non perde righe

    exec(b, "RESET");
    assertFalse(b.isExcluded(1));
    assertFalse(b.isExcluded(3));
  }

  @Test public void changeIsRefusedAndLocksTheKeyboard() throws Exception {
    Buffer b = viewBuffer();
    PrimaryEngine.Outcome o = exec(b, "CHANGE foo bar");
    assertFalse(o.ok);
    assertTrue(o.locked);
    assertTrue(o.message.contains("not available in VIEW"), o.message);
    assertEquals("foo bar", b.text(1)); // intatto
  }

  @Test public void deleteSortSaveAndUndoAreRefused() throws Exception {
    Buffer b = viewBuffer();
    for (String cmd : new String[] { "DELETE ALL", "DEL ALL NX", "DELETE .A .B", "SORT",
        "SAVE", "UNDO", "PASTE", "CUT" }) {
      PrimaryEngine.Outcome o = exec(b, cmd);
      assertTrue(o.locked, "deve essere bloccato: " + cmd);
      assertEquals(4, b.size(), "nessuna riga persa: " + cmd);
    }
  }

  @Test public void saveReachingTheControllerStillLocks() throws Exception {
    Buffer b = viewBuffer();
    PrimaryEngine.Outcome o = exec(b, "SAVE AS X");
    assertTrue(o.locked);
  }

  @Test public void profileCommandsChangeOnlyTheView() throws Exception {
    Buffer b = viewBuffer();
    exec(b, "NUM OFF");
    assertFalse(b.getProfile().numbers);
    exec(b, "HEX ON");
    assertTrue(b.getProfile().hexMode.isOn());
    exec(b, "HEX OFF");
    assertFalse(b.getProfile().hexMode.isOn());
    assertEquals(4, b.size());
  }

  // ---- prefissi -----------------------------------------------------------

  private PrefixEngine.Result prefix(Buffer b, Map<Integer, String> marks) {
    return new PrefixEngine().apply(b, marks, 0, 0);
  }

  @Test public void displayPrefixesRunInView() throws Exception {
    Buffer b = viewBuffer();
    Map<Integer, String> m = new HashMap<>();
    m.put(1, "X");
    PrefixEngine.Result r = prefix(b, m);
    assertTrue(r.ok, r.message);
    assertFalse(r.locked);
    assertTrue(b.isExcluded(1));

    Map<Integer, String> hex = new HashMap<>();
    hex.put(2, "HX");
    PrefixEngine.Result h = prefix(b, hex);
    assertTrue(h.ok, h.message);
    assertTrue(b.isHex(2));
  }

  @Test public void labelDefinitionRunsInView() throws Exception {
    Buffer b = viewBuffer();
    Map<Integer, String> m = new HashMap<>();
    m.put(2, ".HERE");
    PrefixEngine.Result r = prefix(b, m);
    assertTrue(r.ok, r.message);
    assertEquals("HERE", b.label(2));
  }

  @Test public void copyMarksStayPendingForCut() throws Exception {
    Buffer b = viewBuffer();
    Map<Integer, String> m = new HashMap<>();
    m.put(0, "CC");
    PrefixEngine.Result r = prefix(b, m);
    // una CC senza destinazione resta in attesa (poi CUT la consuma)
    assertTrue(r.pending.containsKey(0));
    assertEquals("MOVE/COPY pending", r.message);
  }

  @Test public void editingPrefixesAreRefusedWithTheMarksKept() throws Exception {
    Buffer b = viewBuffer();
    for (String op : new String[] { "D", "DD", "I", "M", "MM", "R", "RR", "A", "B", "O", "OO", "UC", "LC", "UCC", "LCC" }) {
      Map<Integer, String> m = new HashMap<>();
      m.put(1, op);
      PrefixEngine.Result r = prefix(b, m);
      assertFalse(r.ok, "deve essere bloccato: " + op);
      assertTrue(r.locked, "deve bloccare la tastiera: " + op);
      assertTrue(r.pending.containsKey(1), "marca lasciata per la correzione: " + op);
      assertEquals(4, b.size(), "nessuna riga persa: " + op);
      assertNull(b.changeFlag(1));
    }
  }

  @Test public void prefixPolicyIsCaseInsensitive() {
    assertTrue(ViewPolicy.allowsPrefix("x"));
    assertTrue(ViewPolicy.allowsPrefix("HXX"));
    assertTrue(ViewPolicy.allowsPrefix("COLS"));
    assertFalse(ViewPolicy.allowsPrefix("d"));
    assertFalse(ViewPolicy.allowsPrefix("MASK"));
    assertFalse(ViewPolicy.allowsPrefix(null));
  }

  @Test public void markerInsertIsRefusedInView() throws Exception {
    Buffer b = viewBuffer();
    PrefixEngine.Result r = new PrefixEngine().applyMarkers(b, "I3", "");
    assertFalse(r.ok);
    assertTrue(r.locked, "I[n] sul Top of Data deve bloccare la tastiera");
    assertTrue(r.message.contains("VIEW"), r.message);
    assertEquals(4, b.size());
    assertEquals("alpha", b.text(0));
  }

  @Test public void changeLocateIsRefusedInView() throws Exception {
    Buffer b = viewBuffer();
    PrimaryEngine.Outcome o = engine.locateChange(b, "CHANGE foo bar", 10);
    assertFalse(o.ok);
    assertTrue(o.locked, "il solo locate di CHANGE non deve armare la catena in VIEW");
    assertFalse(engine.isChangeArmed());
    assertFalse(engine.isChangePending());
  }

  @Test public void redoIsRefusedInView() throws Exception {
    Buffer b = viewBuffer();
    PrimaryEngine.Outcome o = engine.exec(b, "REDO", 10, 72);
    assertFalse(o.ok);
    assertTrue(o.locked, "REDO non e' nell'elenco bianco di VIEW");
    assertTrue(o.message.contains("VIEW"), o.message);
    assertEquals("alpha", b.text(0));
    assertEquals(0, b.getCursorRow());
  }

  // ---- limite dell'albero -------------------------------------------------

  @Test public void treeIsRefusedAboveTheLineLimit() {
    assertNull(TreeLimit.refusal("TREE", false, 200_000, 80));
    assertNotNull(TreeLimit.refusal("TREE", false, 200_001, 80));
    assertNotNull(TreeLimit.refusal("JTREE", false, 250_000, 80));
  }

  @Test public void treeIsRefusedWhenTheEstimateIsTooBig() {
    assertNull(TreeLimit.refusal("TREE", true, 1_000, 80));
    assertNotNull(TreeLimit.refusal("TREE", true, 100_000, 20_000)); // ~2 GB stimati
    assertNull(TreeLimit.refusal("TREE", false, 100_000, 20_000));   // in memoria conta solo il limite righe
    // EDIT su disco materializza le righe come la VIEW: stessa stima
    assertNotNull(TreeLimit.refusal("STRUCT", true, 100_000, 20_000));
    assertNull(TreeLimit.refusal("STRUCT", false, 100_000, 20_000));
  }
}
