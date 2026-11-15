package mvsedit.view;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dialog;
import java.awt.Window;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import mvsedit.i18n.Messages;

/**
 * The application icon (the ISPF screen on the classpath). It is used for
 * the main window and for every popup dialog of the application, so all the
 * windows look like the same program.
 *
 * <p>The icon is set on the WINDOW ({@code setIconImage}), so it appears only
 * to the left of the window title: it is never drawn inside the popup
 * content (that is what {@code JOptionPane.setIcon} would do).
 *
 * <p>Headless-safe: without a display (or without the resource) the icon is
 * simply {@code null} and Swing falls back to the default one.
 */
public final class AppIcon {
  private AppIcon() {}

  /** Resource path of the icon on the classpath. */
  public static final String RESOURCE = "/ispf-e-128.png";

  private static volatile ImageIcon cached;

  /** The application icon (null when it cannot be loaded). */
  public static ImageIcon icon() {
    ImageIcon i = cached;
    if (i != null) return i;
    try {
      java.net.URL url = AppIcon.class.getResource(RESOURCE);
      if (url == null) return null;
      i = new ImageIcon(url);
      cached = i;
      return i;
    } catch (Exception e) {
      return null; // no icon available: the window keeps the default one
    }
  }

  /** Set the icon of a window (frame or dialog): it shows next to the title. */
  public static void apply(Window w) {
    if (w == null) return;
    try {
      ImageIcon i = icon();
      if (i != null) w.setIconImage(i.getImage());
    } catch (Exception e) {
      // headless or missing resource: keep the default icon
    }
  }

  /** Set the icon of a popup dialog. */
  public static void apply(Dialog d) { apply((Window) d); }

  /**
   * Show a modal dialog: the icon goes on the window (left of the title),
   * never inside the content.
   *
   * @return the value chosen by the user (the option constant, or
   *         {@link JOptionPane#CLOSED_OPTION} when the dialog was closed)
   */
  private static Object show(Component owner, JOptionPane pane, String title) {
    Dialog dialog = pane.createDialog(owner, title);
    apply(dialog); // the icon of the window, next to the title
    dialog.setVisible(true);
    Object value = pane.getValue();
    dialog.dispose();
    return value == null ? JOptionPane.CLOSED_OPTION : value;
  }

  /** A message dialog (the icon is on the window, next to the title). */
  public static void message(Component owner, String title, String message, int type) {
    JOptionPane pane = new JOptionPane(message, type);
    show(owner, pane, title);
  }

  /**
   * A yes/no question (the icon is on the window, next to the title).
   *
   * <p>The buttons are localized, so the answer is read from the button the
   * user pressed (the pane is asked which option was chosen by its index),
   * not from its label.
   */
  public static int confirm(Component owner, String title, String message, int optionType, int type) {
    return confirm(owner, title, message, optionType, type, true);
  }

  /**
   * A yes/no question with a chosen default button.
   *
   * @param defaultYes true to make the YES button the default one (the
   *                   focused one, activated with Enter)
   */
  public static int confirm(Component owner, String title, String message, int optionType, int type,
      boolean defaultYes) {
    // the option type (YES_NO) decides the buttons, the message type the icon
    final int[] chosen = { -1 };
    JOptionPane pane = new JOptionPane(message, type, optionType);
    // the buttons are created with the dialog: read their order afterwards
    Dialog dialog = pane.createDialog(owner, title);
    apply(dialog); // the icon of the window, next to the title
    java.util.List<javax.swing.JButton> buttons = buttonsOf(dialog);
    for (int i = 0; i < buttons.size(); i++) {
      final int idx = i;
      javax.swing.JButton b = buttons.get(i);
      java.awt.event.ActionListener prev = b.getActionListeners().length > 0
          ? b.getActionListeners()[0] : null;
      b.addActionListener(e -> {
        chosen[0] = idx;
        if (prev != null) prev.actionPerformed(e); // keep the pane's own action
      });
    }
    // the default button: the one activated with Enter
    if (!buttons.isEmpty() && dialog instanceof javax.swing.JDialog) {
      javax.swing.JButton def = buttons.get(defaultYes ? 0 : Math.min(1, buttons.size() - 1));
      javax.swing.JRootPane rp = ((javax.swing.JDialog) dialog).getRootPane();
      if (rp != null) rp.setDefaultButton(def);
      def.requestFocusInWindow();
    }
    dialog.setVisible(true);
      dialog.dispose();
    if (chosen[0] >= 0) {
      switch (chosen[0]) {
        case 0: return JOptionPane.YES_OPTION;
        case 1: return JOptionPane.NO_OPTION;
        case 2: return JOptionPane.CANCEL_OPTION;
        default: return JOptionPane.CLOSED_OPTION;
      }
    }
    return JOptionPane.CLOSED_OPTION;
  }

