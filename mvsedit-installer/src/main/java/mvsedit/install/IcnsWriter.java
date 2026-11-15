package mvsedit.install;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes a minimal macOS {@code .icns} file from a PNG image.
 *
 * <p>The modern ICNS format accepts PNG payloads; the chunk type selects the
 * size ({@code icp4} 16, {@code icp5} 32, {@code icp6} 64, {@code ic07} 128,
 * {@code ic08} 256, {@code ic09} 512, {@code ic10} 1024). Pure and
 * headless-testable.
 */
public final class IcnsWriter {
  private IcnsWriter() {}

  public static void write(Path pngSource, Path icnsTarget) throws IOException {
    byte[] png = Files.readAllBytes(pngSource);
    int w = pngWidth(png);
    byte[] chunkType = tag(w);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(new byte[] { 'i', 'c', 'n', 's' });
    writeInt(out, 8 + 8 + png.length); // header + chunk header + payload
    out.write(chunkType);
    writeInt(out, 8 + png.length);
    out.write(png);
    if (icnsTarget.getParent() != null) Files.createDirectories(icnsTarget.getParent());
    Files.write(icnsTarget, out.toByteArray());
  }

  /** ICNS chunk tag for the given pixel width (128 when unknown). */
  static byte[] tag(int width) {
    String t;
    if (width <= 16) t = "icp4";
    else if (width <= 32) t = "icp5";
    else if (width <= 64) t = "icp6";
    else if (width <= 128) t = "ic07";
    else if (width <= 256) t = "ic08";
    else if (width <= 512) t = "ic09";
    else t = "ic10";
    return t.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
  }

  private static int pngWidth(byte[] png) {
    if (png.length > 24 && png[0] == (byte) 0x89 && png[1] == 'P') {
      return ((png[16] & 0xFF) << 24) | ((png[17] & 0xFF) << 16)
          | ((png[18] & 0xFF) << 8) | (png[19] & 0xFF);
    }
    return 128;
  }

  private static void writeInt(ByteArrayOutputStream out, int v) {
    out.write((v >> 24) & 0xFF);
    out.write((v >> 16) & 0xFF);
    out.write((v >> 8) & 0xFF);
    out.write(v & 0xFF);
  }
}
