package mvsedit.primary;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Avanzamento in barra di stato durante FIND/CHANGE: il primo messaggio arriva
 * subito, poi uno ogni 250 ms (qui l'orologio e' finto, nessuna attesa).
 */
public class PrimaryEngineProgressTest {
  private Buffer buf(int rows) {
    Buffer b = new Buffer();
    for (int i = 0; i < rows; i++) b.getLines().add(new Line("LINE " + i + " FOO"));
    return b;
  }

  /** Orologio che avanza di un secondo a ogni lettura: ogni tick e' dovuto. */
  private static final class FakeClock implements java.util.function.LongSupplier {
    long now = 1_000_000_000L;
    @Override public long getAsLong() { now += 1_000_000_000L; return now; }
  }

  private static final class Recorder implements PrimaryEngine.Progress {
    final List<String> messages = new ArrayList<>();
    @Override public void progress(String message) { messages.add(message); }
  }

  private PrimaryEngine engine(Recorder rec) {
    PrimaryEngine e = new PrimaryEngine();
    e.setProgress(rec);
    e.clock = new FakeClock();
    return e;
  }

  @Test public void findAnnouncesItselfBeforeScanning() {
    Recorder rec = new Recorder();
    engine(rec).exec(buf(400), "F FOO", 20, 72);
    assertFalse(rec.messages.isEmpty(), "la ricerca deve segnalarsi subito");
    assertEquals("FIND: | 0% (0/400 lines)", rec.messages.get(0));
  }

  @Test public void findReportsProgressWhileScanning() {
    Recorder rec = new Recorder();
    engine(rec).exec(buf(400), "F MISSING", 20, 72); // scorre tutto il file
    assertTrue(rec.messages.size() > 2, "aggiornamenti intermedi: " + rec.messages.size());
    assertTrue(rec.messages.get(rec.messages.size() - 1).startsWith("FIND: "));
    assertTrue(rec.messages.stream().anyMatch(m -> m.matches("FIND: [|/\\\\-] \\d+% \\(\\d+/400 lines\\)")),
        rec.messages.toString());
  }

  @Test public void findShowsTheAnimationTurning() {
    Recorder rec = new Recorder();
    engine(rec).exec(buf(400), "F MISSING", 20, 72);
    // il primo messaggio e' "|", i successivi girano: almeno un altro glifo
    assertTrue(rec.messages.stream().anyMatch(m -> m.startsWith("FIND: /") || m.startsWith("FIND: -")
        || m.startsWith("FIND: \\")), rec.messages.toString());
  }

  @Test public void findAllCountsWhatIsFoundSoFar() {
    Recorder rec = new Recorder();
    engine(rec).exec(buf(400), "F FOO ALL", 20, 72);
    assertEquals("FIND ALL: | 0% (0/400 lines) - 0 found", rec.messages.get(0));
    // ogni aggiornamento dice quante righe ha letto e quante occorrenze ha
    // gia' trovato: qui ce n'e' una per riga, quindi i due numeri coincidono
    java.util.regex.Pattern shape =
        java.util.regex.Pattern.compile("FIND ALL: [|/\\\\-] (\\d+)% \\((\\d+)/400 lines\\) - (\\d+) found");
    int last = -1;
    for (String m : rec.messages) {
      java.util.regex.Matcher mm = shape.matcher(m);
      assertTrue(mm.matches(), m);
      assertEquals(mm.group(2), mm.group(3), "trovati finora coerenti con le righe lette: " + m);
      last = Integer.parseInt(mm.group(2));
    }
    assertTrue(last >= 384, "avanzamento fino in fondo: " + last);
  }

  @Test public void findAllMessageShape() {
    Recorder rec = new Recorder();
    PrimaryEngine e = engine(rec);
    String m = e.exec(buf(64), "F FOO ALL", 20, 72).message;
    assertEquals("64 occurrences", m);
    assertTrue(rec.messages.stream()
        .allMatch(s -> s.matches("FIND ALL: [|/\\\\-] \\d+% \\(\\d+/64 lines\\) - \\d+ found")),
        rec.messages.toString());
  }

  @Test public void changeAllShowsFoundAndChanged() {
    Recorder rec = new Recorder();
    PrimaryEngine e = engine(rec);
    String m = e.exec(buf(400), "C FOO BAR ALL", 20, 72).message;
    assertEquals("400 occurrences changed", m);
    assertEquals("CHANGE ALL: | 0% (0/400 lines) - 0 found, 0 changed", rec.messages.get(0));
    assertTrue(rec.messages.stream()
        .allMatch(s -> s.matches("CHANGE ALL: [|/\\\\-] \\d+% \\(\\d+/400 lines\\) - \\d+ found, \\d+ changed")),
        rec.messages.toString());
    assertTrue(rec.messages.stream().anyMatch(s -> s.contains("400 found, 400 changed")),
        rec.messages.toString());
  }

  @Test public void singleChangeAnnouncesAChangeScan() {
    Recorder rec = new Recorder();
    PrimaryEngine e = engine(rec);
    e.exec(buf(400), "C FOO BAR", 20, 72);
    assertEquals("CHANGE: | 0% (0/400 lines)", rec.messages.get(0));
  }

  @Test public void noProgressWithoutAListener() {
    PrimaryEngine e = new PrimaryEngine(); // nessuna barra di stato agganciata
    assertEquals("400 occurrences", e.exec(buf(400), "F FOO ALL", 20, 72).message);
  }

  @Test public void aFastScanDoesNotFloodTheBar() {
    Recorder rec = new Recorder();
    PrimaryEngine e = new PrimaryEngine(); // orologio reale: 20 righe in pochi µs
    e.setProgress(rec);
    e.exec(buf(20), "F FOO ALL", 20, 72);
    assertEquals(1, rec.messages.size(), "solo l'annuncio iniziale: " + rec.messages);
  }
}
