package mvsedit.edit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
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
    try (var s = Files.list(dir)) {
      assertTrue(s.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")),
          "atomic publish must not leave a temp file");
    }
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

  @Test public void theHostIsRecordedInTheLockAndInThePublicKey() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    try {
      List<String> lock = Files.readAllLines(dir.resolve(a.id() + ".lock"));
      assertEquals(InstanceRegistry.MAGIC + " " + InstanceRegistry.VERSION + " " + a.host(),
          lock.get(0).trim());
      List<String> pub = Files.readAllLines(dir.resolve(a.id() + ".pub"));
      assertEquals(InstanceRegistry.MAGIC + " " + InstanceRegistry.VERSION + " " + a.host(),
          pub.get(0).trim());
      assertNotNull(pub.get(1)); // la chiave segue l'intestazione
      assertEquals(a.host(), InstanceRegistry.hostOfLock(dir.resolve(a.id() + ".lock")));
      assertEquals(a.host(), InstanceRegistry.hostOfPub(dir.resolve(a.id() + ".pub")));
    } finally {
      a.close();
    }
  }

  @Test public void aForeignInstanceIsNeverRemovedAndCountsAsAlive() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    try {
      // lock e chiave di un'altra macchina: nessun lock tenuto qui (liveness
      // non verificabile), quindi senza l'host verrebbero eliminati
      String foreign = "4242-abcdef";
      Path lock = dir.resolve(foreign + ".lock");
      Path pub = dir.resolve(foreign + ".pub");
      Files.writeString(lock, InstanceRegistry.MAGIC + " " + InstanceRegistry.VERSION
          + " another-host\n", StandardCharsets.US_ASCII);
      Files.writeString(pub, InstanceRegistry.MAGIC + " " + InstanceRegistry.VERSION
          + " another-host\nRkVZ\n", StandardCharsets.US_ASCII);

      List<String> alive = a.aliveIds();
      assertTrue(alive.contains(foreign));
      assertTrue(Files.exists(lock));
      assertTrue(Files.exists(pub));
      assertEquals("RkVZ", a.publicKeyB64(foreign));
    } finally {
      a.close();
    }
  }

  @Test public void aDeadLocalInstanceIsRemovedWithItsKey() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    try {
      String dead = "4343-beef";
      Path lock = dir.resolve(dead + ".lock");
      Path pub = dir.resolve(dead + ".pub");
      Files.writeString(lock, InstanceRegistry.MAGIC + " " + InstanceRegistry.VERSION
          + " " + a.host() + "\n", StandardCharsets.US_ASCII);
      Files.writeString(pub, InstanceRegistry.MAGIC + " " + InstanceRegistry.VERSION
          + " " + a.host() + "\nRkVB\n", StandardCharsets.US_ASCII);

      assertFalse(a.aliveIds().contains(dead));
      assertFalse(Files.exists(lock));
      assertFalse(Files.exists(pub));
    } finally {
      a.close();
    }
  }

  @Test public void aLegacyPublicKeyWithoutHeaderIsStillReadable() throws Exception {
    InstanceRegistry a = InstanceRegistry.open(dir);
    try {
      String other = "4545-cafe";
      // lock legacy vuoto: nessuna intestazione, quindi host locale
      Files.writeString(dir.resolve(other + ".lock"), "", StandardCharsets.US_ASCII);
      Files.writeString(dir.resolve(other + ".pub"), "TE9WRUxF\n", StandardCharsets.US_ASCII);
      assertEquals("TE9WRUxF", a.publicKeyB64(other));
    } finally {
      a.close();
    }
  }
}
