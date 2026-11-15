package mvsedit.edit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Named internal clipboard buffers, one small UTF-8 file each, shared by every
 * window of the application (separate JVMs). Default directory: ~/.mvsedit/clip.
 * Writes are atomic (temp file + move) so a peer window never reads a partial
 * buffer. The directory is injectable, so the class is headless-testable.
 */
public final class ClipStore {
  public static final String DEFAULT_NAME = "DEFAULT";
  private static final String MAGIC = "ISRCLIP";
  private static final int MAX_NAME = 32;

  private final Path dir;

  public ClipStore(Path dir) { this.dir = dir; }

  /** Shared store under the user home, used by the running app. */
  public static ClipStore defaultStore() {
    String home = System.getProperty("user.home", ".");
    return new ClipStore(Path.of(home, ".mvsedit", "clip"));
  }

  /** Uppercase, trimmed buffer name; empty becomes {@link #DEFAULT_NAME}. */
  public static String normalize(String name) {
    String n = name == null ? "" : name.trim().toUpperCase();
    return n.isEmpty() ? DEFAULT_NAME : n;
  }

  /** Valid buffer names: 1..32 chars of A-Z 0-9 _ . - */
  public static boolean valid(String name) {
    String n = normalize(name);
    return n.length() <= MAX_NAME && n.matches("[A-Z0-9_.-]+");
  }

  private Path fileFor(String name) { return dir.resolve(normalize(name) + ".clip"); }

  public boolean exists(String name) { return Files.isRegularFile(fileFor(name)); }

  /** Save lines into the named buffer (atomic). */
  public void save(String name, List<String> lines) throws IOException {
    if (!valid(name)) throw new IllegalArgumentException("Invalid buffer name '" + name + "'");
    List<String> rows = lines == null ? new ArrayList<>() : lines;
    StringBuilder sb = new StringBuilder();
    sb.append(MAGIC).append(' ').append(rows.size()).append('\n');
    for (String s : rows) {
      // one record per line: never let an embedded break split a row
      String t = s == null ? "" : s.replace('\n', ' ').replace('\r', ' ');
      sb.append(t).append('\n');
    }
    Files.createDirectories(dir);
    Path tmp = Files.createTempFile(dir, ".clip", ".tmp");
    Files.write(tmp, sb.toString().getBytes(StandardCharsets.UTF_8));
    try {
      Files.move(tmp, fileFor(name), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (Exception e) {
      Files.move(tmp, fileFor(name), StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /** @return stored lines in order, or an empty list when the buffer is absent. */
  public List<String> load(String name) throws IOException {
    Path p = fileFor(name);
    if (!Files.isRegularFile(p)) return new ArrayList<>();
    List<String> raw = Files.readAllLines(p, StandardCharsets.UTF_8);
    if (raw.isEmpty()) return new ArrayList<>();
    String head = raw.get(0);
    int count = -1;
    if (head.startsWith(MAGIC + " ")) {
      try { count = Integer.parseInt(head.substring(MAGIC.length() + 1).trim()); }
      catch (NumberFormatException ignored) { count = -1; }
    }
    if (count < 0) return new ArrayList<>(raw); // tolerate foreign/plain files
    List<String> out = new ArrayList<>();
    for (int i = 1; i < raw.size() && out.size() < count; i++) out.add(raw.get(i));
    return out;
  }
}
