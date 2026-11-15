package mvsedit.install;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class IcoWriter {
  private IcoWriter() {}

  public static void write(Path pngSource, Path icoTarget) throws IOException {
    byte[] png = Files.readAllBytes(pngSource);
    int w = 128, h = 128;
    // parse PNG IHDR for real dimensions when possible
    if (png.length > 24 && png[0] == (byte) 0x89 && png[1] == 0x50) {
      w = readInt(png, 16);
      h = readInt(png, 20);
    }
    int entryW = (w >= 256) ? 0 : w;
    int entryH = (h >= 256) ? 0 : h;

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    // ICONDIR
    writeShort(out, 0); // reserved
    writeShort(out, 1); // type = icon
    writeShort(out, 1); // count
    // ICONDIRENTRY
    out.write(entryW);
    out.write(entryH);
    out.write(0); // color count
    out.write(0); // reserved
    writeShort(out, 1); // planes
    writeShort(out, 32); // bit count
    writeInt(out, png.length); // size in bytes
    writeInt(out, 6 + 16); // offset
    out.write(png);
    if (icoTarget.getParent() != null) Files.createDirectories(icoTarget.getParent());
    Files.write(icoTarget, out.toByteArray());
  }

  private static int readInt(byte[] b, int off) {
    return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
        | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
  }

  private static void writeShort(ByteArrayOutputStream out, int v) {
    out.write(v & 0xFF);
    out.write((v >> 8) & 0xFF);
  }

  private static void writeInt(ByteArrayOutputStream out, int v) {
    out.write(v & 0xFF);
    out.write((v >> 8) & 0xFF);
    out.write((v >> 16) & 0xFF);
    out.write((v >> 24) & 0xFF);
  }
}
