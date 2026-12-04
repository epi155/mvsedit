package mvsedit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class AppVersionTest {
  /** The About page must always have something to show, jar or classes. */
  @Test public void theVersionIsNeverBlank() {
    String v = AppVersion.value();
    assertNotNull(v);
    assertFalse(v.trim().isEmpty());
    assertEquals(v.trim(), v);
  }
}
