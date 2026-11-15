package mvsedit.view;

import javax.swing.JTextField;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class TitleLineTest {
  @Test public void exactWidthWithIndicator() {
    String t = TitleLine.format("BASECX.KI.SORG.BAS0(TPGEG130) - 01.12", 0, 72, 80);
    assertEquals(80, t.length());
    assertTrue(t.startsWith("EDIT  BASECX"));
    assertTrue(t.contains("Columns 00001 00072"));
  }
  @Test public void indicatorIsRightAligned() {
    // the indicator ends one blank column before the window border
    String t = TitleLine.format("BASECX.KI.SORG.BAS0(TPGEG130) - 01.12", 0, 72, 80);
    assertEquals(60, t.indexOf("Columns"));
    assertEquals(78, t.indexOf("Columns 00001 00072") + "Columns 00001 00072".length() - 1);
    assertTrue(t.endsWith(" "));
    // a wider screen: the indicator moves to the real right edge, not 80
    String w = TitleLine.format("DSN", 0, 72, 132);
    assertEquals(132, w.length());
    assertEquals(112, w.indexOf("Columns"));
    assertEquals(130, w.indexOf("Columns 00001 00072") + "Columns 00001 00072".length() - 1);
    assertEquals(' ', w.charAt(131));
  }
  @Test public void scrollShiftsIndicator() {
    String t = TitleLine.format("DSN", 10, 72, 80);
    assertEquals(80, t.length());
    assertTrue(t.contains("Columns 00011 00072"));
  }
  @Test public void truncatesLongDataset() {
    String t = TitleLine.format("X".repeat(200), 0, 72, 80);
    assertEquals(80, t.length());
    assertTrue(t.contains("Columns 00001 00072"));
  }
  /** The tag replaces the hostname: EDIT when writable, VIEW when read-only. */
  @Test public void modeTagOnTheLeft() {
    assertEquals("EDIT", TitleLine.mode(false));
    assertEquals("VIEW", TitleLine.mode(true));
    assertTrue(TitleLine.format("DSN", 0, 72, 80).startsWith("EDIT  DSN"));
    TitleLine.Title view = TitleLine.build("DSN", false, true, 0, 72, 80, 72);
    assertTrue(view.text.startsWith("VIEW  DSN"), view.text);
  }
  @Test public void rewriteKeepsCaret() {
    JTextField f = new JTextField("EDIT  OLD");
    f.setCaretPosition(8);
    TitleLine.setPreservingCaret(f, "EDIT  OLD"); // unchanged: untouched
    assertEquals(8, f.getCaretPosition());
    TitleLine.setPreservingCaret(f, "EDIT  NEW COLUMNS 00001 00072");
    assertEquals(8, f.getCaretPosition()); // same column kept across rewrite
    TitleLine.setPreservingCaret(f, "short");
    assertEquals(5, f.getCaretPosition()); // clamped to shorter text
  }

  @Test public void dirtyStarAfterDataset() {
    TitleLine.Title t = TitleLine.build("DSN", true, false, 0, 72, 80, 72);
    assertEquals(80, t.text.length());
    assertTrue(t.text.startsWith("EDIT  DSN*"));
    assertEquals(9, t.star); // 4 tag + 2 blanks + 3 dataset
    assertEquals('*', t.text.charAt(t.star));
  }

  @Test public void cleanHasNoStar() {
    TitleLine.Title t = TitleLine.build("DSN", false, false, 0, 72, 80, 72);
    assertEquals(-1, t.star);
    assertTrue(t.text.startsWith("EDIT  DSN "));
  }

  @Test public void truncatedDatasetDropsStar() {
    TitleLine.Title t = TitleLine.build("X".repeat(200), true, false, 0, 72, 80, 72);
    assertEquals(80, t.text.length());
    assertEquals(-1, t.star);
  }

  @Test public void viewModeHasTheViewTagOnTheLeft() {
    TitleLine.Title t = TitleLine.build("DSN", false, true, 0, 72, 80, 72);
    assertEquals(80, t.text.length());
    assertTrue(t.text.startsWith("VIEW  DSN"), t.text);
    assertTrue(t.text.contains("Columns 00001 00072"));
    assertFalse(t.text.contains("DSN VIEW"), "no tag after the dataset name");
    assertEquals(-1, t.star); // niente asterisco: in VIEW non si modifica
  }

  @Test public void editModeShowsTheEditTag() {
    TitleLine.Title t = TitleLine.build("DSN", false, false, 0, 72, 80, 72);
    assertTrue(t.text.startsWith("EDIT  DSN"), t.text);
    assertFalse(t.text.contains("VIEW"));
  }

  @Test public void aLongDatasetIsTruncatedButTheTagStays() {
    String longName = "X".repeat(200);
    TitleLine.Title t = TitleLine.build(longName, false, true, 0, 72, 80, 72);
    assertEquals(80, t.text.length());
    assertTrue(t.text.startsWith("VIEW  X"));
    assertTrue(t.text.contains("Columns 00001 00072"));
  }

  /**
   * La LRECL non ha un tetto: un record da milioni di colonne (un js/css
   * minimizzato) non deve allargare l'indicatore, che mostra solo le 5 cifre
   * meno significative come i campi numerici del 3270.
   */
  @Test public void columnsShowsTheLeastSignificantFiveDigits() {
    assertEquals("00072", TitleLine.columnsField(72));
    assertEquals("99999", TitleLine.columnsField(99999));
    assertEquals("00000", TitleLine.columnsField(100000));
    assertEquals("00001", TitleLine.columnsField(100001));
    assertEquals("34567", TitleLine.columnsField(1_234_567));
    // a 100.000 the indicator looks exactly like the first page: 00001 00072
    TitleLine.Title t = TitleLine.build("DSN", false, false, 100_000, 100_072, 80, 72);
    assertEquals(80, t.text.length());
    assertTrue(t.text.contains("Columns 00001 00072"), t.text);
    TitleLine.Title u = TitleLine.build("DSN", false, false, 1_234_500, 1_234_600, 80, 72);
    assertTrue(u.text.contains("Columns 34501 34572"), u.text);
  }

  @Test public void columnsOfAHugeRecordDoNotOverflow() {
    // LRECL vicino a Integer.MAX_VALUE: il campo resta a 5 cifre e il range
    // visibile non va in overflow
    int lrecl = Integer.MAX_VALUE;
    int left = lrecl - 72;
    assertNotNull(TitleLine.columnsField(left + 1));
    TitleLine.Title t = TitleLine.build("DSN", false, false, left, lrecl, 132, 72);
    assertEquals(132, t.text.length());
    assertTrue(t.text.contains("Columns "), t.text);
    assertTrue(t.text.indexOf("Columns") >= 0);
  }
}
