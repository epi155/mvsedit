package mvsedit.prefix;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class PrefixParserTest {
  @Test public void labelDefs() {
    PrefixParser.Parsed p = PrefixParser.parse(".here");
    assertTrue(p.valid);
    assertEquals("LABELDEF", p.op);
    assertEquals("HERE", p.name);
    PrefixParser.Parsed q = PrefixParser.parse(".A1_B2");
    assertTrue(q.valid);
    assertEquals("A1_B2", q.name);
  }

  @Test public void labelRejects() {
    assertFalse(PrefixParser.parse(".").valid);
    assertFalse(PrefixParser.parse(".1ABC").valid); // must start with a letter
    assertFalse(PrefixParser.parse(".-X").valid);
    assertFalse(PrefixParser.parse(".A B").valid); // space splits tokens upstream; raw with space invalid
  }

  @Test public void existingOpsUnaffected() {
    assertEquals("C", PrefixParser.parse("C3").op);
    assertEquals("CC", PrefixParser.parse("CC").op);
    assertFalse(PrefixParser.parse("Q").valid);
  }

  @Test public void dataAndColumnShiftsStayDistinct() {
    assertEquals("<", PrefixParser.parse("<3").op);
    assertEquals(">", PrefixParser.parse(">").op);
    assertEquals("(", PrefixParser.parse("(3").op);
    assertEquals(")", PrefixParser.parse(")").op);
    assertEquals(3, PrefixParser.parse("(3").count);
    PrefixParser.Parsed block = PrefixParser.parse("((");
    assertTrue(block.valid);
    assertTrue(block.block);
    assertEquals("((", block.op);
    assertEquals("))", PrefixParser.parse("))").op);
  }

  /** UCC/UCUC and LCC/LCLC are the two spellings of the same case block. */
  @Test public void caseBlockSpellingsAreEquivalents() {
    for (String raw : new String[] {"UCC", "UCUC", "ucc", "ucuc"}) {
      PrefixParser.Parsed p = PrefixParser.parse(raw);
      assertTrue(p.valid, raw);
      assertEquals("UCC", p.op, raw);
      assertTrue(p.block, raw);
    }
    for (String raw : new String[] {"LCC", "LCLC", "lcc", "lclc"}) {
      PrefixParser.Parsed p = PrefixParser.parse(raw);
      assertTrue(p.valid, raw);
      assertEquals("LCC", p.op, raw);
      assertTrue(p.block, raw);
    }
    // the single-row forms stay singles
    assertFalse(PrefixParser.parse("UC").block);
    assertFalse(PrefixParser.parse("LC").block);
    assertEquals(3, PrefixParser.parse("UC3").count);
    PrefixParser.Parsed none = PrefixParser.parse("UCUCX"); // not a spelling
    assertFalse(none.valid);
  }

  @Test public void countPresenceDistinguishesBareIFromI1() {
    PrefixParser.Parsed bare = PrefixParser.parse("I");
    assertTrue(bare.valid);
    assertFalse(bare.hasCount);
    assertEquals(0, bare.count);
    PrefixParser.Parsed one = PrefixParser.parse("I1");
    assertTrue(one.valid);
    assertTrue(one.hasCount);
    assertEquals(1, one.count);
    PrefixParser.Parsed three = PrefixParser.parse("i3");
    assertTrue(three.hasCount);
    assertEquals(3, three.count);
  }
}
