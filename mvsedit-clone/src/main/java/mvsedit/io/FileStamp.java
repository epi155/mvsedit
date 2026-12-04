package mvsedit.io;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.TimeUnit;

/**
 * Impronta dello stato di un file su disco: identita' (path canonico),
 * {@code fileKey} (inode/dev su POSIX, indice su Windows), dimensione e
 * {@code mtime}. Serve al controllo ottimistico del salvataggio e al sensore
 * delle modifiche esterne: un file cambiato fuori dall'editor non deve mai
 * essere sovrascritto in silenzio.
 *
 * <p>{@code fileKey} intercetta la sostituzione atomica (rename), che cambia
 * l'inode lasciando magari la stessa dimensione; {@code mtime} intercetta la
 * scrittura in place; {@code size} i troncamenti. Resta il limite noto della
 * granularita' di {@code mtime} (1-2 s su alcuni filesystem): un file
 * riscritto in place con la stessa dimensione entro quel margine puo' sfuggire.
 *
 * <p>Classe pura e headless-testabile: nessuna UI.
 */
public final class FileStamp {
  /** Esito del confronto fra l'impronta nota e quella corrente. */
  public enum State { UNCHANGED, MODIFIED, DELETED, UNREADABLE }

  private final Path path;
  private final Object fileKey;
  private final long size;
  private final long mtime;
  private final boolean exists;
  private final boolean readable;

  private FileStamp(Path path, Object fileKey, long size, long mtime, boolean exists,
                    boolean readable) {
    this.path = path;
    this.fileKey = fileKey;
    this.size = size;
    this.mtime = mtime;
    this.exists = exists;
    this.readable = readable;
  }

  /**
   * Identita' canonica del path: {@code toRealPath()} (risolve symlink, link
   * fisici e differenze di maiuscole), con ripiego sul path assoluto
   * normalizzato quando il file non esiste ancora (Save As).
   */
  public static Path identity(Path p) {
    if (p == null) return null;
    try {
      return p.toRealPath();
    } catch (IOException | RuntimeException e) {
      return p.toAbsolutePath().normalize();
    }
  }

  /** Cattura lo stato corrente; non lancia mai (un errore diventa unreadable). */
  public static FileStamp capture(Path p) {
    if (p == null) return new FileStamp(null, null, -1, -1, false, false);
    try {
      BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
      return new FileStamp(p, a.fileKey(), a.size(),
          a.lastModifiedTime().to(TimeUnit.NANOSECONDS), true, true);
    } catch (NoSuchFileException e) {
      return new FileStamp(p, null, -1, -1, false, true);
    } catch (IOException | SecurityException e) {
      boolean exists;
      try { exists = Files.exists(p); } catch (SecurityException e2) { exists = true; }
      return new FileStamp(p, null, -1, -1, exists, false);
    }
  }

  /** Impronta di un file che non esiste (per un confronto che rilevi la creazione). */
  public static FileStamp missing(Path p) {
    return new FileStamp(p, null, -1, -1, false, true);
  }

  public Path path() { return path; }
  public Object fileKey() { return fileKey; }
  public long size() { return size; }
  public long mtime() { return mtime; }
  public boolean exists() { return exists; }
  public boolean readable() { return readable; }

  /**
   * Vero quando due impronte descrivono lo stesso contenuto sul disco:
   * {@code fileKey} (se noto per entrambe), dimensione e {@code mtime} uguali.
   * Due impronte non leggibili non sono mai "uguali" (stato sconosciuto).
   */
  public boolean matches(FileStamp other) {
    if (other == null || !exists || !readable || !other.exists || !other.readable) return false;
    if (fileKey != null && other.fileKey != null && !fileKey.equals(other.fileKey)) return false;
    return size == other.size && mtime == other.mtime;
  }

  /** Vero quando entrambe conoscono il {@code fileKey} e coincidono (hard link). */
  public boolean sameFileKey(FileStamp other) {
    return other != null && fileKey != null && other.fileKey != null
        && fileKey.equals(other.fileKey);
  }

  /**
   * Confronta l'impronta nota con quella corrente.
   *
   * @param known   ultimo stato riconosciuto (null = nessuna base: invariato)
   * @param current stato appena letto dal disco
   */
  public static State compare(FileStamp known, FileStamp current) {
    if (known == null || current == null) return State.UNCHANGED;
    if (!current.exists) return known.exists ? State.DELETED : State.UNCHANGED;
    if (!current.readable) return State.UNREADABLE;
    if (!known.exists) return State.MODIFIED; // il file e' comparso
    if (!known.readable) return State.MODIFIED;
    return known.matches(current) ? State.UNCHANGED : State.MODIFIED;
  }
}
