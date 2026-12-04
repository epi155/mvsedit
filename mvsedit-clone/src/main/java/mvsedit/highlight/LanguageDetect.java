package mvsedit.highlight;

import mvsedit.model.Buffer;

/** Extension + content sniffing. Menu override wins over everything. */
public final class LanguageDetect {
  private LanguageDetect() {}

  public static Language fromFileName(String name) {
    if (name == null) return Language.NONE;
    String n = name.toUpperCase();
    int dot = n.lastIndexOf('.');
    if (dot < 0) return Language.NONE; // bare member name: content sniffing decides
    String ext = n.substring(dot + 1);
    switch (ext) {
      case "CBL": case "COB": case "CPY": case "COBCOPY": return Language.COBOL;
      case "BMS": case "MAP": case "MDF": return Language.BMS;
      case "JCL": return Language.JCL;
      case "REX": case "REXX": case "EXEC": return Language.REXX;
      case "PNL": case "PANEL": return Language.ISPF_PANEL;
      // C / C++
      case "C": case "H": case "CPP": case "CC": case "CXX": case "HPP": case "HH":
      case "HXX": return Language.C;
      // Java
      case "JAVA": return Language.JAVA;
      // markup
      case "XML": case "XSD": case "XSL": case "XSLT": case "DTD": return Language.XML;
      case "HTML": case "HTM": case "XHTML": return Language.HTML;
      // data / config
      case "YAML": case "YML": return Language.YAML;
      case "JSON": return Language.JSON;
      case "SQL": case "DDL": case "DML": return Language.SQL;
      case "SH": case "BASH": case "KSH": case "ZSH": return Language.BASH;
      case "BAT": case "CMD": return Language.BATCH;
      case "PROPERTIES": case "INI": case "CONF": case "CFG": return Language.PROPERTIES;
      // web
      case "CSS": return Language.CSS;
      case "JS": case "MJS": case "CJS": return Language.JAVASCRIPT;
      case "TS": case "MTS": case "CTS": return Language.TYPESCRIPT;
      // LaTeX
      case "TEX": case "LTX": case "STY": case "CLS": case "DTX": return Language.LATEX;
      default: return Language.NONE;
    }
  }

  /** Sniff the first lines of content (up to 40). */
  public static Language fromContent(Buffer buf) {
    if (buf == null) return Language.NONE;
    int checked = 0;
    boolean copybookEntry = false, copybookClause = false;
    for (int i = 0; i < buf.size() && checked < 40; i++) {
      String t = buf.text(i).trim();
      if (t.isEmpty()) continue;
      checked++;
      String u = t.toUpperCase();
      if (u.contains("IDENTIFICATION DIVISION") || u.contains("PROGRAM-ID")
          || u.contains("WORKING-STORAGE") || u.contains("PROCEDURE DIVISION")) return Language.COBOL;
      // A pure COBOL copybook has no divisions: recognize a data description
      // entry (level + name, optional fixed-format sequence number) together
      // with a data clause, and let the language be COBOL when both appear.
      if (u.matches("^(\\d{1,6}\\s+)?\\d{1,2}\\s+[A-Z0-9_-]+.*")) copybookEntry = true;
      if (u.matches(".*\\b(PIC|PICTURE|REDEFINES|OCCURS|USAGE)\\b.*")) copybookClause = true;
      if (u.contains("DFHMSD") || u.contains("DFHMDI") || u.contains("DFHMDF")) return Language.BMS;
      if (u.contains("/* REXX") || (u.startsWith("/*") && u.contains("REXX"))) return Language.REXX;
      if (u.startsWith(")ATTR") || u.startsWith(")BODY") || u.startsWith(")PANEL")
          || u.startsWith(")INIT") || u.startsWith(")PROC")) return Language.ISPF_PANEL;
      // --- the newer languages ---
      if (u.startsWith("<?XML")) return Language.XML;
      if (u.startsWith("<!DOCTYPE HTML") || u.startsWith("<HTML")) return Language.HTML;
      // --- LaTeX: documentclass, usepackage, begin{document}... ---
      if (t.startsWith("\\documentclass") || t.startsWith("\\documentstyle")
          || t.startsWith("\\usepackage") || t.startsWith("\\newcommand")
          || t.startsWith("\\renewcommand") || t.startsWith("\\chapter")
          || t.startsWith("\\section") || t.startsWith("\\ProvidesPackage")
          || t.startsWith("\\ProvidesClass")
          || u.contains("\\BEGIN{DOCUMENT}")) return Language.LATEX;
      if (u.startsWith("#!/BIN/SH") || u.startsWith("#!/BIN/BASH") || u.startsWith("#!/USR/BIN/ENV")
          || u.startsWith("#!/BIN/KSH")) return Language.BASH;
      if (u.startsWith("#!")) return Language.BASH; // any shebang: a shell script
      if (u.startsWith("{") || u.startsWith("[")) return Language.JSON;
      if (u.startsWith("SELECT ") || u.startsWith("INSERT INTO") || u.startsWith("CREATE TABLE")
          || u.startsWith("UPDATE ") || u.startsWith("DELETE FROM")) return Language.SQL;
      if (u.startsWith("PACKAGE ") || u.startsWith("PUBLIC CLASS ") || u.startsWith("IMPORT JAVA"))
          return Language.JAVA;
      if (t.startsWith("#include") || t.startsWith("#define")) return Language.C;
      // --- JCL: //NAME JOB|EXEC|DD|... ---
      if (u.matches("^//\\S+\\s+(JOB|EXEC|DD|PROC|PEND|IF|SET|INCLUDE)\\b.*")) return Language.JCL;
      // --- TypeScript / JavaScript (before CSS: a TS interface looks like a rule) ---
      if (u.contains("INTERFACE ") || u.matches(".*:\\s*(STRING|NUMBER|BOOLEAN)\\b.*"))
        return Language.TYPESCRIPT;
      if ((u.contains("FUNCTION ") && u.contains("(")) || u.contains("=>") || u.contains("CONSOLE.LOG")
          || u.matches(".*\\b(CONST|LET|VAR)\\s+[A-Z_$][A-Z0-9_$]*\\s*=.*")
          || u.matches("IMPORT .* FROM .*")) return Language.JAVASCRIPT;
      // --- CSS: a rule with a selector, a property and a semicolon ---
      if (t.matches(".*\\{[^}]*:[^;{}]*;.*")) return Language.CSS;
    }
    if (copybookEntry && copybookClause) return Language.COBOL;
    return Language.NONE;
  }

  /** Resolve effective language: override > extension > content > NONE. */
  public static Language resolve(Language override, String fileName, Buffer buf) {
    if (override != null && override != Language.AUTO) return override;
    Language byExt = fromFileName(fileName);
    if (byExt != Language.NONE) return byExt;
    return fromContent(buf);
  }
}
