package mvsedit.install;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class PayloadExtractor {
  private PayloadExtractor() {}

  public static void extract(String resource, Path target) throws IOException {
    try (InputStream in = PayloadExtractor.class.getResourceAsStream(resource)) {
      if (in == null) throw new IOException("missing resource: " + resource);
      if (target.getParent() != null) Files.createDirectories(target.getParent());
      Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }
}
