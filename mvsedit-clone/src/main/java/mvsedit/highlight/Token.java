package mvsedit.highlight;

/** Half-open [start, start+length) span over the source line. */
public class Token {
  public final int start;
  public final int length;
  public final TokenKind kind;

  public Token(int start, int length, TokenKind kind) {
    this.start = start;
    this.length = length;
    this.kind = kind == null ? TokenKind.PLAIN : kind;
  }

  public int end() { return start + length; }

  @Override public String toString() { return kind + "@" + start + "+" + length; }
}
