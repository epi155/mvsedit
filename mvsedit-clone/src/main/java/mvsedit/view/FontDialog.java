package mvsedit.view;

import mvsedit.i18n.Messages;

import javax.swing.*;
import java.awt.*;

/**
 * Modal font chooser: full installed monospaced list, sizes and live preview.
 * Keyboard-centric: arrows move, Enter confirms, Esc cancels.
 * Apply shows the current choice on the main window at once; Cancel restores
 * the fonts from dialog open; OK confirms the current choice.
 */
public class FontDialog extends JDialog {
  private final JList<String> families;
  private final JList<Integer> sizes;
  private final JTextArea preview;
  private final FontSpec original;
  private final java.util.function.Consumer<FontSpec> onApply;
  private boolean applied = false;
  private FontSpec selected = null;

  private static final String SAMPLE =
      "000001        IDENTIFICATION DIVISION.\n"
      + "000002        PROGRAM-ID. SAMPLE.\n"
      + "000003        MOVE 'HELLO' TO MSG. *> done\n"
      + "AgBbCcDdEeFf 0123456789 (Aa)";

  public FontDialog(Frame owner, FontSpec current, java.util.function.Consumer<FontSpec> onApply) {
    super(owner, Messages.get("font.title"), ModalityType.APPLICATION_MODAL);
    this.original = current == null ? new FontSpec(Fonts.pickMono(), FontSpec.DEFAULT_SIZE) : current;
    this.onApply = onApply == null ? spec -> {} : onApply;
    // popup dell'interfaccia, non una riga 3270: font e colori di default del
    // look and feel. Solo l'anteprima mostra il font del terminale scelto.

    families = new JList<>(Fonts.allMonospaced().toArray(new String[0]));
    families.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    families.setVisibleRowCount(12);

    Integer[] sz = new Integer[FontSpec.SIZES.length];
    for (int i = 0; i < sz.length; i++) sz[i] = FontSpec.SIZES[i];
    sizes = new JList<>(sz);
    sizes.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    sizes.setVisibleRowCount(12);

    preview = new JTextArea(SAMPLE, 5, 40);
    preview.setEditable(false);
    preview.setBorder(BorderFactory.createTitledBorder(Messages.get("font.preview")));

    String curFam = current == null ? "" : current.family();
    int curSize = current == null ? FontSpec.DEFAULT_SIZE : current.gridSize();
    families.setSelectedValue(curFam, true);
    if (families.getSelectedIndex() < 0 && families.getModel().getSize() > 0) families.setSelectedIndex(0);
    sizes.setSelectedValue(curSize, true);
    if (sizes.getSelectedIndex() < 0) sizes.setSelectedIndex(0);

    javax.swing.event.ListSelectionListener upd = e -> updatePreview();
    families.addListSelectionListener(upd);
    sizes.addListSelectionListener(upd);
    updatePreview();

    JButton apply = new JButton(Messages.get("font.apply"));
    apply.addActionListener(e -> applyCurrent());
    JButton ok = new JButton(Messages.get("dialog.button.ok"));
    ok.addActionListener(e -> {
      applyCurrent();
      dispose();
    });
    JButton cancel = new JButton(Messages.get("dialog.button.cancel"));
    cancel.addActionListener(e -> { cancelAndRestore(); });
    getRootPane().setDefaultButton(ok);
    getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
        .put(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), "cancel");
    getRootPane().getActionMap().put("cancel", new AbstractAction() {
      @Override public void actionPerformed(java.awt.event.ActionEvent e) { cancelAndRestore(); }
    });
    families.addMouseListener(new java.awt.event.MouseAdapter() {
      @Override public void mouseClicked(java.awt.event.MouseEvent e) {
        if (e.getClickCount() == 2) ok.doClick();
      }
    });

    JPanel lists = new JPanel(new GridLayout(1, 2, 8, 0));
    lists.add(new JScrollPane(families));
    lists.add(new JScrollPane(sizes));
    JPanel center = new JPanel(new BorderLayout(8, 8));
    center.add(lists, BorderLayout.CENTER);
    center.add(new JScrollPane(preview), BorderLayout.SOUTH); // anteprima sotto le liste
    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
    buttons.add(apply);
    buttons.add(ok);
    buttons.add(cancel);

    JPanel all = new JPanel(new BorderLayout(8, 8));
    all.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
    all.add(center, BorderLayout.CENTER);
    all.add(buttons, BorderLayout.PAGE_END);
    setContentPane(all);
    pack();
    // same screen as the caller: center in the owner's graphics bounds (clamped)
    try {
      java.awt.GraphicsConfiguration gc =
          owner != null ? owner.getGraphicsConfiguration() : getGraphicsConfiguration();
      java.awt.Rectangle b = gc != null ? gc.getBounds() : new java.awt.Rectangle(0, 0, 800, 600);
      java.awt.Point p = WindowPlace.centerIn(b, getWidth(), getHeight());
      setLocation(p);
    } catch (Exception e) {
      setLocationRelativeTo(owner);
    }
  }

  private void updatePreview() {
    String f = families.getSelectedValue();
    Integer s = sizes.getSelectedValue();
    if (f == null || s == null) return;
    FontSpec spec = new FontSpec(f, s);
    preview.setFont(Fonts.grid(spec));
    preview.setCaretPosition(0);
  }

  private FontSpec currentSelection() {
    String f = families.getSelectedValue();
    Integer s = sizes.getSelectedValue();
    return (f == null || s == null) ? null : new FontSpec(f, s);
  }

  /** Apply current choice live on the main window (same apply+save as confirm). */
  private void applyCurrent() {
    FontSpec sel = currentSelection();
    if (sel == null) return;
    selected = sel;
    applied = true;
    onApply.accept(sel);
  }

  /** Cancel: restore the fonts from dialog open, then close with no selection. */
  private void cancelAndRestore() {
    if (applied) onApply.accept(original);
    selected = null;
    dispose();
  }

  /** Shows the dialog; returns the chosen spec or null when cancelled. */
  public FontSpec choose() {
    families.requestFocusInWindow();
    setVisible(true);
    return selected;
  }
}
