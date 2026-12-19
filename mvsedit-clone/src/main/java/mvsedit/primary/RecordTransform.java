package mvsedit.primary;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Riduzione clone di {@code INREC}/{@code OUTREC} del DFSORT: ricompone un
 * record da gruppi {@code start,length} e inserisce una sequenza numerica
 * {@code SEQNUM,width} in qualsiasi posizione.
 *
 * <pre>
 * INREC(20,80,1,10,SEQNUM,5)
 * OUTREC(SEQNUM,5,20,80)
 * item := start_col,length | SEQNUM,width
 * </pre>
 *
 * <p>Le colonne sono 1-based e il gruppo copia {@code length} caratteri a
 * partire da {@code start}; le righe piu' corte vengono completate con spazi.
 * {@code SEQNUM} e' zero-padded, parte da 1 e puo' comparire una sola volta.
 * Tutto e' puro e testabile headless: l'applicazione al buffer e la
 * validazione rispetto a LRECL restano al chiamante.
 */
public final class RecordTransform {
  /** Cifre massime della sequenza: bastano per ogni numero di righe gestibile. */
  public static final int MAX_SEQ_DIGITS = 10;

  /** Un gruppo di colonne o il segnaposto della sequenza. */
  public static final class Item {
    public final boolean sequence;
    /** Prima colonna (1-based) per un gruppo; non usato per SEQNUM. */
    public final int start;
    /** Lunghezza del gruppo, oppure cifre della sequenza. */
    public final int length;

    private Item(boolean sequence, int start, int length) {
      this.sequence = sequence;
      this.start = start;
      this.length = length;
    }

    static Item field(int start, int length) {
      return new Item(false, start, length);
    }

    static Item sequence(int width) {
      return new Item(true, 0, width);
    }
  }

  /** Elementi nell'ordine di composizione. */
  public final List<Item> items;
  /** Larghezza esatta del record prodotto (gruppi + eventuale sequenza). */
  public final int width;
  /** True quando e' presente {@code SEQNUM}. */
  public final boolean hasSequence;
  /** Errore di parsing, oppure null. */
  public final String error;

  private RecordTransform(List<Item> items, int width, boolean hasSequence, String error) {
    this.items = items == null ? Collections.emptyList() : Collections.unmodifiableList(items);
    this.width = width;
    this.hasSequence = hasSequence;
    this.error = error;
  }

  private static RecordTransform fail(String error) {
    return new RecordTransform(Collections.emptyList(), 0, false, error);
  }

  /**
   * Parsa un operando {@code INREC(...)} / {@code OUTREC(...)} gia' unito
   * (anche con spazi fra i token, che qui vengono ignorati).
   *
   * @param raw  testo dell'operando, es. {@code INREC(20,80,SEQNUM,5)}
   * @param name {@code INREC} oppure {@code OUTREC}
   */
  public static RecordTransform parseOperand(String raw, String name) {
    String verb = name == null ? "" : name.toUpperCase(Locale.ROOT);
    String shown = raw == null ? "" : raw.trim();
    // Gli spazi dentro le parentesi sono separatori: il comando tokenizza la
    // riga sugli spazi, quindi qui si accetta anche INREC(20, 80, ...).
    String text = shown.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    String prefix = verb + "(";
    if (!text.startsWith(prefix) || !text.endsWith(")") || text.length() <= prefix.length()) {
      return fail("Invalid SORT " + verb + " operand '" + shown + "'");
    }
    String body = text.substring(prefix.length(), text.length() - 1);
    if (body.isEmpty()) {
      return fail("Invalid SORT " + verb + " operand '" + shown + "'");
    }
    String[] parts = body.split(",", -1);
    List<Item> items = new ArrayList<>();
    long total = 0;
    boolean seq = false;
    for (int i = 0; i < parts.length; ) {
      String tok = parts[i].trim();
      if (tok.isEmpty()) {
        return fail("Invalid SORT " + verb + " operand '" + shown + "'");
      }
      if (tok.equals("SEQNUM")) {
        if (seq) return fail("SORT " + verb + ": SEQNUM can only be used once");
        if (i + 1 >= parts.length) {
          return fail("SORT " + verb + ": SEQNUM requires a width");
        }
        String ws = parts[i + 1].trim();
        if (!digits(ws)) {
          return fail("SORT " + verb + ": invalid SEQNUM width '" + ws + "'");
        }
        long w = parseLongOrMax(ws);
        if (w < 1 || w > MAX_SEQ_DIGITS) {
          return fail("SORT " + verb + ": SEQNUM width must be 1.." + MAX_SEQ_DIGITS);
        }
        items.add(Item.sequence((int) w));
        total += w;
        seq = true;
        i += 2;
        continue;
      }
      if (!digits(tok)) {
        return fail("Invalid SORT " + verb + " operand '" + tok + "'");
      }
      if (i + 1 >= parts.length) {
        return fail("SORT " + verb + ": columns require start and length");
      }
      String ls = parts[i + 1].trim();
      if (!digits(ls)) {
        return fail("SORT " + verb + ": invalid columns " + tok + "," + ls);
      }
      long st = parseLongOrMax(tok);
      long len = parseLongOrMax(ls);
      if (st < 1 || len < 1 || st > Integer.MAX_VALUE || len > Integer.MAX_VALUE) {
        return fail("SORT " + verb + ": invalid columns " + tok + "," + ls);
      }
      if (st + len - 1 > Integer.MAX_VALUE) {
        return fail("SORT " + verb + ": columns out of range " + tok + "," + ls);
      }
      items.add(Item.field((int) st, (int) len));
      total += len;
      if (total > Integer.MAX_VALUE) {
        return fail("SORT " + verb + ": output too long");
      }
      i += 2;
    }
    if (items.isEmpty()) {
      return fail("Invalid SORT " + verb + " operand '" + shown + "'");
    }
    if (total < 1 || total > Integer.MAX_VALUE) {
      return fail("SORT " + verb + ": output too long");
    }
    return new RecordTransform(items, (int) total, seq, null);
  }

