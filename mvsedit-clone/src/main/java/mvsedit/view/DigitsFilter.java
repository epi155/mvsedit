package mvsedit.view;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;

/**
 * Filtro di un campo numerico a larghezza fissa: lascia passare <b>solo le
 * cifre</b> e mai piu' di {@code max} caratteri (le altre cifre vengono
 * scartate, i caratteri non numerici ignorati).
 *
 * <p>Vive fuori dal popup perche' e' logica pura di documento (Swing
 * {@code DocumentFilter}, nessuna finestra): si puo' provare headless su un
 * {@code PlainDocument}. Lo usa il campo del popup `LRECL`
 * ({@link AppIcon#digitsInput}), dove non c'e' nessun altro carattere da
 * digitare e il valore si valida poi con {@link RecordWidth#parse}.
 */
public final class DigitsFilter extends DocumentFilter {
  private final int max;

  public DigitsFilter(int maxDigits) { this.max = Math.max(1, maxDigits); }

  /** Cifre massime del campo. */
  public int maxDigits() { return max; }

  @Override public void insertString(FilterBypass fb, int off, String text, AttributeSet attrs)
      throws BadLocationException {
    replace(fb, off, 0, text, attrs);
  }

  @Override public void replace(FilterBypass fb, int off, int len, String text, AttributeSet attrs)
      throws BadLocationException {
    String add = text == null ? "" : text;
    StringBuilder digits = new StringBuilder(add.length());
    for (int i = 0; i < add.length(); i++) {
      char c = add.charAt(i);
      if (c >= '0' && c <= '9') digits.append(c);
    }
    // le cifre che restano disponibili togliendo quelle sostituite
    int room = max - (fb.getDocument().getLength() - len);
    if (digits.length() > room) digits.setLength(Math.max(0, room));
    if (digits.length() == 0 && len == 0) return; // niente da inserire
    fb.replace(off, len, digits.toString(), attrs);
  }
}
