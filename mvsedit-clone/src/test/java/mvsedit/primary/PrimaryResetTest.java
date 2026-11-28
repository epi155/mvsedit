package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RESET secondo il manuale z/OS ISPF: operandi in qualsiasi ordine, ALL che
 * azzera tutto, RESET senza operandi che non tocca le label, FIND che spegne
 * solo l'evidenziazione e range con label o numeri di riga.
 */
public class PrimaryResetTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  private Buffer dirty() {
    Buffer b = buf("A", "B", "C", "D", "E", "F");
    b.setExcluded(1, true);
    b.setRulerAbove(0, true);
    b.setBndsAbove(1, true);
    b.setTabsAbove(2, true);
    b.setMaskAbove(3, true);
    b.line(4).setChangeFlag("==CHG>");
    b.line(5).setChangeFlag("==ERR>");
    b.line(0).setPendingInsert(true);
    b.line(0).setPendingMulti(true);
    b.line(2).setLabel("KEEP");
    b.getProfile().hideExcluded = true;
    b.getProfile().mask.setDraft("TPL");
    b.getProfile().mask.commit();
    return b;
  }

  private void assertClean(Buffer b) {
    for (int i = 0; i < b.size(); i++) {
      assertFalse(b.isExcluded(i), "esclusa " + i);
      assertFalse(b.isRulerAbove(i), "=COLS> " + i);
      assertFalse(b.isBndsAbove(i), "=BNDS> " + i);
      assertFalse(b.isTabsAbove(i), "=TABS> " + i);
      assertFalse(b.isMaskAbove(i), "=MASK> " + i);
      assertNull(b.changeFlag(i), "flag " + i);
      assertFalse(b.isPendingInsert(i), "pending insert " + i);
    }
    assertFalse(b.getProfile().hideExcluded);
  }

  @Test public void allResetsEverythingIncludingLabelsAndHide() {
    Buffer b = dirty();
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET ALL", 20, 72);
    assertTrue(o.ok, o.message);
    assertClean(b);
    assertNull(b.label(2), "ALL azzera anche le label");
    assertEquals("TPL", b.getProfile().mask.defined(), "la definizione della maschera resta");
  }

  @Test public void noOperandsResetsEverythingExceptLabels() {
    Buffer b = dirty();
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET", 20, 72);
    assertTrue(o.ok, o.message);
    assertClean(b);
    assertEquals("KEEP", b.label(2), "RESET nudo non tocca le label");
  }

  @Test public void changeOnlyClearsTheChangeFlags() {
    Buffer b = buf("A", "B");
    b.line(0).setChangeFlag("==CHG>");
    b.line(1).setChangeFlag("==ERR>");
    assertTrue(new PrimaryEngine().exec(b, "RESET CHANGE", 20, 72).ok);
    assertNull(b.line(0).getChangeFlag());
    assertEquals("==ERR>", b.line(1).getChangeFlag(), "==ERR> resta");
  }

  @Test public void errorOnlyClearsTheErrorFlags() {
    Buffer b = buf("A", "B");
    b.line(0).setChangeFlag("==CHG>");
    b.line(1).setChangeFlag("==ERR>");
    assertTrue(new PrimaryEngine().exec(b, "RESET ERROR", 20, 72).ok);
    assertEquals("==CHG>", b.line(0).getChangeFlag(), "==CHG> resta");
    assertNull(b.line(1).getChangeFlag());
  }

  @Test public void commandOnlyClosesPendingInsertAndKeepsTheFlags() {
    Buffer b = buf("A");
    b.line(0).setPendingInsert(true);
    b.line(0).setPendingMulti(true);
    b.line(0).setChangeFlag("==CHG>");
    assertTrue(new PrimaryEngine().exec(b, "RESET COMMAND", 20, 72).ok);
    assertFalse(b.line(0).isPendingInsert());
    assertFalse(b.line(0).isPendingMulti());
    assertEquals("==CHG>", b.line(0).getChangeFlag());
  }

  @Test public void specialRemovesOnlyTheVirtualRows() {
    Buffer b = dirty();
    assertTrue(new PrimaryEngine().exec(b, "RESET SPECIAL", 20, 72).ok);
    assertTrue(b.isExcluded(1), "SPECIAL non mostra le escluse");
    assertEquals("==CHG>", b.line(4).getChangeFlag());
    assertFalse(b.isRulerAbove(0));
    assertFalse(b.isBndsAbove(1));
    assertFalse(b.isTabsAbove(2));
    assertFalse(b.isMaskAbove(3));
    assertEquals("TPL", b.getProfile().mask.defined());
    assertEquals("TPL", b.getProfile().mask.draft(), "la bozza non confermata va con la riga");
  }

  @Test public void excludedAndItsAliasesShowTheRows() {
    for (String op : new String[] {"EXCLUDED", "EXCLUDE", "EXC", "EX", "X"}) {
      Buffer b = buf("A", "B");
      b.setExcluded(0, true);
      b.setExcluded(1, true);
      PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET " + op, 20, 72);
      assertTrue(o.ok, op + ": " + o.message);
      assertFalse(b.isExcluded(0), op);
      assertFalse(b.isExcluded(1), op);
    }
  }

  @Test public void labelOnlyRemovesTheLabels() {
    Buffer b = buf("A", "B");
    b.line(0).setLabel("ONE");
    b.line(1).setLabel("TWO");
    b.line(0).setChangeFlag("==CHG>");
    assertEquals("Labels reset", new PrimaryEngine().exec(b, "RESET LABEL", 20, 72).message);
    assertNull(b.label(0));
    assertNull(b.label(1));
    assertEquals("==CHG>", b.line(0).getChangeFlag());
  }

  @Test public void findOnlyTurnsTheHighlightOffAndKeepsTheSearch() {
    Buffer b = buf("ABC", "ABC");
    PrimaryEngine e = new PrimaryEngine();
    e.exec(b, "FIND ABC", 20, 72);
    PrimaryEngine.Outcome o = e.exec(b, "RESET FIND", 20, 72);
    assertTrue(o.ok, o.message);
    assertTrue(o.findHighlightOff);
    assertEquals("FIND highlight off", o.message);
    assertEquals("ABC", e.lastFind, "la ricerca resta disponibile");
    // RFIND continua dalla posizione corrente
    assertTrue(e.exec(b, "RFIND", 20, 72).message.contains("line 2"));
  }

  @Test public void hideOnlyRestoresTheMessages() {
    Buffer b = dirty();
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET HIDE", 20, 72);
    assertEquals("HIDE OFF", o.message);
    assertFalse(b.getProfile().hideExcluded);
    assertTrue(b.isExcluded(1), "le righe restano escluse");
  }

  @Test public void operandsCanAppearInAnyOrderAndTogether() {
    Buffer b = buf("A", "B");
    b.setExcluded(0, true);
    b.getProfile().hideExcluded = true;
    assertTrue(new PrimaryEngine().exec(b, "RESET HIDE EXCLUDED", 20, 72).ok);
    assertFalse(b.isExcluded(0));
    assertFalse(b.getProfile().hideExcluded);

    b.setExcluded(0, true);
    b.getProfile().hideExcluded = true;
    assertTrue(new PrimaryEngine().exec(b, "RESET EXCLUDED HIDE", 20, 72).ok);
    assertFalse(b.isExcluded(0));
    assertFalse(b.getProfile().hideExcluded);
  }

  @Test public void aLabelRangeLimitsTheOperation() {
    Buffer b = dirty();
    b.line(3).setLabel("STOP");
    b.line(0).setLabel("START");
    b.setExcluded(5, true);
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET EXCLUDED .START .STOP", 20, 72);
    assertTrue(o.ok, o.message);
    assertFalse(b.isExcluded(1), "dentro il range");
    assertTrue(b.isExcluded(5), "fuori dal range");
  }

  @Test public void theOrderOfTheTwoLabelsDoesNotMatter() {
    Buffer b = dirty();
    b.line(3).setLabel("STOP");
    b.line(0).setLabel("START");
    b.setExcluded(5, true);
    assertTrue(new PrimaryEngine().exec(b, "RESET EXCLUDED .STOP .START", 20, 72).ok);
    assertFalse(b.isExcluded(1));
    assertTrue(b.isExcluded(5));
  }

  @Test public void aNumericRangeLimitsTheOperation() {
    Buffer b = buf("A", "B", "C", "D", "E");
    for (int i = 0; i < 5; i++) b.setRulerAbove(i, true);
    assertTrue(new PrimaryEngine().exec(b, "RESET SPECIAL 2 4", 20, 72).ok);
    assertTrue(b.isRulerAbove(0), "fuori dal range");
    assertFalse(b.isRulerAbove(1));
    assertFalse(b.isRulerAbove(2));
    assertFalse(b.isRulerAbove(3));
    assertTrue(b.isRulerAbove(4), "fuori dal range");
  }

  @Test public void theSystemLabelsCoverTheWholeFile() {
    Buffer b = buf("A", "B", "C");
    b.line(0).setLabel("ONE");
    b.line(1).setLabel("TWO");
    b.line(2).setLabel("THREE");
    assertTrue(new PrimaryEngine().exec(b, "RESET LABEL .ZFIRST .ZLAST", 20, 72).ok);
    assertNull(b.label(0));
    assertNull(b.label(1));
    assertNull(b.label(2));
  }

  @Test public void anInvalidOperandIsReported() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET WIDE", 20, 72);
    assertFalse(o.ok);
    assertEquals("Invalid RESET operand 'WIDE'", o.message);
  }

  @Test public void aRangeNeedsTwoEndpoints() {
    Buffer b = buf("A", "B");
    b.line(0).setLabel("START");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET EXCLUDED .START", 20, 72);
    assertFalse(o.ok);
    assertTrue(o.message.contains("two labels"), o.message);
  }

  @Test public void sourceIsRecognisedAndIgnored() {
    Buffer b = buf("A");
    PrimaryEngine.Outcome o = new PrimaryEngine().exec(b, "RESET SOURCE", 20, 72);
    assertTrue(o.ok, o.message);
    assertEquals("0 reset", o.message);
  }

  @Test public void resIsTheAbbreviationOfReset() {
    Buffer b = buf("A", "B");
    b.setExcluded(0, true);
    assertTrue(new PrimaryEngine().exec(b, "RES EXCLUDED", 20, 72).ok);
    assertFalse(b.isExcluded(0));
  }
}
