package mvsedit;

import mvsedit.view.ScreenGeometry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

/**
 * La riga di comando (parse puro, senza display): {@code --charset} e
 * {@code --lrecl} valgono in qualsiasi posizione rispetto al file, un
 * {@code --lrecl} non valido e' un errore d'uso.
 *
 * <p>Testo: {@code --charset} vale il catalogo <i>Charset File</i> (UTF-8 e
 * multibyte compresi, EBCDIC escluso) e imposta lettura e scrittura del tab.
 * Fixed ({@code --lrecl}): single-byte, con un base EBCDIC del gruppo A
 * normalizzato alla variante {@code -B}; un non biunivoco apre in VIEW.
 */
public class AppCliTest {
  private static App.Cli ok(String... args) {
    App.Cli c = App.Cli.parse(args);
    assertNull(c.error, "inatteso errore d'uso: " + c.error);
    return c;
  }

  private static String err(String... args) {
    App.Cli c = App.Cli.parse(args);
    assertNotNull(c.error, "manca l'errore d'uso");
    return c.error;
  }

  @Test public void justAFileStaysInTextMode() {
    App.Cli c = ok("btpall1.cbl");
    assertEquals(Paths.get("btpall1.cbl"), c.file);
    assertFalse(c.view);
    assertNull(c.charset);
    assertEquals(0, c.lrecl);
    assertFalse(c.atSet);
    assertNull(c.model);   // nessuna geometria forzata: vale quella salvata
  }

  @Test public void viewFlagStillWorks() {
    App.Cli c = ok("f.cbl", "--view");
    assertTrue(c.view);
    assertEquals(0, c.lrecl);
  }

  @Test public void fixedRecordOptionsInAnyPosition() {
    App.Cli a = ok("--charset", "IBM037", "--lrecl", "250", "dati.dat");
    App.Cli b = ok("dati.dat", "--lrecl", "250", "--charset", "IBM037");
    App.Cli c = ok("--lrecl", "250", "dati.dat", "--charset", "IBM037");
    for (App.Cli x : new App.Cli[] {a, b, c}) {
      assertEquals(Paths.get("dati.dat"), x.file);
      assertEquals(250, x.lrecl);
      assertEquals(Charset.forName("IBM037"), x.charset);
      assertFalse(x.view, "--lrecl non forza piu' la VIEW");
      assertNotNull(x.fixedPlan);
      assertTrue(x.fixedPlan.edit);
      assertEquals(Charset.forName("IBM037-B"), x.fixedPlan.readCharset);
      assertTrue(x.fixedPlan.notice.contains("IBM037-B"), x.fixedPlan.notice);
      assertNull(x.error);
    }
  }

  @Test public void fixedWithoutCharsetUsesLatin1AndEdit() {
    App.Cli c = ok("--lrecl", "80", "f.dat");
    assertNull(c.charset); // nessun override: ISO-8859-1 e' il default dei record
    assertTrue(c.fixedPlan.edit);
    assertEquals(StandardCharsets.ISO_8859_1, c.fixedPlan.readCharset);
    assertEquals("", c.fixedPlan.notice);
  }

  @Test public void fixedViewUsesTheBijectiveVariant() {
    App.Cli c = ok("--lrecl", "80", "--view", "--charset", "IBM037", "f.dat");
    assertTrue(c.view);
    assertFalse(c.fixedPlan.edit);
    assertEquals(Charset.forName("IBM037-B"), c.fixedPlan.readCharset);
    assertTrue(c.fixedPlan.notice.contains("IBM037-B"), c.fixedPlan.notice);
  }

  @Test public void fixedNonBijectiveCharsetFallsBackToView() {
    App.Cli c = ok("--lrecl", "80", "--charset", "windows-1252", "f.dat");
    assertFalse(c.fixedPlan.edit);
    assertEquals(Charset.forName("windows-1252"), c.fixedPlan.readCharset);
    assertTrue(c.fixedPlan.notice.contains("VIEW"), c.fixedPlan.notice);
  }

