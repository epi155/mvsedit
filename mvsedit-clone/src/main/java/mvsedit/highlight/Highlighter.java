package mvsedit.highlight;

import java.util.List;

/** Line lexer; may read/update state for multi-line constructs. */
public interface Highlighter {
  /**
   * The spans of one line. <b>The list must be in ascending {@code start}
   * order</b>: {@link Highlighters#clip} finds the visible window with a
   * binary search, so the paint stays cheap on a huge (minified) line.
   */
  List<Token> tokens(String line, BlockState state);
}
