package mvsedit.io;

import mvsedit.model.Buffer;

import java.io.IOException;
import java.nio.file.Path;

/** Storage adapter: plain text, one record per line. */
public interface FileAdapter {
  Buffer load(Path p) throws IOException;
  void save(Buffer b, Path p) throws IOException;
  boolean probe(Path p);
}
