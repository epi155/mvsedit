package mvsedit.io.disk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Priorita' della cartella di swap: --swap-dir, MVSEDIT_SWAP_DIR, default. */
class SwapLocationTest {

  @Test void cliWinsOverEnvAndDefault(@TempDir Path cli, @TempDir Path env, @TempDir Path def) {
    SwapLocation.Choice c = SwapLocation.pick(cli, env.toString(), def);
    assertEquals(cli.toAbsolutePath().normalize(), c.dir);
    assertNull(c.warning);
  }

  @Test void envUsedWithoutCli(@TempDir Path env, @TempDir Path def) {
    SwapLocation.Choice c = SwapLocation.pick(null, env.toString(), def);
    assertEquals(env.toAbsolutePath().normalize(), c.dir);
    assertNull(c.warning);
  }

  @Test void missingEnvDirIsIgnoredWithAWarning(@TempDir Path def) {
    Path missing = def.resolve("not-there");
    SwapLocation.Choice c = SwapLocation.pick(null, missing.toString(), def);
    assertEquals(def, c.dir);
    assertNotNull(c.warning);
    assertTrue(c.warning.contains(SwapLocation.ENV), c.warning);
    assertTrue(c.warning.contains("not-there"), c.warning);
  }

  @Test void aFileIsNotAValidSwapDir(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("plain.txt");
    Files.write(file, new byte[0]);
    SwapLocation.Choice c = SwapLocation.pick(null, file.toString(), dir);
    assertEquals(dir, c.dir);
    assertNotNull(c.warning);
    assertFalse(SwapLocation.usable(file));
    assertTrue(SwapLocation.usable(dir));
  }

  @Test void blankEnvIsIgnoredSilently(@TempDir Path def) {
    assertNull(SwapLocation.pick(null, "   ", def).warning);
    assertEquals(def, SwapLocation.pick(null, "   ", def).dir);
    assertNull(SwapLocation.pick(null, null, def).warning);
    assertEquals(def, SwapLocation.pick(null, null, def).dir);
  }

  @Test void defaultIsTheTmpDirWhenItIsOnDisk(@TempDir Path tmp, @TempDir Path home) {
    assertEquals(tmp.toAbsolutePath().normalize(),
        SwapLocation.chooseDefault(tmp, "ext4", home));
    assertEquals(tmp.toAbsolutePath().normalize(),
        SwapLocation.chooseDefault(tmp, null, home)); // tipo ignoto = non RAM
  }

  @Test void aRamBackedTmpDirFallsBackToTheHome(@TempDir Path tmp, @TempDir Path home) {
    assertEquals(home, SwapLocation.chooseDefault(tmp, "tmpfs", home));
    assertEquals(home, SwapLocation.chooseDefault(tmp, "ramfs", home));
    assertEquals(home, SwapLocation.chooseDefault(tmp, "TMPFS", home));
    assertEquals(home, SwapLocation.chooseDefault(tmp, " tmpfs ", home));
    assertTrue(SwapLocation.ramBacked("tmpfs"));
    assertTrue(SwapLocation.ramBacked("RAMFS"));
    assertFalse(SwapLocation.ramBacked("ext4"));
    assertFalse(SwapLocation.ramBacked("overlay"));
    assertFalse(SwapLocation.ramBacked(null));
    assertFalse(SwapLocation.ramBacked(""));
  }

  @Test void anUnusableTmpDirFallsBackToTheHome(@TempDir Path tmp, @TempDir Path home)
      throws Exception {
    Path missing = tmp.resolve("not-there");
    assertEquals(home, SwapLocation.chooseDefault(missing, "ext4", home));
    Path file = tmp.resolve("plain.txt");
    Files.write(file, new byte[0]);
    assertEquals(home, SwapLocation.chooseDefault(file, "ext4", home));
    assertEquals(home, SwapLocation.chooseDefault(null, "ext4", home));
  }

  @Test void defaultDirIsAbsoluteAndEndsWithOurName() {
    Path d = SwapLocation.defaultDir();
    assertTrue(d.isAbsolute());
    assertTrue(d.endsWith(Path.of(".mvsedit", "swap")) || d.equals(Path.of(
        System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize()), d.toString());
    assertEquals(Path.of(System.getProperty("user.home", "."), ".mvsedit", "swap"),
        SwapLocation.homeDir());
  }

  @Test void storeTypeOfTheTempDirIsKnownHere() {
    String type = SwapLocation.storeType(Path.of(System.getProperty("java.io.tmpdir")));
    // non serve un valore preciso: o null (non determinabile) o un tipo reale
    if (type != null) assertFalse(type.isBlank());
    assertNull(SwapLocation.storeType(null));
  }

  @Test void cliPathIsNormalized() {
    SwapLocation.Choice c = SwapLocation.pick(Path.of("relative-dir"), null, Path.of("def"));
    assertTrue(c.dir.isAbsolute());
    assertEquals(Path.of("relative-dir").toAbsolutePath().normalize(), c.dir);
  }
}
