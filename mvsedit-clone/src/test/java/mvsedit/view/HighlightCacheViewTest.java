package mvsedit.view;

import mvsedit.highlight.BlockState;
import mvsedit.highlight.Highlighter;
import mvsedit.highlight.Highlighters;
import mvsedit.highlight.Language;
import mvsedit.highlight.Token;
import mvsedit.highlight.TokenKind;
import mvsedit.io.view.ViewSession;
import mvsedit.model.Buffer;
import mvsedit.model.Line;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/**
 * La cache in VIEW deve restare <b>limitata</b>: una finestra di stati intorno
 * alla riga dipinta (mai una voce per ogni riga visitata) e checkpoint sparsi
 * per non rileggere il file dall'inizio a ogni salto. Il testo non viene mai
 * trattenuto (in VIEW e' immutabile).
 */
public class HighlightCacheViewTest {
  /** File a record fissi: ogni riga e' portata a lrecl caratteri con spazi. */
  private Path fixedFile(Path dir, int rows, int lrecl, java.util.function.IntFunction<String> text)
      throws IOException {
    byte[] all = new byte[rows * lrecl];
    Arrays.fill(all, (byte) ' ');
    for (int i = 0; i < rows; i++) {
      byte[] b = text.apply(i).getBytes(StandardCharsets.ISO_8859_1);
      System.arraycopy(b, 0, all, i * lrecl, Math.min(b.length, lrecl));
    }
    Path p = dir.resolve("fixed.dat");
    Files.write(p, all);
    return p;
  }

  private Buffer view(Path p, int lrecl) {
    return Buffer.view(ViewSession.startFixed(p, StandardCharsets.ISO_8859_1, lrecl), "T");
  }

  private Set<Integer> need(int from, int count) {
    Set<Integer> s = new HashSet<>();
    for (int i = from; i < from + count; i++) s.add(i);
    return s;
  }

  /** Il percorso senza cache: lessa da riga 0 e porta lo stato. */
  private Map<Integer, List<Token>> plain(List<String> rows, Language lang, Set<Integer> want, int last) {
    Map<Integer, List<Token>> out = new HashMap<>();
    Highlighter h = Highlighters.forLanguage(lang);
    BlockState st = new BlockState();
    for (int i = 0; i <= last && i < rows.size(); i++) {
      List<Token> toks = h.tokens(rows.get(i), st);
      if (want.contains(i)) out.put(i, toks);
    }
    return out;
  }

  private static boolean hasKind(List<Token> toks, TokenKind kind) {
    if (toks == null) return false;
    for (Token t : toks) if (t.kind == kind) return true;
    return false;
  }

  @Test public void aViewNeverKeepsMoreThanItsWindow(@TempDir Path dir) throws IOException {
    Path f = fixedFile(dir, 4000, 80, i -> "       MOVE A TO B.");
    Buffer b = view(f, 80);
    HighlightCache c = new HighlightCache(64, 16, 8, 200);
    for (int top = 0; top + 24 < b.size(); top += 24) {
      c.tokens(b, Language.COBOL, need(top, 24), top + 23);
      assertTrue(c.cachedRows() <= 64, "finestra a " + top + ": " + c.cachedRows());
      assertTrue(c.checkpointCount() <= 8, "checkpoint a " + top);
    }
  }

  @Test public void theWindowSlidesAndTheStateChainStaysExact(@TempDir Path dir) throws IOException {
    // riga 0 apre un commento C: tutte le righe sotto sono dentro il commento
    Path f = fixedFile(dir, 500, 80, i -> i == 0 ? "/* apre qui" : "   dentro il commento");
    Buffer b = view(f, 80);
    HighlightCache c = new HighlightCache(32, 1000, 100, 2000);
    c.tokens(b, Language.C, need(0, 24), 23);
    assertTrue(hasKind(c.tokens(b, Language.C, need(24, 24), 47).get(24), TokenKind.COMMENT));
    // la finestra e' piena e scorre: lo stato resta quello vero
    Map<Integer, List<Token>> t = c.tokens(b, Language.C, need(400, 24), 423);
    for (int r = 400; r < 424; r++) {
      assertTrue(hasKind(t.get(r), TokenKind.COMMENT), "riga " + r + " ancora nel commento");
    }
    assertTrue(c.cachedRows() <= 32);
  }

  @Test public void aCatchUpFromTheTopIsStillExact(@TempDir Path dir) throws IOException {
    // il salto e' entro il limite di recupero: si lessa da riga 0 (stato vero)
    Path f = fixedFile(dir, 10000, 80, i -> i == 0 ? "/* apre qui" : "   dentro il commento");
    Buffer b = view(f, 80);
    HighlightCache c = new HighlightCache(64, 100, 1000, 5000);
    c.tokens(b, Language.C, need(0, 24), 23);
    Map<Integer, List<Token>> t = c.tokens(b, Language.C, need(4000, 24), 4023);
    assertEquals(4024, c.lastLexed(), "recupero esatto dal primo checkpoint disponibile");
    assertTrue(hasKind(t.get(4000), TokenKind.COMMENT));
  }

