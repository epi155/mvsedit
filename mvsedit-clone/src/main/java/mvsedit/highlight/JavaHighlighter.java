package mvsedit.highlight;

import java.util.Set;

/** Java: keywords, annotations, strings, character literals, comments, numbers. */
public class JavaHighlighter extends CLikeHighlighter {
  static final Set<String> KW = words(
      "ABSTRACT", "ASSERT", "BOOLEAN", "BREAK", "BYTE", "CASE", "CATCH", "CHAR", "CLASS",
      "CONST", "CONTINUE", "DEFAULT", "DO", "DOUBLE", "ELSE", "ENUM", "EXTENDS", "FINAL",
      "FINALLY", "FLOAT", "FOR", "GOTO", "IF", "IMPLEMENTS", "IMPORT", "INSTANCEOF", "INT",
      "INTERFACE", "LONG", "NATIVE", "NEW", "PACKAGE", "PRIVATE", "PROTECTED", "PUBLIC",
      "RECORD", "RETURN", "SEALED", "SHORT", "STATIC", "STRICTFP", "SUPER", "SWITCH",
      "SYNCHRONIZED", "THIS", "THROW", "THROWS", "TRANSIENT", "TRY", "VOID", "VOLATILE",
      "WHILE", "VAR", "YIELD", "TRUE", "FALSE", "NULL");

  @Override protected Set<String> keywords() { return KW; }
}
