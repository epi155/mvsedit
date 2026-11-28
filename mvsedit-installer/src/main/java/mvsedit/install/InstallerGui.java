package mvsedit.install;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public final class InstallerGui {
  private InstallerGui() {}

  public static void show(Installer.Cli cli, Os os) {
    SwingUtilities.invokeLater(() -> build(cli, os));
  }

  private static void build(Installer.Cli cli, Os os) {
    JFrame frame = new JFrame("MVSEDIT Installer");
    frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

    JPanel form = new JPanel(new GridBagLayout());
    GridBagConstraints gc = new GridBagConstraints();
    gc.insets = new Insets(4, 4, 4, 4);
    gc.fill = GridBagConstraints.HORIZONTAL;

    Path defaultDir = (cli.system ? InstallLayout.system(os, cli.dir) : InstallLayout.user(os, cli.dir)).installDir;
    JTextField dirField = new JTextField(defaultDir.toString(), 40);
    JButton browseBtn = new JButton("...");
    JCheckBox systemCb = new JCheckBox("System install", cli.system);
    JCheckBox assocCblCb = new JCheckBox("Associate " + Associations.promptList(), !cli.noAssociations);
    JCheckBox assocTxtCb = new JCheckBox("Associate .txt", cli.assocTxt);
    JCheckBox pathCb = new JCheckBox("Update PATH", !cli.noPath);
    JCheckBox noAssocCb = new JCheckBox("No associations", cli.noAssociations);
    JCheckBox shortcutsCb = new JCheckBox("Start menu shortcut", !cli.noShortcuts);

    int row = 0;
    gc.gridx = 0; gc.gridy = row; form.add(new JLabel("Install dir:"), gc);
    gc.gridx = 1; gc.gridy = row; gc.weightx = 1; form.add(dirField, gc);
    gc.gridx = 2; gc.gridy = row; gc.weightx = 0; form.add(browseBtn, gc);
    row++;
    gc.gridx = 0; gc.gridy = row; gc.gridwidth = 3; form.add(systemCb, gc); row++;
    gc.gridx = 0; gc.gridy = row; form.add(assocCblCb, gc); row++;
    gc.gridx = 0; gc.gridy = row; form.add(assocTxtCb, gc); row++;
    gc.gridx = 0; gc.gridy = row; form.add(pathCb, gc); row++;
    gc.gridx = 0; gc.gridy = row; form.add(noAssocCb, gc); row++;
    if (os.isWindows()) {
      gc.gridx = 0; gc.gridy = row; form.add(shortcutsCb, gc); row++;
    }
    gc.gridwidth = 1;

    JTextArea log = new JTextArea(14, 60);
    log.setEditable(false);
    JScrollPane scroll = new JScrollPane(log);

    JButton installBtn = new JButton("Install");
    JButton uninstallBtn = new JButton("Uninstall");
    JButton closeBtn = new JButton("Close");
    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
    buttons.add(installBtn);
    buttons.add(uninstallBtn);
    buttons.add(closeBtn);

    frame.getContentPane().setLayout(new BorderLayout());
    frame.getContentPane().add(form, BorderLayout.NORTH);
    frame.getContentPane().add(scroll, BorderLayout.CENTER);
    frame.getContentPane().add(buttons, BorderLayout.SOUTH);

    browseBtn.addActionListener(e -> {
      JFileChooser fc = new JFileChooser();
      fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
      if (fc.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
        dirField.setText(fc.getSelectedFile().getAbsolutePath());
      }
    });

    installBtn.addActionListener(e -> {
      installBtn.setEnabled(false);
      uninstallBtn.setEnabled(false);
      SwingWorker<Void, String> w = new SwingWorker<>() {
        @Override
        protected Void doInBackground() throws Exception {
          publish("Starting install...");
          Os o = Os.detect();
          boolean system = systemCb.isSelected();
          Path dir = Paths.get(dirField.getText().trim());
          InstallLayout layout = system ? InstallLayout.system(o, dir) : InstallLayout.user(o, dir);
          Installer.Cli c = new Installer.Cli();
          c.system = system;
          c.assocTxt = assocTxtCb.isSelected();
          c.noAssociations = noAssocCb.isSelected() || !assocCblCb.isSelected();
          c.noPath = !pathCb.isSelected();
          c.noShortcuts = !shortcutsCb.isSelected();
          Installer.performInstall(o, layout, c, this::publish);
          return null;
        }
        @Override
        protected void process(List<String> chunks) {
          for (String s : chunks) log.append(s + "\n");
        }
        @Override
        protected void done() {
          try {
            get();
            log.append("Done.\n");
          } catch (Exception ex) {
            log.append("ERROR: " + (ex.getMessage() == null ? ex : ex.getMessage()) + "\n");
          } finally {
            installBtn.setEnabled(true);
            uninstallBtn.setEnabled(true);
          }
        }
      };
      w.execute();
    });

    uninstallBtn.addActionListener(e -> {
      installBtn.setEnabled(false);
      uninstallBtn.setEnabled(false);
      SwingWorker<Void, String> w = new SwingWorker<>() {
        @Override
        protected Void doInBackground() throws Exception {
          publish("Starting uninstall...");
          Os o = Os.detect();
          Path dir = Paths.get(dirField.getText().trim());
          InstallLayout layout = Uninstaller.resolveLayout(o, dir);
          new Uninstaller(layout).run(true, this::publish);
          return null;
        }
        @Override
        protected void process(List<String> chunks) {
          for (String s : chunks) log.append(s + "\n");
        }
        @Override
        protected void done() {
          try {
            get();
            log.append("Done.\n");
          } catch (Exception ex) {
            log.append("ERROR: " + (ex.getMessage() == null ? ex : ex.getMessage()) + "\n");
          } finally {
            installBtn.setEnabled(true);
            uninstallBtn.setEnabled(true);
          }
        }
      };
      w.execute();
    });

    closeBtn.addActionListener(e -> frame.dispose());

    frame.pack();
    frame.setLocationRelativeTo(null);
    frame.setVisible(true);
  }
}
