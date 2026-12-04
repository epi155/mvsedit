package mvsedit.highlight;

import mvsedit.model.Buffer;
import mvsedit.model.Line;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class LanguageDetectTest {
  private Buffer buf(String... rows) {
    Buffer b = new Buffer();
    for (String r : rows) b.getLines().add(new Line(r));
    return b;
  }

  @Test public void byExtension() {
    assertEquals(Language.COBOL, LanguageDetect.fromFileName("prog.cbl"));
    assertEquals(Language.BMS, LanguageDetect.fromFileName("map.bms"));
    assertEquals(Language.REXX, LanguageDetect.fromFileName("tool.rexx"));
    assertEquals(Language.ISPF_PANEL, LanguageDetect.fromFileName("menu.pnl"));
    assertEquals(Language.NONE, LanguageDetect.fromFileName("notes.txt"));
    assertEquals(Language.NONE, LanguageDetect.fromFileName("TPGEG130"));
  }

  @Test public void byExtensionNewLanguages() {
    assertEquals(Language.C, LanguageDetect.fromFileName("main.c"));
    assertEquals(Language.C, LanguageDetect.fromFileName("main.cpp"));
    assertEquals(Language.C, LanguageDetect.fromFileName("header.hpp"));
    assertEquals(Language.C, LanguageDetect.fromFileName("main.h"));
    assertEquals(Language.JAVA, LanguageDetect.fromFileName("App.java"));
    assertEquals(Language.XML, LanguageDetect.fromFileName("config.xml"));
    assertEquals(Language.XML, LanguageDetect.fromFileName("schema.xsd"));
    assertEquals(Language.HTML, LanguageDetect.fromFileName("page.html"));
    assertEquals(Language.HTML, LanguageDetect.fromFileName("page.htm"));
    assertEquals(Language.YAML, LanguageDetect.fromFileName("app.yaml"));
    assertEquals(Language.YAML, LanguageDetect.fromFileName("app.yml"));
    assertEquals(Language.JSON, LanguageDetect.fromFileName("data.json"));
    assertEquals(Language.SQL, LanguageDetect.fromFileName("q.sql"));
    assertEquals(Language.SQL, LanguageDetect.fromFileName("schema.ddl"));
    assertEquals(Language.BASH, LanguageDetect.fromFileName("run.sh"));
    assertEquals(Language.BASH, LanguageDetect.fromFileName("run.bash"));
    assertEquals(Language.BATCH, LanguageDetect.fromFileName("go.bat"));
    assertEquals(Language.BATCH, LanguageDetect.fromFileName("go.cmd"));
    assertEquals(Language.PROPERTIES, LanguageDetect.fromFileName("app.properties"));
    assertEquals(Language.PROPERTIES, LanguageDetect.fromFileName("app.ini"));
    assertEquals(Language.JCL, LanguageDetect.fromFileName("run.jcl"));
    assertEquals(Language.CSS, LanguageDetect.fromFileName("site.css"));
    assertEquals(Language.JAVASCRIPT, LanguageDetect.fromFileName("app.js"));
    assertEquals(Language.JAVASCRIPT, LanguageDetect.fromFileName("app.mjs"));
    assertEquals(Language.TYPESCRIPT, LanguageDetect.fromFileName("app.ts"));
  }

  @Test public void byContentNewLanguages() {
    assertEquals(Language.XML, LanguageDetect.fromContent(buf("<?xml version=\"1.0\"?>")));
    assertEquals(Language.HTML, LanguageDetect.fromContent(buf("<!DOCTYPE html>", "<html>")));
    assertEquals(Language.BASH, LanguageDetect.fromContent(buf("#!/bin/sh", "echo hi")));
    assertEquals(Language.BASH, LanguageDetect.fromContent(buf("#!/usr/bin/env bash")));
    assertEquals(Language.JSON, LanguageDetect.fromContent(buf("{\"a\": 1}")));
    assertEquals(Language.SQL, LanguageDetect.fromContent(buf("SELECT a FROM t")));
    assertEquals(Language.SQL, LanguageDetect.fromContent(buf("CREATE TABLE t (a INT)")));
    assertEquals(Language.JAVA, LanguageDetect.fromContent(buf("package com.example;")));
    assertEquals(Language.C, LanguageDetect.fromContent(buf("#include <stdio.h>")));
    assertEquals(Language.JCL, LanguageDetect.fromContent(buf("//JOB1    JOB (ACCT),'NAME'")));
    assertEquals(Language.JCL, LanguageDetect.fromContent(buf("//STEP1   EXEC PGM=IEFBR14")));
    assertEquals(Language.CSS, LanguageDetect.fromContent(buf("body { color: red; }")));
    assertEquals(Language.JAVASCRIPT, LanguageDetect.fromContent(buf("function f(x) { return x; }")));
    assertEquals(Language.JAVASCRIPT, LanguageDetect.fromContent(buf("const f = (x) => x;")));
    assertEquals(Language.TYPESCRIPT, LanguageDetect.fromContent(buf("interface User { name: string; }")));
  }

  @Test public void everyLanguageHasAHighlighter() {
    // no language may fall back to "no highlighting" by accident
    for (Language l : Language.values()) {
      if (l == Language.AUTO || l == Language.NONE) continue;
      Highlighter h = Highlighters.forLanguage(l);
      assertNotNull(h, l.label());
      List<Token> t = h.tokens("int x = 1; // c", new BlockState());
      assertNotNull(t, l.label());
    }
  }

  @Test public void newLanguageLabels() {
    assertEquals("C/C++", Language.C.label());
    assertEquals("Java", Language.JAVA.label());
    assertEquals("XML", Language.XML.label());
    assertEquals("YAML", Language.YAML.label());
    assertEquals("SQL", Language.SQL.label());
    assertEquals("Bash", Language.BASH.label());
    assertEquals("Batch", Language.BATCH.label());
    assertEquals("JSON", Language.JSON.label());
    assertEquals("HTML", Language.HTML.label());
    assertEquals("Properties", Language.PROPERTIES.label());
    assertEquals("JCL", Language.JCL.label());
    assertEquals("CSS", Language.CSS.label());
    assertEquals("JavaScript", Language.JAVASCRIPT.label());
    assertEquals("TypeScript", Language.TYPESCRIPT.label());
    // the aliases accepted by the HILITE command
    assertEquals(Language.JAVASCRIPT, Language.fromLabel("JS"));
    assertEquals(Language.JAVASCRIPT, Language.fromLabel("ECMAScript"));
    assertEquals(Language.TYPESCRIPT, Language.fromLabel("TS"));
    assertEquals(Language.CSS, Language.fromLabel("stylesheet"));
    // round trip through the label (the menu stores the label)
    for (Language l : Language.values())
      assertEquals(l, Language.fromLabel(l.label()));
  }

  @Test public void byContent() {
    assertEquals(Language.COBOL, LanguageDetect.fromContent(buf("       IDENTIFICATION DIVISION.")));
    assertEquals(Language.BMS, LanguageDetect.fromContent(buf("MAP1     DFHMSD TYPE=MAP")));
    assertEquals(Language.REXX, LanguageDetect.fromContent(buf("/* REXX */", "SAY 'hi'")));
    assertEquals(Language.ISPF_PANEL, LanguageDetect.fromContent(buf(")ATTR", ")BODY")));
    assertEquals(Language.NONE, LanguageDetect.fromContent(buf("hello world")));
  }

  @Test public void aPureCopybookIsRecognizedWithoutAnExtension() {
    assertEquals(Language.COBOL, LanguageDetect.fromContent(buf(
        "01 CUSTOMER-RECORD.",
        "   05 CUST-ID PIC X(08).",
        "   05 ADDRESS.",
        "      10 STREET PIC X(25).")));
    assertEquals(Language.COBOL, LanguageDetect.fromContent(buf(
        "000100 01 R.",
        "000200     05 A PIC X(4).")));
    // a level entry alone is not enough, nor is a clause alone
    assertEquals(Language.NONE, LanguageDetect.fromContent(buf("01 SOMETHING.")));
    assertEquals(Language.NONE, LanguageDetect.fromContent(buf("PIC X(4)")));
  }

  @Test public void precedence() {
    Buffer b = buf("       IDENTIFICATION DIVISION.");
    // override wins over everything
    assertEquals(Language.REXX, LanguageDetect.resolve(Language.REXX, "prog.cbl", b));
    // extension wins over content
    assertEquals(Language.BMS, LanguageDetect.resolve(Language.AUTO, "map.bms", b));
    // content fallback
    assertEquals(Language.COBOL, LanguageDetect.resolve(Language.AUTO, "TPGEG130", b));
    assertEquals(Language.NONE, LanguageDetect.resolve(Language.AUTO, "x.txt", buf("zzz")));
  }

  @Test public void labelsAndPrefs() {
    assertEquals(Language.ISPF_PANEL, Language.fromLabel("ISPF Panel"));
    assertEquals(Language.ISPF_PANEL, Language.fromLabel("PANEL"));
    assertEquals(Language.COBOL, Language.fromLabel("cobol"));
    assertEquals(Language.AUTO, Language.fromLabel("bogus"));
    Preferences tmp = Preferences.userRoot().node("mvsedit/clone-test-lang");
    try {
      LanguagePref.save(tmp, Language.BMS);
      assertEquals(Language.BMS, LanguagePref.load(tmp));
    } finally {
      try { tmp.removeNode(); } catch (Exception ignored) { /* cleanup best-effort */ }
    }
  }
}
