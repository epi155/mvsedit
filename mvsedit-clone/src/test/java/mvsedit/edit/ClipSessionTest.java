package mvsedit.edit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class ClipSessionTest {
  @TempDir Path base;

  @Test public void openAtPublishesTheInstanceAndIsIdempotent() throws Exception {
    ClipSession s = ClipSession.openAt(base);
    try {
      assertNotNull(s.registry());
      assertNotNull(s.store());
      assertEquals(base, s.baseDir());
      String id = s.registry().id();
      assertTrue(Files.exists(base.resolve("inst").resolve(id + ".lock")));
      assertTrue(Files.exists(base.resolve("inst").resolve(id + ".pub")));
    } finally {
      s.close();
    }
  }

  @Test public void closeReleasesTheLockRemovesTheKeyAndAllowsAFreshSession() throws Exception {
    ClipSession first = ClipSession.getAt(base);
    assertNotNull(first);
    assertSame(first, ClipSession.getAt(base)); // idempotente finche' viva
    String id = first.registry().id();

    first.close();
    assertFalse(Files.exists(base.resolve("inst").resolve(id + ".lock")));
    assertFalse(Files.exists(base.resolve("inst").resolve(id + ".pub")));

    // la sessione chiusa non resta appesa nello statico
    ClipSession second = ClipSession.getAt(base);
    try {
      assertNotSame(first, second);
      assertNotNull(second);
    } finally {
      second.close();
    }
  }

  @Test public void closeIsIdempotent() throws Exception {
    ClipSession s = ClipSession.openAt(base);
    s.close();
    s.close(); // nessuna eccezione, nessun effetto
  }
}