  @Test public void aCheckpointAvoidsScanningFromTheTop(@TempDir Path dir) throws IOException {
    Path f = fixedFile(dir, 20000, 80, i -> "       MOVE A TO B.");
    Buffer b = view(f, 80);
    HighlightCache c = new HighlightCache(64, 100, 1000, 5000);
    c.tokens(b, Language.COBOL, need(0, 24), 23);
    c.tokens(b, Language.COBOL, need(4000, 24), 4023); // crea i checkpoint 100..4000
    // la finestra copre [3960..4023]: la riga 2003 no. Il checkpoint 2000 c'e'.
    c.tokens(b, Language.COBOL, need(2003, 24), 2026);
    assertTrue(c.lastLexed() <= 3 + 24, "si riparte dal checkpoint 2000 (non da riga 0): "
        + c.lastLexed());
  }

  @Test public void aJumpBeyondTheResumeLimitStartsNeutralAndReadsLittle(@TempDir Path dir) throws IOException {
    Path f = fixedFile(dir, 20000, 80, i -> "       MOVE A TO B.");
    Buffer b = view(f, 80);
    HighlightCache c = new HighlightCache(64, 100, 1000, 500);
    c.tokens(b, Language.COBOL, need(0, 24), 23);
    c.tokens(b, Language.COBOL, need(15000, 24), 15023);
    assertEquals(24, c.lastLexed(), "salto in zona mai letta: nessuna scansione del file");
    assertEquals(0, c.checkpointCount(), "da uno stato neutro non si registrano checkpoint");
  }

  @Test public void jumpingBackAndForthStaysBounded(@TempDir Path dir) throws IOException {
    Path f = fixedFile(dir, 30000, 80, i -> "       MOVE A TO B.");
    Buffer b = view(f, 80);
    HighlightCache c = new HighlightCache(64, 100, 16, 1000);
    int[] tops = { 0, 9000, 200, 20000, 15000, 100, 29900, 5000 };
    for (int top : tops) {
      c.tokens(b, Language.COBOL, need(top, 24), top + 23);
      assertTrue(c.cachedRows() <= 64, "top " + top);
      assertTrue(c.checkpointCount() <= 16, "checkpoint a " + top + ": " + c.checkpointCount());
    }
  }

  @Test public void viewTokensMatchTheUncachedPath(@TempDir Path dir) throws IOException {
    String[] src = {
        "       IDENTIFICATION DIVISION.",
        "       PROGRAM-ID. X.",
        "      * commento",
        "       MOVE 'A' TO B.",
        "       DISPLAY 'X'.",
    };
    Path f = fixedFile(dir, 300, 80, i -> src[i % src.length]);
    Buffer b = view(f, 80);
    List<String> rows = new java.util.ArrayList<>();
    for (int i = 0; i < b.size(); i++) rows.add(b.text(i));
    HighlightCache c = new HighlightCache(64, 100, 1000, 5000);
    for (int top : new int[] { 0, 120, 240, 60, 290 }) {
      int last = Math.min(b.size() - 1, top + 23);
      Set<Integer> want = need(top, last - top + 1);
      Map<Integer, List<Token>> got = c.tokens(b, Language.COBOL, want, last);
      Map<Integer, List<Token>> want0 = plain(rows, Language.COBOL, want, last);
      assertEquals(want0.keySet(), got.keySet(), "top " + top);
      for (Integer k : want0.keySet()) {
        List<Token> x = want0.get(k), y = got.get(k);
        assertEquals(x.size(), y.size(), "riga " + k);
        for (int i = 0; i < x.size(); i++) {
          assertEquals(x.get(i).start, y.get(i).start, "riga " + k);
          assertEquals(x.get(i).length, y.get(i).length, "riga " + k);
          assertEquals(x.get(i).kind, y.get(i).kind, "riga " + k);
        }
      }
    }
  }

  @Test public void aNewLanguageForgetsTheView(@TempDir Path dir) throws IOException {
    Path f = fixedFile(dir, 100, 80, i -> "       MOVE A TO B.");
    Buffer b = view(f, 80);
    HighlightCache c = new HighlightCache();
    c.tokens(b, Language.COBOL, need(0, 24), 23);
    c.tokens(b, Language.C, need(0, 24), 23);
    assertEquals(0, c.checkpointCount(), "il cambio di linguaggio azzera i checkpoint");
    assertTrue(c.cachedRows() <= HighlightCache.VIEW_WINDOW);
  }

  @Test public void anEditBufferKeepsThePrefixPolicy(@TempDir Path dir) throws IOException {
    Buffer b = new Buffer();
    for (int i = 0; i < 1000; i++) b.getLines().add(new Line("       MOVE A TO B."));
    HighlightCache c = new HighlightCache(64, 16, 8, 200);
    c.tokens(b, Language.COBOL, need(0, 24), 23);
    c.tokens(b, Language.COBOL, need(900, 24), 923);
    assertTrue(c.cachedRows() >= 924, "in EDIT la cache copre il file, che e' in memoria");
  }
}
