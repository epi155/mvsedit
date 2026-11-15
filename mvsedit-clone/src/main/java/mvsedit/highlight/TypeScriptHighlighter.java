package mvsedit.highlight;

import java.util.HashSet;
import java.util.Set;

/**
 * TypeScript: everything JavaScript knows plus the TypeScript keywords, the
 * type keywords and the declaration modifiers.
 */
public class TypeScriptHighlighter extends JavaScriptHighlighter {
  /** The TypeScript only keywords. */
  static final Set<String> TS_KW = words(
      "INTERFACE", "TYPE", "ENUM", "IMPLEMENTS", "DECLARE", "NAMESPACE", "MODULE",
      "READONLY", "PUBLIC", "PRIVATE", "PROTECTED", "ABSTRACT", "SATISFIES", "KEYOF",
      "INFER", "IS", "ASSERTS", "UNIQUE", "OVERRIDE", "ACCESSOR", "OUT", "AS",
      "ANY", "UNKNOWN", "NEVER", "STRING", "NUMBER", "BOOLEAN", "SYMBOL", "BIGINT",
      "OBJECT", "GLOBAL", "CONSTRUCTOR", "DELEGATE", "EVENT", "GET", "SET");

  /** The JavaScript keywords plus the TypeScript ones. */
  static final Set<String> KW;

  static {
    KW = new HashSet<>(JavaScriptHighlighter.KW);
    KW.addAll(TS_KW);
  }

  @Override protected Set<String> keywords() { return KW; }
}
