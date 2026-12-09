package mvsedit.install;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The Linux .desktop entry: name, comment and the absolute launcher path. */
class DesktopEntryTest {
  @Test
  void theEntryUsesTheRequestedNameAndAnAbsoluteExec() {
    String s = DesktopEntry.render(Path.of("/home/u/.local/bin/mvsedit"), false);
    assertTrue(s.contains("Name=ISPF Edit\n"), s);
    assertTrue(s.contains("Comment=ISPF/PDF Editor\n"), s);
    assertTrue(s.contains("Exec=/home/u/.local/bin/mvsedit %F\n"), s);
    assertTrue(s.contains("Icon=ispf-e-128\n"), s);
  }

  @Test
  void txtIsAddedOnlyWhenRequested() {
    Path exec = Path.of("/opt/mvsedit/bin/mvsedit");
    String without = DesktopEntry.render(exec, false);
    assertTrue(without.contains(
        "MimeType=text/x-cobol;text/x-rexx;text/x-jcl;text/x-bms;\n"), without);
    assertFalse(without.contains("text/plain"));
    String with = DesktopEntry.render(exec, true);
    assertTrue(with.contains(
        "MimeType=text/x-cobol;text/x-rexx;text/x-jcl;text/x-bms;text/plain;\n"), with);
  }

  @Test
  void aPathWithSpacesIsQuoted() {
    Path exec = Path.of("/home/me/My Apps/mvsedit");
    assertEquals("\"/home/me/My Apps/mvsedit\"", DesktopEntry.execCommand(exec));
    assertTrue(DesktopEntry.render(exec, false)
        .contains("Exec=\"/home/me/My Apps/mvsedit\" %F"));
  }

  @Test
  void aPlainPathStaysUnquoted() {
    assertEquals("/usr/local/bin/mvsedit",
        DesktopEntry.execCommand(Path.of("/usr/local/bin/mvsedit")));
  }

  @Test
  void aLiteralPercentIsEscapedNotAFieldCode() {
    assertEquals("/opt/100%%/mvsedit",
        DesktopEntry.execCommand(Path.of("/opt/100%/mvsedit")));
    assertEquals("\"/home/a b/50%%/mvsedit\"",
        DesktopEntry.execCommand(Path.of("/home/a b/50%/mvsedit")));
    assertTrue(DesktopEntry.render(Path.of("/opt/100%/mvsedit"), false)
        .contains("Exec=/opt/100%%/mvsedit %F"));
  }
}
