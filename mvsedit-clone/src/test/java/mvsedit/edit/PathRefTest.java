package mvsedit.edit;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Risoluzione dei path digitati sulla command row (EDIT/VIEW). */
public class PathRefTest {

  private static Path home() {
    return Path.of(System.getProperty("user.home"));
  }

  @Test public void quotesAreRemovedOnlyWhenPaired() {
    assertEquals("a b.txt", PathRef.unquote("'a b.txt'"));
    assertEquals("a b.txt", PathRef.unquote("\"a b.txt\""));
    assertEquals("x", PathRef.unquote("  'x'  "));
    assertEquals("'x", PathRef.unquote("'x")); // non appaiati: restano
    assertEquals("x'", PathRef.unquote("x'"));
    assertEquals("", PathRef.unquote(""));
    assertEquals("", PathRef.unquote(null));
  }

  @Test public void aRelativePathStartsFromTheBase() {
    Path base = Path.of("/tmp", "base");
    assertEquals(base.resolve("file.txt"), PathRef.resolve("file.txt", base));
    assertEquals(base.resolve("my file.txt"), PathRef.resolve("'my file.txt'", base));
  }

  @Test public void absolutePathsAreNormalized() {
    Path base = Path.of("/tmp", "base");
    assertEquals(Path.of("/abs/f"), PathRef.resolve("/abs/f", base));
    assertEquals(base.resolve("b"), PathRef.resolve("a/../b", base));
  }

  @Test public void theHomeShorthandIsExpanded() {
    Path base = Path.of("/tmp", "base");
    assertEquals(home(), PathRef.resolve("~", base));
    assertEquals(home().resolve("docs/x"), PathRef.resolve("~/docs/x", base));
    assertNotEquals(base.resolve("~"), PathRef.resolve("~", base));
  }

  @Test public void emptyAndInvalidPathsAreNull() {
    Path base = Path.of("/tmp", "base");
    assertNull(PathRef.resolve("", base));
    assertNull(PathRef.resolve("   ", base));
    assertNull(PathRef.resolve("'   '", base));
    assertNull(PathRef.resolve("\u0000", base)); // NUL: InvalidPathException
  }

  @Test public void baseForIsTheFileDirectoryOrTheHome() {
    assertEquals(home(), PathRef.baseFor(null));
    assertEquals(Path.of("/tmp", "a"), PathRef.baseFor(Path.of("/tmp", "a", "f.txt")));
    // un path relativo viene reso assoluto prima di prendere la directory
    Path rel = PathRef.baseFor(Path.of("f.txt"));
    assertTrue(rel.isAbsolute());
  }
}
