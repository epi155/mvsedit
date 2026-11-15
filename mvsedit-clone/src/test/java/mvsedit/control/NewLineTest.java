package mvsedit.control;

import mvsedit.view.CmdRow;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The NEWLINE key (mainframe Enter of the data area): the cursor goes to the
 * first prefix cell of the row below, on the last row it goes back to the
 * command line, from the command line to the first prefix area.
 */
public class NewLineTest {
  /** 100 data rows, no exclusions, 73 visible columns, 80 columns wide. */
  private ScreenCursor.View view(int size) {
    return new ScreenCursor.View(0, 22, 72, size, 0, 73, true, true, 80, 80, 0,
        new boolean[Math.max(0, size)], 0, Math.max(0, size - 1), null, null);
  }

  @Test public void dataRowGoesToThePrefixOfTheNextRow() {
    ScreenCursor c = ScreenCursor.atData(5, 10);
    c.newLine(view(100));
    assertEquals(ScreenCursor.Area.DATA, c.getArea());
    assertEquals(6, c.getRow());
    assertEquals(1, c.getCol()); // the first prefix cell (col 2)
  }

  @Test public void prefixAreaGoesToThePrefixOfTheNextRow() {
    ScreenCursor c = ScreenCursor.atPrefix(5, 3);
    c.newLine(view(100));
    assertEquals(ScreenCursor.Area.DATA, c.getArea());
    assertEquals(6, c.getRow());
    assertEquals(1, c.getCol()); // the first prefix cell (col 2)
  }

  @Test public void lastRowGoesToTheBottomMarker() {
    // the bottom marker is the row below the last data row
    ScreenCursor c = ScreenCursor.atData(99, 10);
    c.newLine(view(100));
    assertEquals(ScreenCursor.Area.BOTMARK, c.getArea());
    assertEquals(1, c.getCol());
  }

  @Test public void lastRowGoesBackToTheCommandLineWithoutTheBottomMarker() {
    // no bottom marker (the file fills the screen): the command line is next
    ScreenCursor.View v = new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, false, 80, 80, 0,
        new boolean[100], 0, 99, null, null);
    ScreenCursor c = ScreenCursor.atData(99, 10);
    c.newLine(v);
    assertEquals(ScreenCursor.Area.COMMAND, c.getArea());
    assertEquals(CmdRow.cmdStart(), c.getCol());
  }

  @Test public void commandLineGoesToTheFirstPrefixArea() {
    ScreenCursor c = ScreenCursor.atCommand(30);
    c.newLine(view(100));
    assertEquals(ScreenCursor.Area.DATA, c.getArea());
    assertEquals(0, c.getRow());
    assertEquals(1, c.getCol()); // the first prefix cell (col 2)
  }

  @Test public void commandLineOnAnEmptyFileGoesToTheTopMarker() {
    ScreenCursor c = ScreenCursor.atCommand(30);
    c.newLine(view(0));
    assertEquals(ScreenCursor.Area.TOPMARK, c.getArea());
    assertEquals(1, c.getCol());
  }

  @Test public void bottomMarkerGoesBackToTheCommandLine() {
    ScreenCursor c = ScreenCursor.atBotMarker(3);
    c.newLine(view(100));
    assertEquals(ScreenCursor.Area.COMMAND, c.getArea());
    assertEquals(CmdRow.cmdStart(), c.getCol());
  }

  @Test public void topMarkerGoesToTheFirstDataRow() {
    ScreenCursor c = ScreenCursor.atTopMarker(0);
    c.newLine(view(100));
    assertEquals(ScreenCursor.Area.DATA, c.getArea());
    assertEquals(0, c.getRow());
    assertEquals(1, c.getCol()); // the first prefix cell (col 2)
  }

  @Test public void hiddenRowsAreSkipped() {
    boolean[] ex = new boolean[100];
    ex[6] = true; ex[7] = true; // rows 6 and 7 hidden
    ScreenCursor.View v = new ScreenCursor.View(0, 22, 72, 100, 0, 73, true, true, 80, 80, 0,
        ex, 0, 99, null, null);
    ScreenCursor c = ScreenCursor.atData(5, 0);
    c.newLine(v);
    assertEquals(ScreenCursor.Area.DATA, c.getArea());
    assertEquals(8, c.getRow()); // the hidden run is skipped
    assertEquals(1, c.getCol());
  }
}
