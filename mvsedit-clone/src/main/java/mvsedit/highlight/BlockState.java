package mvsedit.highlight;

/** Carried from one line to the next (multi-line constructs). */
public class BlockState {
  public boolean inBlockComment = false;
  /** Inside an EXEC..END-EXEC block (COBOL). */
  public boolean inExec = false;
  /** Inside a CSS rule body (between the braces). */
  public boolean inCssBlock = false;
  /** Inside a JavaScript template literal (backquoted, spans several lines). */
  public boolean inTemplate = false;
  /** Inside the body of a verbatim-like LaTeX environment (not LaTeX text). */
  public boolean inVerbatim = false;
  /**
   * LaTeX display math open across lines: 0 = none, 1 = {@code $$...$$},
   * 2 = {@code \[...\]}, 3 = a math environment ({@code equation}, {@code align}
   * ...), closed by {@code \end{...}}.
   */
  public int mathMode = 0;
  public BlockState copy() {
    BlockState c = new BlockState();
    c.inBlockComment = inBlockComment;
    c.inExec = inExec;
    c.inCssBlock = inCssBlock;
    c.inTemplate = inTemplate;
    c.inVerbatim = inVerbatim;
    c.mathMode = mathMode;
    return c;
  }
  /** True when the other state carries the same flags (all the fields). */
  public boolean sameAs(BlockState other) {
    if (other == null) return false;
    return inBlockComment == other.inBlockComment && inExec == other.inExec
        && inCssBlock == other.inCssBlock && inTemplate == other.inTemplate
        && inVerbatim == other.inVerbatim && mathMode == other.mathMode;
  }
}