  @Test public void fixedBijectiveCharsetStaysInEdit() {
    for (String name : new String[] { "ISO-8859-1", "IBM1047", "IBM037-B" }) {
      App.Cli c = ok("--lrecl", "80", "--charset", name, "f.dat");
      assertTrue(c.fixedPlan.edit, name);
      assertEquals(Charset.forName(name), c.fixedPlan.readCharset, name);
      assertEquals("", c.fixedPlan.notice, name);
    }
  }

  @Test public void textAcceptsTheWholeCharsetFileCatalog() {
    assertEquals(Charset.forName("UTF-8"), ok("--charset", "UTF-8", "f").charset);
    assertEquals(Charset.forName("UTF-8"), ok("--charset", "utf8", "f").charset);
    assertEquals(Charset.forName("GB18030"), ok("--charset", "GB18030", "f").charset);
    assertEquals(Charset.forName("KOI8-R"), ok("--charset", "KOI8-R", "f").charset);
    assertEquals(Charset.forName("IBM850"), ok("--charset", "IBM850", "f").charset);
    assertEquals(Charset.forName("windows-1252"), ok("--charset", "windows-1252", "f").charset);
    assertEquals(Charset.forName("US-ASCII"), ok("--charset", "US-ASCII", "f").charset);
    assertEquals(Charset.forName("x-MacRoman"), ok("--charset", "x-MacRoman", "f").charset);
  }

  @Test public void textRejectsEbcdicCharsets() {
    for (String n : new String[] { "IBM037", "IBM280", "IBM1047", "IBM500", "IBM037-B" }) {
      String e = err("--charset", n, "f");
      assertTrue(e.contains(n), n + ": " + e);
      assertTrue(e.contains("text"), e);
    }
  }

  @Test public void textRejectsCharsetsOutsideTheCharsetFileCatalog() {
    for (String n : new String[] { "UTF-16", "UTF-32", "ISO-2022-JP", "NOPE" }) {
      assertTrue(err("--charset", n, "f").contains(n), n);
    }
    assertTrue(err("f", "--charset").contains("--charset"));
  }

  @Test public void fixedRejectsMultibyteCharsets() {
    for (String n : new String[] { "UTF-8", "UTF-16", "GB18030" }) {
      String e = err("--charset", n, "--lrecl", "80", "f");
      assertTrue(e.contains(n), n + ": " + e);
      assertTrue(e.contains("single-byte"), e);
    }
  }

  @Test public void lreclMustBeAPositiveInteger() {
    assertTrue(err("--lrecl", "0", "f").contains("--lrecl"));
    assertTrue(err("--lrecl", "-3", "f").contains("--lrecl"));
    assertTrue(err("--lrecl", "abc", "f").contains("--lrecl"));
    assertTrue(err("--lrecl", "2.5", "f").contains("--lrecl"));
    assertTrue(err("--lrecl", "", "f").contains("--lrecl"));
    assertTrue(err("f", "--lrecl").contains("--lrecl"));       // valore mancante
    assertTrue(err("--lrecl", "250").contains("--lrecl"));     // nessun file
  }

  @Test public void fixedLreclIsCappedAt32760() {
    assertEquals(32760, ok("--lrecl", "32760", "f").lrecl);
    for (String bad : new String[] { "32761", "5000000", String.valueOf(Integer.MAX_VALUE) }) {
      String e = err("--lrecl", bad, "f");
      assertTrue(e.contains("32760"), bad + ": " + e);
    }
    // oltre l'int resta un errore di sintassi
    assertTrue(err("--lrecl", "9999999999", "f").contains("--lrecl"));
  }

  @Test public void unknownOptionsAndSecondFileAreUsageErrors() {
    assertTrue(err("--nope", "f").contains("--nope"));
    assertTrue(err("a.dat", "b.dat").contains("b.dat"));
  }

