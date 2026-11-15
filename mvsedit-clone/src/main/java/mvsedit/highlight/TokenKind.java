package mvsedit.highlight;

/** Token categories for 3270 syntax highlight. */
public enum TokenKind {
  PLAIN, KEYWORD, STRING, NUMBER, COMMENT, SECTION, VAR, ATTR,
  /** COBOL: sequence area, file cols 1-6 (always yellow, even on comment lines). */
  SEQ,
  /** COBOL: paragraph/section definition in Area A (blue). */
  PARA_DEF,
  /** COBOL: EXEC..END-EXEC block span (dark cyan). */
  EXEC_BLK
}
