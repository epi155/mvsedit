package mvsedit.highlight;

import java.util.List;
import java.util.Set;

/** C / C++: keywords, preprocessor directives, strings, comments, numbers. */
public class CHighlighter extends CLikeHighlighter {
  static final Set<String> KW = words(
      "ALIGNAS", "ALIGNOF", "AND", "AND_EQ", "AS", "ATOMIC", "AUTO", "BITAND", "BITOR",
      "BOOL", "BREAK", "CASE", "CATCH", "CHAR", "CHAR8_T", "CHAR16_T", "CHAR32_T", "CLASS",
      "COMPL", "CONCEPT", "CONST", "CONSTEXPR", "CONSTINIT", "CONST_CAST", "CONTAINS",
      "CO_AWAIT", "CO_RETURN", "CO_YIELD", "DECLTYPE", "DEFAULT", "DELETE", "DO", "DOUBLE",
      "DYNAMIC_CAST", "ELSE", "ENUM", "EXPLICIT", "EXPORT", "EXTERN", "FALSE", "FLOAT",
      "FOR", "FRIEND", "GOTO", "IF", "INLINE", "INT", "LONG", "MUTABLE", "NAMESPACE", "NEW",
      "NOEXCEPT", "NOT", "NOT_EQ", "NULLPTR", "OPERATOR", "OR", "OR_EQ", "PRIVATE",
      "PROTECTED", "PUBLIC", "REFLEXPR", "REGISTER", "REINTERPRET_CAST", "REQUIRES",
      "RETURN", "SHORT", "SIGNED", "SIZEOF", "STATIC", "STATIC_ASSERT", "STATIC_CAST",
      "STRUCT", "SWITCH", "SYNCHRONIZED", "TEMPLATE", "THIS", "THREAD_LOCAL", "THROW",
      "TRUE", "TRY", "TYPEDEF", "TYPEID", "TYPENAME", "UNION", "UNSIGNED", "USING",
      "VIRTUAL", "VOID", "VOLATILE", "WCHAR_T", "WHILE", "XOR", "XOR_EQ");

  @Override protected Set<String> keywords() { return KW; }

  /** Preprocessor directive: #include, #define, #ifdef... (the directive word). */
  @Override protected int extra(String line, int i, List<Token> out, BlockState state) {
    if (line.charAt(i) != '#') return i;
    // only at the start of the line (ignoring blanks)
    for (int k = 0; k < i; k++) if (!Character.isWhitespace(line.charAt(k))) return i;
    int j = i + 1;
    while (j < line.length() && Character.isLetter(line.charAt(j))) j++;
    if (j > i + 1) { out.add(new Token(i, j - i, TokenKind.SECTION)); return j; }
    return i;
  }
}
