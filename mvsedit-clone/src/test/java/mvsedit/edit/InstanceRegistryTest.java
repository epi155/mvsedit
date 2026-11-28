package mvsedit.edit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class InstanceRegistryTest {
  @TempDir Path dir;

  @Test public void openRegistersAndSeesOtherInstances() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    InstanceRegistry b = InstanceRegistry.open(dir);
    try {
      assertNotEquals(a.id(), b.id());
      assertTrue(a.aliveIds().contains(a.id()));
      assertTrue(a.aliveIds().contains(b.id()));
      assertTrue(b.aliveIds().contains(a.id()));
      assertFalse(a.host().isEmpty());
    } finally {
      b.close();
      a.close();
    }
  }

  @Test public void publicKeysArePublishedAndRemoved() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    InstanceRegistry b = InstanceRegistry.open(dir);
    String aid = a.id(), bid = b.id();
    assertTrue(Files.exists(dir.resolve(aid + ".pub")));
    assertNotNull(a.publicKeyB64());
    assertEquals(a.publicKeyB64(), b.publicKeyB64(aid));
    b.close();
    assertFalse(Files.exists(dir.resolve(bid + ".pub")));
    assertNull(a.publicKeyB64(bid));
    a.close();
  }

  @Test public void closeReleasesTheLockAndRemovesTheFile() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    InstanceRegistry b = InstanceRegistry.open(dir);
    String bid = b.id();
    b.close();
    assertFalse(Files.exists(dir.resolve(bid + ".lock")));
    List<String> alive = a.aliveIds();
    assertTrue(alive.contains(a.id()));
    assertFalse(alive.contains(bid));
    a.close();
  }

  @Test public void aDeadInstanceFileIsRemovedByScan() throws Exception {
    Path stale = dir.resolve("123-dead.lock");
    Files.write(stale, new byte[0]);
    InstanceRegistry a = InstanceRegistry.open(dir);
    try {
      List<String> alive = a.aliveIds();
      assertTrue(alive.contains(a.id()));
      assertFalse(alive.contains("123-dead"));
      assertFalse(Files.exists(stale));
    } finally {
      a.close();
    }
  }

  @Test public void closedRegistryDoesNotReportItselfAlive() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    a.close();
    assertFalse(a.aliveIds().contains(a.id()));
  }
}
