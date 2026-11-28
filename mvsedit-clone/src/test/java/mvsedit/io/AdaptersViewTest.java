package mvsedit.io;

import mvsedit.model.Buffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Apertura: EDIT per i file che ci stanno, VIEW quando e' forzata o il file e' enorme. */
public class AdaptersViewTest {
  @TempDir Path dir;

  @Test public void aSmallFileStaysInEdit() throws Exception {
    Path p = dir.resolve("small.txt");
    Files.writeString(p, "a\nb\nc\n", StandardCharsets.UTF_8);
    Buffer b = Adapters.load(p, StandardCharsets.UTF_8);
    assertTrue(b.isEdit());
    assertEquals(3, b.size());
    assertEquals("b", b.getLines().get(1).getText());
  }

  @Test public void forceViewOpensReadOnlyOnTheFile() throws Exception {
    Path p = dir.resolve("forced.txt");
    Files.writeString(p, "one\ntwo\nthree\n", StandardCharsets.UTF_8);
    Buffer b = Adapters.load(p, StandardCharsets.UTF_8, true);
    try {
      assertTrue(b.isView());
      assertFalse(b.isEdit());
      assertEquals(3, b.size());
      assertEquals("three", b.text(2));
      assertTrue(b.getLines().isEmpty());
      assertEquals("UTF-8", b.getReadCharset());
    } finally {
      b.closeView();
    }
  }

  @Test public void asyncViewOpensAtOnceAndThenBecomesReadable() throws Exception {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 2_000; i++) sb.append("row ").append(i).append('\n');
    Path p = dir.resolve("async.txt");
    Files.writeString(p, sb.toString(), StandardCharsets.UTF_8);
    Buffer b = Adapters.loadAsync(p, true);
    try {
      assertTrue(b.isView());
      long deadline = System.currentTimeMillis() + 10_000;
      while (b.isViewIndexing() && System.currentTimeMillis() < deadline) Thread.sleep(5);
      assertFalse(b.isViewIndexing(), "indice non pronto");
      assertEquals(2_000, b.size());
      assertEquals("row 0", b.text(0));
    } finally {
      b.closeView();
    }
  }

  @Test public void otherTabsPushASmallFileToView() throws Exception {
    Path p = dir.resolve("small-but-no-budget.txt");
    Files.writeString(p, "a\nb\nc\n", StandardCharsets.UTF_8);
    // la memoria massima e' tutta occupata dagli altri tab: niente EDIT
    Buffer b = Adapters.loadAsync(p, StandardCharsets.UTF_8, false,
        Runtime.getRuntime().maxMemory(), 4L * 1024 * 1024);
    try {
      assertTrue(b.isView());
      assertEquals(4L * 1024 * 1024, b.getView().memoryBytes(),
          "il budget di cache passato arriva alla sessione VIEW");
    } finally {
      b.closeView();
    }
  }

  @Test public void asyncViewResolvesTheCharsetOnTheWorker() throws Exception {
    // byte non UTF-8 (Latin-1): la sessione asincrona sceglie ISO-8859-1 sul
    // worker, cosi' la finestra si apre senza un giro completo del file sull'EDT
    Path p = dir.resolve("latin1.txt");
    Files.write(p, new byte[] {'c', 'a', 'f', (byte) 0xE9, '\n', 'x', '\n'});
    Buffer b = Adapters.loadAsync(p, true);
    try {
      long deadline = System.currentTimeMillis() + 10_000;
      while (b.isViewIndexing() && System.currentTimeMillis() < deadline) Thread.sleep(5);
      assertFalse(b.isViewIndexing(), "indice non pronto");
      b.refreshViewMeta(); // come fa EditController quando l'indice e' pronto
      assertEquals("ISO-8859-1", b.getReadCharset());
      assertEquals(2, b.size());
      assertEquals("café", b.text(0));
    } finally {
      b.closeView();
    }
  }
}
