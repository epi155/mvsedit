package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Il modello della barra tab: ordine, tab attivo, cicli F9/Shift+F9, chiusura
 * (mai l'ultimo tab) e ri-ancoraggio dell'attivo.
 */
public class TabModelTest {
  private static TabModel.TabItem tab(String name) {
    return new TabModel.TabItem(name, "/tmp/" + name, false);
  }

  @Test public void emptyModelHasNoActiveTab() {
    TabModel m = new TabModel();
    assertTrue(m.isEmpty());
    assertEquals(0, m.size());
    assertEquals(-1, m.active());
    assertEquals(-1, m.next());
    assertEquals(-1, m.prev());
    assertFalse(m.canClose(0));
    assertNull(m.remove(0));
  }

  @Test public void addAppendsWithoutSelectingAndAddAndSelectActivates() {
    TabModel m = new TabModel();
    assertEquals(0, m.add(tab("a")));
    assertEquals(0, m.active());
    assertEquals(1, m.add(tab("b")));
    assertEquals(0, m.active(), "add non attiva");
    assertEquals(2, m.addAndSelect(tab("c")));
    assertEquals(2, m.active());
    assertEquals(3, m.size());
    assertEquals("c", m.get(2).name);
  }

  @Test public void selectIgnoresBadIndexes() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    m.add(tab("b"));
    assertTrue(m.select(1));
    assertEquals(1, m.active());
    assertFalse(m.select(2));
    assertFalse(m.select(-1));
    assertEquals(1, m.active());
  }

  @Test public void nextAndPrevWrapAround() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    m.add(tab("b"));
    m.add(tab("c"));
    assertEquals(1, m.next());
    assertEquals(2, m.next());
    assertEquals(0, m.next(), "F9 cicla");
    assertEquals(2, m.prev(), "Shift+F9 cicla all'indietro");
    assertEquals(1, m.prev());
    assertEquals(0, m.prev());
  }

  @Test public void theLastTabCannotBeClosed() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    assertFalse(m.canClose(0));
    assertNull(m.remove(0));
    assertEquals(1, m.size());
    assertEquals(0, m.active());
  }

  @Test public void closingTheActiveTabMovesToThePreviousOrTheFirst() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    m.add(tab("b"));
    m.add(tab("c"));
    m.select(2);
    assertTrue(m.canClose(2));
    assertEquals("c", m.remove(2).name);
    assertEquals(1, m.active(), "si passa al precedente");
    assertEquals(2, m.size());

    m.select(0);
    m.remove(0);
    assertEquals(0, m.active(), "chiuso il primo, attivo il nuovo primo");
    assertEquals("b", m.get(m.active()).name);
  }

  @Test public void closingABeforeTheActiveKeepsTheSameTabSelected() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    m.add(tab("b"));
    m.add(tab("c"));
    m.select(2); // c
    m.remove(0); // chiude a, attivo resta c (ora indice 1)
    assertEquals(1, m.active());
    assertEquals("c", m.get(m.active()).name);
  }

  @Test public void closingAnIndexOutOfRangeRemovesNothing() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    m.add(tab("b"));
    assertNull(m.remove(2));
    assertNull(m.remove(-1));
    assertEquals(2, m.size());
  }

  @Test public void dirtyAndLabelArePerTab() {
    TabModel m = new TabModel();
    m.addAndSelect(tab("a"));
    m.add(tab("b"));
    m.setDirty(0, true);
    assertTrue(m.get(0).dirty);
    assertFalse(m.get(1).dirty);
    m.setDirty(1, true);
    assertTrue(m.get(1).dirty);
    m.setDirty(0, false);
    assertFalse(m.get(0).dirty);
    assertTrue(m.get(1).dirty, "l'altro tab non cambia");

    m.setLabel(0, "noname", null);
    assertEquals("noname", m.get(0).name);
    assertNull(m.get(0).path);
    assertFalse(m.get(0).dirty);
    // indici inesistenti: nessun effetto, nessuna eccezione
    m.setDirty(9, true);
    m.setLabel(9, "x", "y");
  }

  @Test public void theItemsListIsReadOnly() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    List<TabModel.TabItem> items = m.items();
    assertEquals(1, items.size());
    assertThrows(UnsupportedOperationException.class, () -> items.add(tab("b")));
  }

  @Test public void aMissingNameFallsBackToNoname() {
    TabModel.TabItem it = new TabModel.TabItem(null, null, false);
    assertEquals(TabLabel.NONAME, it.name);
    assertEquals(it, it.withDirty(false), "withDirty(false) non ricrea l'oggetto");
  }

  @Test public void setAllReplacesTheOrderAndClampsTheActiveIndex() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    m.add(tab("b"));
    m.select(1);
    m.setAll(List.of(tab("x"), tab("y"), tab("z")), 2);
    assertEquals(3, m.size());
    assertEquals("z", m.get(m.active()).name);
    m.setAll(List.of(tab("only")), 9);
    assertEquals(1, m.size());
    assertEquals(0, m.active(), "indice fuori intervallo: si ancora al valido");
    m.setAll(List.of(), 1);
    assertTrue(m.isEmpty());
    assertEquals(-1, m.active());
  }

  @Test public void theVirtualPlusCellIsNotInTheModel() {
    TabModel m = new TabModel();
    m.add(tab("a"));
    m.add(tab("b"));
    assertEquals(1, m.next());
    assertEquals(0, m.next());
    assertEquals(1, m.next(), "due soli tab reali: il + non si visita");
    assertEquals(2, m.size(), "il + non conta come tab");
  }
}
