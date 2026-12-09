package mvsedit.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Temporanei con nomi lunghi e fsync best effort. */
class FileAttributesTest {

  @Test void aLongTargetNameStillGetsAShortTempPrefix(@TempDir Path dir) throws Exception {
    String name = "x".repeat(240) + ".txt";
    Path target = dir.resolve(name);
    Path tmp = FileAttributes.tempFile(target);
    try {
      String tmpName = tmp.getFileName().toString();
      assertTrue(tmpName.getBytes(StandardCharsets.UTF_8).length < 255, tmpName);
      assertTrue(tmpName.endsWith(".tmp"), tmpName);
      assertTrue(tmpName.startsWith(".xxx"), tmpName);
      assertTrue(Files.exists(tmp));
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  @Test void aLongNameCanBeSavedAndReadBack(@TempDir Path dir) throws Exception {
    Path target = dir.resolve("y".repeat(240) + ".txt");
    AtomicFile.write(target, "hello".getBytes(StandardCharsets.UTF_8));
    assertEquals("hello", Files.readString(target));
  }

  @Test void forceHelpersAreBestEffortAndDoNotThrow(@TempDir Path dir) throws Exception {
    Path f = dir.resolve("data.txt");
    Files.writeString(f, "x");
    FileAttributes.force(f);
    FileAttributes.forceDirectory(f);
    FileAttributes.force(null);
    FileAttributes.forceDirectory(null);
  }
}
