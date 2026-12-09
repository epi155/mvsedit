package mvsedit.install;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The shell PATH block is quoted, idempotent and removed exactly. */
class ShellProfileTest {
  private static final Path DIR = Path.of("/home/me/My $Apps/bin");

  @Test void theBlockQuotesTheDirectoryForTheShell() {
    String b = ShellProfile.block(DIR);
    assertTrue(b.contains("mvsedit_bin='/home/me/My $Apps/bin'"), b);
    assertTrue(b.contains("case \":$PATH:\" in"), b);
    assertTrue(b.contains("*\":$mvsedit_bin:\"*)"), b);
    assertTrue(b.contains("export PATH=\"$mvsedit_bin:$PATH\""), b);
    assertTrue(b.contains(ShellProfile.END), b);
  }

  @Test void anApostropheIsQuotedWithThePosixSequence() {
    assertEquals("'a'\\''b'", ShellProfile.quote("a'b"));
  }

  @Test void addIsIdempotentAndKeepsTheRestOfTheProfile() {
    String before = "export EDITOR=vi\n";
    String once = ShellProfile.add(before, DIR);
    assertTrue(once.startsWith(before), once);
    assertEquals(once, ShellProfile.add(once, DIR));
  }

  @Test void aBlockForAnotherDirectoryIsReplaced() {
    String c = ShellProfile.add("x\n", DIR);
    Path other = Path.of("/opt/other/bin");
    String moved = ShellProfile.add(c, other);
    assertTrue(moved.contains(ShellProfile.quote(other.toString())), moved);
    assertFalse(moved.contains(ShellProfile.quote(DIR.toString())), moved);
    assertEquals(1, count(moved, ShellProfile.START), moved);
  }

  @Test void removeDeletesOnlyTheMatchingBlock() {
    String c = "before\n" + ShellProfile.block(DIR) + "after\n";
    String removed = ShellProfile.remove(c, DIR);
    assertEquals("before\nafter\n", removed);
    // un blocco per un altro percorso resta
    String other = ShellProfile.block(Path.of("/opt/other/bin"));
    assertEquals("before\n" + other + "after\n",
        ShellProfile.remove("before\n" + other + "after\n", DIR));
  }

  @Test void removeUnderstandsTheLegacyBlockWithoutAnEndMarker() {
    String legacy = "\n# mvsedit-bin\n"
        + "case \":$PATH:\" in\n"
        + "  *\":/home/me/My $Apps/bin:\"*) ;;\n"
        + "  *) export PATH=\"/home/me/My $Apps/bin:$PATH\" ;;\n"
        + "esac\n";
    assertEquals("before\nafter\n",
        ShellProfile.remove("before\n" + legacy + "after\n", DIR));
  }

  @Test void aCommentThatMerelyStartsWithTheMarkerIsNotABlock() {
    String c = "# mvsedit-bin-not-ours\nexport X=1\n";
    assertEquals(c, ShellProfile.remove(c, DIR));
    assertEquals(c, ShellProfile.add(c, DIR).substring(0, c.length()));
  }

  private static int count(String s, String line) {
    int n = 0;
    for (String l : s.split("\n", -1)) if (l.equals(line)) n++;
    return n;
  }
}
