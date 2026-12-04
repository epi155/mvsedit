package mvsedit.view;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Finestra di confronto in sola lettura (risultato del pulsante <i>Compare</i>
 * del conflitto con il disco): il testo del diff con i numeri di riga, in un
 * {@link JTextArea} non modificabile ma selezionabile e copiabile, piu' una
 * riga di riepilogo. Usa il font del terminale alla dimensione del menu, come
 * {@link TreeWindow}; {@code Esc} chiude.
 */
public final class DiffWindow {
  /** Limiti della finestra in pixel. */
  static final int MIN_WIDTH = 480;
  static final int MAX_WIDTH = 1200;
  static final int MIN_HEIGHT = 320;
  static final int MAX_HEIGHT = 800;
  static final int WIDTH_PADDING = 80;
  static final int HEIGHT_PADDING = 110;

  /** Oltre queste righe (o caratteri) il corpo mostrato viene troncato. */
  public static final int MAX_BODY_LINES = 20_000;
  public static final long MAX_BODY_CHARS = 4L * 1024 * 1024;

  private DiffWindow() {}

  /** Apre la finestra sull'EDT (chiamabile da qualunque thread). */
  public static void show(String title, List<String> body, String summary, FontSpec font) {
    // difesa: un corpo enorme non deve diventare tre copie nel JTextArea
    List<String> capped = cap(body, MAX_BODY_LINES, MAX_BODY_CHARS, null);
    FontSpec spec = font == null ? new FontSpec(Fonts.pickMono(), FontSpec.DEFAULT_SIZE) : font;
    SwingUtilities.invokeLater(() -> build(title, capped, summary, spec));
  }

  /**
   * Limita il corpo del diff a {@code maxLines} righe e {@code maxChars}
   * caratteri (righe unite da {@code \n}, come nel {@link JTextArea}): tiene il
   * prefisso che sta nei limiti e aggiunge {@code note} come ultima riga
   * quando ha troncato. Restituisce la stessa lista quando ci sta tutto e non
   * tocca mai l'input. Puro e headless-testabile.
   */
  public static List<String> cap(List<String> body, int maxLines, long maxChars, String note) {
    List<String> lines = body == null ? List.of() : body;
    int lim = Math.max(0, maxLines);
    long max = Math.max(0, maxChars);
    long chars = 0;
    int n = 0;
    for (; n < lines.size() && n < lim; n++) {
      String s = lines.get(n);
      long add = (s == null ? 0 : s.length()) + (n == 0 ? 0 : 1);
      if (chars + add > max) break;
      chars += add;
    }
    if (n >= lines.size()) return lines; // ci sta tutto
    List<String> out = new ArrayList<>(n + 1);
    for (int i = 0; i < n; i++) out.add(lines.get(i));
    if (note != null && !note.isEmpty()) out.add(note);
    return out;
  }

  private static void build(String title, List<String> body, String summary, FontSpec spec) {
    JFrame frame = new JFrame(title == null || title.trim().isEmpty() ? "Compare" : title.trim());
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    StringBuilder sb = new StringBuilder();
    List<String> lines = body == null ? List.of() : body;
    for (int i = 0; i < lines.size(); i++) {
      if (i > 0) sb.append('\n');
      sb.append(lines.get(i));
    }
    JTextArea area = new JTextArea(sb.toString());
    area.setEditable(false);
    area.setLineWrap(false);
    area.setFont(Fonts.tree(spec));
    area.setForeground(Color.BLACK);
    area.setBackground(Color.WHITE);
    area.setCaretPosition(0);
    area.setSelectionColor(new Color(0, 120, 215));
    area.setSelectedTextColor(Color.WHITE);
    JScrollPane sp = new JScrollPane(area);
    sp.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
    sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);

    JLabel status = new JLabel(summary == null ? "" : summary);
    status.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
    JPanel root = new JPanel(new BorderLayout());
    root.add(sp, BorderLayout.CENTER);
    root.add(status, BorderLayout.SOUTH);
    frame.setContentPane(root);

    // Esc chiude (il diff e' di sola lettura: nessun altro tasto speciale)
    frame.getRootPane().registerKeyboardAction(e -> frame.dispose(),
        KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
        JComponent.WHEN_IN_FOCUSED_WINDOW);

    FontMetrics fm = area.getFontMetrics(area.getFont());
    frame.setSize(new Dimension(
        width(columns(lines), fm.charWidth('M')),
        height(lines.size(), fm.getHeight())));
    frame.setLocationByPlatform(true);
    frame.setVisible(true);
    area.requestFocusInWindow();
  }

  /** Larghezza in pixel per il numero di colonne, entro i limiti. */
  public static int width(int columns, int charWidth) {
    long w = (long) Math.max(1, columns) * Math.max(1, charWidth) + WIDTH_PADDING;
    return (int) Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, w));
  }

  /** Altezza in pixel per il numero di righe, entro i limiti. */
  public static int height(int rows, int lineHeight) {
    long h = (long) Math.max(1, rows) * Math.max(1, lineHeight) + HEIGHT_PADDING;
    return (int) Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, h));
  }

  /** Colonna piu' larga del corpo, in code point (una cella = un code point). */
  public static int columns(List<String> lines) {
    int max = 0;
    if (lines == null) return 0;
    for (String s : lines) {
      if (s != null) max = Math.max(max, s.codePointCount(0, s.length()));
    }
    return max;
  }
}
