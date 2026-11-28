package mvsedit.install;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The reg.exe invocation is built by hand: these tests pin down the command
 * line without a Windows machine. The quoting rules are those of the MS CRT
 * parser (reg.exe) and of cmd.exe.
 */
class RegTest {
  private static final String KEY = "HKCU\\Software\\Classes\\mvsedit\\shell\\open\\command";
  private static final String BAT = "C:\\Users\\Uxxxxx\\AppData\\Local\\mvsedit\\bin\\mvsedit.bat";
  private static final String COMMAND = "\"" + BAT + "\" \"%1\"";

  @Test void plainValuesGoStraightToReg() {
    List<String> cmd = Reg.process(Arrays.asList("add", "HKCU\\Environment", "/v", "Path",
        "/t", "REG_EXPAND_SZ", "/d", "%USERPROFILE%\\bin", "/f"));
    assertEquals("reg", cmd.get(0));
    assertFalse(cmd.contains("cmd.exe"));
    // no cmd.exe hop: %USERPROFILE% must not be expanded
    assertEquals("%USERPROFILE%\\bin", cmd.get(cmd.size() - 2));
  }

  @Test void quotedValueGoesThroughCmdExe() {
    List<String> cmd = Reg.process(Arrays.asList("add", KEY, "/ve", "/d", COMMAND, "/f"));
    assertEquals(Arrays.asList("cmd.exe", "/d", "/s", "/c"), cmd.subList(0, 4));
    assertEquals(5, cmd.size(), "the whole reg command is ONE argument");
    String line = cmd.get(4);
    assertTrue(line.startsWith("\""), line);
    assertTrue(line.endsWith("\""), line);
    assertTrue(line.contains("\"\\\"" + BAT + "\\\" \\\"%1\\\"\""), line);
    assertTrue(line.contains(" \"/f\""), line);
  }

  @Test void cmdExeSeesTheExpectedRegArgv() {
    List<String> cmd = Reg.process(Arrays.asList("add", KEY, "/ve", "/d", COMMAND, "/f"));
    String line = cmd.get(4);
    // cmd /s strips the first and the last quote; the rest is untouched apart
    // from the caret escapes. reg.exe then parses it with the CRT rules.
    List<String> argv = crtTokens(line.substring(1, line.length() - 1));
    assertEquals(Arrays.asList("reg", "add", KEY, "/ve", "/d", COMMAND, "/f"), argv);
  }

  @Test void defaultIconKeepsItsQuotesAndSuffix() {
    String data = "\"C:\\Program Files\\mvsedit\\mvsedit.ico\",0";
    List<String> cmd = Reg.process(Arrays.asList("add", KEY + "\\DefaultIcon", "/ve", "/d", data, "/f"));
    String line = cmd.get(4);
    List<String> argv = crtTokens(line.substring(1, line.length() - 1));
    assertEquals(data, argv.get(argv.size() - 2));
  }

  @Test void spaceInTheKeyAndTrailingBackslashSurvive() {
    String key = "HKCU\\Software\\Classes\\.cbl";
    String data = "C:\\dir with space\\";
    List<String> cmd = Reg.process(Arrays.asList("add", key, "/ve", "/d", data, "/f"));
    assertEquals("reg", cmd.get(0));
    assertEquals(key, cmd.get(2));
    assertEquals(data, cmd.get(cmd.size() - 2));
  }

  @Test void shellQuoteWrapsAndEscapesEmbeddedQuotes() {
    assertEquals("\"\\\"" + BAT + "\\\" \\\"%1\\\"\"", Reg.shellQuote(COMMAND));
  }

  @Test void shellQuoteKeepsATrailingBackslash() {
    String data = "\"C:\\dir with space\\\"";
    assertEquals(data, crtTokens(Reg.shellQuote(data)).get(0));
    String plain = "C:\\dir with space\\";
    assertEquals(plain, crtTokens(Reg.shellQuote(plain)).get(0));
  }

