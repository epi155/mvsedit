package mvsedit.view;

import mvsedit.control.OpenSpecialOptions;
import mvsedit.i18n.Messages;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

/**
 * Popup <i>Open Special</i>: un file chooser con una riga a tutta larghezza
 * (sopra il campo del nome file) che offre {@code View}, {@code Fixed}, il
 * charset e la LRECL.
 *
 * <p>La logica di validazione e le liste stanno in {@link OpenSpecialOptions},
 * testabili headless; qui c'e' solo l'assemblaggio Swing. Il dialog e' modale e
 * restituisce {@code null} quando l'utente annulla o in un ambiente headless.
 */
public final class OpenSpecialDialog {
  /** File scelto e scelte validate. */
  public static final class Result {
    public final Path file;
    public final OpenSpecialOptions options;

    Result(Path file, OpenSpecialOptions options) {
      this.file = file;
      this.options = options;
    }
  }

  private OpenSpecialDialog() {}

  /**
   * Mostra il popup e attende la scelta.
   *
   * @param owner finestra proprietaria (puo' essere null)
   * @param directory cartella iniziale (puo' essere vuota/null)
   * @param defaultCharset voce selezionata all'apertura (attivo di Charset File)
   * @param fileCharsets lista salvata di <i>Charset File</i>
   * @param hexCharsets lista salvata di <i>Charset Hex</i>
   * @return la scelta, oppure null su Cancel/headless
   */
  public static Result show(Component owner, String directory, String defaultCharset,
                            List<String> fileCharsets, List<String> hexCharsets) {
    return show(owner, directory, defaultCharset, fileCharsets, hexCharsets, false);
  }

