package mvsedit.io;

import java.io.*;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Write-a-file-in-one-shot: the bytes go to a temp file in the SAME directory,
 * are size-checked, and only then moved over the target. A crash, a kill or a
 * full disk can never leave a half-written file: either the previous content is
 * still intact, or the new one is complete. Any shortfall deletes the temp file
 * and throws, so the caller reports it and the buffer stays marked as modified
 * (adapters only clear the dirty flag after this returns). Headless-testable.
 *
 * <p>Attributes: a new file is created with the usual new-file permissions
 * (0666 masked by the umask: 0644 with the common 022) and an overwritten file
 * keeps the attributes of the file it replaces - see {@link FileAttributes}.
 *
 * <p>Encoding: text is encoded with a <b>strict</b> encoder. A character the
 * chosen charset cannot represent is a save error that leaves the target
 * untouched, never a silent {@code ?} in the file (the old default of
 * {@link OutputStreamWriter} replaced it). This is the same rule the fixed
 * records already followed.
 *
 * <p>Symlinks: an existing target is resolved with {@link Path#toRealPath}
 * first, so a save writes the file the link points to and does not replace the
 * link itself with a regular file.
 */
public final class AtomicFile {
  private AtomicFile() {}

  /**
   * The path a save must really write: an existing target is followed through
   * symlinks; a missing one resolves its parent (so the temp file lands next to
   * the real file even when the directory is a link).
   */
  public static Path resolved(Path p) {
    Path abs = p.toAbsolutePath();
    try {
      if (Files.exists(abs)) return abs.toRealPath();
      Path parent = abs.getParent();
      if (parent != null) return parent.toRealPath().resolve(abs.getFileName());
    } catch (IOException | RuntimeException ignored) {
      /* dangling link, exotic provider: keep the path as given */
    }
    return abs;
  }

  /** Replace p with bytes; IOException when the file was not fully written. */
  public static void write(Path p, byte[] bytes) throws IOException {
    Path target = resolved(p);
    Path tmp = FileAttributes.tempFile(target);
    try {
      Files.write(tmp, bytes);
      long onTmp = Files.size(tmp);
      if (onTmp != bytes.length)
        throw new IOException("short write: " + onTmp + " of " + bytes.length + " bytes");
      FileAttributes.copy(target, tmp); // overwrite: the target keeps its own attributes
      FileAttributes.force(tmp);
      commit(tmp, target, true);
      long onTarget = Files.size(target);
      if (onTarget != bytes.length)
        throw new IOException("save incomplete: " + onTarget + " of " + bytes.length + " bytes");
      FileAttributes.forceDirectory(target);
    } catch (IOException | RuntimeException ex) {
      FileAttributes.deleteQuietly(tmp);
      throw ex;
    }
  }

  /**
   * Replace p with the lines written one at a time ({@code line + "\n"} each,
   * empty line for null), in the given charset. Same guarantee as
   * {@link #write(Path, byte[])} - temp file in the same directory, byte count
   * verified, atomic move - but the whole file is never held in memory: on a
   * 200 MB buffer the old save built a 200 MB {@code StringBuilder} and a second
   * 200 MB {@code byte[]} just to write them out.
   */
  public static void writeText(Path p, Charset cs, Iterable<String> lines) throws IOException {
    writeText(p, cs, lines, true);
  }

  /**
   * Like {@link #writeText(Path, Charset, Iterable)}, with an explicit
   * {@code replace} flag. With {@code replace=false} the target must not exist:
   * the move is a hard link ({@code createLink}) that fails atomically with
   * {@link FileAlreadyExistsException}, so CREATE cannot lose the race against
   * another writer.
   */
  public static void writeText(Path p, Charset cs, Iterable<String> lines, boolean replace)
      throws IOException {
    Path target = resolved(p);
    Path tmp = FileAttributes.tempFile(target);
    Charset charset = cs == null ? java.nio.charset.StandardCharsets.UTF_8 : cs;
    try {
      CountingStream counter = new CountingStream(
          new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16));
      try (Writer w = new BufferedWriter(
          new StrictTextWriter(counter, charset), 1 << 16)) {
        long row = 0;
        for (String l : lines) {
          String s = l == null ? "" : l;
          // un terminatore incorporato spezzerebbe la riga alla rilettura:
          // meglio rifiutare il salvataggio che perdere il testo in silenzio
          TextRows.check(s, ++row);
          w.write(s);
          w.write('\n');
        }
      }
      long written = counter.count();
      long onTmp = Files.size(tmp);
      if (onTmp != written)
        throw new IOException("short write: " + onTmp + " of " + written + " bytes");
      FileAttributes.copy(target, tmp); // overwrite: the target keeps its own attributes
      FileAttributes.force(tmp);
      commit(tmp, target, replace);
      long onTarget = Files.size(target);
      if (onTarget != written)
        throw new IOException("save incomplete: " + onTarget + " of " + written + " bytes");
      FileAttributes.forceDirectory(target);
    } catch (CharacterCodingException ex) {
      FileAttributes.deleteQuietly(tmp);
      throw new IOException("character not representable in " + charset.name(), ex);
    } catch (IOException | RuntimeException ex) {
      FileAttributes.deleteQuietly(tmp);
      throw ex;
    }
  }

  /**
   * Replace p with fixed-length records: every byte array is written as is,
   * with no line terminator. Same guarantee as {@link #writeText} (temp file,
   * byte count verified, atomic move); the caller supplies the expected total
   * ({@code records * recordSize}) so a short or long record is caught.
   */
  public static void writeRecords(Path p, long recordSize, long records,
      Iterable<byte[]> data) throws IOException {
    writeRecords(p, recordSize, records, data, true);
  }

  /** Like {@link #writeRecords(Path, long, long, Iterable)}, with {@code replace}. */
  public static void writeRecords(Path p, long recordSize, long records,
      Iterable<byte[]> data, boolean replace) throws IOException {
    Path target = resolved(p);
    Path tmp = FileAttributes.tempFile(target);
    long expected = recordSize * records;
    try {
      CountingStream counter = new CountingStream(
          new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16));
      try (OutputStream out = counter) {
        for (byte[] rec : data) {
          if (rec == null || rec.length != recordSize)
            throw new IOException("record length " + (rec == null ? 0 : rec.length)
                + " of " + recordSize + " bytes");
          out.write(rec);
        }
      }
      long written = counter.count();
      if (written != expected)
        throw new IOException("short write: " + written + " of " + expected + " bytes");
      long onTmp = Files.size(tmp);
      if (onTmp != expected)
        throw new IOException("short write: " + onTmp + " of " + expected + " bytes");
      FileAttributes.copy(target, tmp);
      FileAttributes.force(tmp);
      commit(tmp, target, replace);
      long onTarget = Files.size(target);
      if (onTarget != expected)
        throw new IOException("save incomplete: " + onTarget + " of " + expected + " bytes");
      FileAttributes.forceDirectory(target);
    } catch (IOException | RuntimeException ex) {
      FileAttributes.deleteQuietly(tmp);
      throw ex;
    }
  }

  /**
   * Move the finished temp file onto the target. With {@code replace=false}
   * the target is created as a hard link to the temp file: {@code link(2)}
   * fails atomically when the name already exists, so no check-then-write race
   * can overwrite a file. File systems without hard links fall back to a plain
   * {@link Files#move} without {@code REPLACE_EXISTING}, which still refuses an
   * existing target.
   */
  private static void commit(Path tmp, Path target, boolean replace) throws IOException {
    if (!replace) {
      try {
        Files.createLink(target, tmp);
        FileAttributes.deleteQuietly(tmp);
        return;
      } catch (FileAlreadyExistsException e) {
        throw e;
      } catch (UnsupportedOperationException | FileSystemException e) {
        // FAT/exFAT, some network shares: no hard links, use the no-replace move
      }
      Files.move(tmp, target);
      return;
    }
    try {
      Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException e) {
      Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  /** Output stream that counts the bytes written (for the size check). */
  private static final class CountingStream extends FilterOutputStream {
    private long count;
    CountingStream(OutputStream out) { super(out); }
    long count() { return count; }
    @Override public void write(int b) throws IOException { out.write(b); count++; }
    @Override public void write(byte[] b, int off, int len) throws IOException {
      out.write(b, off, len); count += len;
    }
  }
}