  private static boolean digits(String s) {
    if (s == null || s.isEmpty()) return false;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c < '0' || c > '9') return false;
    }
    return true;
  }

  private static long parseLongOrMax(String s) {
    try {
      return Long.parseLong(s);
    } catch (NumberFormatException e) {
      return Long.MAX_VALUE;
    }
  }

  /** Validazione delle colonne sorgente contro la larghezza del record letto. */
  public String sourceError(int recordWidth, String name) {
    String verb = name == null ? "" : name.toUpperCase(Locale.ROOT);
    for (Item it : items) {
      if (it.sequence) continue;
      long end = (long) it.start + it.length - 1L;
      if (end > recordWidth) {
        return "SORT " + verb + " field " + it.start + "," + it.length
            + " exceeds record length " + recordWidth;
      }
    }
    return null;
  }

  /** Validazione dell'output su un file a record fissi. */
  public String fixedOutputError(int lrecl, String name) {
    String verb = name == null ? "" : name.toUpperCase(Locale.ROOT);
    if (width > lrecl) {
      return "SORT " + verb + " output length " + width
          + " exceeds FIXED record of " + lrecl + " bytes";
    }
    return null;
  }

  /** Numero massimo di righe numerabile con {@code width} cifre. */
  public static long maxRows(int width) {
    long p = 1;
    for (int i = 0; i < width; i++) p *= 10L;
    return p - 1L;
  }

  /** Errore di overflow della sequenza, oppure null quando {@code rows} entra. */
  public String overflowError(String name, long rows) {
    int w = 0;
    for (Item it : items) if (it.sequence) w = it.length;
    if (w == 0 || rows <= maxRows(w)) return null;
    String verb = name == null ? "" : name.toUpperCase(Locale.ROOT);
    return "SORT " + verb + ": SEQNUM " + w + " allows at most " + maxRows(w) + " rows";
  }

  /** Rifiuto dei BOUNDS parziali per INREC/OUTREC che ricostruiscono il record. */
  public static String boundsRefusal(String name) {
    String verb = name == null ? "" : name.toUpperCase(Locale.ROOT);
    return "SORT " + verb + " requires the whole record in the bounds (BOUNDS *)";
  }

  /**
   * Applica la trasformazione a un record.
   *
   * @param record riga sorgente (null = vuota); le colonne oltre la fine sono spazi
   * @param seq    valore della sequenza (1-based) per {@code SEQNUM}
   */
  public String apply(String record, long seq) {
    String s = record == null ? "" : record;
    StringBuilder sb = new StringBuilder(width);
    for (Item it : items) {
      if (it.sequence) {
        appendSequence(sb, it.length, seq);
        continue;
      }
      int len = s.length();
      long fromL = (long) it.start - 1L;
      long toL = fromL + it.length;
      int from = (int) Math.min(fromL, len);
      int to = (int) Math.min(toL, len);
      if (to > from) sb.append(s, from, to);
      int missing = it.length - (to - from);
      if (missing > 0) sb.append(" ".repeat(missing));
    }
    return sb.toString();
  }

  private static void appendSequence(StringBuilder sb, int width, long seq) {
    String n = Long.toString(seq);
    int pad = width - n.length();
    if (pad > 0) sb.append("0".repeat(pad));
    sb.append(n);
  }
}
