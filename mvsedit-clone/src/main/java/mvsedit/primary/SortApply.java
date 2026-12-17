package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import mvsedit.sort.Order;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Applica al buffer in memoria la permutazione prodotta dal merge esterno del
 * SORT.
 *
 * <p>Il merge esterno ({@link ExternalSort}) non conosce il buffer: produce un
 * {@link Order} (anche su disco) che associa a ogni riga di output la sua riga
 * di origine. Su un buffer in EDIT su disco la piece table lo applica in modo
 * pigro; qui invece le righe vivono gia' in memoria e vengono riordinate sul
 * posto, senza costruire chiavi ne' pre-immagini undo per l'intero range.
 *
 * <p>Lo spazio aggiuntivo e' una mappa inversa {@code int[]} (4 byte per riga
 * del range), un {@link BitSet} e una {@link Line} di appoggio per ciclo. La
 * lista delle righe non viene copiata e il testo originale di una riga non
 * viene mutato mentre e' ancora nella sua posizione di sorgente: ogni riga di
 * destinazione riceve una copia della {@link Line} sorgente con il testo
 * ricomposto (prefisso/suffisso dello slot di destinazione, parte centrale
 * della riga sorgente), come fanno il SORT in memoria e {@code SortBlock}.
 *
 * <p>La validazione dell'ordine avviene prima di qualunque modifica: un ordine
 * corrotto o troncato non lascia il buffer a meta'.
 */
public final class SortApply {
  private SortApply() {}

  /**
   * Applica l'ordine al range {@code [from, toExclusive)} del buffer.
   *
   * @param whole true per un ordine compattato da un filtro duplicati: le righe
   *              di output sono i record interi tenuti e la coda del range
   *              viene rimossa; false per una permutazione completa
   * @throws IllegalArgumentException ordine nullo, dimensione incoerente,
   *                                  indici fuori range o duplicati
   */
  public static void apply(Buffer b, Order order, int from, int toExclusive,
                           int left, int right, boolean whole) {
    if (b == null || order == null) throw new IllegalArgumentException("missing sort data");
    if (b.isView() || b.isDiskEdit())
      throw new IllegalArgumentException("SortApply requires an in-memory EDIT buffer");
    if (from < 0) from = 0;
    if (toExclusive > b.size()) toExclusive = b.size();
    if (from >= toExclusive) return;
    int range = toExclusive - from;
    int kept = order.size();
    if (kept <= 0 || kept > range || (!whole && kept != range))
      throw new IllegalArgumentException("sort order size mismatch");
    int[] inv = new int[range];
    Arrays.fill(inv, -1);
    for (int o = 0; o < kept; o++) {
      int src = order.get(o);
      if (src < 0 || src >= range || inv[src] != -1)
        throw new IllegalArgumentException("invalid sort order");
      inv[src] = o;
    }
    // Da qui in poi l'ordine e' valido: la storia undo viene scartata come nel
    // percorso esterno su disco, cosi' le modifiche non accumulano pre-immagini.
    b.discardUndo();
    if (whole) applyWhole(b, order, inv, from, range, kept);
    else applyPermutation(b, order, inv, from, range, left, right);
    b.touch();
  }

  /** Permutazione completa: ogni destinazione ricompone il proprio tratto. */
  private static void applyPermutation(Buffer b, Order order, int[] inv,
                                       int from, int range, int left, int right) {
    int l = Math.max(1, left);
    int r = Math.max(l, right);
    BitSet done = new BitSet(range);
    for (int k = 0; k < range; k++) {
      if (done.get(k)) continue;
      int src = order.get(k);
      if (src == k) { // punto fisso: testo e flag restano dov'e'
        done.set(k);
        continue;
      }
      Line carry = b.line(from + src);
      int d = k;
      while (!done.get(d)) {
        done.set(d);
        Line displaced = b.line(from + d);
        String destText = displaced.getText();
        String sourceText = carry.getText();
        // La copia isola la Line di destinazione dalla sorgente, che potrebbe
        // essere ancora in un altro slot del ciclo e deve conservare il testo
        // originale per il proprio prefisso/suffisso.
        Line incoming = carry.clone();
        b.getLines().set(from + d, incoming);
        b.setText(from + d, compose(destText, sourceText, l, r));
        int next = inv[d];
        carry = displaced;
        if (next < 0) break; // non dovrebbe accadere per una permutazione completa
        d = next;
      }
    }
  }

  /** Ricompone una riga: il tratto fuori dai BOUNDS resta allo slot di output. */
  private static String compose(String destText, String sourceText, int left, int right) {
    int dl = destText.length();
    String head = destText.substring(0, Math.min(left - 1, dl));
    String tail = dl > right ? destText.substring(right) : "";
    int sl = sourceText.length();
    String middle = sourceText.substring(Math.min(left - 1, sl), Math.min(right, sl));
    return head + middle + tail;
  }

  /**
   * Ordine compattato da un filtro duplicati: porta in testa le righe tenute
   * nell'ordine richiesto e rimuove in blocco la coda del range.
   */
  private static void applyWhole(Buffer b, Order order, int[] inv,
                                 int from, int range, int kept) {
    BitSet done = new BitSet(kept);
    for (int k = 0; k < kept; k++) {
      if (done.get(k)) continue;
      Line carry = b.line(from + order.get(k));
      int d = k;
      while (!done.get(d)) {
        done.set(d);
        Line displaced = b.line(from + d);
        b.getLines().set(from + d, carry);
        int next = inv[d];
        carry = displaced;
        if (next < 0) break;
        d = next;
      }
    }
    if (kept < range) b.removeRows(from + kept, range - kept);
  }
}
