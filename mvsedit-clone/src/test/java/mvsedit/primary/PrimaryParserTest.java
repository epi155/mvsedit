package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The ';' sequence splitter: quote-aware, trims, drops empty segments. */
public class PrimaryParserTest {
  @Test public void singleCommandIsOneSegment() {
    assertEquals(List.of("X ALL"), PrimaryParser.splitCommands("X ALL"));
    assertEquals(List.of("F FOO ALL"), PrimaryParser.splitCommands("  F FOO ALL  "));
  }

  @Test public void splitsOnSemicolon() {
    assertEquals(List.of("X ALL", "F FOO ALL"),
        PrimaryParser.splitCommands("X ALL; F FOO ALL"));
    assertEquals(List.of("A", "B", "C"), PrimaryParser.splitCommands("A;B ;  C"));
  }

  @Test public void emptySegmentsAreDropped() {
    assertEquals(List.of(), PrimaryParser.splitCommands(""));
    assertEquals(List.of(), PrimaryParser.splitCommands(" ; ;; "));
    assertEquals(List.of("X ALL"), PrimaryParser.splitCommands(";X ALL;"));
  }

  @Test public void semicolonInsideQuotesIsOperandText() {
    assertEquals(List.of("F 'A;B'", "X ALL"),
        PrimaryParser.splitCommands("F 'A;B'; X ALL"));
    assertEquals(List.of("C \"A;B\" X"),
        PrimaryParser.splitCommands("C \"A;B\" X"));
    assertEquals(List.of("EDIT 'C:\\dir;1\\f.txt'", "SAVE"),
        PrimaryParser.splitCommands("EDIT 'C:\\dir;1\\f.txt'; SAVE"));
  }

  @Test public void typeSuffixAfterQuoteStillSplits() {
    assertEquals(List.of("F '4142'X", "X ALL"),
        PrimaryParser.splitCommands("F '4142'X; X ALL"));
  }

  @Test public void doubledQuoteKeepsSemicolonInside() {
    assertEquals(List.of("F 'it''s;x'", "SAVE"),
        PrimaryParser.splitCommands("F 'it''s;x'; SAVE"));
  }

  @Test public void unterminatedQuoteDoesNotSplitInsideIt() {
    assertEquals(List.of("F 'A;B"), PrimaryParser.splitCommands("F 'A;B"));
  }

  @Test public void nullIsEmpty() {
    assertEquals(List.of(), PrimaryParser.splitCommands(null));
  }

  @Test public void eachSegmentParsesAsItsOwnCommand() {
    List<String> parts = PrimaryParser.splitCommands("X ALL; F FOO ALL");
    assertEquals("X", PrimaryParser.parse(parts.get(0)).verb);
    assertEquals("F", PrimaryParser.parse(parts.get(1)).verb);
  }
}
