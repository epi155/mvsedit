package mvsedit.control;

import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Le scelte di <i>Open Special</i>: default, LRECL, charset e liste per modo. */
public class OpenSpecialOptionsTest {

  @Test public void textOpenIgnoresLreclAndHasNoWarning() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, false, "", "UTF-8");
    assertTrue(o.ok());
    assertFalse(o.view);
    assertFalse(o.fixed);
    assertEquals(0, o.lrecl);
    assertEquals("UTF-8", o.charset);
    assertEquals(StandardCharsets.UTF_8, o.charsetValue());
    assertEquals("", o.warning);
  }

  @Test public void viewOnlyForcesReadOnly() {
    OpenSpecialOptions o = OpenSpecialOptions.of(true, false, "80", "UTF-8");
    assertTrue(o.ok());
    assertTrue(o.view);
    assertFalse(o.fixed);
  }

  @Test public void fixedUsesTheGivenLrecl() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, true, "80", "ISO-8859-1");
    assertTrue(o.ok());
    assertTrue(o.fixed);
    assertEquals(80, o.lrecl);
    assertEquals(StandardCharsets.ISO_8859_1, o.charsetValue());
    assertEquals("", o.warning);
  }

  @Test public void defaultLreclIsEighty() {
    assertEquals(80, OpenSpecialOptions.DEFAULT_LRECL);
  }

  @Test public void fixedRejectsMissingOrNonPositiveLrecl() {
    for (String bad : new String[] { null, "", " ", "abc", "0", "-1", "3.5" }) {
      OpenSpecialOptions o = OpenSpecialOptions.of(false, true, bad, "ISO-8859-1");
      assertFalse(o.ok(), String.valueOf(bad));
      assertEquals("open.special.lrecl.invalid", o.errorKey);
    }
  }

  @Test public void fixedLreclIsCappedAt32760() {
    OpenSpecialOptions max = OpenSpecialOptions.of(false, true, "32760", "ISO-8859-1");
    assertTrue(max.ok());
    assertEquals(32760, max.lrecl);
    for (String bad : new String[] { "32761", "5000000" }) {
      OpenSpecialOptions o = OpenSpecialOptions.of(false, true, bad, "ISO-8859-1");
      assertFalse(o.ok(), bad);
      assertEquals("open.special.lrecl.invalid", o.errorKey);
    }
    assertEquals(Integer.valueOf(32760), OpenSpecialOptions.parseLrecl("32760"));
    assertNull(OpenSpecialOptions.parseLrecl("32761"));
  }

  @Test public void fixedRejectsMultibyteCharsets() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, true, "80", "UTF-8");
    assertFalse(o.ok());
    assertEquals("open.special.oneToOne", o.errorKey);
    assertEquals("UTF-8", o.errorArg);
  }

  @Test public void fixedRejectsNonBijectiveSingleByteCharsets() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, true, "80", "windows-1252");
    assertFalse(o.ok());
    assertEquals("open.special.oneToOne", o.errorKey);
  }

  @Test public void fixedAcceptsBijectiveVariants() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, true, "80", "IBM037-B");
    assertTrue(o.ok());
    assertEquals("IBM037-B", o.charset);
    assertEquals("", o.warning);
  }

  @Test public void unknownCharsetIsRejected() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, false, "", "no-such-charset");
    assertFalse(o.ok());
    assertEquals("open.special.charset.invalid", o.errorKey);
    assertEquals("no-such-charset", o.errorArg);
  }

  @Test public void textWarnsForSingleByteNonBijective() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, false, "", "windows-1252");
    assertTrue(o.ok());
    assertTrue(o.warning.contains("not one-to-one"), o.warning);
    assertTrue(o.warning.startsWith("TEXT:"), o.warning);
  }

  @Test public void textDoesNotWarnForMultibyte() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, false, "", "UTF-8");
    assertTrue(o.ok());
    assertEquals("", o.warning);
  }

  @Test public void textDoesNotWarnForBijectiveSingleByte() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, false, "", "ISO-8859-1");
    assertTrue(o.ok());
    assertEquals("", o.warning);
  }

  @Test public void withWarningAppendsToTheExistingOneAndKeepsTheChoices() {
    OpenSpecialOptions base = OpenSpecialOptions.of(true, false, "80", "windows-1252");
    assertTrue(base.warning.contains("not one-to-one"));
    OpenSpecialOptions o = base.withWarning("already open for EDIT in another tab");
    assertTrue(o.view);
    assertFalse(o.fixed);
    assertEquals(base.charset, o.charset);
    assertEquals(base.warning + " - already open for EDIT in another tab", o.warning);
  }

  @Test public void withWarningOnACleanOptionSetsJustTheExtraText() {
    OpenSpecialOptions o = OpenSpecialOptions.of(true, false, "", "UTF-8")
        .withWarning("already open for EDIT in another tab");
    assertEquals("already open for EDIT in another tab", o.warning);
  }

  @Test public void withWarningIgnoresBlankText() {
    OpenSpecialOptions base = OpenSpecialOptions.of(false, false, "", "UTF-8");
    assertSame(base, base.withWarning(null));
    assertSame(base, base.withWarning("   "));
  }

  @Test public void textComboIsOnlyTheCharsetFileList() {
    assertEquals(List.of("UTF-8", "ISO-8859-1", "windows-1252"),
        OpenSpecialOptions.textCharsetNames(List.of("UTF-8", "ISO-8859-1", "windows-1252")));
    assertEquals(List.of(), OpenSpecialOptions.textCharsetNames(null));
  }

  @Test public void fixedComboKeepsOnlyBijectiveSingleByte() {
    List<String> names = OpenSpecialOptions.fixedCharsetNames(
        List.of("UTF-8", "ISO-8859-1", "windows-1252"),
        List.of("ISO-8859-1", "IBM037", "IBM1047", "IBM037-B"));
    assertEquals(List.of("ISO-8859-1", "IBM037-B", "IBM1047"), names);
  }

  @Test public void fixedComboReplacesAnEbcdicBaseWithItsVariant() {
    assertEquals(List.of("IBM037-B", "IBM273-B"),
        OpenSpecialOptions.fixedCharsetNames(List.of(), List.of("IBM037", "IBM273")));
  }

  @Test public void fixedComboDropsAnEbcdicWithoutVariant() {
    assertEquals(List.of(), OpenSpecialOptions.fixedCharsetNames(List.of(), List.of("IBM420")));
  }

  @Test public void fixedComboDeduplicatesTheBaseAndItsVariant() {
    assertEquals(List.of("IBM037-B"),
        OpenSpecialOptions.fixedCharsetNames(List.of("IBM037-B"), List.of("IBM037")));
    assertEquals(List.of("IBM037-B"),
        OpenSpecialOptions.fixedCharsetNames(List.of("ibm037-b"), List.of("IBM037")));
  }

  @Test public void defaultFixedUsesTheActiveFileWhenEligible() {
    assertEquals("ISO-8859-1", OpenSpecialOptions.defaultFixedCharset(
        List.of("ISO-8859-1", "IBM037-B"), "ISO-8859-1"));
  }

  @Test public void defaultFixedMapsAnEligibleEbcdicBaseToItsVariant() {
    assertEquals("IBM037-B", OpenSpecialOptions.defaultFixedCharset(
        List.of("ISO-8859-1", "IBM037-B"), "IBM037"));
  }

  @Test public void defaultFixedFallsBackToTheFirstWhenTheActiveFileIsNotEligible() {
    assertEquals("ISO-8859-1", OpenSpecialOptions.defaultFixedCharset(
        List.of("ISO-8859-1", "IBM037-B"), "UTF-8"));
    assertEquals("ISO-8859-1", OpenSpecialOptions.defaultFixedCharset(
        List.of("ISO-8859-1", "IBM037-B"), "windows-1252"));
  }

  @Test public void defaultFixedIsNullWhenTheListIsEmpty() {
    assertNull(OpenSpecialOptions.defaultFixedCharset(List.of(), "ISO-8859-1"));
    assertNull(OpenSpecialOptions.defaultFixedCharset(null, "ISO-8859-1"));
  }

  @Test public void fixedNormalizesAnEbcdicBaseToItsVariant() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, true, "80", "IBM037");
    assertTrue(o.ok());
    assertEquals("IBM037-B", o.charset);
  }

  @Test public void fixedCharsetTestIsTheSanitizedOne() {
    assertTrue(OpenSpecialOptions.isFixedCharset("ISO-8859-1"));
    assertTrue(OpenSpecialOptions.isFixedCharset("IBM037-B"));
    assertTrue(OpenSpecialOptions.isFixedCharset("IBM1047"));
    assertTrue(OpenSpecialOptions.isFixedCharset("IBM037"), "base with a -B variant is normalized");
    assertFalse(OpenSpecialOptions.isFixedCharset("windows-1252"));
    assertFalse(OpenSpecialOptions.isFixedCharset("UTF-8"));
    assertFalse(OpenSpecialOptions.isFixedCharset(null));
  }

  @Test public void charsetComboIsFileListThenHexOnly() {
    List<String> names = OpenSpecialOptions.charsetNames(
        List.of("UTF-8", "ISO-8859-1"),
        List.of("ISO-8859-1", "IBM037", "IBM1047"));
    assertEquals(List.of("UTF-8", "ISO-8859-1", "IBM037", "IBM1047"), names);
  }

  @Test public void charsetComboDeduplicatesCaseInsensitively() {
    List<String> names = OpenSpecialOptions.charsetNames(
        List.of("UTF-8"), List.of("utf-8", "IBM037"));
    assertEquals(List.of("UTF-8", "IBM037"), names);
  }

  @Test public void charsetComboToleratesNulls() {
    assertEquals(List.of(), OpenSpecialOptions.charsetNames(null, null));
    assertEquals(List.of("IBM037"), OpenSpecialOptions.charsetNames(null, List.of("IBM037")));
  }

  @Test public void charsetNameIsCanonical() {
    OpenSpecialOptions o = OpenSpecialOptions.of(false, false, "", "utf-8");
    assertTrue(o.ok());
    assertEquals(Charset.forName("UTF-8").name(), o.charset);
  }

  @Test public void fixedCharsetNameCanonicalizesOrRejects() {
    assertEquals("IBM037-B", OpenSpecialOptions.fixedCharsetName("IBM037"));
    assertEquals("IBM1047", OpenSpecialOptions.fixedCharsetName("IBM1047"));
    assertEquals("ISO-8859-1", OpenSpecialOptions.fixedCharsetName("latin1"));
    assertNull(OpenSpecialOptions.fixedCharsetName("UTF-8"));
    assertNull(OpenSpecialOptions.fixedCharsetName("NO-SUCH-CHARSET"));
    assertNull(OpenSpecialOptions.fixedCharsetName(null));
  }

  @Test public void textCharsetNameAcceptsOnlySelectableText() {
    assertEquals("UTF-8", OpenSpecialOptions.textCharsetName("utf8"));
    assertEquals("ISO-8859-1", OpenSpecialOptions.textCharsetName("latin1"));
    assertNull(OpenSpecialOptions.textCharsetName("IBM037"));
    assertNull(OpenSpecialOptions.textCharsetName("UTF-16"));
    assertNull(OpenSpecialOptions.textCharsetName("NO-SUCH-CHARSET"));
    assertNull(OpenSpecialOptions.textCharsetName(null));
  }
}
