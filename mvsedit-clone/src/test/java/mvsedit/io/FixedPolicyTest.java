package mvsedit.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** La politica EDIT/VIEW e il charset effettivo dei record fissi. */
public class FixedPolicyTest {

  @Test public void bijectiveCharsetStaysInEdit() {
    FixedPolicy.Plan p = FixedPolicy.choose(StandardCharsets.ISO_8859_1, false);
    assertTrue(p.edit);
    assertEquals(StandardCharsets.ISO_8859_1, p.readCharset);
    assertEquals("", p.notice);
  }

  @Test public void missingCharsetDefaultsToLatin1() {
    FixedPolicy.Plan p = FixedPolicy.choose(null, false);
    assertTrue(p.edit);
    assertEquals(StandardCharsets.ISO_8859_1, p.readCharset);
  }

  @Test public void ebcdicGroupAUsesTheOneToOneVariant() {
    FixedPolicy.Plan p = FixedPolicy.choose(Charset.forName("IBM037"), false);
    assertTrue(p.edit);
    assertEquals(Charset.forName("IBM037-B"), p.readCharset);
    assertTrue(p.notice.contains("IBM037-B"), p.notice);
  }

  @Test public void otherSingleByteCharsetOpensInView() {
    FixedPolicy.Plan p = FixedPolicy.choose(Charset.forName("windows-1252"), false);
    assertFalse(p.edit);
    assertEquals(Charset.forName("windows-1252"), p.readCharset);
    assertTrue(p.notice.contains("VIEW"), p.notice);
  }

  @Test public void forcedViewUsesTheByteFaithfulVariant() {
    // VIEW non cambia interpretazione rispetto a un EDIT: un base EBCDIC del
    // gruppo A usa anche qui la variante biunivoca -B.
    FixedPolicy.Plan p = FixedPolicy.choose(Charset.forName("IBM037"), true);
    assertFalse(p.edit);
    assertEquals(Charset.forName("IBM037-B"), p.readCharset);
    assertTrue(p.notice.contains("IBM037-B"), p.notice);
  }

  @Test public void tooLargeForEditFallsBackToViewWithTheByteFaithfulCharset(@TempDir Path tmp)
      throws Exception {
    Path f = tmp.resolve("f.dat");
    Files.write(f, new byte[100]);
    FixedPolicy.Plan p = FixedPolicy.forFile(
        f, Charset.forName("IBM037"), false, 20, 1L); // heap minimo: sempre VIEW
    assertFalse(p.edit);
    assertTrue(p.disk, "charset ok, only the size forces VIEW: disk EDIT is a candidate");
    assertEquals(Charset.forName("IBM037-B"), p.readCharset);
    assertTrue(p.notice.contains("file too large"), p.notice);
  }

  @Test public void viewDoesNotOfferDiskEdit() {
    FixedPolicy.Plan p = FixedPolicy.choose(Charset.forName("IBM037"), true);
    assertFalse(p.edit);
    assertFalse(p.disk, "forced VIEW: the charset is not one-to-one, never offer disk EDIT");
  }
}