  @Test public void atOptionsAreNotMistakenForTheFile() {
    App.Cli c = ok("--at", "100", "200", "f.dat");
    assertTrue(c.atSet);
    assertEquals(100, c.atX);
    assertEquals(200, c.atY);
    assertEquals(Paths.get("f.dat"), c.file);
    // negativo: resta un numero di --at, non un'opzione
    App.Cli n = ok("--lrecl", "80", "--at", "-10", "-20", "f.dat");
    assertTrue(n.atSet);
    assertEquals(-10, n.atX);
    assertEquals(-20, n.atY);
    assertEquals(80, n.lrecl);
  }

  @Test public void malformedAtIsAUsageError() {
    assertTrue(err("f.dat", "--at", "10").contains("--at"));
    assertTrue(err("f.dat", "--at", "x", "y").contains("--at"));
  }

  @Test public void noArgumentsAtAll() {
    App.Cli c = ok();
    assertNull(c.file);
    assertFalse(c.view);
    assertNull(c.error);
    assertNull(App.Cli.parse(null).file);
  }

  @Test public void usageMentionsBothOptions() {
    assertTrue(App.Cli.USAGE.contains("--charset"));
    assertTrue(App.Cli.USAGE.contains("--lrecl"));
    assertTrue(App.Cli.USAGE.contains("--model"));
  }

  @Test public void modelNumbersAreTheFourScreenPresets() {
    App.Cli two = ok("--model", "2", "f.cbl");
    assertSame(ScreenGeometry.MODEL_80x24, two.model);
    assertEquals(Paths.get("f.cbl"), two.file);
    assertSame(ScreenGeometry.MODEL_80x32, ok("--model", "3", "f").model);
    assertSame(ScreenGeometry.MODEL_80x43, ok("--model", "4", "f").model);
    assertSame(ScreenGeometry.MODEL_132x27, ok("--model", "5", "f").model);
    // vale in qualunque posizione, anche senza file (file nuovo vuoto)
    assertSame(ScreenGeometry.MODEL_132x27, ok("f", "--model", "5").model);
    assertSame(ScreenGeometry.MODEL_80x32, ok("--model", "3").model);
  }

  @Test public void modelAcceptsACustomColumnsByRows() {
    assertEquals("100x40", ok("--model", "100x40", "f").model.label());
    assertEquals("255x64", ok("--model", "255x64", "f").model.label());
    assertEquals("40x12", ok("--model", "40x12", "f").model.label());
    assertEquals("100x40", ok("--model", "100X40", "f").model.label());
    assertEquals(0, ok("--model", "100x40", "f").model.modelNumber()); // non e' un modello 3270
  }

  @Test public void badModelValuesAreUsageErrors() {
    for (String v : new String[] { "1", "6", "0", "39x24", "256x24", "80x11", "80x65",
        "abc", "80x", "x24", "-3", "100x40x1", "" }) {
      String e = err("--model", v, "f");
      assertTrue(e.contains("--model"), e);
    }
    assertTrue(err("f", "--model").contains("--model")); // valore mancante
  }

  @Test public void swapDirAcceptsAnExistingWritableDirectory(@TempDir Path dir) {
    App.Cli c = ok("--swap-dir", dir.toString(), "f.cbl");
    assertEquals(dir, c.swapDir);
    assertEquals(Paths.get("f.cbl"), c.file);
    // vale in qualunque posizione, anche senza file
    assertEquals(dir, ok("--swap-dir", dir.toString()).swapDir);
    assertEquals(dir, ok("f.cbl", "--swap-dir", dir.toString()).swapDir);
    assertNull(ok("f.cbl").swapDir);
  }

  @Test public void badSwapOnValuesAreUsageErrors(@TempDir Path dir) throws Exception {
    Path missing = dir.resolve("not-there");
    assertTrue(err("--swap-dir", missing.toString(), "f")
        .contains("not an existing writable directory"));
    Path file = dir.resolve("plain.txt");
    java.nio.file.Files.write(file, new byte[0]);
    assertTrue(err("--swap-dir", file.toString(), "f")
        .contains("not an existing writable directory"));
    assertTrue(err("--swap-dir").contains("--swap-dir needs a directory"));
  }
}
