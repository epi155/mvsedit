package mvsedit.install;

import java.io.IOException;
import java.nio.file.Path;

public interface PathUpdater {
  void add(Path dir) throws IOException;
  void remove(Path dir) throws IOException;
}
