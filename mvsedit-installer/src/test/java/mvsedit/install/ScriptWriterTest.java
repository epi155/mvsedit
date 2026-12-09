package mvsedit.install;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptWriterTest {
  @Test
  void bashRenderContainsShebangAndJar() {
    Path jar = Path.of("/opt/mvsedit/mvsedit-clone-1.0.0-B2-SNAPSHOT.jar");
    String s = ScriptWriter.renderBash(jar);
    assertTrue(s.startsWith("#!/bin/sh"));
    assertTrue(s.contains(jar.toString()));
    assertTrue(s.contains("\"$@\""));
  }

  @Test
  void batRenderContainsJar() {
    Path jar = Path.of("C:\\mvsedit\\mvsedit-clone-1.0.0-B2-SNAPSHOT.jar");
    String s = ScriptWriter.renderBat(jar);
    // javaw (no console) detached with start: cmd must not stay open while the
    // editor runs.
    assertTrue(s.contains("start \"\" javaw -jar"));
    assertTrue(s.contains(jar.toString()));
    assertTrue(s.contains("%*"));
  }

  @Test
  void bashQuotesThePathForTheShell() {
    Path jar = Path.of("/opt/my dir/$app's.jar");
    String s = ScriptWriter.renderBash(jar);
    // apici singoli: spazio, $ e doppi apici non vengono interpretati
    assertTrue(s.contains("exec java -jar '/opt/my dir/$app'\\''s.jar' \"$@\""), s);
  }

  @Test
  void batEscapesPercentInThePath() {
    Path jar = Path.of("C:\\Users\\%USERNAME%\\mvsedit\\app.jar");
    String s = ScriptWriter.renderBat(jar);
    assertTrue(s.contains("C:\\Users\\%%USERNAME%%\\mvsedit\\app.jar"), s);
  }

  @Test
  void writeCreatesExecutableOnLinux(@TempDir Path tmp) throws Exception {
    Path script = tmp.resolve("mvsedit");
    Path jar = tmp.resolve("app.jar");
    Files.writeString(jar, "x");
    ScriptWriter.write(Os.LINUX, script, jar);
    assertTrue(Files.exists(script));
    assertTrue(script.toFile().canExecute());
    String content = Files.readString(script);
    assertTrue(content.contains(jar.toString()));
  }
}