  /**
   * A question with custom buttons (the icon is on the window, next to the
   * title). The first option is the default one (activated with Enter);
   * closing the dialog with Esc or the X button answers {@code -1}.
   *
   * @return the index of the button pressed (0..options.length-1), or -1 when
   *         the dialog was closed without choosing
   */
  public static int choose(Component owner, String title, String message, int type, String... options) {
    if (options == null || options.length == 0) return -1;
    final int[] chosen = { -1 };
    JOptionPane pane = new JOptionPane(message, type, JOptionPane.DEFAULT_OPTION, null,
        options, options[0]);
    Dialog dialog = pane.createDialog(owner, title);
    apply(dialog); // the icon of the window, next to the title
    java.util.List<javax.swing.JButton> buttons = buttonsOf(dialog);
    for (javax.swing.JButton b : buttons) {
      final String label = b.getText();
      java.awt.event.ActionListener prev = b.getActionListeners().length > 0
          ? b.getActionListeners()[0] : null;
      b.addActionListener(e -> {
        for (int i = 0; i < options.length; i++) if (options[i].equals(label)) chosen[0] = i;
        if (prev != null) prev.actionPerformed(e); // keep the pane's own action
      });
    }
    if (!buttons.isEmpty() && dialog instanceof javax.swing.JDialog) {
      javax.swing.JRootPane rp = ((javax.swing.JDialog) dialog).getRootPane();
      if (rp != null) rp.setDefaultButton(buttons.get(0));
      buttons.get(0).requestFocusInWindow();
    }
    dialog.setVisible(true);
    dialog.dispose();
    return chosen[0];
  }

  /** The buttons of a dialog, in visual order. */
  private static java.util.List<javax.swing.JButton> buttonsOf(Container root) {
    java.util.List<javax.swing.JButton> out = new java.util.ArrayList<>();
    for (java.awt.Component c : root.getComponents()) {
      if (c instanceof javax.swing.JButton) out.add((javax.swing.JButton) c);
      if (c instanceof Container) out.addAll(buttonsOf((Container) c));
    }
    return out;
  }

  /**
   * Ask for a value, pre-filled with {@code initial} (the icon is on the
   * window, next to the title).
   *
   * @return the typed text, or null when cancelled
   */
  public static String input(Component owner, String title, String message, String initial) {
    JTextField field = new JTextField(initial == null ? "" : initial, 12);
    field.setCaretPosition(field.getText().length());
    JPanel panel = new JPanel(new java.awt.BorderLayout(8, 8));
    panel.add(new JLabel(message), java.awt.BorderLayout.NORTH);
    panel.add(field, java.awt.BorderLayout.CENTER);

    JOptionPane pane = new JOptionPane(panel, JOptionPane.QUESTION_MESSAGE);
    String ok = Messages.get("dialog.button.ok");
    pane.setOptions(new Object[] { ok, Messages.get("dialog.button.cancel") });
    field.selectAll();
    Object value = show(owner, pane, title);
    if (value instanceof JTextField) {
      String t = ((JTextField) value).getText();
      return t == null ? null : t;
    }
    if (!ok.equals(value)) return null; // Annulla, Esc or the X button
    return field.getText();
  }

  /**
   * Chiede un <b>numero</b>: etichetta sopra, prompt a sinistra del campo, campo
   * numerico allineato a <b>destra</b> con al massimo {@code maxDigits} cifre
   * (le altre cifre e i caratteri non numerici non si possono digitare).
   * La validazione del valore resta al chiamante.
   *
   * <pre>
   * Caratteri massimi per riga
   * LRECL: [        80]
   * [ Ok ] [Annulla]
   * </pre>
   *
   * @return le cifre digitate (mai null quando si preme Ok), o null se annullato
   */
  public static String digitsInput(Component owner, String title, String label, String prompt,
                                   String initial, int maxDigits) {
    JTextField field = digitsField(initial, maxDigits);

    JPanel panel = new JPanel(new java.awt.BorderLayout(0, 8));
    if (label != null && !label.isEmpty()) panel.add(new JLabel(label), java.awt.BorderLayout.NORTH);
    panel.add(digitsRow(prompt, field), java.awt.BorderLayout.CENTER);

    JOptionPane pane = new JOptionPane(panel, JOptionPane.QUESTION_MESSAGE);
    String ok = Messages.get("dialog.button.ok");
    pane.setOptions(new Object[] { ok, Messages.get("dialog.button.cancel") });
    field.selectAll();
    Object value = show(owner, pane, title);
    if (value instanceof JTextField) {
      String t = ((JTextField) value).getText();
      return t == null ? null : t;
    }
    if (!ok.equals(value)) return null; // Annulla, Esc or the X button
    return field.getText();
  }

  /**
   * The numeric field of {@link #digitsInput}: exactly as wide as the digits it
   * can hold (at least four columns) and limited by a {@link DigitsFilter}.
   * Package-private so a headless test can check the width.
   */
  static JTextField digitsField(String initial, int maxDigits) {
    int digits = Math.max(1, maxDigits);
    JTextField field = new JTextField(initial == null ? "" : initial, Math.max(4, digits));
    field.setHorizontalAlignment(javax.swing.SwingConstants.RIGHT);
    if (field.getDocument() instanceof javax.swing.text.AbstractDocument)
      ((javax.swing.text.AbstractDocument) field.getDocument())
          .setDocumentFilter(new DigitsFilter(digits));
    return field;
  }

  /**
   * A row with the prompt on the left and the numeric field next to it at its
   * own width: a plain {@code BorderLayout.CENTER} would stretch the field to
   * the width of the longer label above it (the LRECL field looked 20 columns
   * wide although it accepts 10 digits).
   */
  static JPanel digitsRow(String prompt, JTextField field) {
    JPanel row = new JPanel(new java.awt.BorderLayout(8, 0));
    if (prompt != null && !prompt.isEmpty()) row.add(new JLabel(prompt), java.awt.BorderLayout.WEST);
    JPanel box = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
    box.add(field);
    row.add(box, java.awt.BorderLayout.CENTER);
    return row;
  }
}
