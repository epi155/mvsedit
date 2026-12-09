package mvsedit.cobol;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The PERFORM call tree of a COBOL program: parsing, loops, missing labels. */
public class CobolTreeTest {
  private static List<String> lines(String... rows) {
    return new ArrayList<>(Arrays.asList(rows));
  }

  /** A fixed format program with the given paragraphs (name + body lines). */
  private static List<String> program(String... body) {
    List<String> out = new ArrayList<>();
    out.add("       IDENTIFICATION DIVISION.");
    out.add("       PROGRAM-ID. TESTPGM.");
    out.add("       PROCEDURE DIVISION.");
    out.addAll(Arrays.asList(body));
    return out;
  }

  @Test public void readsTheProgramIdAndTheFirstLabel() {
    CobolTree.Program p = CobolTree.parse(program(
        "       A.", "           PERFORM B", "           EXIT.",
        "       B.", "           EXIT."));
    assertEquals("TESTPGM", p.programId);
    assertTrue(p.hasDivision);
    assertEquals("A", p.firstLabel);
    assertEquals(2, p.paras.size());
    assertTrue(p.has("a")); // the lookup is case insensitive
  }

  @Test public void aPerformBecomesAChild() {
    CobolTree.Program p = CobolTree.parse(program(
        "       A.", "           PERFORM B", "           EXIT.",
        "       B.", "           EXIT."));
    CobolTree.Node root = CobolTree.build(p, "A");
    assertEquals("A", root.display());
    assertEquals(1, root.children.size());
    assertEquals("B", root.children.get(0).display());
    assertTrue(root.children.get(0).children.isEmpty());
  }

  @Test public void aLoopIsMarkedWithAStarAndStops() {
    // A -> B -> A: the second A closes the loop
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "           EXIT.",
        "       B.",
        "           PERFORM A",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals("A", root.display());
    assertEquals("B", root.children.get(0).display());
    assertEquals("A*", root.children.get(0).children.get(0).display());
    assertTrue(root.children.get(0).children.get(0).children.isEmpty(), "the loop is not followed");
  }

  @Test public void aLabelMissingFromTheFileIsShownInParentheses() {
    // B lives in a COPY of the PROCEDURE DIVISION
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals("(B)", root.children.get(0).display());
    assertTrue(root.children.get(0).children.isEmpty());
  }

