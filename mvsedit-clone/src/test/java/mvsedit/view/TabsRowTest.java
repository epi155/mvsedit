package mvsedit.view;

import mvsedit.model.TabStops;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The virtual =TABS> row (TABS line command): the tab marks of the data columns,
 * with the label in the line-command field.
 */
public class TabsRowTest {
  @Test public void theLabelFillsTheLineCommandField() {
    assertEquals(6, TabsRow.LABEL.length());
    assertEquals("=TABS>", TabsRow.LABEL);
  }

  @Test public void textHoldsTheMarksOnTheirColumns() {
    TabStops t = new TabStops();
    t.set(3, '-');
    t.set(5, '*');
    String s = TabsRow.text(t, 0, 6);
    assertEquals(6, s.length());
    assertEquals('-', s.charAt(2));
    assertEquals('*', s.charAt(4));
    assertEquals(' ', s.charAt(3));
  }

  @Test public void theWindowScrollMovesTheMarks() {
    TabStops t = new TabStops();
    t.set(3, '-');
    t.set(5, '*');
    assertEquals("- *   ", TabsRow.text(t, 2, 6)); // starts at column 3 (1-based)
    assertEquals("      ", TabsRow.text(t, 10, 6)); // both scrolled out
  }

  @Test public void aNullDefinitionIsAnEmptyRow() {
    assertEquals("      ", TabsRow.text(null, 0, 6));
  }

  @Test public void atReadsTheLabelAndTheMarks() {
    TabStops t = new TabStops();
    t.set(1, '-'); // first data column -> screen column DATA_X0
    assertEquals('=', TabsRow.at(t, 0, 72, ScreenGrid.PREFIX_X0));
    assertEquals('T', TabsRow.at(t, 0, 72, ScreenGrid.PREFIX_X0 + 1));
    assertEquals(' ', TabsRow.at(t, 0, 72, ScreenGrid.SEP_X0));
    assertEquals('-', TabsRow.at(t, 0, 72, ScreenGrid.DATA_X0));
    assertEquals(' ', TabsRow.at(t, 0, 72, ScreenGrid.DATA_X0 + 1));
    assertEquals(' ', TabsRow.at(t, 0, 72, 0)); // technical blank
  }
}
