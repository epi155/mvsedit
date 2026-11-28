package mvsedit.install;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thin wrapper over {@code reg.exe} (Windows only).
 *
 * <p>{@code ProcessBuilder} is not enough for every value: Java's legacy
 * Windows quoting (the default on Java 11) leaves an argument that begins and
 * ends with a double quote untouched and does not escape an embedded quote, so
 * {@code "C:\...\mvsedit.bat" "%1"} reached {@code reg.exe} as two arguments
 * and the command failed with {@code ERROR: Invalid syntax}. Values that
 * contain a double quote therefore travel through
 * {@code cmd.exe /d /s /c}: the line is quoted for the {@code /s} rule (cmd
 * strips the first and last quote) and the embedded quotes are backslash
 * escaped for the CRT parser of {@code reg.exe}. Plain values (PATH, key
 * names) still go straight to {@code reg.exe}, because a {@code cmd.exe} hop
 * would expand any {@code %VAR%} they contain.
 */
public final class Reg {
  private static final String CMD_SPECIAL = "&|<>()^";

  private Reg() {}

  /** Default value of a key, or {@code null} when it is absent or unreadable. */
  public static String queryDefault(String key) {
    return queryValue(key, "/ve");
  }

  /** Named value of a key, or {@code null} when it is absent or unreadable. */
  public static String query(String key, String valueName) {
    return queryValue(key, "/v", valueName);
  }

  public static void add(String key, String valueName, String type, String data) throws IOException {
    run(Arrays.asList("add", key, "/v", valueName, "/t", type, "/d", data, "/f"));
  }

  public static void setDefault(String key, String data) throws IOException {
    run(Arrays.asList("add", key, "/ve", "/d", data, "/f"));
  }

  /** Deletes a key and its tree; {@code false} when it did not exist. */
  public static boolean deleteKey(String key) {
    return runQuiet(Arrays.asList("delete", key, "/f"));
  }

  /** Deletes the default value of a key, keeping the key; {@code false} when absent. */
  public static boolean deleteDefault(String key) {
    return runQuiet(Arrays.asList("delete", key, "/ve", "/f"));
  }

  /** Deletes a named value; {@code false} when it did not exist. */
  public static boolean deleteValue(String key, String valueName) {
    return runQuiet(Arrays.asList("delete", key, "/v", valueName, "/f"));
  }

  /**
   * All named values of a key as name → data (the default value is skipped).
   * An absent or unreadable key gives an empty map: the callers only use it for
   * best-effort cleanups.
   */
  public static Map<String, String> listValues(String key) {
    try {
      Process p = start(Arrays.asList("query", key));
      StringBuilder sb = new StringBuilder();
      try (BufferedReader r = new BufferedReader(
          new InputStreamReader(p.getInputStream(), Charset.defaultCharset()))) {
        String line;
        while ((line = r.readLine()) != null) sb.append(line).append('\n');
      }
      p.waitFor();
      return parseValues(sb.toString());
    } catch (Exception e) {
      return Map.of();
    }
  }

  /** Parses {@code reg query} output (pure); multi-line data is not expected. */
  static Map<String, String> parseValues(String out) {
    Map<String, String> values = new LinkedHashMap<>();
    for (String l : out.split("\\R")) {
      String t = l.trim();
      if (!t.contains("REG_")) continue;
      String[] parts = t.split("\\s{2,}");
      if (parts.length < 2) continue;
      String name = parts[0];
      if (name.equals("(Default)")) continue;
      String data = parts.length >= 3 ? parts[parts.length - 1].trim() : "";
      values.put(name, data);
    }
    return values;
  }

  private static void run(List<String> args) throws IOException {
    Process p = start(args);
    String out;
    try (BufferedReader r = new BufferedReader(
        new InputStreamReader(p.getInputStream(), Charset.defaultCharset()))) {
      StringBuilder sb = new StringBuilder();
      String line;
      while ((line = r.readLine()) != null) sb.append(line).append('\n');
      out = sb.toString().trim();
    }
    int code;
    try {
      code = p.waitFor();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      p.destroy();
      throw new IOException("reg interrupted: reg " + String.join(" ", args), e);
    }
    // Keep the output: reg.exe explains what went wrong (invalid syntax,
    // access denied, ...) and without it the IOException told nothing.
    if (code != 0)
      throw new IOException("reg failed (" + code + "): "
          + (out.isEmpty() ? "no output" : out) + " [reg " + String.join(" ", args) + "]");
  }

  private static boolean runQuiet(List<String> args) {
    try {
      Process p = start(args);
      // Drain the output so that a chatty reg.exe cannot block on a full pipe.
      try (BufferedReader r = new BufferedReader(
          new InputStreamReader(p.getInputStream(), Charset.defaultCharset()))) {
        while (r.readLine() != null) { /* discard */ }
      }
      return p.waitFor() == 0;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    } catch (Exception e) {
      return false;
    }
  }

