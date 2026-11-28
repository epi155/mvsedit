package mvsedit.view;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Riga dei marker Top/Bottom of Data: area testo = colonne - 8, label
 * centrata e UNO spazio fra label e asterischi. A 80 colonne (72 di testo)
 * deve uscire esattamente il formato fisso del terminale standard a 80 colonne
 * (qui riprodotto senza il margine sinistro della pagina):
 *
 * <pre>
 * ****** ***************************** Top of Data ******************************
 * </pre>
 */
public class MarkerLineTest {

  @Test public void eightyColumnsIsTheFixedMainframeLayout() {
    // colonna 1 = tappo, 2-7 = campo comando, 8 = separatore, 9-80 = area testo
    assertEquals(" ****** ***************************** Top of Data ******************************",
        " " + "******" + " " + MarkerLine.format(MarkerLine.TOP, 72));
    assertEquals(" ****** **************************** Bottom of Data ****************************",
        " " + "******" + " " + MarkerLine.format(MarkerLine.BOTTOM, 72));
    // posizione esatta: 29 stelle, " Top of Data ", 30 stelle (somma 72)
    String top = MarkerLine.format(MarkerLine.TOP, 72);
    assertTrue(top.startsWith("*".repeat(29) + " Top of Data "), top);
    assertEquals(30, top.length() - (29 + " Top of Data ".length()));
  }

  @Test public void theLineIsAlwaysExactlyTheTextWidth() {
    for (int cols : new int[] { 40, 48, 60, 80, 100, 132, 160, 255 }) {
      int data = ScreenGrid.textCols(cols);
      assertEquals(data, MarkerLine.format(MarkerLine.TOP, data).length(), "top " + cols);
      assertEquals(data, MarkerLine.format(MarkerLine.BOTTOM, data).length(), "bottom " + cols);
    }
  }

  @Test public void theLabelIsCenteredWithOneBlankAgainstTheStars() {
    for (int data : new int[] { 32, 40, 72, 92, 124, 152, 247 }) {
      for (String label : new String[] { MarkerLine.TOP, MarkerLine.BOTTOM }) {
        String s = MarkerLine.format(label, data);
        int at = s.indexOf(label);
        assertTrue(at > 0, "stars before the label, " + data + ": " + s);
        assertTrue(at + label.length() < s.length(), "stars after the label, " + data + ": " + s);
        assertEquals(' ', s.charAt(at - 1), "uno spazio prima, " + data + ": " + s);
        assertEquals(' ', s.charAt(at + label.length()), "uno spazio dopo, " + data + ": " + s);
        int left = at - 1, right = s.length() - (at + label.length() + 1);
        assertTrue(Math.abs(left - right) <= 1, "centrata " + data + ": " + left + "/" + right);
        // e nient'altro che stelle (mai un secondo spazio attorno alla label)
        assertTrue(s.substring(0, left).chars().allMatch(c -> c == '*'), s);
        assertTrue(s.substring(s.length() - right).chars().allMatch(c -> c == '*'), s);
      }
    }
  }

  /** Su schermo stretto la label NON viene tagliata (40 colonne = 32 di testo,
   *  il minimo supportato: ci stanno tutte e due, con gli spazi). */
  @Test public void aNarrowScreenKeepsTheWholeLabel() {
    assertEquals("********* Top of Data **********", MarkerLine.format(MarkerLine.TOP, 32));
    assertEquals("******** Bottom of Data ********", MarkerLine.format(MarkerLine.BOTTOM, 32));
    assertEquals(32, MarkerLine.format(MarkerLine.TOP, 32).length());
  }

  @Test public void impossibleWidthsDegradeWithoutThrowing() {
    assertEquals("", MarkerLine.format(MarkerLine.TOP, 0));
    assertEquals("", MarkerLine.format(MarkerLine.TOP, -3));
    assertEquals("***********", MarkerLine.format("", 11));   // label vuota: solo stelle
    assertEquals("Top", MarkerLine.format(MarkerLine.TOP, 3)); // piu' stretta della label
    // spazio per la label ma non per i due separatori: label centrata senza spazi
    String tight = MarkerLine.format(MarkerLine.TOP, 11);
    assertEquals(11, tight.length());
    assertEquals("Top of Data", tight);
  }
}
