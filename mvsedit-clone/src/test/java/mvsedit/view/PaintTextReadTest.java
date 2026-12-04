package mvsedit.view;

import mvsedit.model.Buffer;
import mvsedit.model.HexMode;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Il paint legge il testo di ogni riga visibile una volta sola: un EDIT su
 * disco decifra dal journal a ogni {@code buf.text(row)}, e le due righe hex e
 * la riga dati dello stesso record chiedevano lo stesso testo.
 */
public class PaintTextReadTest {
  /** Buffer che conta le letture per riga. */
  private static final class CountingBuffer extends Buffer {
    final Map<Integer, Integer> reads = new HashMap<>();
    @Override public String text(int row) {
      reads.merge(row, 1, Integer::sum);
      return super.text(row);
    }
  }

  private static CountingBuffer buffer(int rows) {
    CountingBuffer b = new CountingBuffer();
    for (int i = 0; i < rows; i++) b.getLines().add(new Line("row " + i + " text"));
    return b;
  }

  private static EditPanel panel(Buffer b) {
    EditPanel p = new EditPanel(b);
    p.setSize(1200, 600);
    p.doLayout();
    return p;
  }

  private static void render(EditPanel p) {
    BufferedImage img = new BufferedImage(600, 300, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    try {
      p.paint(g);
    } finally {
      g.dispose();
    }
  }

  @Test public void aDataRowIsReadOnce() {
    CountingBuffer b = buffer(5);
    EditPanel p = panel(b);
    try {
      render(p);
      assertFalse(b.reads.isEmpty());
      b.reads.forEach((row, n) -> assertEquals(1, n, "row " + row));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void theTwoHexRowsShareOneRead() {
    CountingBuffer b = buffer(5);
    b.getProfile().hexMode = HexMode.VERT;
    EditPanel p = panel(b);
    try {
      render(p);
      assertFalse(b.reads.isEmpty());
      b.reads.forEach((row, n) -> assertEquals(1, n, "hex row " + row));
    } finally {
      p.stopBlink();
    }
  }

  @Test public void aHighlightedRowIsAlsoReadOnce() {
    CountingBuffer b = buffer(5);
    EditPanel p = panel(b);
    p.setLanguage(mvsedit.highlight.Language.COBOL);
    try {
      render(p);
      assertFalse(b.reads.isEmpty());
      b.reads.forEach((row, n) -> assertEquals(1, n, "highlighted row " + row));
    } finally {
      p.stopBlink();
    }
  }
}
