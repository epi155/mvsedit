package mvsedit.install;

import java.io.IOException;

public final class WindowsAssociationManager implements AssociationManager {
  private final boolean system;

  public WindowsAssociationManager(boolean system) {
    this.system = system;
  }

  private String classesRoot() {
    return system ? "HKLM\\Software\\Classes" : "HKCU\\Software\\Classes";
  }

  @Override
  public void register(InstallLayout L, boolean assocTxt) throws IOException {
    String progId = "mvsedit";
    String cr = classesRoot();
    String ico = L.iconIcoPath.toString();
    String bat = L.scriptPath.toString();

    Reg.setDefault(cr + "\\" + progId, "MVSEDIT editor");
    Reg.setDefault(cr + "\\" + progId + "\\DefaultIcon", "\"" + ico + "\",0");
    Reg.setDefault(cr + "\\" + progId + "\\shell\\open\\command", "\"" + bat + "\" \"%1\"");

    for (String ext : Associations.EXTENSIONS)
      Reg.setDefault(cr + "\\." + ext, progId);
    if (assocTxt) Reg.setDefault(cr + "\\.txt", progId);
  }

  @Override
  public void unregister(InstallLayout L) throws IOException {
    String cr = classesRoot();
    String progId = "mvsedit";
    // Remove the ProgID only while it is still ours: another copy of the
    // editor (or another program) may have taken it over in the meantime.
    String command = Reg.queryDefault(cr + "\\" + progId + "\\shell\\open\\command");
    if (command == null || command.toLowerCase().contains("mvsedit"))
      Reg.deleteKey(cr + "\\" + progId);
    for (String ext : Associations.EXTENSIONS) unassociate(cr, ext);
    // .txt is registered only with --assoc-txt, but the association may also
    // predate this uninstall: drop it only if it still points to mvsedit.
    unassociate(cr, "txt");
  }

  /** Clears the default value of {@code .ext} when it is our ProgID. The key
   *  is kept, so other values the user or another program stored there stay. */
  private static void unassociate(String cr, String ext) {
    String key = cr + "\\." + ext;
    String cur = Reg.queryDefault(key);
    if (cur != null && cur.equalsIgnoreCase("mvsedit")) Reg.deleteDefault(key);
  }
}
