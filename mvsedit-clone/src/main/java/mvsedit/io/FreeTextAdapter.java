package mvsedit.io;

import mvsedit.model.Buffer;
import mvsedit.charset.CharsetSelection;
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
    // streaming: niente copia integrale del file in memoria; atomico e
    // verificato come write(byte[]), quindi mai un file a metà
    AtomicFile.writeText(p, cs, new Iterable<String>() {
      @Override public java.util.Iterator<String> iterator() {
        final java.util.Iterator<Line> it = b.getLines().iterator();
        return new java.util.Iterator<String>() {
          @Override public boolean hasNext() { return it.hasNext(); }
          @Override public String next() { return it.next().getText(); }
        };
      }
    });
    for (Line l : b.getLines()) l.markSaved();
    b.setDirty(false);
    b.setReadCharset(cs.name()); // the file on disk is now in this encoding
  }

  @Override public boolean probe(Path p) { return true; }
}
