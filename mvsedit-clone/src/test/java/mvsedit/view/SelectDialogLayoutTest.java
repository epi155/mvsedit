package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Larghezze del popup Select...: nascono dai testi e non scendono sotto il
 * minimo (li' il ridimensionamento si ferma). Headless: metriche su un'immagine.
 */
public class SelectDialogLayoutTest {
  private static FontMetrics metrics() {
    BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    return g.getFontMetrics(new Font(Font.DIALOG, Font.PLAIN, 12));
  }

  @Test public void anEmptyColumnIsAsWideAsItsMinimum() {
    FontMetrics fm = metrics();
    assertEquals(SelectDialogLayout.TREE_MIN, SelectDialogLayout.treeWidth(fm, null, null, 16, 16));
    assertEquals(SelectDialogLayout.LIST_MIN, SelectDialogLayout.listWidth(fm, new ArrayList<>(), 16));
  }

  @Test public void theTreeFitsTheLongestNodePlusTheLevelIndent() {
    FontMetrics fm = metrics();
    String shortName = "IBM037";
    String longNode = "x-IBM29626C-extended-variant";
    int text = fm.stringWidth(longNode);
    int w = SelectDialogLayout.treeWidth(fm, List.of("EBCDIC (IBM)"), Arrays.asList(shortName, longNode), 16, 16);
    // le famiglie stanno al primo rientro, i charset al secondo (la radice non si vede)
    assertEquals(text + 2 * 16 + SelectDialogLayout.CELL_PAD + 16, w);
    assertTrue(w > SelectDialogLayout.TREE_MIN, "un nome lungo allarga la colonna: " + w);
  }

  @Test public void theDescriptionCountsAndALongOneStopsAtTheCap() {
    FontMetrics fm = metrics();
    String node = String.format("%-18s %s", "IBM037-B", "EBCDIC US-Canada");
    int text = fm.stringWidth(node);
    // il nodo (codice + descrizione) e' il testo che l'albero disegna davvero
    int w = SelectDialogLayout.treeWidth(fm, List.of("EBCDIC (IBM)"), List.of(node), 16, 16);
    assertEquals(text + 2 * 16 + SelectDialogLayout.CELL_PAD + 16, w);
    // una descrizione lunghissima non allarga il popup oltre il tetto
    StringBuilder huge = new StringBuilder("IBM037-B");
    for (int i = 0; i < 200; i++) huge.append(" descrizione");
    assertEquals(SelectDialogLayout.TREE_MAX,
        SelectDialogLayout.treeWidth(fm, List.of("EBCDIC (IBM)"), List.of(huge.toString()), 16, 16));
  }

  @Test public void theListFitsTheLongestSelectedName() {
    FontMetrics fm = metrics();
    int text = fm.stringWidth("x-windows-1252-extra");
    int w = SelectDialogLayout.listWidth(fm, Arrays.asList("UTF-8", "x-windows-1252-extra"), 16);
    assertEquals(text + 16 + SelectDialogLayout.CELL_PAD, w);
    assertTrue(w > SelectDialogLayout.LIST_MIN, "un nome lungo allarga la colonna: " + w);
  }

  @Test public void theMinimumWidthAddsUpTheThreeColumnsAndTheGaps() {
    assertEquals(SelectDialogLayout.TREE_MIN + SelectDialogLayout.LIST_MIN + 80
            + 2 * SelectDialogLayout.COLUMN_GAP + 16,
        SelectDialogLayout.minimumWidth(80, 16));
  }

  @Test public void nullTextsAreIgnored() {
    FontMetrics fm = metrics();
    assertEquals(fm.stringWidth("UTF-8"), SelectDialogLayout.longest(fm, Arrays.asList(null, "UTF-8", null)));
  }
}