  @Test public void theCodeOfALabelEndsAtTheFirstExit() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "           EXIT.",
        "           PERFORM C", // after the EXIT: not part of A
        "       B.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(1, root.children.size());
    assertEquals("B", root.children.get(0).display());
  }

  @Test public void theCodeOfALabelEndsAtTheNextLabel() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "       B.",
        "           PERFORM C",
        "           EXIT.",
        "       C.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertEquals(1, p.paras.get("A").performs.size());
    assertEquals("B", p.paras.get("A").performs.get(0));
  }

  @Test public void anInlinePerformIsNotACall() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM VARYING I FROM 1 BY 1",
        "             UNTIL I > 10",
        "             DISPLAY I",
        "           END-PERFORM",
        "           PERFORM UNTIL DONE",
        "             DISPLAY 'X'",
        "           END-PERFORM",
        "           PERFORM 3 TIMES",
        "             DISPLAY 'Y'",
        "           END-PERFORM",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertTrue(p.paras.get("A").performs.isEmpty(), "inline PERFORMs are not calls");
  }

  @Test public void aPerformInACommentOrInALiteralIsNotACall() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "      * PERFORM B",
        "           DISPLAY 'PERFORM C'",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertTrue(p.paras.get("A").performs.isEmpty());
  }

  @Test public void aPerformThruKeepsOnlyTheFirstLabel() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "              THRU B-EX.",
        "           EXIT.",
        "       B.",
        "           EXIT.",
        "       B-EX.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(1, root.children.size());
    assertEquals("B", root.children.get(0).display());
  }

  @Test public void anUnknownRootHasNoTree() {
    CobolTree.Program p = CobolTree.parse(program("       A.", "           EXIT."));
    assertNull(CobolTree.build(p, "NOPE"));
    assertNotNull(CobolTree.build(p, ""));
  }

  @Test public void aProgramWithoutProcedureDivisionHasNoLabels() {
    CobolTree.Program p = CobolTree.parse(lines(
        "       IDENTIFICATION DIVISION.",
        "       PROGRAM-ID. X."));
    assertFalse(p.hasDivision);
    assertEquals("", p.firstLabel);
    assertNull(CobolTree.build(p, ""));
  }

  @Test public void theTextLooksLikeTheTreeCommand() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "           PERFORM D",
        "           EXIT.",
        "       B.",
        "           PERFORM E",
        "           EXIT.",
        "       D.",
        "           EXIT.");
    String text = TreeText.render(CobolTree.build(CobolTree.parse(src), "A"));
    assertEquals("A\n"
        + "├── B\n"
        + "│   └── (E)\n" // E is not in the file
        + "└── D\n", text);
  }

  @Test public void theBranchCharactersFollowTheLastChild() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "           PERFORM C",
        "           EXIT.",
        "       B.",
        "           PERFORM D",
        "           EXIT.",
        "       C.",
        "           EXIT.",
        "       D.",
        "           EXIT.");
    String text = TreeText.render(CobolTree.build(CobolTree.parse(src), "A"));
    assertEquals("A\n"
        + "├── B\n"
        + "│   └── D\n"
        + "└── C\n", text);
  }

  @Test public void aSelfPerformIsALoop() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM A",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals("A*", root.children.get(0).display());
  }

  @Test public void aFreeFormatProgramIsReadToo() {
    List<String> src = lines(
        "IDENTIFICATION DIVISION.",
        "PROGRAM-ID. FREEFMT.",
        "PROCEDURE DIVISION.",
        "MAIN.",
        "    PERFORM SUB.",
        "    STOP RUN.",
        "SUB.",
        "    DISPLAY 'HI'.",
        "    EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertEquals("FREEFMT", p.programId);
    assertEquals("MAIN", p.firstLabel);
    CobolTree.Node root = CobolTree.build(p, "");
    assertEquals("MAIN", root.display());
    assertEquals("SUB", root.children.get(0).display());
  }

  // ---- SECTIONs: the code of a section goes on until the next section ----

  /** A program written with sections: the code of a section is the whole
   *  section, the EXIT of a paragraph inside it does not end it. */
  private static List<String> sectionProgram() {
    return lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       MAIN-PARA.",
        "           PERFORM ELAB-SEC.",
        "           EXIT.",
        "       ELAB-SEC SECTION.",
        "           PERFORM STEP-A.",
        "       STEP-A.",
        "           PERFORM STEP-C.",
        "           EXIT.",
        "       STEP-B.",
        "           PERFORM STEP-D.",
        "           EXIT.",
        "       LAST-SEC SECTION.",
        "           PERFORM STEP-D.",
        "       STEP-D.",
        "           EXIT.");
  }

  @Test public void aSectionIsRecognizedAsSuch() {
    CobolTree.Program p = CobolTree.parse(sectionProgram());
    assertTrue(p.paras.get("ELAB-SEC").section);
    assertFalse(p.paras.get("STEP-A").section);
    assertTrue(p.paras.get("LAST-SEC").section);
  }

  @Test public void theCodeOfASectionGoesOnUntilTheNextSection() {
    // the EXIT of STEP-A does not end ELAB-SEC: the section runs to LAST-SEC
    CobolTree.Program p = CobolTree.parse(sectionProgram());
    List<String> sec = p.paras.get("ELAB-SEC").performs;
    assertTrue(sec.contains("STEP-A"), sec.toString());
    assertTrue(sec.contains("STEP-D"), sec.toString()); // called by STEP-B
  }

  @Test public void aSectionAtTheEndOfTheFileRunsToTheEnd() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       SEC-A SECTION.",
        "           PERFORM STEP-A.",
        "       STEP-A.",
        "           PERFORM STEP-B.",
        "           EXIT.",
        "       STEP-B.",
        "           PERFORM STEP-C.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertTrue(p.paras.get("SEC-A").performs.contains("STEP-B"), "the code of the section goes on");
  }

  @Test public void aParagraphInsideASectionStillEndsAtItsExit() {
    // STEP-A is a paragraph: its code ends at the EXIT, the section does not
    CobolTree.Program p = CobolTree.parse(sectionProgram());
    assertEquals(1, p.paras.get("STEP-A").performs.size());
    assertEquals("STEP-C", p.paras.get("STEP-A").performs.get(0));
  }

  @Test public void aSectionIsMarkedInTheTree() {
    CobolTree.Node root = CobolTree.build(CobolTree.parse(sectionProgram()), "MAIN-PARA");
    assertEquals("MAIN-PARA", root.display());
    assertEquals("ELAB-SEC (section)", root.children.get(0).display());
  }

  @Test public void aSectionCanBeTheRootOfTheTree() {
    CobolTree.Node root = CobolTree.build(CobolTree.parse(sectionProgram()), "ELAB-SEC");
    assertEquals("ELAB-SEC (section)", root.display());
    assertTrue(root.children.size() >= 2, "the calls of the whole section are children");
  }

  @Test public void aProgramWrittenOnlyWithSectionsWorks() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       SEC-A SECTION.",
        "           PERFORM SEC-B.",
        "       SEC-B SECTION.",
        "           PERFORM SEC-C.",
        "       SEC-C SECTION.",
        "           DISPLAY 'DONE'.");
    CobolTree.Program p = CobolTree.parse(src);
    assertEquals("SEC-A", p.firstLabel);
    CobolTree.Node root = CobolTree.build(p, "");
    assertEquals("SEC-A (section)", root.display());
    assertEquals("SEC-B (section)", root.children.get(0).display());
    assertEquals("SEC-C (section)", root.children.get(0).children.get(0).display());
  }

  // ---- the sequence area (the first six columns) can hold a user comment ----

  @Test public void aLabelIsFoundWhenTheSequenceAreaHasAUserComment() {
    // the first six columns are the sequence area: the compiler ignores them,
    // so a user comment there must not hide the label
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "DOCU   MAIN-PARA.",
        "           PERFORM ELAB-SEC.",
        "           EXIT.",
        "DOCU   ELAB-SEC SECTION.",
        "           PERFORM STEP-A.",
        "DOCU   STEP-A.",
        "           PERFORM STEP-C.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertTrue(p.has("MAIN-PARA"), p.order.toString());
    assertTrue(p.has("ELAB-SEC"), p.order.toString());
    assertTrue(p.has("STEP-A"), p.order.toString());
    assertEquals("MAIN-PARA", p.firstLabel);
    assertTrue(p.paras.get("ELAB-SEC").section);
    assertFalse(p.paras.get("STEP-A").section);
    assertEquals("ELAB-SEC", p.paras.get("MAIN-PARA").performs.get(0));
  }

  @Test public void theSequenceAreaOfALabelIsNotScannedForPerforms() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "DOCU   MAIN-PARA.",
        "           PERFORM STEP-A.",
        "           EXIT.",
        "DOCU   STEP-A.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertEquals(1, p.paras.get("MAIN-PARA").performs.size());
    assertEquals("STEP-A", p.paras.get("MAIN-PARA").performs.get(0));
  }

  @Test public void aSequenceNumberIsStillSkipped() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "000100 MAIN-PARA.",
        "           PERFORM STEP-A.",
        "           EXIT.",
        "000200 STEP-A.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertTrue(p.has("MAIN-PARA"), p.order.toString());
    assertTrue(p.has("STEP-A"), p.order.toString());
  }

  // ---- CALL and CICS LINK: the external programs ----

  @Test public void aCallWithALiteralNamesTheProgram() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           CALL 'BTIO0032' USING CMIO0032.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(1, root.children.size());
    assertEquals(">> BTIO0032 (call)", root.children.get(0).display());
    assertTrue(root.children.get(0).children.isEmpty(), "an external program is a leaf");
  }

  @Test public void aCallWithAVariableUsesTheNameOfTheVariable() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           CALL BTIO0032 USING CMIO0032.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(">> BTIO0032 (call)", root.children.get(0).display());
  }

  @Test public void aCicsLinkNamesTheProgramOfTheProgramOperand() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           LINK PROGRAM (TPSMIN0L) COMMAREA (CMSMIN00)",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(1, root.children.size());
    assertEquals(">> TPSMIN0L (link)", root.children.get(0).display());
  }

  @Test public void aCicsLinkSpreadOverSeveralLinesIsFound() {
    // the EXEC CICS form: the LINK and its operands are on separate lines
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           EXEC CICS",
        "              LINK",
        "              PROGRAM  (TPSMIN0L)",
        "              COMMAREA (CMSMIN00)",
        "              LENGTH   (LENGTH OF CMSMIN00)",
        "           END-EXEC.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(1, root.children.size());
    assertEquals(">> TPSMIN0L (link)", root.children.get(0).display());
  }

  @Test public void aCallKeepsTheOrderOfTheSource() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "           CALL 'XPROG'",
        "           PERFORM C",
        "           EXIT.",
        "       B.",
        "           EXIT.",
        "       C.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(3, root.children.size());
    assertEquals("B", root.children.get(0).display());
    assertEquals(">> XPROG (call)", root.children.get(1).display());
    assertEquals("C", root.children.get(2).display());
  }

  @Test public void aCallInACommentOrInALiteralIsNotACall() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "      * CALL 'XPROG'",
        "           DISPLAY 'CALL ''YPROG'''",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertTrue(root.children.isEmpty(), "a CALL in a comment or in a literal is not a call");
  }

  // ---- column 7 indicator: debug, comment, continuation, invalid ----

  /** A fixed line whose code starts at column 8 and whose tail is at column 73. */
  private static String at73(String code, String tail) {
    StringBuilder sb = new StringBuilder("       ").append(code);
    while (sb.length() < 72) sb.append(' ');
    return sb.append(tail).toString();
  }

  @Test public void debugIndicatorLinesAreCode() {
    for (char d : new char[] { 'D', 'd' }) {
      List<String> src = lines(
          "       IDENTIFICATION DIVISION.",
          "       PROCEDURE DIVISION.",
          "      " + d + "MAIN.",
          "      " + d + "    PERFORM SUB.",
          "      " + d + "    EXIT.",
          "       SUB.",
          "           EXIT.");
      CobolTree.Program p = CobolTree.parse(src);
      assertEquals("MAIN", p.firstLabel, "D is a debugging line, still code");
      assertEquals("SUB", p.paras.get("MAIN").performs.get(0));
    }
  }

  @Test public void aSlashInColumnSevenIsACommentToo() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "      / PERFORM B",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertTrue(p.paras.get("A").performs.isEmpty());
  }

  @Test public void aWrongIndicatorIgnoresTheLine() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "      X    PERFORM C",
        "           EXIT.",
        "       B.",
        "           EXIT.",
        "       C.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertEquals(Arrays.asList("B"), p.paras.get("A").performs);
  }

  @Test public void aContinuationLineIsNotAStatement() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "      -    PERFORM C",
        "      -GHOST.",
        "           EXIT.",
        "       B.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertEquals(Arrays.asList("B"), p.paras.get("A").performs,
        "a continuation is not a new statement");
    assertFalse(p.has("GHOST"), "a continuation does not define a label");
  }

  @Test public void theIdentificationAreaIsIgnored() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        at73("           DISPLAY 'X'", "           PERFORM B"),
        "           EXIT.",
        "       B.",
        "           EXIT.");
    CobolTree.Program p = CobolTree.parse(src);
    assertTrue(p.paras.get("A").performs.isEmpty(), "columns 73+ are not code");
  }

  @Test public void aDivisionInTheIdentificationAreaIsIgnored() {
    List<String> src = lines(
        at73("IDENTIFICATION DIVISION.", "       PROCEDURE DIVISION."));
    CobolTree.Program p = CobolTree.parse(src);
    assertFalse(p.hasDivision);
  }

  @Test public void aProgramIdInTheIdentificationAreaIsIgnored() {
    List<String> src = lines(
        at73("IDENTIFICATION DIVISION.", "       PROGRAM-ID. GHOST."));
    assertEquals("", CobolTree.programId(src));
  }

  @Test public void aCallOfAProgramThatIsAlsoALabelStaysALeaf() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           CALL 'BTIO0032'",
        "           EXIT.",
        "       BTIO0032.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(">> BTIO0032 (call)", root.children.get(0).display());
    assertTrue(root.children.get(0).children.isEmpty(), "the tree does not go inside the called program");
  }

  // ---- the line of every label: JTREE's GOTO locates it ----

  @Test public void everyNodeKnowsTheLineOfItsLabel() {
    List<String> src = program(
        "       A.", "           PERFORM B", "           EXIT.",
        "       B.", "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals(3, root.line, "A is on the 4th line of the file (0-based)");
    assertEquals(6, root.children.get(0).line, "B is on the 7th line");
  }

  @Test public void aSectionCarriesTheLineOfItsDefinition() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       MAIN.",
        "           PERFORM SEC-A.",
        "           EXIT.",
        "       SEC-A SECTION.",
        "           PERFORM STEP-A.",
        "       STEP-A.",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "MAIN");
    assertEquals(5, root.children.get(0).line, "SEC-A SECTION is on the 6th line");
    assertEquals("SEC-A (section)", root.children.get(0).display());
  }

  @Test public void aNodeWithNoLineInTheFileHasMinusOne() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM GHOST",   // in a COPY: not in this file
        "           CALL 'XPROG'",     // external program
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    assertEquals("(GHOST)", root.children.get(0).display());
    assertEquals(-1, root.children.get(0).line, "a missing label has no line");
    assertEquals(">> XPROG (call)", root.children.get(1).display());
    assertEquals(-1, root.children.get(1).line, "an external program has no line");
  }

  @Test public void aLoopNodePointsToTheLineOfTheLabelItCloses() {
    List<String> src = lines(
        "       IDENTIFICATION DIVISION.",
        "       PROCEDURE DIVISION.",
        "       A.",
        "           PERFORM B",
        "           EXIT.",
        "       B.",
        "           PERFORM A",
        "           EXIT.");
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "A");
    CobolTree.Node loop = root.children.get(0).children.get(0);
    assertEquals("A*", loop.display());
    assertEquals(2, loop.line, "A is on the 3rd line of the file");
  }

  @Test public void aVeryDeepPerformChainIsCappedAndDoesNotOverflowTheStack() {
    int n = 4000;
    List<String> src = new ArrayList<>();
    src.add("       IDENTIFICATION DIVISION.");
    src.add("       PROCEDURE DIVISION.");
    for (int i = 0; i < n; i++) {
      src.add(String.format("       P%05d.", i));
      if (i + 1 < n) src.add(String.format("           PERFORM P%05d", i + 1));
      src.add("           EXIT.");
    }
    CobolTree.Node root = CobolTree.build(CobolTree.parse(src), "P00000");
    assertNotNull(root);
    int depth = 0;
    CobolTree.Node cur = root;
    while (!cur.children.isEmpty()) {
      cur = cur.children.get(0);
      depth++;
    }
    assertEquals(CobolTree.MAX_DEPTH, depth, "the chain stops at the depth cap");
  }

  @Test public void treeTextRendersADeepChainIterativelyAndTruncates() {
    CobolTree.Node root = new CobolTree.Node("N0", false, false);
    CobolTree.Node cur = root;
    for (int i = 1; i < 3000; i++) {
      CobolTree.Node next = new CobolTree.Node("N" + i, false, false);
      cur.children.add(next);
      cur = next;
    }
    String text = TreeText.render(root);
    assertTrue(text.startsWith("N0\n└── N1\n"), text.substring(0, 40));
    assertTrue(text.endsWith("... (tree truncated)\n"), "truncation note");
    long lines = text.lines().count();
    assertTrue(lines <= CobolTree.MAX_DEPTH + 2, "lines=" + lines);
  }

  @Test public void treeTextStopsAtTheCharacterCap() {
    CobolTree.Node root = new CobolTree.Node("ROOT", false, false);
    for (int i = 0; i < 100; i++) root.children.add(new CobolTree.Node("CHILD-" + i, false, false));
    String text = TreeText.render(root, 120);
    assertTrue(text.endsWith(TreeText.TRUNCATED), text);
    assertTrue(text.length() <= 120 + TreeText.TRUNCATED.length(), "length=" + text.length());
    assertTrue(text.startsWith("ROOT\n"), "the root is always there");
  }
}
