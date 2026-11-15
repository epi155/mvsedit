import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Estrae le classi dei jmod del JDK in una directory piatta, pronta per essere
 * usata come libreria da R8 (che non legge i jmod).
 *
 * <p>I jmod sono archivi zip con un piccolo header: le entry sono sotto
 * "classes/", che va rimosso altrimenti R8 le leggerebbe come un package
 * "classes.*".
 *
 * <p>Uso (launcher a file singolo di Java 11):
 * <pre>java src/build/java/JmodLib.java &lt;dir jmod&gt; &lt;dir di output&gt;</pre>
 */
public final class JmodLib {

  private static final String PREFIX = "classes/";

  private JmodLib() {
  }

  public static void main(String[] args) throws IOException {
    if (args.length < 2) {
      System.err.println("uso: JmodLib <dir jmod> <dir di output>");
      System.exit(2);
    }
    Path jmodDir = Paths.get(args[0]);
    Path out = Paths.get(args[1]);
    Files.createDirectories(out);
    int count = 0;
    int modules = 0;
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(jmodDir, "*.jmod")) {
      for (Path jmod : stream) {
        modules++;
        try (ZipFile zip = new ZipFile(jmod.toFile())) {
          Enumeration<? extends ZipEntry> entries = zip.entries();
          while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            String name = entry.getName();
            if (!name.startsWith(PREFIX) || !name.endsWith(".class")) continue;
            Path dest = out.resolve(name.substring(PREFIX.length()));
            Files.createDirectories(dest.getParent());
            try (InputStream in = zip.getInputStream(entry)) {
              Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
            }
            count++;
          }
        }
      }
    }
    System.out.println("[mvsedit] libreria JDK: " + count + " classi da " + modules
        + " moduli in " + out);
  }
}
