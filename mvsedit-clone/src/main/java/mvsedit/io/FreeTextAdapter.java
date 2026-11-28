package mvsedit.io;

import mvsedit.charset.CharsetSelection;
import mvsedit.model.Buffer;
import mvsedit.model.Line;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Plain-text adapter: the whole line is kept as it is (no fixed 80-column
 * layout, no sequence area). The record width (LRECL) is the length of the
 * longest line of the file, so the horizontal scroll has a right limit; the
 * user can change it from the status bar.
 */
public class FreeTextAdapter implements FileAdapter {
  private final Charset cs;

  /** Current Settings > Charset File. */
  public FreeTextAdapter() { this(CharsetSelection.fileCharset()); }
  /** Explicit encoding (tests, or the charset Adapters resolved for this file). */
  public FreeTextAdapter(Charset cs) { this.cs = cs == null ? CharsetSelection.fileCharset() : cs; }

  @Override public Buffer load(Path p) throws IOException {
    return loadLines(Files.readAllLines(p, cs), p.getFileName().toString());
  }

  /** Same load from already-read lines (Adapters reads the file once). */
  public Buffer loadLines(List<String> raw, String datasetName) {
    Buffer b = new Buffer();
    b.setDatasetName(datasetName);
    b.setReadCharset(cs.name());
    if (raw.isEmpty()) raw = List.of("");
    for (String r : raw) b.getLines().add(new Line(r));
    b.scanLrecl(); // record width = longest line
    b.getProfile().rightBound = b.getLrecl(); // BOUNDS default: the whole record
    b.setDirty(false);
    return b;
  }

  @Override public void save(Buffer b, Path p) throws IOException {
    save(b, p, SaveListener.NONE);
  }

  /**
   * Salvataggio con avanzamento ({@code done}/{@code total} righe) per la barra
   * di stato: vale sia per l'EDIT in memoria sia per quello su disco.
   */
  public void save(Buffer b, Path p, final SaveListener listener) throws IOException {
    final SaveListener cb = listener == null ? SaveListener.NONE : listener;
    if (b.isDiskEdit()) { // EDIT su disco: streaming dalla piece table
      b.getDisk().save(p, cs, cb);
      b.setDirty(false);
      b.setReadCharset(cs.name());
      return;
    }
    // streaming: niente copia integrale del file in memoria; atomico e
    // verificato come write(byte[]), quindi mai un file a metà
    AtomicFile.writeText(p, cs, new Iterable<String>() {
      @Override public java.util.Iterator<String> iterator() {
        final java.util.Iterator<Line> it = b.getLines().iterator();
        final int total = b.getLines().size();
        return new java.util.Iterator<String>() {
          private int done;
          @Override public boolean hasNext() { return it.hasNext(); }
          @Override public String next() {
            String s = it.next().getText();
            cb.progress(++done, total);
            return s;
          }
        };
      }
    });
    for (Line l : b.getLines()) l.markSaved();
    b.setDirty(false);
    b.setReadCharset(cs.name()); // the file on disk is now in this encoding
  }

  @Override public boolean probe(Path p) { return true; }
}
