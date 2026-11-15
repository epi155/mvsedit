package mvsedit.install;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class WindowsPathUpdater implements PathUpdater {
  private static final String KEY = "HKCU\\Environment";

  @Override
  public void add(Path dir) throws IOException {
    String current = Reg.query(KEY, "Path");
    if (current != null && current.contains(dir.toString())) return;
    String newVal = (current == null || current.trim().isEmpty())
        ? dir.toString() : current + ";" + dir;
    Reg.add(KEY, "Path", "REG_EXPAND_SZ", newVal);
  }

  @Override
  public void remove(Path dir) throws IOException {
    String current = Reg.query(KEY, "Path");
    if (current == null) return;
    String target = dir.toString();
    List<String> parts = new ArrayList<>();
    for (String p : current.split(";")) {
      if (!p.trim().equals(target) && !p.trim().isEmpty()) parts.add(p.trim());
    }
    if (parts.isEmpty()) Reg.deleteValue(KEY, "Path");
    else Reg.add(KEY, "Path", "REG_EXPAND_SZ", String.join(";", parts));
  }
}
