package mvsedit.install;

import java.io.IOException;
import java.util.Map;

/**
 * Le associazioni Windows: il ProgID {@code mvsedit}, le estensioni predefinite
 * e la registrazione "best effort" dell'applicazione in <i>Apri con</i>.
 *
 * <p>Il lanciatore e' un {@code .bat} e Windows 11 prende l'icona delle voci di
 * <i>Apri con</i> che sono eseguibili dalle risorse PE dell'exe: un {@code .bat}
 * non ne ha. Registrare {@code Applications\mvsedit.bat} (nome leggibile,
 * {@code DefaultIcon}, {@code SupportedTypes}) e il ProgID in
 * {@code FileExts\.ext\OpenWithProgids} e' il massimo che si puo' fare senza un
 * vero {@code .exe}; il nome migliora di sicuro, l'icona non e' garantita.
 *
 * <p>Le estensioni "solo Apri con" usano {@code FileExts} e non
 * {@code Software\Classes\.ext}: creare la chiave di classe per un'estensione
 * senza valore default la farebbe ombra all'associazione di sistema, quindi non
 * si tocca il default di chi non e' nostro.
 */
public final class WindowsAssociationManager implements AssociationManager {
  static final String PROG_ID = "mvsedit";
  static final String APP_EXE = "mvsedit.bat";
  static final String FRIENDLY_NAME = "ISPF Edit";

  private static final String FILE_EXTS =
      "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts";

  private final boolean system;

  public WindowsAssociationManager(boolean system) {
    this.system = system;
  }

  static String classesRoot(boolean system) {
    return system ? "HKLM\\Software\\Classes" : "HKCU\\Software\\Classes";
  }

  static String softwareRoot(boolean system) {
    return system ? "HKLM\\Software" : "HKCU\\Software";
  }

  /** {@code …\Classes\Applications\mvsedit.bat}: the exe entry of "Open with". */
  static String applicationsKey(String classesRoot) {
    return classesRoot + "\\Applications\\" + APP_EXE;
  }

  /** {@code …\FileExts\.ext\OpenWithProgids}: adds the ProgID, never the default. */
  static String openWithProgidsKey(String ext) {
    return FILE_EXTS + "\\." + ext + "\\OpenWithProgids";
  }

  /** {@code …\FileExts\.ext\OpenWithList}: the stale executable entry. */
  static String openWithListKey(String ext) {
    return FILE_EXTS + "\\." + ext + "\\OpenWithList";
  }

  @Override
  public void register(InstallLayout L, boolean assocTxt) throws IOException {
    String cr = classesRoot(system);
    String sr = softwareRoot(system);
    String ico = L.iconIcoPath.toString();
    String bat = L.scriptPath.toString();
    String command = "\"" + bat + "\" \"%1\"";

    // The ProgID: file icon and open command, as before.
    Reg.setDefault(cr + "\\" + PROG_ID, "MVSEDIT editor");
    Reg.setDefault(cr + "\\" + PROG_ID + "\\DefaultIcon", "\"" + ico + "\",0");
    Reg.setDefault(cr + "\\" + PROG_ID + "\\shell\\open\\command", command);

    for (String ext : Associations.EXTENSIONS)
      Reg.setDefault(cr + "\\." + ext, PROG_ID);
    if (assocTxt) Reg.setDefault(cr + "\\.txt", PROG_ID);

    // Best effort from here on: a quirky registry must not fail the install.
    bestEffort("application entry", () -> registerApplication(cr, ico, command, assocTxt));
    bestEffort("Open with", () -> registerOpenWith(assocTxt));
    bestEffort("Default apps", () -> registerCapabilities(sr, ico, assocTxt));
    cleanupStaleOpenWithList(assocTxt);
  }

  /**
   * Makes {@code mvsedit.bat} a known application: a friendly name in
   * "Open with" instead of the bare file name, the icon and the file types it
   * can handle.
   */
  private static void registerApplication(String cr, String ico, String command,
      boolean assocTxt) throws IOException {
    String app = applicationsKey(cr);
    Reg.add(app, "FriendlyAppName", "REG_SZ", FRIENDLY_NAME);
    Reg.setDefault(app + "\\DefaultIcon", "\"" + ico + "\",0");
    Reg.setDefault(app + "\\shell\\open\\command", command);
    for (String ext : Associations.openWith(assocTxt))
      Reg.add(app + "\\SupportedTypes", "." + ext, "REG_SZ", "");
  }

