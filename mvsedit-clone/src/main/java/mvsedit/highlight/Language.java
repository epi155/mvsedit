package mvsedit.highlight;

import java.util.Locale;

/** Supported (or auto-detected) source languages. */
public enum Language {
  AUTO, NONE, COBOL, BMS, JCL, REXX, ISPF_PANEL,
  C, JAVA, XML, YAML, SQL, BASH, BATCH, JSON, HTML, PROPERTIES,
  CSS, JAVASCRIPT, TYPESCRIPT, LATEX;

  public String label() {
    switch (this) {
      case AUTO: return "Auto";
      case NONE: return "Off";
      case ISPF_PANEL: return "ISPF Panel";
      case C: return "C/C++";
      case JAVA: return "Java";
      case XML: return "XML";
      case YAML: return "YAML";
      case SQL: return "SQL";
      case BASH: return "Bash";
      case BATCH: return "Batch";
      case JSON: return "JSON";
      case HTML: return "HTML";
      case PROPERTIES: return "Properties";
      case CSS: return "CSS";
      case JAVASCRIPT: return "JavaScript";
      case TYPESCRIPT: return "TypeScript";
      case LATEX: return "LaTeX";
      default: return name();
    }
  }

  public static Language fromLabel(String s) {
    if (s == null) return AUTO;
    String k = s.trim();
    for (Language l : values()) {
      if (l.label().equalsIgnoreCase(k) || l.name().equalsIgnoreCase(k)) return l;
    }
    switch (k.toUpperCase(Locale.ROOT)) {
      case "PANEL": return ISPF_PANEL;
      case "JS": case "ECMASCRIPT": return JAVASCRIPT;
      case "TS": return TYPESCRIPT;
      case "TEX": case "LATEX2E": return LATEX;
      case "STYLESHEET": return CSS;
      default: return AUTO;
    }
  }
}
