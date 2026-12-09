package mvsedit.control;

import java.nio.file.Path;

/**
 * Regola del ripiego all'avvio quando un file non si riesce ad aprire.
 *
 * <p>Un buffer vuoto non deve mai restare legato a un file che esiste gia':
 * {@code SAVE} lo troncherebbe. Un percorso che prima dell'apertura non
 * esisteva (o che e' ancora assente) e' invece un file nuovo e puo' restare
 * legato, cosi' {@code SAVE} lo crea. La decisione e' pura e testabile; il
 * chiamante passa lo stato osservato prima e dopo il tentativo di apertura.
 */
public final class StartupPolicy {
  private StartupPolicy() {}

  /**
   * Percorso da legare al buffer di ripiego.
   *
   * @param file             percorso richiesto sulla riga di comando
   * @param existedBefore    true se il file esisteva prima di provare ad aprirlo
   * @param existsAfter      true se il file esiste dopo l'errore (creato nel frattempo)
   * @return il percorso solo quando il file non esisteva e non esiste ancora;
   *         null quando esiste (il buffer non va legato a quel file)
   */
  public static Path fallbackPath(Path file, boolean existedBefore, boolean existsAfter) {
    if (file == null || existedBefore || existsAfter) return null;
    return file;
  }
}
