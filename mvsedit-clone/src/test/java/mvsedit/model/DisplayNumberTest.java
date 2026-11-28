package mvsedit.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The number shown in the prefix: a pending inserted line takes no number, and
 * the numbers below it shift when it is committed. The buffer caches the
 * pending rows (counting them row by row was O(file) at every repaint).
 */
public class DisplayNumberTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void theRowsAreNumberedFromOne() {
    Buffer b = buf("a", "b", "c");
    assertEquals(1, b.displayNumber(0));
    assertEquals(2, b.displayNumber(1));
    assertEquals(3, b.displayNumber(2));
  }

  @Test public void aPendingRowTakesNoNumber() {
    Buffer b = buf("a", "b", "c");
    b.line(1).setPendingInsert(true);
    assertEquals(1, b.displayNumber(0));
    assertEquals(1, b.displayNumber(1)); // the pending row has no number
    assertEquals(2, b.displayNumber(2)); // the row below takes the skipped one
  }

  @Test public void committingThePendingRowRestoresTheNumbers() {
    Buffer b = buf("a", "b", "c");
    b.line(1).setPendingInsert(true);
    assertEquals(2, b.displayNumber(2));
    b.line(1).setPendingInsert(false); // the commit: the cache must notice
    assertEquals(3, b.displayNumber(2));
  }

  @Test public void severalPendingRowsAreSkipped() {
    Buffer b = buf("a", "b", "c", "d", "e");
    b.line(1).setPendingInsert(true);
    b.line(3).setPendingInsert(true);
    assertEquals(1, b.displayNumber(0));
    assertEquals(1, b.displayNumber(1));
    assertEquals(2, b.displayNumber(2));
    assertEquals(2, b.displayNumber(3));
    assertEquals(3, b.displayNumber(4));
  }

  @Test public void theOutOfRangeRowsAreSafe() {
    Buffer b = buf("a");
    assertEquals(1, b.displayNumber(-1)); // out of range: the row number itself
    assertEquals(6, b.displayNumber(5));
  }

  @Test public void removingAPendingRowRestoresTheNumbersBelow() {
    // il caso TS/I[n]: la riga pendente vuota viene tolta dalla lista alla
    // chiusura del batch, senza toccare nessun flag: il numero non deve restare
    // "consumato" (due righe con lo stesso numero)
    Buffer b = buf("a", "b", "c", "d");
    b.line(1).setPendingInsert(true);
    b.line(1).setPendingMulti(true);
    assertEquals(2, b.displayNumber(2));
    b.getLines().remove(1);                      // il batch chiude: riga vuota via
    assertEquals(2, b.displayNumber(1));
    assertEquals(3, b.displayNumber(2));
    assertEquals(4, b.displayNumber(3));
  }

  @Test public void deletingAPendingRowFromBelowKeepsTheCacheHonest() {
    Buffer b = buf("a", "b", "c", "d");
    b.line(2).setPendingInsert(true);
    assertEquals(3, b.displayNumber(3)); // n=3
    b.getLines().remove(2);              // riga pendente tolta
    assertEquals(3, b.displayNumber(2)); // la ex riga 3 tiene il suo numero
  }

  @Test public void undoRestoresThePendingRowsAndTheirNumbers() {
    Buffer b = buf("a", "b", "c");
    b.snapshot();
    b.getLines().add(1, new Line("nuova"));
    b.getLines().get(1).setPendingInsert(true);
    assertEquals(2, b.displayNumber(2));   // la pendente non consuma il numero
    b.undo();                              // la lista intera viene sostituita
    assertEquals(1, b.displayNumber(0));
    assertEquals(2, b.displayNumber(1));
    assertEquals(3, b.displayNumber(2));
  }

  @Test public void aPendingRowMovedDownIsStillSkipped() {
    // inserimento di una riga normale sopra quella pendente: il numero della
    // riga pendente si sposta, la cache non deve puntare al vecchio indice
    Buffer b = buf("a", "b", "c");
    b.line(1).setPendingInsert(true);
    assertEquals(2, b.displayNumber(2));
    b.getLines().add(0, new Line("zero"));  // size cambia: ricalcolo
    assertFalse(b.line(1).isPendingInsert());
    assertTrue(b.line(2).isPendingInsert());
    assertEquals(1, b.displayNumber(0));
    assertEquals(2, b.displayNumber(1));
    assertEquals(2, b.displayNumber(2));    // la pendente prende il numero di sopra
    assertEquals(3, b.displayNumber(3));
  }
}
