package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * L'indicatore {@code Columns} della barra tab: due campi a cinque cifre, la
 * prima e l'ultima colonna visibile, zeri in testa e riduzione alle cinque
 * cifre meno significative oltre 99999.
 */
public class ColumnsIndicatorTest {
  @Test public void theLabelIsTheClassicGroup() {
    assertEquals("Columns 00001 00072", ColumnsIndicator.text(0, 72, 72));
    assertEquals(19, ColumnsIndicator.LENGTH);
    assertEquals(ColumnsIndicator.LENGTH, ColumnsIndicator.text(0, 72, 72).length());
  }

  @Test public void scrollShiftsTheFirstField() {
    assertEquals("Columns 00011 00072", ColumnsIndicator.text(10, 72, 72));
    // record piu' corto della finestra: l'ultima colonna resta la fine del record
    assertEquals("Columns 00081 00250", ColumnsIndicator.text(80, 250, 172));
    // finestra piu' stretta del record: l'ultima colonna e' il bordo finestra
    assertEquals("Columns 00081 00252", ColumnsIndicator.text(80, 300, 172));
  }

  @Test public void theLastFieldNeverPassesTheRecord() {
    // una finestra piu' larga del record: l'ultima colonna resta la 72
    assertEquals("Columns 00001 00072", ColumnsIndicator.text(0, 72, 200));
    // finestra piu' stretta del record
    assertEquals("Columns 00001 00040", ColumnsIndicator.text(0, 72, 40));
  }

  @Test public void theLastVisibleColumnIsClamped() {
    assertEquals(72, ColumnsIndicator.lastVisibleColumn(0, 72, 72));
    assertEquals(72, ColumnsIndicator.lastVisibleColumn(0, 72, 200));
    assertEquals(40, ColumnsIndicator.lastVisibleColumn(0, 72, 40));
    assertEquals(72, ColumnsIndicator.lastVisibleColumn(10, 72, 72));
    // record vuoto e finestra degenere: mai colonne negative
    assertEquals(0, ColumnsIndicator.lastVisibleColumn(0, 0, 0));
    assertEquals(1, ColumnsIndicator.lastVisibleColumn(0, 5, 0));
  }

  @Test public void aFieldKeepsFiveDigits() {
    assertEquals("00001", ColumnsIndicator.field(1));
    assertEquals("00072", ColumnsIndicator.field(72));
    assertEquals("00000", ColumnsIndicator.field(100000));
    assertEquals("99999", ColumnsIndicator.field(99999));
    assertEquals("00042", ColumnsIndicator.field(100042));
    // nessun segno meno: mod positivo anche sui valori negativi
    assertEquals("99999", ColumnsIndicator.field(-1));
  }

  @Test public void aNarrowGeometryClipsTheLabel() {
    assertEquals("Columns", ColumnsIndicator.text(0, 72, 72, 7));
    assertEquals("", ColumnsIndicator.text(0, 72, 72, 0));
    assertEquals("Columns 00001 00072", ColumnsIndicator.text(0, 72, 72, 40));
  }
}
