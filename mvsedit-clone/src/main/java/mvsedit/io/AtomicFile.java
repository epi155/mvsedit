package mvsedit.io;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.file.AtomicMoveNotSupportedException;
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
 */
public final class AtomicFile {
  private AtomicFile() {}

  /** Replace p with bytes; IOException when the file was not fully written. */
  public static void write(Path p, byte[] bytes) throws IOException {
    Path target = p.toAbsolutePath();
    Path tmp = FileAttributes.tempFile(target);
    try {
      Files.write(tmp, bytes);
      long onTmp = Files.size(tmp);
      if (onTmp != bytes.length)
        throw new IOException("short write: " + onTmp + " of " + bytes.length + " bytes");
      FileAttributes.copy(target, tmp); // overwrite: the target keeps its own attributes
      try {
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
      long onTarget = Files.size(target);
      if (onTarget != bytes.length)
        throw new IOException("save incomplete: " + onTarget + " of " + bytes.length + " bytes");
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
    Path target = p.toAbsolutePath();
    Path tmp = FileAttributes.tempFile(target);
    try {
      CountingStream counter = new CountingStream(
          new BufferedOutputStream(Files.newOutputStream(tmp), 1 << 16));
      try (Writer w = new BufferedWriter(new OutputStreamWriter(counter, cs), 1 << 16)) {
        for (String l : lines) {
          w.write(l == null ? "" : l);
          w.write('\n');
        }
      }
      long written = counter.count();
      long onTmp = Files.size(tmp);
      if (onTmp != written)
        throw new IOException("short write: " + onTmp + " of " + written + " bytes");
      FileAttributes.copy(target, tmp); // overwrite: the target keeps its own attributes
      try {
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
      long onTarget = Files.size(target);
      if (onTarget != written)
        throw new IOException("save incomplete: " + onTarget + " of " + written + " bytes");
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
    Path target = p.toAbsolutePath();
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
      try {
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
      long onTarget = Files.size(target);
      if (onTarget != expected)
        throw new IOException("save incomplete: " + onTarget + " of " + expected + " bytes");
    } catch (IOException | RuntimeException ex) {
      FileAttributes.deleteQuietly(tmp);
      throw ex;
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
