package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Il ripiego all'avvio non deve mai legare un buffer vuoto a un file esistente. */
class StartupPolicyTest {
  private static final Path FILE = Path.of("/tmp/example.txt");

  @Test void anExistingFileIsNeverBoundToTheFallback() {
    assertNull(StartupPolicy.fallbackPath(FILE, true, true));
  }

  @Test void aFileThatAppearsDuringTheOpenIsNotBound() {
    assertNull(StartupPolicy.fallbackPath(FILE, false, true));
  }

  @Test void aStillMissingFileStaysBoundSoSaveCreatesIt() {
    assertEquals(FILE, StartupPolicy.fallbackPath(FILE, false, false));
  }

  @Test void noPathMeansNoBinding() {
    assertNull(StartupPolicy.fallbackPath(null, false, false));
    assertNull(StartupPolicy.fallbackPath(null, true, true));
  }
}