  /** Adds the ProgID to the per-user "Open with" list without changing defaults. */
  private static void registerOpenWith(boolean assocTxt) throws IOException {
    for (String ext : Associations.openWith(assocTxt))
      Reg.add(openWithProgidsKey(ext), PROG_ID, "REG_SZ", "");
  }

  /**
   * Registers the application in *Settings &gt; Default apps*: the
   * {@code Capabilities} declared here are what Windows 11 reads to offer the
   * editor for a file type. It does not change the current choice.
   */
  private static void registerCapabilities(String sr, String ico, boolean assocTxt)
      throws IOException {
    String cap = sr + "\\" + PROG_ID;
    Reg.add(cap + "\\Capabilities", "ApplicationName", "REG_SZ", FRIENDLY_NAME);
    Reg.add(cap + "\\Capabilities", "ApplicationDescription", "REG_SZ",
        StartMenuShortcut.DESCRIPTION);
    Reg.add(cap + "\\Capabilities", "ApplicationIcon", "REG_SZ", "\"" + ico + "\",0");
    for (String ext : Associations.openWith(assocTxt))
      Reg.add(cap + "\\Capabilities\\FileAssociations", "." + ext, "REG_SZ", PROG_ID);
    Reg.add(sr + "\\RegisteredApplications", PROG_ID, "REG_SZ",
        "Software\\" + PROG_ID + "\\Capabilities");
  }

  @Override
  public void unregister(InstallLayout L) throws IOException {
    String cr = classesRoot(system);
    String sr = softwareRoot(system);

    // Remove the ProgID only while it is still ours: another copy of the
    // editor (or another program) may have taken it over in the meantime.
    String command = Reg.queryDefault(cr + "\\" + PROG_ID + "\\shell\\open\\command");
    if (command == null || command.toLowerCase().contains("mvsedit"))
      Reg.deleteKey(cr + "\\" + PROG_ID);

    String app = applicationsKey(cr);
    String appCommand = Reg.queryDefault(app + "\\shell\\open\\command");
    if (appCommand == null || appCommand.toLowerCase().contains("mvsedit"))
      Reg.deleteKey(app);

    for (String ext : Associations.EXTENSIONS) unassociate(cr, ext);
    // .txt is registered only with --assoc-txt, but the association may also
    // predate this uninstall: drop it only if it still points to mvsedit.
    unassociate(cr, "txt");

    for (String ext : Associations.openWith(true))
      Reg.deleteValue(openWithProgidsKey(ext), PROG_ID);
    cleanupStaleOpenWithList(true);

    String appName = Reg.query(sr + "\\" + PROG_ID + "\\Capabilities", "ApplicationName");
    if (appName == null || appName.equals(FRIENDLY_NAME)) Reg.deleteKey(sr + "\\" + PROG_ID);
    Reg.deleteValue(sr + "\\RegisteredApplications", PROG_ID);
  }

  /** Clears the default value of {@code .ext} when it is our ProgID. The key
   *  is kept, so other values the user or another program stored there stay. */
  private static void unassociate(String cr, String ext) {
    String key = cr + "\\." + ext;
    String cur = Reg.queryDefault(key);
    if (cur != null && cur.equalsIgnoreCase(PROG_ID)) Reg.deleteDefault(key);
  }

  /**
   * Drops the stale {@code mvsedit.bat} entries from the per-user
   * {@code OpenWithList}: they were recorded when the editor was opened through
   * the bare launcher, and they are the entries Windows shows without the icon.
   * Only our own file names are touched.
   */
  private static void cleanupStaleOpenWithList(boolean assocTxt) {
    for (String ext : Associations.openWith(assocTxt)) {
      String key = openWithListKey(ext);
      for (Map.Entry<String, String> e : Reg.listValues(key).entrySet()) {
        String data = e.getValue();
        if (data.equalsIgnoreCase(APP_EXE) || data.equalsIgnoreCase("mvsedit.exe"))
          Reg.deleteValue(key, e.getKey());
      }
    }
  }

  private static void bestEffort(String what, IoAction action) {
    try {
      action.run();
    } catch (Exception e) {
      System.err.println("Windows " + what + ": " + e.getMessage());
    }
  }

  private interface IoAction {
    void run() throws IOException;
  }
}
