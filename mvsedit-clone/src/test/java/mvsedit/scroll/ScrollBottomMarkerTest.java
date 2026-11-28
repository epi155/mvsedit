package mvsedit.scroll;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.model.ScrollMode;
import mvsedit.view.RowFlags;
import mvsedit.view.VisibleLines;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Comportamento canonico ISPF in fondo al file (riferimenti 80x24): l'ultima
 * pagina lascia una riga al marker {@code Bottom of Data}, la pagina si puo'
 * superare fino a mostrare il solo marker, e i passi di scroll valgono sempre
 * una pagina intera (la capacita' del pannello), mai le poche righe disegnate.
 */
public class ScrollBottomMarkerTest {
  private static final int ROWS = 20; // righe del pannello, marker compresi

  private Buffer buf(int n) {
    Buffer b = new Buffer();
    for (int i = 0; i < n; i++) b.getLines().add(new Line("L" + i));
    return b;
  }

  private VisibleLines.Win win(Buffer b, int top) {
    return VisibleLines.window(top, ROWS, b.size(), RowFlags.of(b), b.getProfile().hexMode);
  }

  private int dataRows(Buffer b, int top) {
    int n = 0;
    for (VisibleLines.Item it : win(b, top).items) if (it.isData()) n++;
    return n;
  }

  /** DOWN MAX / M+F8: 19 righe dati e la riga del marker sotto l'ultima. */
  @Test public void downMaxReservesTheMarkerRow() {
    Buffer b = buf(100);
    new ScrollEngine().down(b, ScrollMode.parse("MAX"), ROWS);
    assertEquals(81, b.getTopLine());
    assertEquals(19, dataRows(b, 81));      // 82..100
    assertTrue(win(b, 81).showBottom);       // il marker c'e' ed e' l'ultima riga
  }

  /** DOWN (F8/PAGE) dall'ultima pagina: il solo marker, in cima. */
  @Test public void pageDownFromTheLastPageShowsTheMarkerAlone() {
    Buffer b = buf(100);
    ScrollEngine s = new ScrollEngine();
    s.down(b, ScrollMode.parse("MAX"), ROWS);
    s.down(b, ScrollMode.parse("PAGE"), ROWS);
    assertEquals(100, b.getTopLine());       // oltre l'ultima riga: solo marker
    assertEquals(0, dataRows(b, 100));
    assertTrue(win(b, 100).showBottom);
    assertTrue(win(b, 100).endReached);
  }

  /** UP (F7/PAGE) dall'ultima pagina: una pagina intera, non 19 righe. */
  @Test public void pageUpFromTheLastPageMovesAFullPage() {
    Buffer b = buf(100);
    ScrollEngine s = new ScrollEngine();
    b.setTopLine(81);
    s.up(b, ScrollMode.parse("PAGE"), ROWS);
    assertEquals(61, b.getTopLine());        // 81-20: capacita' piena
    assertEquals(20, dataRows(b, 61));
    assertFalse(win(b, 61).showBottom);
  }

  /**
   * Vista parziale in fondo (es. dopo un CSR DOWN o un LOCATE: si vede solo la
   * riga 100, il resto vuoto): F7 non salta di una riga, allinea la riga del
   * cursore come ultima riga della pagina (la riga 100 resta sotto il cursore).
   */
  @Test public void csrUpFromAPartialViewAlignsTheCursorLineLast() {
    Buffer b = buf(100);
    b.setTopLine(99);                        // si vede solo la riga 100
    b.setCursorRow(99);                      // cursore sull'unica riga dati (in cima)
    new ScrollEngine().up(b, ScrollMode.parse("CSR"), 20);
    assertEquals(80, b.getTopLine());        // 81..100: pagina piena, cursore sull'ultima
    assertEquals(20, dataRows(b, 80));
    assertFalse(win(b, 80).showBottom);      // nessuna riga libera per il marker
  }

  /** Cursore gia' sull'ultima riga del video: CSV UP = una pagina intera. */
  @Test public void csrUpAtTheBottomRowIsPage() {
    Buffer b = buf(100);
    b.setTopLine(80);                        // 81..99 + marker = pagina piena
    b.setCursorRow(99);                      // ultima riga dell'area dati
    assertTrue(ScrollEngine.csrAtEdge(b, 80, 20, true));
    new ScrollEngine().up(b, ScrollMode.parse("CSR"), 20);
    assertEquals(60, b.getTopLine());        // 80-20: pagina intera
  }

  /** CSR UP: la riga del cursore diventa l'ultima visibile (riferimento 04-F7). */
  @Test public void csrUpPutsTheCursorLineLast() {
    Buffer b = buf(100);
    b.setTopLine(80);                        // 81..99 + marker
    b.setCursorRow(88);                      // riga 89, non sull'edge
    new ScrollEngine().up(b, ScrollMode.parse("CSR"), ROWS);
    assertEquals(69, b.getTopLine());        // 70..89, cursore sull'ultima riga
    assertEquals(20, dataRows(b, 69));
    assertFalse(win(b, 69).showBottom);
  }

  /** CSR DOWN: la riga del cursore va in cima, marker a meta' e vuoto sotto (04-F8). */
  @Test public void csrDownPutsTheCursorLineFirst() {
    Buffer b = buf(100);
    b.setTopLine(80);
    b.setCursorRow(88);
    new ScrollEngine().down(b, ScrollMode.parse("CSR"), ROWS);
    assertEquals(88, b.getTopLine());
    assertEquals(12, dataRows(b, 88));       // 89..100
    assertTrue(win(b, 88).showBottom);       // marker subito dopo l'ultima riga
  }

  /** La capacita' della pagina non dipende dalle righe disegnate. */
  @Test public void pageCapacityIsTheFullPanel() {
    assertEquals(ROWS, mvsedit.view.MarkerRules.pageCapacity(ROWS, 81));
    assertEquals(ROWS - 1, mvsedit.view.MarkerRules.pageCapacity(ROWS, 0)); // Top of Data
  }
}