  private static Process start(List<String> args) throws IOException {
    return new ProcessBuilder(process(args)).redirectErrorStream(true).start();
  }

  private static String queryValue(String key, String... selector) {
    List<String> args = new ArrayList<>();
    args.add("query");
    args.add(key);
    args.addAll(Arrays.asList(selector));
    try {
      Process p = start(args);
      String out;
      try (BufferedReader r = new BufferedReader(
          new InputStreamReader(p.getInputStream(), Charset.defaultCharset()))) {
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line).append('\n');
        out = sb.toString();
      }
      p.waitFor();
      // "    <name>    <type>    <data>" (and "    (Default)    REG_SZ    data"
      // with /ve); the first line only echoes the key.
      for (String l : out.split("\\R")) {
        String t = l.trim();
        if (!t.contains("REG_")) continue;
        String[] parts = t.split("\\s{2,}");
        if (parts.length >= 3) return parts[parts.length - 1].trim();
      }
      return null;
    } catch (Exception e) {
      return null;
    }
  }

  // ---- command line construction (pure, headless-testable) ----

  /**
   * The full {@code ProcessBuilder} argv for {@code reg <args>}: either
   * {@code reg} itself, or {@code cmd.exe /d /s /c <one string>} when an
   * argument contains a double quote.
   */
  static List<String> process(List<String> args) {
    List<String> cmd = new ArrayList<>();
    if (!needsShell(args)) {
      cmd.add("reg");
      cmd.addAll(args);
      return cmd;
    }
    cmd.add("cmd.exe");
    cmd.add("/d"); // no AutoRun commands
    cmd.add("/s"); // the /s rule: strip the first and the last quote
    cmd.add("/c");
    cmd.add(shellCommandLine(args));
    return cmd;
  }

  /** True when an argument carries a double quote that Java would not escape. */
  static boolean needsShell(List<String> args) {
    for (int i = 1; i < args.size(); i++)
      if (args.get(i).indexOf('"') >= 0) return true;
    return false;
  }

  /**
   * The single argument after {@code cmd /d /s /c}. It starts and ends with a
   * double quote on purpose: Java's legacy quoting then appends it verbatim,
   * and {@code /s} removes exactly those two quotes before cmd parses it.
   */
  static String shellCommandLine(List<String> args) {
    StringBuilder inner = new StringBuilder("reg");
    for (String a : args) inner.append(' ').append(shellQuote(a));
    // Metacharacters are escaped on the inner line only: /s removes the outer
    // quotes before cmd parses it, so they never take part in the quoting.
    return "\"" + escapeCmd(inner.toString()) + "\"";
  }

  /**
   * Quotes one argument for the CRT parser of {@code reg.exe} while it travels
   * through {@code cmd.exe}: the argument is wrapped in quotes and every
   * embedded quote gets the backslash the CRT parser turns back into a literal
   * quote ({@code \"}).
   */
  static String shellQuote(String arg) {
    StringBuilder out = new StringBuilder(arg.length() + 8).append('"');
    int i = 0;
    int n = arg.length();
    while (i < n) {
      char c = arg.charAt(i);
      if (c == '\\') {
        int count = 0;
        while (i < n && arg.charAt(i) == '\\') { count++; i++; }
        if (i < n && arg.charAt(i) == '"') {
          // 2n backslashes + \" : the CRT parser keeps n backslashes and one
          // literal quote, without ending the argument.
          for (int k = 0; k < 2 * count; k++) out.append('\\');
          out.append("\\\"");
          i++;
        } else {
          for (int k = 0; k < count; k++) out.append('\\');
        }
      } else if (c == '"') {
        out.append("\\\"");
        i++;
      } else {
        out.append(c);
        i++;
      }
    }
    // Backslashes right before the closing quote would escape it for the CRT
    // parser and swallow the quote: double that run to keep it.
    int tail = 0;
    for (int k = out.length() - 1; k >= 0 && out.charAt(k) == '\\'; k--) tail++;
    for (int k = 0; k < tail; k++) out.append('\\');
    return out.append('"').toString();
  }

  /**
   * Prefixes the cmd metacharacters ({@code & | < > ( ) ^}) with a caret while
   * cmd sees them outside a quoted region. cmd has no backslash escape, so
   * every {@code "} toggles the quoted state exactly as it does for cmd;
   * inside a quoted region a caret would stay literal and is not added.
   */
  static String escapeCmd(String line) {
    StringBuilder out = new StringBuilder(line.length() + 8);
    boolean quoted = false;
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == '"') {
        quoted = !quoted;
        out.append(c);
        continue;
      }
      if (!quoted && CMD_SPECIAL.indexOf(c) >= 0) out.append('^');
      out.append(c);
    }
    return out.toString();
  }
}
