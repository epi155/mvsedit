package mvsedit.view;

import java.awt.*;

/** 3270 green-screen palette. */
public class ColorTheme3270 {
  public static final Color BG = Color.BLACK;
  public static final Color NUM_GREEN = new Color(0, 255, 0);
  public static final Color NUM_BLUE = new Color(80, 140, 255);
  /** Line numbers (and HEX RW nibbles) of an EDIT locked with {@code LOCK}. */
  public static final Color NUM_LOCKED = new Color(0xF2, 0x85, 0x00);
  public static final Color DATA = new Color(0, 230, 230);
  public static final Color KEYWORD_RED = new Color(255, 70, 70);
  public static final Color TOP_BLUE = new Color(90, 150, 255);
  public static final Color HEADER_WHITE = Color.WHITE;
  public static final Color STATUS_YELLOW = Color.YELLOW;
  public static final Color CURSOR = Color.WHITE;
  public static final Color EXCLUDED_DIM = new Color(0, 120, 120);
  /** Formal padding shown by {@code NULLS ON} (not part of the file). */
  public static final Color NULLS_GRAY = new Color(136, 136, 136);
  // COBOL palette sampled from hilite-Screenshot.png (wc3270)
  /** COBOL reserved words. */
  public static final Color HL_COBOL_RED = new Color(255, 0, 0);
  /** COBOL col-7 `/`-`*` comment text. */
  public static final Color HL_COBOL_CYAN = new Color(0, 255, 255);
  /** COBOL EXEC..END-EXEC blocks (dark cyan; shot leans blue, verify on screen). */
  public static final Color HL_COBOL_EXEC = new Color(0, 170, 200);
  /** COBOL paragraph definitions + code-line sequence numbers. */
  public static final Color HL_COBOL_BLUE = new Color(90, 90, 255);
  // syntax highlight (3270 palette on black)
  public static final Color HL_KEYWORD = Color.WHITE;
  public static final Color HL_COMMENT = new Color(90, 150, 255);
  public static final Color HL_STRING = Color.YELLOW;
  public static final Color HL_NUMBER = new Color(255, 170, 220);
  public static final Color HL_SECTION = new Color(255, 200, 80);
  public static final Color HL_VAR = new Color(150, 255, 150);
  public static final Color HL_ATTR = new Color(0, 255, 0);
}