  /**
   * Come {@link #show(Component, String, String, List, List)} ma con la
   * casella <i>View</i> gia' selezionata (comando {@code VIEW}).
   *
   * @param viewDefault true per aprire in sola lettura salvo deselezione
   */
  public static Result show(Component owner, String directory, String defaultCharset,
                            List<String> fileCharsets, List<String> hexCharsets,
                            boolean viewDefault) {
    if (java.awt.GraphicsEnvironment.isHeadless()) return null;

    final List<String> textNames = OpenSpecialOptions.textCharsetNames(fileCharsets);
    final List<String> fixedNames =
        OpenSpecialOptions.fixedCharsetNames(fileCharsets, hexCharsets);
    final String fixedDefault = OpenSpecialOptions.defaultFixedCharset(fixedNames, defaultCharset);

    JFileChooser chooser = new JFileChooser();
    if (directory != null && !directory.isEmpty()) {
      File dir = new File(directory);
      if (dir.isDirectory()) chooser.setCurrentDirectory(dir);
    }
    chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
    chooser.setControlButtonsAreShown(false);
    chooser.setDialogTitle(Messages.get("file.dialog.openSpecial"));

    JCheckBox view = new JCheckBox(Messages.get("open.special.view"));
    view.setSelected(viewDefault);
    JCheckBox fixed = new JCheckBox(Messages.get("open.special.fixed"));
    JComboBox<String> charsets = new JComboBox<>();
    JTextField lrecl = new JTextField(String.valueOf(OpenSpecialOptions.DEFAULT_LRECL), 10);
    lrecl.setEnabled(false); // Fixed spento all'apertura

    final String[] textChoice = {defaultCharset};
    final String[] fixedChoice = {fixedDefault};
    fillCombo(charsets, textNames, textChoice[0]);
    textChoice[0] = selected(charsets);

    fixed.addActionListener(e -> {
      boolean on = fixed.isSelected();
      lrecl.setEnabled(on);
      if (on) {
        if (lrecl.getText().trim().isEmpty())
          lrecl.setText(String.valueOf(OpenSpecialOptions.DEFAULT_LRECL));
        fillCombo(charsets, fixedNames, fixedChoice[0]);
        fixedChoice[0] = selected(charsets);
      } else {
        fillCombo(charsets, textNames, textChoice[0]);
        textChoice[0] = selected(charsets);
      }
    });
    charsets.addActionListener(e -> {
      String sel = selected(charsets);
      if (sel == null) return;
      if (fixed.isSelected()) fixedChoice[0] = sel;
      else textChoice[0] = sel;
    });

    JPanel row = new JPanel(new GridBagLayout());
    GridBagConstraints gc = new GridBagConstraints();
    gc.gridy = 0;
    gc.anchor = GridBagConstraints.WEST;
    gc.insets = new Insets(3, 3, 3, 6);
    gc.gridx = 0;
    row.add(fixed, gc);
    gc.gridx = 1;
    row.add(new JLabel(Messages.get("open.special.lrecl")), gc);
    gc.gridx = 2;
    row.add(lrecl, gc);
    gc.gridx = 3;
    gc.insets = new Insets(3, 18, 3, 6);
    row.add(view, gc);
    gc.gridx = 4;
    row.add(new JLabel(Messages.get("open.special.charset")), gc);
    gc.gridx = 5;
    gc.weightx = 1;
    gc.fill = GridBagConstraints.HORIZONTAL;
    row.add(charsets, gc);
    row.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 6, 4, 6));
    installFullWidthRow(chooser, row);

    Window ownerWindow = owner instanceof Window ? (Window) owner
        : owner == null ? null : SwingUtilities.getWindowAncestor(owner);
    JDialog dialog = new JDialog(ownerWindow, Messages.get("file.dialog.openSpecial"),
        JDialog.ModalityType.APPLICATION_MODAL);
    AppIcon.apply(dialog);

    final Result[] result = {null};
    JButton open = new JButton(Messages.get("dialog.button.open"));
    JButton cancel = new JButton(Messages.get("dialog.button.cancel"));
    Runnable accept = () -> {
      File selected = chooser.getSelectedFile();
      if (selected == null) {
        JOptionPane.showMessageDialog(dialog, Messages.get("open.special.chooseFile"),
            Messages.get("file.dialog.openSpecial"), JOptionPane.WARNING_MESSAGE);
        return;
      }
      if (selected.isDirectory()) {
        chooser.setCurrentDirectory(selected);
        return;
      }
      if (fixed.isSelected() && fixedNames.isEmpty()) {
        JOptionPane.showMessageDialog(dialog, Messages.get("open.special.noFixedCharset"),
            Messages.get("file.dialog.openSpecial"), JOptionPane.ERROR_MESSAGE);
        return;
      }
      OpenSpecialOptions options = OpenSpecialOptions.of(view.isSelected(),
          fixed.isSelected(), lrecl.getText(), selected(charsets));
      if (!options.ok()) {
        JOptionPane.showMessageDialog(dialog,
            Messages.format(options.errorKey, options.errorArg),
            Messages.get("file.dialog.openSpecial"), JOptionPane.ERROR_MESSAGE);
        return;
      }
      result[0] = new Result(selected.toPath(), options);
      dialog.dispose();
    };
    open.addActionListener(e -> accept.run());
    cancel.addActionListener(e -> dialog.dispose());
    chooser.addActionListener(e -> {
      if (JFileChooser.APPROVE_SELECTION.equals(e.getActionCommand())) accept.run();
      else if (JFileChooser.CANCEL_SELECTION.equals(e.getActionCommand())) dialog.dispose();
    });

    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    buttons.add(open);
    buttons.add(cancel);
    buttons.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 8, 8, 8));
    dialog.setLayout(new BorderLayout());
    dialog.add(chooser, BorderLayout.CENTER);
    dialog.add(buttons, BorderLayout.SOUTH);
    dialog.getRootPane().setDefaultButton(open);
    dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
        KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
        javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
    dialog.setMinimumSize(new Dimension(640, 400));
    dialog.pack();
    dialog.setLocationRelativeTo(owner);
    dialog.setVisible(true);
    return result[0];
  }

  /**
   * Inserisce la riga tra l'elenco dei file e il pannello con nome/tipo file.
   * {@link JFileChooser} usa un {@link BorderLayout}: il suo SOUTH contiene
   * proprio nome e tipo file; lo si avvolge in un pannello con la riga sopra.
   * Se un Look&amp;Feel non usa quel layout si ripiega sull'accessory panel.
   */
  private static void installFullWidthRow(JFileChooser chooser, JPanel row) {
    if (chooser.getLayout() instanceof BorderLayout) {
      BorderLayout bl = (BorderLayout) chooser.getLayout();
      Component south = bl.getLayoutComponent(BorderLayout.SOUTH);
      if (south != null) {
        chooser.remove(south);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(row, BorderLayout.NORTH);
        wrapper.add(south, BorderLayout.CENTER);
        chooser.add(wrapper, BorderLayout.SOUTH);
        chooser.revalidate();
        return;
      }
    }
    chooser.setAccessory(row); // difesa: L&F con layout diverso
  }

  /** Riempe la combo e seleziona {@code preferred} se presente, altrimenti il primo. */
  private static void fillCombo(JComboBox<String> combo, List<String> names, String preferred) {
    combo.removeAllItems();
    if (names != null) for (String n : names) combo.addItem(n);
    String pick = preferred;
    if (pick == null || !containsName(names, pick))
      pick = names == null || names.isEmpty() ? null : names.get(0);
    if (pick != null) combo.setSelectedItem(pick);
    if (combo.getSelectedIndex() < 0 && combo.getItemCount() > 0) combo.setSelectedIndex(0);
  }

  private static String selected(JComboBox<String> combo) {
    Object sel = combo.getSelectedItem();
    return sel == null ? null : sel.toString();
  }

  private static boolean containsName(List<String> names, String name) {
    if (names == null || name == null) return false;
    for (String n : names) if (n.equalsIgnoreCase(name)) return true;
    return false;
  }
}
