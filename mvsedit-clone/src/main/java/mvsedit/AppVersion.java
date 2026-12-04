package mvsedit;

/**
 * La versione dell'applicazione, letta dal manifest del jar.
 *
 * <p>Il <code>maven-jar-plugin</code> scrive {@code Implementation-Version}
 * (versione del POM) grazie a {@code addDefaultImplementationEntries}; quando
 * le classi non vengono da un jar (test, {@code mvn test}) il valore manca e
 * si ripiega su {@code "development"}. La classe è pura e testabile headless:
 * non tocca la GUI né le preferenze.</p>
 */
public final class AppVersion {
  private AppVersion() {}

  /** La versione del manifest, oppure {@code "development"} fuori dal jar. */
  public static String value() {
    Package p = App.class.getPackage();
    String v = p == null ? null : p.getImplementationVersion();
    return v == null || v.trim().isEmpty() ? "development" : v.trim();
  }
}
