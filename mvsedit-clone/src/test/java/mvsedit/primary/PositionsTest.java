package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Risoluzione delle system label e dei numeri di riga (Positions). */
public class PositionsTest {

  private static Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void zFirstAndZLastPointAtTheEdges() {
    Buffer b = buf("uno", "due", "tre");
    assertEquals(0, Positions.findLabel(b, ".ZFIRST"));
    assertEquals(2, Positions.findLabel(b, ".ZLAST"));
    // senza punto e in minuscolo, come li digita l'utente
    assertEquals(0, Positions.findLabel(b, "zfirst"));
    assertEquals(2, Positions.findLabel(b, "zlast"));
  }

  @Test public void zfAndZlAreTheIspfAliases() {
    Buffer b = buf("uno", "due", "tre");
    assertEquals(0, Positions.findLabel(b, ".ZF"));
    assertEquals(2, Positions.findLabel(b, ".ZL"));
    assertEquals(0, Positions.findLabel(b, "zf"));
    assertEquals(2, Positions.findLabel(b, "zl"));
    // row() accetta solo le label con il punto: .ZF/.ZL come .ZFIRST/.ZLAST
    assertEquals(0, Positions.row(b, ".ZF"));
    assertEquals(2, Positions.row(b, ".ZL"));
  }

  @Test public void theAliasesDoNotChangeUserLabels() {
    Buffer b = buf("uno", "due");
    b.line(0).setLabel("ZF");
    b.line(1).setLabel("ZL");
    // .ZF e .ZL sono riservate: vincono le system label, non quelle utente
    assertEquals(0, Positions.findLabel(b, ".ZF"));
    assertEquals(1, Positions.findLabel(b, ".ZL"));
  }

  @Test public void anEmptyBufferHasNoSystemLabel() {
    Buffer b = new Buffer();
    assertEquals(-1, Positions.findLabel(b, ".ZF"));
    assertEquals(-1, Positions.findLabel(b, ".ZL"));
    assertEquals(-1, Positions.findLabel(b, ".ZFIRST"));
    assertEquals(-1, Positions.findLabel(b, ".ZLAST"));
  }

  @Test public void aMissingLabelIsMinusOne() {
    Buffer b = buf("uno");
    assertEquals(-1, Positions.findLabel(b, ".NOPE"));
  }

  @Test public void numbersAreOneBasedAndLabelsCanBeFound() {
    Buffer b = buf("uno", "due", "tre");
    b.line(2).setLabel("X");
    assertEquals(2, Positions.row(b, "3"));
    assertEquals(0, Positions.row(b, "1"));
    assertEquals(2, Positions.row(b, ".X"));
    assertEquals(-1, Positions.row(b, "0"));
    assertEquals(-1, Positions.row(b, ".Y"));
    assertEquals(-1, Positions.row(b, "abc"));
  }
}
