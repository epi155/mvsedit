package mvsedit.install;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** mimeapps.list entries are removed exactly, without touching other programs. */
class LinuxAssociationManagerTest {
  @Test
  void removeMimeAppsDeletesOnlyTheExactMvseditLines() {
    String c = "[Default Applications]\n"
        + "text/x-cobol=mvsedit.desktop\n"
        + "text/plain=gedit.desktop\n"
        + "text/x-cobol=mvsedit.desktop.old\n"
        + "text/x-rexx=mvsedit.desktop\r\n"
        + "[Added Associations]\n"
        + "text/x-jcl=mvsedit.desktop\n"
        + "text/x-bms=other.desktop;\n";
    String out = LinuxAssociationManager.removeMimeApps(c);
    assertFalse(out.contains("text/x-cobol=mvsedit.desktop\n"), out);
    assertFalse(out.contains("text/x-rexx=mvsedit.desktop\r\n"), out);
    assertFalse(out.contains("text/x-jcl=mvsedit.desktop\n"), out);
    assertTrue(out.contains("text/plain=gedit.desktop\n"), out);
    assertTrue(out.contains("text/x-cobol=mvsedit.desktop.old\n"), out);
    assertTrue(out.contains("text/x-bms=other.desktop;\n"), out);
    assertTrue(out.contains("[Default Applications]\n"), out);
    assertTrue(out.contains("[Added Associations]\n"), out);
  }

  @Test
  void removeMimeAppsKeepsTheLastLineWithoutANewline() {
    assertEquals("[Default Applications]\ntext/plain=gedit.desktop",
        LinuxAssociationManager.removeMimeApps(
            "[Default Applications]\ntext/plain=gedit.desktop"));
    assertEquals("[Default Applications]\n",
        LinuxAssociationManager.removeMimeApps(
            "[Default Applications]\ntext/x-cobol=mvsedit.desktop\n"));
  }

  @Test
  void removeMimeAppsOnAFileWithoutEntriesChangesNothing() {
    String c = "[Default Applications]\ntext/plain=gedit.desktop\n";
    assertEquals(c, LinuxAssociationManager.removeMimeApps(c));
  }
}