  @Test void metacharactersAreCaretEscapedOutsideQuotesOnly() {
    assertEquals("a^&b^|c^<d^>e^(f^)g^^h", Reg.escapeCmd("a&b|c<d>e(f)g^h"));
    assertEquals("\"a&b\" c^&d", Reg.escapeCmd("\"a&b\" c&d"));
  }

  @Test void aKeyOrValueInsideQuotesNeedsNoCaretEscape() {
    String key = "HKCU\\Software\\Classes\\we&ird";
    List<String> cmd = Reg.process(Arrays.asList("add", key, "/ve", "/d", COMMAND, "/f"));
    String line = cmd.get(4);
    // Every argument is quoted for reg.exe, so cmd sees the & inside a quote
    // region and must not escape it (a caret there would stay literal).
    assertTrue(line.contains("we&ird"), line);
    assertFalse(line.contains("we^&ird"), line);
    assertEquals(key, crtTokens(line.substring(1, line.length() - 1)).get(2));
  }

  @Test void metacharactersOfAnEscapedQuoteRegionAreCaretEscaped() {    // The backslash-escaped quotes of the command value toggle cmd's quote
    // state, so this & sits outside a quoted region for cmd: it needs a caret,
    // and reg.exe must still receive the plain path.
    String bat = "C:\\a&b\\mvsedit.bat";
    String data = "\"" + bat + "\" \"%1\"";
    List<String> cmd = Reg.process(Arrays.asList("add", KEY, "/ve", "/d", data, "/f"));
    String line = cmd.get(4);
    assertTrue(line.contains("a^&b"), line);
    List<String> argv = crtTokens(line.substring(1, line.length() - 1).replace("^", ""));
    assertEquals(data, argv.get(argv.size() - 2));
  }

  @Test void parseValuesReadsNamesAndKeepsEmptyData() {
    String out = "\r\n"
        + "HKEY_CURRENT_USER\\...\\FileExts\\.cbl\\OpenWithList\r\n"
        + "    MRUList    REG_SZ    ba\r\n"
        + "    a    REG_SZ    mvsedit.bat\r\n"
        + "    b    REG_SZ    notepad.exe\r\n"
        + "    (Default)    REG_SZ    ignored\r\n"
        + "    empty    REG_SZ    \r\n";
    Map<String, String> v = Reg.parseValues(out);
    assertEquals("ba", v.get("MRUList"));
    assertEquals("mvsedit.bat", v.get("a"));
    assertEquals("notepad.exe", v.get("b"));
    assertEquals("", v.get("empty"));
    assertFalse(v.containsKey("(Default)"));
  }

  /**
   * Tokenizes a command line the way the Microsoft CRT does, so that a test
   * can prove the argv reg.exe really receives. Backslashes are literal
   * unless they precede a quote: 2n backslashes + quote keep n backslashes and
   * toggle quoting, 2n+1 keep n and insert a literal quote.
   */
  private static List<String> crtTokens(String s) {
    List<String> out = new ArrayList<>();
    StringBuilder cur = new StringBuilder();
    boolean quoted = false;
    boolean any = false;
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '\\') {
        int n = 0;
        while (i < s.length() && s.charAt(i) == '\\') { n++; i++; }
        if (i < s.length() && s.charAt(i) == '"') {
          for (int k = 0; k < n / 2; k++) cur.append('\\');
          if (n % 2 == 0) quoted = !quoted;
          else { cur.append('"'); any = true; }
        } else {
          for (int k = 0; k < n; k++) cur.append('\\');
          i--; // the loop increment consumes the next character
          any = true;
        }
      } else if (c == '"') {
        quoted = !quoted;
        any = true;
      } else if (!quoted && (c == ' ' || c == '\t')) {
        if (any) { out.add(cur.toString()); cur.setLength(0); any = false; }
      } else {
        cur.append(c);
        any = true;
      }
    }
    if (any) out.add(cur.toString());
    return out;
  }
}
