package mvsedit.view;

import mvsedit.edit.RectMark;
import mvsedit.edit.Selection;
import mvsedit.edit.WordSelect;
import mvsedit.highlight.Highlighters;
import mvsedit.highlight.Language;
import mvsedit.highlight.Token;
import mvsedit.highlight.TokenKind;
import mvsedit.model.Buffer;
import mvsedit.model.HexMode;
import mvsedit.prefix.InsertPending;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Fixed-grid 3270 data area. All keyboard state lives here and is driven by
 * EditController key bindings: cursor target (COMMAND/SCROLL/GRID),
 * grid position, prefix-vs-data focus, block cursor rendering.
 */
public class EditPanel extends JComponent {
  public enum Focus { COMMAND, SCROLL, GRID }

  private final Buffer buf;
  /** The lexed rows and the highlighter state of every line (see HighlightCache). */
  private final HighlightCache highlightCache = new HighlightCache();
  private Focus focus = Focus.GRID;
  private int gridRow = 0;      // buffer index
  private int gridCol = 0;      // data column (0-based, full width)
  private boolean inPrefix = false;
  private int prefixCol = 0; // 0-5 prefix cells, 6 = gap (protected, addressable)
  private boolean prefixTyping = false; // typing phase open: prefix commands stay as typed
  /** Rows whose pending line command was typed: they stay left-aligned until
   *  Enter/PF ends the typing phase (cursor movements do not end it). */
  private final Set<Integer> prefixRaw = new HashSet<>();
  private boolean onTopMarker = false;
  private boolean onBottomMarker = false;
  private boolean onRuler = false; // cursor on a virtual =COLS> ruler row
  private int rulerRow = -1;       // buffer index the ruler sits above
  private boolean rulerTyping = false; // a char was just written in the =COLS> field
  private boolean onPlace = false; // cursor on the "n Line(s) not Displayed" row
  private int placeRow = -1;       // first hidden buffer row of that collapsed run
  private boolean onBnds = false;  // cursor on a virtual =BNDS> boundary row
  private int bndsRow = -1;        // buffer index the boundary row sits above
  private boolean bndsTyping = false; // a char was just written in the =BNDS> field
  private boolean onTabs = false;  // cursor on a virtual =TABS> tab-definition row
  private int tabsRow = -1;        // buffer index the tabs row sits above
  private boolean tabsTyping = false; // a char was just written in the =TABS> field
  private boolean onMask = false;  // cursor on a virtual =MASK> mask row
  private int maskRow = -1;        // buffer index the mask row sits above
  private boolean maskTyping = false; // a char was just written in the =MASK> field
  private boolean onHex = false;   // cursor on a nibble row (HEX RW + VERT only)
  private int hexPart = 1;         // 1 = high-nibble row, 2 = low-nibble row
  private boolean placeTyping = false; // a char was just written in the message field
  private int belowBottom = 0; // blank rows below the bottom marker (1-based, 0 = off)
  private int markerCol = 7; // screen column on marker rows
  private boolean insertMode = false;
  private boolean keyboardLocked = false;
  /** Called when the caret moves (mouse): the frame refreshes the status line. */
  private Runnable onCursorMoved = null;
  private java.util.function.IntConsumer onWheel = null;
  private Runnable onMiddlePaste = null;
  private Runnable onSelectionChanged = null;
  private final Map<Integer, String> prefixEdits = new HashMap<>();
  private final Map<Integer, String> placeEdits = new HashMap<>(); // placeholder field, keyed by run start
  private final Map<Integer, String> tabsEdits = new HashMap<>(); // =TABS> line-command field, keyed by row
  private final Map<Integer, String> maskEdits = new HashMap<>(); // =MASK> line-command field, keyed by row
  private final Map<Integer, String> rulerEdits = new HashMap<>(); // =COLS> line-command field, keyed by row
  private final Map<Integer, String> bndsEdits = new HashMap<>(); // =BNDS> line-command field, keyed by row
  private String topMarkEdit = ""; // Top of Data prefix cells (writable line command)
  private String botMarkEdit = ""; // Bottom of Data prefix cells (writable line command)
  private boolean markerTyping = false; // a char was just written in a Top/Bottom field
  private Selection selection = null; // active selection (block or text) in file coords
  private RectMark findMark = null; // last FIND match: white bg + black ink (data coords)
  private boolean findMarkChange = false; // pending CHANGE target: red bg instead
  private SelectionMode selectionMode = SelectionMode.BLOCK; // Settings > Selection
  private String message = "";
  private boolean messageError = false;
  /**
   * Testi delle righe dipinte in questa passata, letti una volta sola: un EDIT
   * su disco decifra dal journal a ogni {@code buf.text(row)}, e le due righe
   * hex e la riga dati dello stesso record chiedevano lo stesso testo. Vive
   * solo durante {@link #paintComponent}.
   */
  private Map<Integer, String> paintTexts = null;

  private static final int MARKER_EXTRA = 2;  // Top/Bottom of Data rows (message lives in status bar)
  /** Height of the white rule that closes a hexadecimal block (a graphic line:
   *  a line of dashes would cost a whole text row). */
  private static final int HEX_RULE_H = 2;
  /** The rule sits three pixels below the baseline: the glyphs of the hexadecimal
   *  row (the anti-aliased bottom of the digits) reach the baseline itself, and
   *  the ascenders of the next row start well below. */
  private static final int HEX_RULE_DY = 3;
  private Font mono = Fonts.grid();
  private FontSpec fontSpec = new FontSpec(Fonts.pickMono(), FontSpec.DEFAULT_SIZE);
  private Language language = Language.NONE; // effective language for highlight
  private java.nio.charset.Charset hexCharset = java.nio.charset.StandardCharsets.ISO_8859_1; // Settings > Charset Hex
  private int geomCols = -1;   // fixed 3270 geometry (<=0 = free size)
  private int geomDataLines = -1;
  private Antialias antialias = Antialias.HRGB; // text AA for the grid (Settings > Antialias)

  public EditPanel(Buffer buf) {
    this.buf = buf;
    setBackground(ColorTheme3270.BG);
    setFocusable(true);
    // fixed cursor: nothing blinks; repaint on focus change so no ghost block
    // survives when the caret moves to the command row (and vice versa)
    addFocusListener(new java.awt.event.FocusAdapter() {
      @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
      @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
    });
    MouseHandler mouse = new MouseHandler();
    addMouseListener(mouse);
    addMouseMotionListener(mouse);
    // rotellina: solo verticale, quantita' decisa dal controller (3 righe dati)
    addMouseWheelListener(e -> {
      if (onWheel != null) onWheel.accept(e.getWheelRotation());
    });
  }

  /** Mouse hit area (screen columns: 0-5 prefix, 6 gap, 7+ data/marker cells). */
  enum ClickArea { PREFIX, GAP, DATA, RULER, TOPMARK, BOTMARK, BELOW, PLACE, HEX, BNDS, TABS, MASK, NONE }

  static final class Click {
    final ClickArea area;
    final int row; // DATA: buffer index; PLACE: first hidden row of the run; BELOW: 1-based row below the marker
    final int col; // PREFIX/GAP: 0-6; DATA/HEX: data column; markers/PLACE: screen column
    final int part; // HEX: 1 = high nibbles, 2 = low nibbles
    Click(ClickArea area, int row, int col) { this(area, row, col, 0); }
    Click(ClickArea area, int row, int col, int part) {
      this.area = area; this.row = row; this.col = col; this.part = part;
    }
  }

  /**
   * Map pixels to a grid cell (pure, headless-testable). cw/ch are cell size,
   * leftCol the viewport, win the visible window. A placeholder row is a stop:
   * its 6-cell line-command field takes the click, the message cells too.
   */
  static Click clickAt(int x, int y, int cw, int ch, int leftCol, VisibleLines.Win win) {
    if (cw <= 0 || ch <= 0 || x < 0 || y < 0) return new Click(ClickArea.NONE, 0, 0);
    int screenCol = x / cw;
    int screenRow = y / ch; // 0 = first painted row
    if (screenCol < 0) return new Click(ClickArea.NONE, 0, 0);
    if (win.showTop && screenRow == 0) return new Click(ClickArea.TOPMARK, 0, screenCol);
    int idx = screenRow - (win.showTop ? 1 : 0);
    if (idx >= 0 && idx < win.items.size()) {
      VisibleLines.Item it = win.items.get(idx);
      if (it.gap) return new Click(ClickArea.PLACE, it.row, screenCol); // excluded-lines message row
      if (it.ruler) return new Click(ClickArea.RULER, it.row, screenCol); // =COLS> row: protected stop
      if (it.bnds) return new Click(ClickArea.BNDS, it.row, screenCol); // =BNDS> row: editable markers
      if (it.tabs) return new Click(ClickArea.TABS, it.row, screenCol); // =TABS> row: editable marks
      if (it.mask) return new Click(ClickArea.MASK, it.row, screenCol); // =MASK> row: editable mask
      if (it.isHexPart()) {
        // HEX RW: the click lands on the nibble cell of the character column
        return new Click(ClickArea.HEX, it.row,
            leftCol + (screenCol - ScreenGrid.DATA_X0), it.part);
      }
      if (ScreenGrid.isTapp(screenCol)) return new Click(ClickArea.NONE, 0, 0); // col 1: not addressable
      if (ScreenGrid.isPrefix(screenCol)) return new Click(ClickArea.PREFIX, it.row, ScreenGrid.prefixIndex(screenCol));
      if (ScreenGrid.isSeparator(screenCol)) return new Click(ClickArea.GAP, it.row, ScreenGrid.SEP_X0);
      return new Click(ClickArea.DATA, it.row, leftCol + (screenCol - ScreenGrid.DATA_X0));
    }
    int base = win.items.size() + (win.showTop ? 1 : 0);
    if (win.showBottom && screenRow == base)
      return new Click(ClickArea.BOTMARK, 0, screenCol);
    if (win.showBottom && screenRow > base)
      return new Click(ClickArea.BELOW, screenRow - base, screenCol);
    return new Click(ClickArea.NONE, 0, 0);
  }

  /** True when the nibble rows of the record accept typing (HEX RW + VERT). */
  public boolean isHexEditable(int row) {
    // VIEW and LOCK protect the data like every other cell
    return buf.isEditable() && row >= 0 && row < buf.size()
        && HexView.isEditable(buf.getProfile().hexMode, buf.getProfile().hexEdit, buf.isHex(row));
  }

  /**
   * Cella visibile (0-based dall'inizio della finestra) della colonna del file
   * {@code charCol}: le coppie surrogate contano una cella sola.
   */
  public int cellOffsetOf(int row, int charCol) {
    String t = row >= 0 && row < buf.size() ? buf.text(row) : "";
    return TextColumns.cellOfColumn(t, charCol)
        - TextColumns.cellOfColumn(t, buf.getLeftCol());
  }

  /** Colonna del file della cella visibile {@code cellOffset} (l'inverso). */
  public int charColAtCell(int row, int cellOffset) {
    String t = row >= 0 && row < buf.size() ? buf.text(row) : "";
    int cell = TextColumns.cellOfColumn(t, buf.getLeftCol()) + Math.max(0, cellOffset);
    return TextColumns.charColumn(t, cell);
  }

  /** Mouse exception to the keyboard-centric rule: click moves, drag selects. */
  private final class MouseHandler extends java.awt.event.MouseAdapter {
    /** Anchor cell of the drag, -1 row when no left-button drag is active. */
    private int anchorRow = -1;
    private int anchorCol = 0;

    private Click at(java.awt.event.MouseEvent e) {
      int cw = Math.max(1, cellWidth()), ch = Math.max(1, cellHeight());
      VisibleLines.Win win = VisibleLines.window(buf.getTopLine(), visibleRows(),
          buf.size(), RowFlags.of(buf), buf.getProfile().hexMode,
          buf.getProfile().hideExcluded);
      return clickAt(e.getX(), e.getY(), cw, ch, buf.getLeftCol(), win);
    }

    /**
     * Tasto centrale: porta il cursore sulla cella dati cliccata e incolla li'
     * (PRIMARY/CLIPBOARD). Fuori dalla griglia dati non fa nulla: prefisso,
     * marker e righe virtuali non sono destinazioni di incolla.
     */
    private void middleClick(java.awt.event.MouseEvent e) {
      Click k = at(e);
      if (k.area != ClickArea.DATA) return;
      requestFocusInWindow();
      clearSelection();
      anchorRow = -1;
      setOnHex(false, 1);
      onPlace = false; onTopMarker = false; onBottomMarker = false; onRuler = false;
      onBnds = false; onTabs = false; onMask = false;
      belowBottom = 0; // clicking a data cell leaves every special row behind
      int clickCol = Math.max(0, charColAtCell(k.row, k.col - buf.getLeftCol()));
      setInPrefix(false); setGridRow(k.row); setGridCol(clickCol);
      cursorMoved(); // the status line shows the new position
      repaint();
      if (onMiddlePaste != null) onMiddlePaste.run();
    }

    @Override public void mousePressed(java.awt.event.MouseEvent e) {
      if (e.getButton() == java.awt.event.MouseEvent.BUTTON2) {
        middleClick(e);
        return;
      }
      if (e.getButton() != java.awt.event.MouseEvent.BUTTON1) return;
      requestFocusInWindow();
      Click k = at(e);
      if (k.area == ClickArea.HEX) {
        // the nibble rows are editable only in HEX RW (HEX RO/DATA: full no-op)
        if (!isHexEditable(k.row) || k.col < 0) return;
        clearSelection();
        anchorRow = -1;
        setOnHex(true, k.part);
        setGridRow(k.row);
        setGridCol(Math.max(0, charColAtCell(k.row, k.col - buf.getLeftCol())));
        cursorMoved();
        repaint();
        return;
      }
      clearSelection();
      anchorRow = -1;
      switch (k.area) {
        case PREFIX:
          setInPrefix(true); setPrefixCol(Math.min(5, k.col)); setGridRow(k.row); break;
        case GAP:
          setInPrefix(true); setPrefixCol(6); setGridRow(k.row); break;
        case DATA:
          onPlace = false; onTopMarker = false; onBottomMarker = false; onRuler = false;
          onBnds = false; onTabs = false;
          belowBottom = 0; // clicking a data cell leaves every special row behind
          int clickCol = Math.max(0, charColAtCell(k.row, k.col - buf.getLeftCol()));
          setInPrefix(false); setGridRow(k.row); setGridCol(clickCol);
          anchorRow = k.row;
          anchorCol = clickCol;
          if (e.getClickCount() == 2) { // double click: the word under the cursor
            selectWord(k.row, clickCol);
            anchorRow = -1;            // the release must not clear the word
          }
          break;
        case RULER:
          setInPrefix(false); setOnRuler(true, k.row, k.col); break;
        case BNDS:
          setInPrefix(false); setOnBnds(true, k.row, k.col); break;
        case TABS:
          setInPrefix(false); setOnTabs(true, k.row, k.col); break;
        case MASK:
          setInPrefix(false); setOnMask(true, k.row, k.col); break;
        case PLACE:
          setInPrefix(false); setOnPlace(true, k.row, k.col); break;
        case TOPMARK:
          setInPrefix(false); setOnTopMarker(true, k.col); break;
        case BOTMARK:
          setInPrefix(false); setOnBottomMarker(true, k.col); break;
        case BELOW:
          setInPrefix(false); setBelowBottom(k.row, k.col); break;
        default: break; // outside content: ignore
      }
      cursorMoved(); // the status line shows the new position
      repaint();
    }

    @Override public void mouseDragged(java.awt.event.MouseEvent e) {
      if (anchorRow < 0) return;
      Click k = at(e);
      if (k.area != ClickArea.DATA) return;
      int dragCol = Math.max(0, charColAtCell(k.row, k.col - buf.getLeftCol()));
      setInPrefix(false);
      // The cell under the mouse is part of the selection: the caret boundary
      // follows it when the drag goes forward (right/down), and stops on it
      // when the drag goes back, exactly like a text editor's drag.
      boolean forward = selectionMode.isText()
          ? (k.row > anchorRow || (k.row == anchorRow && dragCol >= anchorCol))
          : (dragCol >= anchorCol);
      setGridRow(k.row);
      setGridCol(forward ? followingColumn(k.row, dragCol) : dragCol);
      setSelection(selectionMode.cells(anchorRow, anchorCol, k.row, dragCol), false);
    }

    @Override public void mouseReleased(java.awt.event.MouseEvent e) {
      if (anchorRow < 0) return;
      anchorRow = -1;
      Selection sel = getSelection();
      if (sel != null && sel.isSingleCell()) clearSelection(); // plain click
      else if (sel != null && !sel.isEmpty()) selectionChanged(); // drag completed
      cursorMoved(); // the status line shows the new position
    }
  }

  /** Column just after a cell, allowing a caret past the end of the text. */
  private int followingColumn(int row, int col) {
    String t = row >= 0 && row < buf.size() ? buf.text(row) : "";
    return col < t.length() ? TextColumns.next(t, col) : col + 1;
  }

  /**
   * Double click on a data cell: selects the word under the cursor. Which
   * characters make up a word depends on the language (see {@link WordSelect}):
   * in COBOL the hyphen belongs to the names, with the language Off it is the
   * plain {@code \w}.
   */
  private void selectWord(int row, int col) {
    if (row < 0 || row >= buf.size()) return;
    int[] w = WordSelect.wordAt(buf.text(row), col, language);
    if (w == null) return; // a blank or a punctuation mark: nothing to select
    setSelection(selectionMode.row(row, w[0], w[1] - 1));
    setGridCol(Math.max(buf.getLeftCol(), w[0])); // the cursor goes to the start of the word
  }

  /** Kept for API compatibility (shutdown/tests); the cursor is fixed, no timer runs. */
  public void stopBlink() { /* nothing blinks */ }

  /** Swap the grid font (window is repacked by the frame to keep the char grid). */
  public void setFontSpec(FontSpec spec) {
    if (spec != null) { this.fontSpec = spec; this.mono = Fonts.grid(spec); }
    revalidate();
    repaint();
  }
  public FontSpec getFontSpec() { return fontSpec; }

  /** Effective highlight language (NONE disables). */
  public void setLanguage(Language l) {
    this.language = l == null ? Language.NONE : l;
    highlightCache.clear(); // the cached state belongs to the old lexer
    repaint();
  }
  public Language getLanguage() { return language; }

  /** Text antialiasing for the grid (file text, line numbers, cursor, markers). */
  public void setAntialias(Antialias a) { this.antialias = a == null ? Antialias.HRGB : a; repaint(); }
  public Antialias getAntialias() { return antialias; }

  /** Charset used by the HX/HXX hex rows (Settings > Charset Hex). */
  public void setHexCharset(java.nio.charset.Charset c) {
    this.hexCharset = c == null ? java.nio.charset.StandardCharsets.ISO_8859_1 : c;
    repaint();
  }
  public java.nio.charset.Charset getHexCharset() { return hexCharset; }

  /** Pin to a fixed 3270 geometry: totalCols x dataLines drive preferred size. */
  public void setGeometry(int totalCols, int dataLines) {
    this.geomCols = totalCols;
    this.geomDataLines = dataLines;
    revalidate();
  }

  public int cellWidth() { return getFontMetrics(mono).charWidth('M'); }
  public int cellHeight() { return getFontMetrics(mono).getHeight(); }

  @Override public Dimension getPreferredSize() {
    int cols = geomCols > 0 ? geomCols : ScreenGeometry.MODEL_80x24.cols();
    int lines = geomDataLines > 0 ? geomDataLines : ScreenGeometry.MODEL_80x24.dataLines();
    try {
      int cw = Math.max(1, cellWidth()), ch = Math.max(1, cellHeight());
      // reserve the last cell's descender (descent+leading) or the bottom-most
      // row's glyph tails are clipped at the panel edge: baselines sit on the
      // cell bottom, so every row but the last spills into the next cell.
      int pad = Math.max(0, ch - getFontMetrics(mono).getAscent());
      return new Dimension(cols * cw, (lines + MARKER_EXTRA) * ch + pad);
    } catch (Exception e) {
      return new Dimension(800, 400); // never collapse to 0x0 before metrics exist
    }
  }

  // ---- state access ----
  public Buffer getBuffer() { return buf; }
  public Focus getFocus2() { return focus; }
  public void setFocus2(Focus f) { this.focus = f; repaint(); }
  public int getGridRow() { return gridRow; }
  public void setGridRow(int r) { this.gridRow = Math.max(0, Math.min(Math.max(0, buf.size() - 1), r)); buf.setCursorRow(gridRow); repaint(); }
  public int getGridCol() { return gridCol; }
  public void setGridCol(int c) { this.gridCol = Math.max(0, c); buf.setCursorCol(gridCol); repaint(); }
  public boolean isInPrefix() { return inPrefix; }
  public void setInPrefix(boolean v) { this.inPrefix = v; if (v) { onTopMarker = false; onBottomMarker = false; onRuler = false; onPlace = false; onBnds = false; onTabs = false; onMask = false; belowBottom = 0; onHex = false; } repaint(); }
  public int getPrefixCol() { return prefixCol; }
  /** The prefix cursor is on the separator (the blank before the text): it is
   *  addressable but protected (writing there locks the keyboard). */
  public static final int PREFIX_SEP = 6;
  /** Moving the prefix cursor (arrows, TAB, click) does NOT end the typing
   *  phase: the command stays exactly where it was typed. Enter and the PF keys
   *  call {@link #setPrefixTyping(boolean)} false, which right-aligns it. */
  public void setPrefixCol(int c) { this.prefixCol = Math.max(0, Math.min(PREFIX_SEP, c)); repaint(); }
  public boolean isPrefixTyping() { return prefixTyping; }
  /** Opens or closes the typing phase. On open, the current prefix row keeps
   *  its typed layout; on close (Enter/PF), every command right-aligns. */
  public void setPrefixTyping(boolean v) {
    this.prefixTyping = v;
    if (!v) prefixRaw.clear();
    else if (inPrefix) prefixRaw.add(gridRow);
  }
  public boolean isOnTopMarker() { return onTopMarker; }
  public boolean isOnBottomMarker() { return onBottomMarker; }
  public boolean isOnRuler() { return onRuler; }
  public int getRulerRow() { return rulerRow; }
  /** True right after a character was written in the =COLS> line-command field. */
  public boolean isRulerTyping() { return rulerTyping; }
  public void setRulerTyping(boolean v) { this.rulerTyping = v; }
  public void setOnTopMarker(boolean v, int col) { this.onTopMarker = v; if (v) { onBottomMarker = false; onRuler = false; onPlace = false; onBnds = false; onTabs = false; onMask = false; onHex = false; belowBottom = 0; } this.markerCol = ScreenGrid.addressableCol(col); repaint(); }
  public void setOnBottomMarker(boolean v, int col) { this.onBottomMarker = v; if (v) { onTopMarker = false; onRuler = false; onPlace = false; onBnds = false; onTabs = false; onMask = false; onHex = false; belowBottom = 0; } this.markerCol = ScreenGrid.addressableCol(col); repaint(); }
  /** Cursor on the virtual ruler above buffer row {@code row}; v=false clears. */
  public void setOnRuler(boolean v, int row, int col) {
    this.onRuler = v;
    if (v) { this.rulerRow = Math.max(0, row); this.markerCol = ScreenGrid.addressableCol(col); this.onTopMarker = false; this.onBottomMarker = false; this.onPlace = false; this.onBnds = false; this.onTabs = false; this.onMask = false; this.onHex = false; this.belowBottom = 0; }
    repaint();
  }
  public boolean isOnPlace() { return onPlace; }
  /** Cursor on the virtual =BNDS> boundary row above buffer row {@code row}. */
  public void setOnBnds(boolean v, int row, int col) {
    this.onBnds = v;
    if (v) {
      this.bndsRow = Math.max(0, row); this.markerCol = ScreenGrid.addressableCol(col);
      this.onTopMarker = false; this.onBottomMarker = false; this.onRuler = false;
      this.onPlace = false; this.onTabs = false; this.onMask = false; this.onHex = false; this.belowBottom = 0;
    }
    repaint();
  }
  public boolean isOnBnds() { return onBnds; }
  /** Buffer index the =BNDS> row under the cursor sits above. */
  public int getBndsRow() { return bndsRow; }
  /** True right after a character was written in the =BNDS> line-command field. */
  public boolean isBndsTyping() { return bndsTyping; }
  public void setBndsTyping(boolean v) { this.bndsTyping = v; }
  /** Cursor on the virtual =TABS> tab-definition row above buffer row {@code row}. */
  public void setOnTabs(boolean v, int row, int col) {
    this.onTabs = v;
    if (v) {
      this.tabsRow = Math.max(0, row); this.markerCol = ScreenGrid.addressableCol(col);
      this.onTopMarker = false; this.onBottomMarker = false; this.onRuler = false;
      this.onPlace = false; this.onBnds = false; this.onMask = false; this.onHex = false; this.belowBottom = 0;
    }
    repaint();
  }
  public boolean isOnTabs() { return onTabs; }
  /** Buffer index the =TABS> row under the cursor sits above. */
  public int getTabsRow() { return tabsRow; }
  /** True right after a character was written in the =TABS> line-command field. */
  public boolean isTabsTyping() { return tabsTyping; }
  public void setTabsTyping(boolean v) { this.tabsTyping = v; }
  /** Cursor on the virtual =MASK> mask row above buffer row {@code row}. */
  public void setOnMask(boolean v, int row, int col) {
    this.onMask = v;
    if (v) {
      this.maskRow = Math.max(0, row); this.markerCol = ScreenGrid.addressableCol(col);
      this.onTopMarker = false; this.onBottomMarker = false; this.onRuler = false;
      this.onPlace = false; this.onBnds = false; this.onTabs = false; this.onHex = false; this.belowBottom = 0;
    }
    repaint();
  }
  public boolean isOnMask() { return onMask; }
  /** Buffer index the =MASK> row under the cursor sits above. */
  public int getMaskRow() { return maskRow; }
  /** True right after a character was written in the =MASK> line-command field. */
  public boolean isMaskTyping() { return maskTyping; }
  public void setMaskTyping(boolean v) { this.maskTyping = v; }
  /** Cursor on a nibble row of buffer row {@code gridRow} (HEX RW + VERT only). */
  public void setOnHex(boolean v, int part) {
    this.onHex = v;
    if (v) {
      this.hexPart = part == 2 ? 2 : 1;
      this.onTopMarker = false; this.onBottomMarker = false; this.onRuler = false;
      this.onPlace = false; this.onBnds = false; this.onTabs = false; this.onMask = false; this.belowBottom = 0; this.inPrefix = false;
    }
    repaint();
  }
  public boolean isOnHex() { return onHex; }
  /** 1 = the high-nibble row, 2 = the low-nibble row. */
  public int getHexPart() { return hexPart; }
  /** Cursor on the placeholder of the excluded run starting at {@code row}. */
  public void setOnPlace(boolean v, int row, int col) {
    this.onPlace = v;
    if (v) {
      this.placeRow = Math.max(0, row); this.markerCol = ScreenGrid.addressableCol(col);
      this.onTopMarker = false; this.onBottomMarker = false; this.onRuler = false;
      this.onBnds = false; this.onTabs = false; this.onMask = false; this.onHex = false; this.belowBottom = 0;
    }
    repaint();
  }
  /** First hidden row of the placeholder under the cursor (-1 = none). */
  public int getPlaceRow() { return placeRow; }
  public boolean isPlaceTyping() { return placeTyping; }
  /** True while a character has been typed in a placeholder field and no Enter
   *  or PF key has right-aligned the commands yet. Cursor movements (arrows,
   *  Tab, click) do not close the phase. */
  public void setPlaceTyping(boolean v) { this.placeTyping = v; }
  public void clearMarkers() {
    this.onTopMarker = false; this.onBottomMarker = false; this.onRuler = false;
    this.onPlace = false; this.placeRow = -1; this.placeTyping = false;
    this.onBnds = false; this.onTabs = false; this.onMask = false; this.belowBottom = 0; this.onHex = false;
    repaint();
  }
  public int getBelowBottom() { return belowBottom; }
  /**
   * Cursor on blank row k (1-based) below the bottom marker;
   * {@code k <= 0} clears.
   */
  public void setBelowBottom(int k, int col) {
    if (k <= 0) { this.belowBottom = 0; }
    else { this.belowBottom = k; this.markerCol = ScreenGrid.addressableCol(col); this.onTopMarker = false; this.onBottomMarker = false; this.onRuler = false; this.onPlace = false; this.onBnds = false; this.onTabs = false; this.onMask = false; this.onHex = false; }
    repaint();
  }
  public int getMarkerCol() { return markerCol; }
  /** True when the cursor is on a data cell: not on the prefix, not on the
   *  markers, not on the =COLS> ruler, not on a virtual row, not on the
   *  excluded-lines placeholder and not on the blank rows below the bottom
   *  marker. */
  public boolean isCursorOnData() {
    return !onTopMarker && !onBottomMarker && !onRuler && !onPlace && !onBnds && !onTabs && !onMask && !onHex
        && belowBottom <= 0 && !inPrefix;
  }
  /** Hook: the caret moved with the mouse (the status line must follow). */
  public void setOnCursorMoved(Runnable r) { this.onCursorMoved = r; }
  private void cursorMoved() { if (onCursorMoved != null) onCursorMoved.run(); }

  /**
   * Hook della rotellina: riceve il {@code wheelRotation} grezzo (positivo =
   * giù). Il pannello non tocca il buffer: quantita' e semantica stanno nel
   * controller ({@link mvsedit.scroll.WheelScroll}).
   */
  public void setOnWheel(java.util.function.IntConsumer c) { this.onWheel = c; }

  /**
   * Hook del tasto centrale: il pannello porta il cursore sulla cella cliccata
   * e poi chiede al controller di incollare (PRIMARY, con ripiego sulla
   * CLIPBOARD). La semantica dell'incolla resta nel controller, come per
   * {@code Ctrl+V}.
   */
  public void setOnMiddlePaste(Runnable r) { this.onMiddlePaste = r; }

  /**
   * Hook del cambio di selezione: il controller pubblica il testo in PRIMARY
   * (X11). Il drag lo chiama solo al rilascio, mentre le selezioni da tastiera,
   * doppio clic e {@code Ctrl+A} lo chiamano subito. La deselezione non lo
   * chiama: PRIMARY conserva l'ultima selezione.
   */
  public void setOnSelectionChanged(Runnable r) { this.onSelectionChanged = r; }
  private void selectionChanged() { if (onSelectionChanged != null) onSelectionChanged.run(); }
  public boolean isKeyboardLocked() { return keyboardLocked; }
  public void setKeyboardLocked(boolean l) { this.keyboardLocked = l; repaint(); }
  public Map<Integer, String> getPrefixEdits() { return prefixEdits; }
  /** Line commands typed on placeholder rows, keyed by the first hidden row of the run. */
  public Map<Integer, String> getPlaceEdits() { return placeEdits; }
  /** Line commands typed on the virtual =COLS> rows, keyed by the row below. */
  public Map<Integer, String> getRulerEdits() { return rulerEdits; }
  /** Line commands typed on the virtual =BNDS> rows, keyed by the row below. */
  public Map<Integer, String> getBndsEdits() { return bndsEdits; }
  /** Line commands typed on the virtual =TABS> rows, keyed by the row below. */
  public Map<Integer, String> getTabsEdits() { return tabsEdits; }
  /** Line commands typed on the virtual =MASK> rows, keyed by the row below. */
  public Map<Integer, String> getMaskEdits() { return maskEdits; }
  public String getTopMarkEdit() { return topMarkEdit; }
  public void setTopMarkEdit(String s) { this.topMarkEdit = s == null ? "" : s; repaint(); }
  public String getBotMarkEdit() { return botMarkEdit; }
  public void setBotMarkEdit(String s) { this.botMarkEdit = s == null ? "" : s; repaint(); }
  /** True while a Top/Bottom line command is being typed: it stays exactly
   *  where it was written, whatever the cursor does. Enter and the PF keys call
   *  {@link #setMarkerTyping(boolean)} false, which right-aligns it. */
  public boolean isMarkerTyping() { return markerTyping; }
  public void setMarkerTyping(boolean v) { this.markerTyping = v; }
  public Selection getSelection() { return selection; }
  public void setSelection(Selection m) { setSelection(m, true); }
  private void setSelection(Selection m, boolean notify) {
    this.selection = m;
    repaint();
    if (notify && m != null && !m.isEmpty()) selectionChanged();
  }
  public void clearSelection() {
    boolean had = selection != null || findMark != null;
    selection = null;
    findMark = null; // find highlight shares the selection lifetime
    findMarkChange = false;
    if (had) repaint();
  }
  public RectMark getFindMark() { return findMark; }
  public void setFindMark(RectMark m) { setFindMark(m, false); }
  /** @param change pending CHANGE target: drawn red instead of the FIND white/black */
  public void setFindMark(RectMark m, boolean change) { this.findMark = m; this.findMarkChange = change; repaint(); }
  /**
   * Settings &gt; Selection: modalità delle selezioni nuove. Un vero cambio di
   * modalità converte la selezione attiva (Block &harr; Text) mantenendo ancora,
   * caret e verso; richiamare la stessa modalità non la tocca.
   */
  public SelectionMode getSelectionMode() { return selectionMode; }
  public void setSelectionMode(SelectionMode m) {
    SelectionMode mode = m == null ? SelectionMode.BLOCK : m;
    if (mode == selectionMode) return;
    selectionMode = mode;
    if (selection != null) setSelection(mode.convert(selection));
  }
  /** True while the mark is a pending CHANGE (red), false for a plain FIND hit. */
  public boolean isFindMarkChange() { return findMarkChange; }
  public void clearFindMark() {
    if (findMark != null || findMarkChange) { findMark = null; findMarkChange = false; repaint(); }
  }
  public boolean isInsertMode() { return insertMode; }
  public void toggleInsert() { insertMode = !insertMode; }
  public void setMessage(String m, boolean err) { this.message = m == null ? "" : m; this.messageError = err; repaint(); }
  public String getMessage() { return message; }
  // NOTE: the message is no longer painted in the panel (no message row);
  // the status bar is the only message line. setMessage is kept for API compatibility.

  public int visibleRows() {
    // total panel rows, markers included (matches getPreferredSize height)
    if (geomDataLines > 0) return geomDataLines + MARKER_EXTRA;
    int h = getHeight();
    int ch = getFontMetrics(mono).getHeight();
    return Math.max(5, h / Math.max(1, ch));
  }
  public int visibleCols() {
    if (geomCols > 0) return Math.max(10, ScreenGrid.textCols(geomCols));
    int w = getWidth();
    int cw = getFontMetrics(mono).charWidth('M');
    int chromeW = ScreenGrid.CHROME_W * cw; // tappo + prefix + separator
    return Math.max(10, (w - chromeW) / Math.max(1, cw));
  }

  @Override protected void paintComponent(Graphics g) {
    super.paintComponent(g);
    paintTexts = new HashMap<>();
    try {
      paintBody(g);
    } finally {
      paintTexts = null;
    }
  }

  private void paintBody(Graphics g) {
    if (g instanceof Graphics2D) {
      ((Graphics2D) g).setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, antialias.hint());
    }
    g.setFont(mono);
    FontMetrics fm = g.getFontMetrics();
    int ch = fm.getHeight(), cw = fm.charWidth('M');
    int y = ch;
    g.setColor(ColorTheme3270.BG);
    g.fillRect(0, 0, getWidth(), getHeight());

    int rows = visibleRows();
    int top = buf.getTopLine();
    int left = buf.getLeftCol();
    RowFlags flags = RowFlags.of(buf);
    boolean hide = buf.getProfile().hideExcluded;
    // visible window: hidden runs collapse into GAP placeholders (HIDE removes them)
    VisibleLines.Win win = VisibleLines.window(top, rows, buf.size(), flags,
        buf.getProfile().hexMode, hide);

    // Lex visible DATA lines with block-state carried from line 0 (multi-line comments).
    java.util.Map<Integer, java.util.List<Token>> cooked = cookVisible(win);

    // Top of Data: only before line 1; HIDE underlines it when the first run
    // is excluded (there is no preceding data line)
    if (win.showTop)
      y = paintMarker(g, MarkerLine.TOP, y, ch, cw, true,
          VisibleLines.underlinesTopMarker(flags, buf.size(), hide));

    for (VisibleLines.Item it : win.items) {
      if (it.gap) y = paintGap(g, it.row, it.count, y, ch, cw);
      else if (it.ruler) y = paintRuler(g, it.row, y, ch, cw, left);
      else if (it.bnds) y = paintBndsRow(g, it.row, y, ch, cw, left);
      else if (it.tabs) y = paintTabsRow(g, it.row, y, ch, cw, left);
      else if (it.mask) y = paintMaskRow(g, it.row, y, ch, cw, left);
      else if (it.isHexPart()) y = paintHexRow(g, it.row, it.part, y, ch, cw, left);
      else y = paintLine(g, it.row, y, ch, cw, left, fm, cooked.get(it.row), flags, hide);
    }
    // Bottom of Data: only after the last line, when it fits
    if (win.showBottom)
      paintMarker(g, MarkerLine.BOTTOM, y, ch, cw, false, false);

    // block cursor
    drawCursor(g, fm, cw, ch, win);
  }

  /** Collapsed excluded run: 6-cell line-command field (red "- - -", white once
   *  edited), white dashed count message in the data area. */
  private int paintGap(Graphics g, int first, int count, int y, int ch, int cw) {
    String show = placeShow(first);
    g.setColor(markerPrefixColor(!placeEdits.getOrDefault(first, "").trim().isEmpty()));
    g.drawString(show, ScreenGrid.PREFIX_X0 * cw, y);
    g.setColor(ColorTheme3270.HEADER_WHITE);
    g.drawString(VisibleLines.placeholderText(count, visibleCols()), ScreenGrid.DATA_X0 * cw, y);
    return y + ch;
  }

  /** 6-cell line-command field of a placeholder row: "- - - " while empty (or all
   *  blanks: no command), else the pending edit (left-aligned while the typing
   *  phase is open, right-aligned once Enter or a PF key right-aligns it, like
   *  a real 3270 field). */
  String placeShow(int first) {
    String edit = placeEdits.getOrDefault(first, "");
    if (edit.trim().isEmpty()) return VisibleLines.placeholderPrefix();
    String s = edit.toUpperCase();
    if (placeTyping) return (s + "      ").substring(0, 6);
    return ("      " + s).substring(("      " + s).length() - 6);
  }

  /**
   * Screen cells of a selection on a visible row: the first and the last
   * screen column, or null when the selection is off the window.
   *
   * @param text the row text (surrogate pairs occupy one cell)
   * @param sel the normalized selection (FILE columns)
   * @param left the first visible file column
   * @param w the number of visible columns
   */
  static int[] selectionCells(String text, int[] sel, int left, int w) {
    String s = text == null ? "" : text;
    int c0 = Math.max(sel[1], left), c1 = Math.min(sel[3], left + w - 1);
    if (c0 > c1) return null;
    int leftCell = TextColumns.cellOfColumn(s, left);
    return new int[] { ScreenGrid.screenCol(TextColumns.cellOfColumn(s, c0) - leftCell),
        ScreenGrid.screenCol(TextColumns.cellOfColumn(s, c1) - leftCell) };
  }

  /**
   * Right edge of the painted selection on one row. With {@code NULLS ON} the
   * formal padding is excluded; with {@code NULLS OFF} the rectangle is kept
   * as it is, even past the end of the text.
   */
  static int selectionRight(int selRight, int textLen, boolean nullsOn) {
    return nullsOn ? Math.min(selRight, textLen - 1) : selRight;
  }

  /** Virtual =COLS> ruler row: red label in the prefix, white ruler in data. */
  private int paintRuler(Graphics g, int row, int y, int ch, int cw, int left) {
    g.setColor(ColorTheme3270.KEYWORD_RED);
    g.drawString(rulerShow(row), ScreenGrid.PREFIX_X0 * cw, y);
    g.setColor(ColorTheme3270.HEADER_WHITE);
    g.drawString(ColsRuler.text(left, visibleCols()), ScreenGrid.DATA_X0 * cw, y);
    return y + ch;
  }

  /** 6-cell line-command field of a =COLS> row: the label while empty, the
   *  pending edit (left-aligned while the typing phase is open, right-aligned
   *  once Enter/PF closes it) so D/DELETE can be typed over the label. */
  String rulerShow(int row) {
    String edit = rulerEdits.getOrDefault(row, "");
    if (edit.trim().isEmpty()) return COLS_LABEL;
    String s = edit.toUpperCase();
    if (rulerTyping) return (s + "      ").substring(0, 6);
    return ("      " + s).substring(("      " + s).length() - 6);
  }

  private static final String COLS_LABEL = "=COLS>";

  /**
   * Virtual =BNDS> boundary definition line (BOUNDS line command): red label
   * in the line-command field, '<' on the left bound column and '>' on the
   * right one, both in the data area. The row is display-only: it is never
   * part of the file and it is not a cursor stop.
   */
  private int paintBndsRow(Graphics g, int row, int y, int ch, int cw, int left) {
    mvsedit.model.Profile p = buf.getProfile();
    g.setColor(ColorTheme3270.KEYWORD_RED);
    g.drawString(bndsShow(row), ScreenGrid.PREFIX_X0 * cw, y);
    g.drawString(BoundsRow.text(p.leftBound, p.rightBound, left, visibleCols()),
        ScreenGrid.DATA_X0 * cw, y);
    return y + ch;
  }

  /** 6-cell line-command field of a =BNDS> row: the label while empty, the
   *  pending edit (left-aligned while the typing phase is open, right-aligned
   *  once Enter/PF closes it) so D/DELETE can be typed over the label. */
  String bndsShow(int row) {
    String edit = bndsEdits.getOrDefault(row, "");
    if (edit.trim().isEmpty()) return BoundsRow.LABEL;
    String s = edit.toUpperCase();
    if (bndsTyping) return (s + "      ").substring(0, 6);
    return ("      " + s).substring(("      " + s).length() - 6);
  }

  /**
   * Virtual =TABS> tab-definition line (TABS line command): red label in the
   * line-command field and red marks in the data area (the same red as the
   * =BNDS> row). The row is display-only: it is never part of the file.
   */
  private int paintTabsRow(Graphics g, int row, int y, int ch, int cw, int left) {
    g.setColor(ColorTheme3270.KEYWORD_RED);
    g.drawString(tabsShow(row), ScreenGrid.PREFIX_X0 * cw, y);
    g.drawString(TabsRow.text(buf.getProfile().tabs, left, visibleCols()),
        ScreenGrid.DATA_X0 * cw, y);
    return y + ch;
  }

  /** 6-cell line-command field of a =TABS> row: the label while empty, the
   *  pending edit (left-aligned while typing, right-aligned once the caret
   *  leaves the field) so D/DELETE can be typed over the label. */
  String tabsShow(int row) {
    String edit = tabsEdits.getOrDefault(row, "");
    if (edit.trim().isEmpty()) return TabsRow.LABEL;
    String s = edit.toUpperCase();
    if (tabsTyping) return (s + "      ").substring(0, 6);
    return ("      " + s).substring(("      " + s).length() - 6);
  }

  /**
   * Virtual =MASK> mask line (MASK line command): red label in the
   * line-command field and the mask text in the same red (like the screenshot
   * of the mainframe panel). The row is display-only: it is never part of the
   * file.
   */
  private int paintMaskRow(Graphics g, int row, int y, int ch, int cw, int left) {
    g.setColor(ColorTheme3270.KEYWORD_RED);
    g.drawString(maskShow(row), ScreenGrid.PREFIX_X0 * cw, y);
    g.drawString(MaskRow.text(buf.getProfile().mask, left, visibleCols()),
        ScreenGrid.DATA_X0 * cw, y);
    return y + ch;
  }

  /** 6-cell line-command field of a =MASK> row: the label while empty, the
   *  pending edit (left-aligned while typing, right-aligned once the caret
   *  leaves the field) so D/DELETE can be typed over the label. */
  String maskShow(int row) {
    String edit = maskEdits.getOrDefault(row, "");
    if (edit.trim().isEmpty()) return MaskRow.LABEL;
    String s = edit.toUpperCase();
    if (maskTyping) return (s + "      ").substring(0, 6);
    return ("      " + s).substring(("      " + s).length() - 6);
  }

  /**
   * One of the two hexadecimal rows of a record, in the format of the current
   * mode (VERT: the nibbles aligned with the characters; DATA: the hexadecimal
   * string, two characters per byte). The prefix area stays blank (the record's
   * line number is only on its character row).
   *
   * <p>Blue when the row is read-only, green when it is an editable field
   * (HEX RW on a VERT row): on a real 3270 green is the input-field colour, so
   * the colour says whether you can type over the nibbles.
   *
   * <p>The second row closes the block with a thin white rule (the app is
   * graphical, not a 3270 terminal: a line of dashes would cost a whole text
   * row). The rule sits right under the baseline, in the descent zone the
   * hexadecimal characters never use.
   *
   * @param part 1 = the first hexadecimal row, 2 = the second one
   */
  private int paintHexRow(Graphics g, int idx, int part, int y, int ch, int cw, int left) {
    // green = input field (HEX RW), blue = read-only (like the line numbers),
    // orange = HEX RW on an EDIT locked with LOCK
    boolean rw = idx >= 0 && idx < buf.size()
        && HexView.isEditable(buf.getProfile().hexMode, buf.getProfile().hexEdit, buf.isHex(idx));
    g.setColor(hexColor(rw, buf.isView(), buf.isLocked()));
    HexMode mode = buf.getProfile().hexMode;
    // una VIEW a record fissi (--lrecl) ha i byte veri: i nibble vengono da li'
    // (padding compreso) finche' il Charset Hex e' quello di lettura; con un
    // altro charset si ricodifica il testo, come chiede il menu Charset Hex
    byte[] raw = hexBytes(idx);
    int lrecl = buf.getLrecl();
    if (raw != null) {
      // VIEW a record fissi: i byte del file, padding compreso (NULLS ON non
      // si applica: quegli spazi sono dati reali). Oltre LRECL non si mostrano
      // nibble: le colonne eccedenti restano vuote (come NULLS ON)
      if (mode == HexMode.DATA) {
        String[] rows = HexView.dataRows(raw, left, visibleCols(), buf.spaceByte(), lrecl);
        g.drawString(rows[part - 1], ScreenGrid.DATA_X0 * cw, y);
      } else {
        g.drawString(HexView.nibbles(raw, left, visibleCols(), part == 1, buf.spaceByte(), lrecl),
            ScreenGrid.DATA_X0 * cw, y);
      }
    } else {
      String t = rowText(idx);
      int formalFrom = isNullsOn() ? t.length() : Integer.MAX_VALUE;
      if (buf.isFixedEdit()) {
        // EDIT fixed: il padding oltre il testo e' sempre 0x00, anche quando il
        // Charset Hex e' diverso dal charset di lettura; oltre LRECL, vuoto
        if (mode == HexMode.DATA) {
          String[] rows = HexView.fixedDataRows(t, left, visibleCols(), hexCharset, lrecl);
          g.drawString(rows[part - 1], ScreenGrid.DATA_X0 * cw, y);
        } else {
          g.drawString(HexView.fixedNibbles(t, left, visibleCols(), part == 1, hexCharset, lrecl),
              ScreenGrid.DATA_X0 * cw, y);
        }
      } else if (mode == HexMode.DATA) {
        String[] rows = HexView.dataRows(t, left, visibleCols(), hexCharset, formalFrom, lrecl);
        g.drawString(rows[part - 1], ScreenGrid.DATA_X0 * cw, y);
      } else {
        g.drawString(HexView.nibbles(t, left, visibleCols(), part == 1, hexCharset,
            formalFrom, lrecl), ScreenGrid.DATA_X0 * cw, y);
      }
    }
    if (part == 2) paintHexRule(g, y);
    return y + ch;
  }

  /**
   * I byte grezzi del record da mostrare nelle righe hex, o null quando i
   * nibble vanno ricavati dal testo: vale solo in una VIEW a record fissi e
   * con il Charset Hex uguale al charset di lettura (vedi {@link HexView#rawBytes}).
   */
  private byte[] hexBytes(int row) {
    return HexView.rawBytes(buf.rowBytes(row), buf.viewCharset(), hexCharset);
  }

  /** The white rule that closes a hexadecimal block: the whole width, 2 pixels. */
  private void paintHexRule(Graphics g, int baseline) {
    g.setColor(Color.WHITE);
    g.fillRect(0, baseline + HEX_RULE_DY, getWidth(), HEX_RULE_H);
  }

  private int paintMarker(Graphics g, String label, int y, int ch, int cw, boolean top,
      boolean underline) {
    // the 6-cell command field is at cols 2-7, the separator at col 8, the
    // marker text from col 9 on (like the mainframe); the label is centered in
    // the text area with one blank against the stars (MarkerLine builds exactly
    // the visible width, so a 40- or 132-column screen is centered too)
    String edit = top ? topMarkEdit : botMarkEdit;
    String show = markerPrefixShow(edit);
    g.setColor(markerPrefixColor(!edit.isEmpty()));
    g.drawString(show, ScreenGrid.PREFIX_X0 * cw, y);
    if (underline) drawPrefixUnderline(g, y, ch, cw); // HIDE: excluded run at the top
    g.setColor(ColorTheme3270.TOP_BLUE);
    g.drawString(MarkerLine.format(label, visibleCols()), ScreenGrid.DATA_X0 * cw, y);
    return y + ch;
  }

  /** HIDE display mode: the 3270 underscore attribute on the 6-cell line-number
   *  field (a thin rule under the prefix cells, same colour as the text). */
  private static void drawPrefixUnderline(Graphics g, int y, int ch, int cw) {
    int uy = y + Math.max(2, ch / 4);
    g.fillRect(ScreenGrid.PREFIX_X0 * cw, uy, ScreenGrid.PREFIX_W * cw, 1);
  }

  /** 6-char marker line-command field: "******" while empty, left-aligned while
   *  the typing phase is open (Enter or a PF key closes it and right-aligns the
   *  command), exactly like the data-row prefix field. */
  String markerPrefixShow(String edit) {
    if (edit == null || edit.isEmpty()) return "******";
    String s = edit.toUpperCase();
    if (s.length() > 6) s = s.substring(s.length() - 6);
    if (markerTyping) return (s + "      ").substring(0, 6);
    String padded = "      " + s;
    return padded.substring(padded.length() - 6);
  }

  /** Marker prefix color: red like the marker row, white once edited. */
  public static java.awt.Color markerPrefixColor(boolean hasEdit) {
    return hasEdit ? ColorTheme3270.HEADER_WHITE : ColorTheme3270.KEYWORD_RED;
  }

  /** Lex visible DATA rows carrying block state from line 0 (shared, so
   *  multi-line EXEC/88/comment constructs work across hidden rows too). */
  java.util.Map<Integer, java.util.List<Token>> cookVisible(VisibleLines.Win win) {
    java.util.Map<Integer, java.util.List<Token>> out = new java.util.HashMap<>();
    if (language == Language.NONE || language == Language.AUTO) return out;
    java.util.Set<Integer> need = new java.util.HashSet<>();
    int last = -1;
    for (VisibleLines.Item it : win.items) if (it.isData()) { need.add(it.row); last = Math.max(last, it.row); }
    if (need.isEmpty()) return out;
    // Il paint legge ogni riga visibile una volta sola: l'highlighter usa la
    // stessa cache del disegno per le righe volute, le altre (fuori finestra,
    // per portare lo stato) le legge dal buffer senza trattenerle.
    java.util.function.IntFunction<String> text = paintTexts == null ? null
        : row -> need.contains(row) ? rowText(row) : buf.text(row);
    // the cache keeps the highlighter state of every row, so a window in the
    // middle of a big file does not re-lex the lines above it
    return highlightCache.tokens(buf, language, need, last, text);
  }

  /** COBOL per spec+sample; other languages keep their existing mapping. */
  public static java.awt.Color colorFor(TokenKind k, Language lang) {
    if (lang == Language.COBOL) {
      switch (k) {
        case KEYWORD: return ColorTheme3270.HL_COBOL_RED;
        case COMMENT: return ColorTheme3270.HL_COBOL_CYAN;
        case STRING: return ColorTheme3270.HEADER_WHITE;
        case NUMBER: return ColorTheme3270.NUM_GREEN;
        case PLAIN: return ColorTheme3270.NUM_GREEN;
        case SEQ: return ColorTheme3270.STATUS_YELLOW;
        case PARA_DEF: return ColorTheme3270.HL_COBOL_BLUE;
        case EXEC_BLK: return ColorTheme3270.HL_COBOL_EXEC;
        default: return ColorTheme3270.NUM_GREEN;
      }
    }
    switch (k) {
      case KEYWORD: return ColorTheme3270.HL_KEYWORD;
      case COMMENT: return ColorTheme3270.HL_COMMENT;
      case STRING: return ColorTheme3270.HL_STRING;
      case NUMBER: return ColorTheme3270.HL_NUMBER;
      case SECTION: return ColorTheme3270.HL_SECTION;
      case VAR: return ColorTheme3270.HL_VAR;
      case ATTR: return ColorTheme3270.HL_ATTR;
      default: return ColorTheme3270.DATA;
    }
  }

  /** Prefix (line numbers) color: green in every language, white once edited.
   *  In VIEW (read-only) the numbers are blue; an EDIT locked with LOCK is
   *  orange, so the two read-only states stay distinguishable. */
  public static java.awt.Color prefixColor(String full, boolean hasEdit, Language lang) {
    return prefixColor(full, hasEdit, lang, false);
  }

  /** Same, with the VIEW tag: blue numbers when the buffer is read-only. */
  public static java.awt.Color prefixColor(String full, boolean hasEdit, Language lang, boolean view) {
    return prefixColor(full, hasEdit, lang, view, false);
  }

  /** Same, distinguishing VIEW (blue) from an EDIT locked with LOCK (orange). */
  public static java.awt.Color prefixColor(String full, boolean hasEdit, Language lang,
                                           boolean view, boolean locked) {
    if (hasEdit) return ColorTheme3270.HEADER_WHITE;
    if (view) return ColorTheme3270.NUM_BLUE;
    return locked ? ColorTheme3270.NUM_LOCKED : ColorTheme3270.NUM_GREEN;
  }

  /** Colour of a hexadecimal nibble row: blue when read-only (HEX RO, VIEW),
   *  green for editable HEX RW, orange for HEX RW in an EDIT locked with LOCK. */
  public static java.awt.Color hexColor(boolean rw, boolean view, boolean locked) {
    if (!rw || view) return ColorTheme3270.NUM_BLUE;
    return locked ? ColorTheme3270.NUM_LOCKED : ColorTheme3270.NUM_GREEN;
  }

  /** 6-char prefix cell text: pending edit, else .label bookmark, else line number.
   *  A command typed in the prefix area stays exactly where it was written until
   *  Enter (or a PF key) closes the typing phase; moving the cursor with the
   *  arrows, TAB or the mouse does not right-align it. */
  String prefixShow(int idx) {
    String edit = prefixEdits.getOrDefault(idx, "");
    String s;
    if (!edit.isEmpty()) s = edit.toUpperCase();
    else if (buf.isPendingInsert(idx)) return InsertPending.MARK; // pending I/In line
    else {
      String lab = buf.label(idx);
      String flag = buf.changeFlag(idx);
      if (lab != null && !lab.isEmpty()) s = "." + lab;
      else if (flag != null && !flag.isEmpty()) s = flag; // ==CHG> / ==ERR>
      else s = String.format("%06d", InsertPending.displayNumber(buf, idx));
    }
    if (!edit.isEmpty() && prefixRaw.contains(idx))
      return (s + "      ").substring(0, 6);
    return ("      " + s).substring(("      " + s).length() - 6);
  }

  /**
   * Character of the prefix field under the cursor: the cell content, or a
   * blank for the separator (which is a protected blank, not a cell).
   */
  private char prefixCharAt(int idx, int prefixCol) {
    if (prefixCol >= ScreenGrid.PREFIX_W) return ' '; // the separator
    String ps = prefixShow(idx);
    return prefixCol < ps.length() ? ps.charAt(prefixCol) : ' ';
  }

  /**
   * Testo della riga per il disegno: dentro {@link #paintComponent} ogni riga
   * viene letta una volta sola (vale anche per le due righe hex dello stesso
   * record), fuori dalla passata si legge direttamente dal buffer.
   */
  private String rowText(int idx) {
    if (paintTexts == null) return buf.text(idx);
    String t = paintTexts.get(idx);
    if (t == null) {
      t = buf.text(idx);
      paintTexts.put(idx, t);
    }
    return t;
  }

  /**
   * Text of a data row as painted: the control characters (C0, DEL, C1, soft
   * hyphen) show {@link CtrlGlyphs#GLYPH} instead of their missing glyph. The
   * file is untouched and the length never changes, so the columns do not move:
   * SAVE, the CUT/PASTE buffers, the line commands and the hexadecimal rows
   * keep reading the original characters.
   */
  public String displayText(int idx) {
    return CtrlGlyphs.display(buf.text(idx));
  }

  /**
   * Il testo da dipingere per la finestra visibile {@code [left, left+width)}:
   * la scansione dei caratteri di controllo guarda solo le colonne che
   * finiscono sullo schermo, cosi' una riga da MB (un bundle js/css
   * minimizzato) non costa una passata intera a ogni repaint. Gli indici
   * restano assoluti: il risultato si usa come {@link #displayText(int)}.
   */
  public String displayText(int idx, int left, int width) {
    return CtrlGlyphs.display(buf.text(idx), left, left + Math.max(1, width));
  }

  /** Come {@link #displayText(int, int, int)} ma sul testo gia' letto. */
  private static String displayText(String full, int left, int width) {
    return CtrlGlyphs.display(full, left, left + Math.max(1, width));
  }

  /**
   * {@code NULLS ON} is a display-only session flag, and it has no formal
   * padding on a fixed-record VIEW ({@code --lrecl}: those spaces are real).
   */
  public boolean isNullsOn() {
    return buf.getProfile().nulls && !buf.isFixedLrecl();
  }

  /**
   * Draws the formal padding {@code [textLen, lrecl)} of the visible window as
   * gray bullets. Only the cells on screen are built and painted, so the cost
   * stays O(visible columns), not O(LRECL).
   */
  private void paintFormal(Graphics g, FontMetrics fm, String full, int lrecl,
      int left, int w, int cw, int y) {
    int textLen = full == null ? 0 : full.length();
    int from = Math.max(Math.max(0, textLen), Math.max(0, left));
    int to = FormalPadding.visibleTo(lrecl, left, w);
    if (from >= to) return;
    g.setColor(ColorTheme3270.NULLS_GRAY);
    String bullets = FormalPadding.glyphs(to - from);
    int base = TextColumns.cellOfColumn(full, from) - TextColumns.cellOfColumn(full, left);
    for (GridText.Piece p : GridText.pieces(bullets, 0, bullets.length(), cw,
        c -> fm.charWidth(c))) {
      g.drawString(p.text, ScreenGrid.screenCol(base + p.cell) * cw, y);
    }
  }

  /**
   * Data color of a line: pending I/In/TE rows are yellow, excluded rows dim,
   * the legacy keyword tint applies when the highlighter is off, else the plain
   * data color. Pure so it can be tested headless.
   */
  static Color dataColor(boolean pending, boolean excluded, String text) {
    if (pending) return ColorTheme3270.STATUS_YELLOW;
    if (excluded) return ColorTheme3270.EXCLUDED_DIM;
    String trimmed = text == null ? "" : text.trim();
    if (trimmed.startsWith("IDENTIFICATION") || trimmed.startsWith("PROGRAM-ID"))
      return ColorTheme3270.KEYWORD_RED;
    return ColorTheme3270.DATA;
  }

  private int paintLine(Graphics g, int idx, int y, int ch, int cw, int left, FontMetrics fm, java.util.List<Token> cooked,
      RowFlags flags, boolean hide) {
    // NOTE: no current-row background on purpose (mainframe has none): the block
    // cursor marks the position, so it can never clash with the selection highlight.
    // prefix field
    String prefShow = prefixShow(idx);
    // data: control characters are painted as U+25A1 (the model keeps them)
    String full = rowText(idx);
    int w = visibleCols();
    String shown = displayText(full, left, w);
    if (selection != null) {
      int[] sp = selection.span(idx, full);
      if (sp != null) {
        // the selection holds FILE columns: the screen cells are relative to
        // the visible window (the horizontal scroll counts). The block is
        // still a rectangle; the flow already stops at the end of the text.
        // With NULLS ON the formal padding after the text is not selectable
        // (CUT would copy nothing there); with NULLS OFF the rectangle stays
        // rectangular and the copy materializes those cells as real spaces.
        int selRight = sp[1];
        if (selection.isBlock()) selRight = selectionRight(selRight, full.length(), isNullsOn());
        int[] cells = selRight < sp[0] ? null
            : selectionCells(full, new int[] { idx, sp[0], idx, selRight }, left, w);
        if (cells != null) {
          g.setColor(new Color(30, 90, 160));
          g.fillRect(cells[0] * cw, y - ch + 4, (cells[1] - cells[0] + 1) * cw, ch);
        }
      }
    }
    boolean edited = !prefixEdits.getOrDefault(idx, "").isEmpty();
    String lab = buf.label(idx);
    String flag = buf.changeFlag(idx);
    // bookmark label / change flag / pending insert: marker red (unedited), data-row conventions otherwise
    boolean marked = (lab != null && !lab.isEmpty()) || (flag != null && !flag.isEmpty())
        || buf.isPendingInsert(idx);
    g.setColor(marked && !edited
        ? markerPrefixColor(false)
        : prefixColor(full, edited, language, buf.isView(), buf.isLocked()));
    g.drawString(prefShow, ScreenGrid.PREFIX_X0 * cw, y);
    if (VisibleLines.underlinesLineNumber(flags, idx, buf.size(), hide))
      drawPrefixUnderline(g, y, ch, cw); // HIDE: a hidden run starts under this line
    if (buf.isPendingInsert(idx)) {
      // pending I/In and TE rows are yellow until Enter consolidates them: they
      // are not real data yet, so the highlighter must not tint them
      int visEnd = Math.min(full.length(), TextColumns.charColumn(shown,
          TextColumns.cellOfColumn(shown, left) + w));
      g.setColor(dataColor(true, false, full));
      drawCells(g, fm, shown, left, visEnd, left, cw, y);
    } else if (buf.isExcluded(idx) || cooked == null || cooked.isEmpty()) {
      int visEnd = Math.min(full.length(), TextColumns.charColumn(shown,
          TextColumns.cellOfColumn(shown, left) + w));
      g.setColor(dataColor(false, buf.isExcluded(idx), full));
      drawCells(g, fm, shown, left, visEnd, left, cw, y);
    } else {
      for (Token t : Highlighters.clip(cooked, left, w)) {
        g.setColor(colorFor(t.kind, language));
        drawCells(g, fm, shown, t.start, Math.min(t.end(), shown.length()), left, cw, y);
      }
    }
    if (isNullsOn() && !buf.isExcluded(idx))
      paintFormal(g, fm, full, buf.getLrecl(), left, w, cw, y);
    paintFindMark(g, fm, idx, y, ch, cw, left, shown, w);
    return y + ch;
  }

  /**
   * Draws {@code s[from .. to)} on the text grid, one character per cell: the
   * runs whose glyphs are exactly one cell wide go out as a single string (the
   * fast path), every other character is drawn alone at its own cell, so a TAB
   * or a glyph the font renders with a different advance can never shift the
   * rest of the row away from its hex rows (HX/HXX) and from the cursor.
   *
   * @param left first visible file column (the window scroll)
   */
  private void drawCells(Graphics g, FontMetrics fm, String s, int from, int to, int left, int cw, int y) {
    int base = TextColumns.cellOfColumn(s, from) - TextColumns.cellOfColumn(s, left);
    for (GridText.Piece p : GridText.pieces(s, from, to, cw, c -> fm.charWidth(c))) {
      g.drawString(p.text, ScreenGrid.screenCol(base + p.cell) * cw, y);
    }
  }

  /** Match overdraw, clipped to the viewport: FIND = white background + black ink,
   *  a pending CHANGE = red background (ColorTheme3270.KEYWORD_RED) + black ink. */
  private void paintFindMark(Graphics g, FontMetrics fm, int idx, int y, int ch, int cw, int left, String full, int w) {
    if (findMark == null) return;
    int[] n = findMark.normalized();
    if (idx < n[0] || idx > n[2]) return;
    int c0 = Math.max(n[1], left), c1 = Math.min(n[3], left + w - 1);
    if (c0 > c1) return;
    int leftCell = TextColumns.cellOfColumn(full, left);
    int cell0 = TextColumns.cellOfColumn(full, c0) - leftCell;
    int cell1 = TextColumns.cellOfColumn(full, c1) - leftCell;
    g.setColor(findMarkChange ? ColorTheme3270.KEYWORD_RED : Color.WHITE);
    g.fillRect(ScreenGrid.screenCol(cell0) * cw, y - ch + 4,
        (cell1 - cell0 + 1) * cw, ch);
    g.setColor(Color.BLACK);
    int from = Math.max(c0, 0), to = Math.min(c1 + 1, full.length());
    drawCells(g, fm, full, from, to, left, cw, y);
  }

  /** Baseline Y of data row `rel` (0 = first visible) given char height.
   *  Offset accounts for the Top-of-Data marker row when shown. */
  public static int cursorRowToY(int rel, int ch) { return MarkerRules.cursorRowToY(rel, ch, true); }
  public static int cursorRowToY(int rel, int ch, boolean showTop) { return MarkerRules.cursorRowToY(rel, ch, showTop); }

  /** Marker text area of the real width (label centered, stars all around). */
  private String markerRest(String label) {
    return MarkerLine.format(label, visibleCols());
  }

  /** True quando il cursore di questo pannello e' congelato (finestra inattiva). */
  private boolean inactiveCursor() {
    java.awt.Window w = javax.swing.SwingUtilities.getWindowAncestor(this);
    return w instanceof EditFrame && ((EditFrame) w).showsInactiveCursor(this);
  }

  private void drawCursor(Graphics g, FontMetrics fm, int cw, int ch, VisibleLines.Win win) {
    // il cursore del pannello si vede quando ha il focus; se la finestra intera
    // lo perde resta congelato (inactiveCursor), senza mostrarne due insieme
    if (!hasFocus() && !inactiveCursor()) return;
    int x, base;
    String glyph;
    if (onRuler) {
      int rel = -1;
      for (int k = 0; k < win.items.size(); k++) {
        VisibleLines.Item it = win.items.get(k);
        if (it.ruler && it.row == rulerRow) { rel = k; break; }
      }
      if (rel < 0) { clearMarkers(); return; } // ruler gone (e.g. RESET) or scrolled out
      x = markerCol * cw; base = cursorRowToY(rel, ch, win.showTop);
      glyph = String.valueOf(rulerChar(rulerRow, markerCol));
    } else if (onBnds) {
      int rel = -1;
      for (int k = 0; k < win.items.size(); k++) {
        VisibleLines.Item it = win.items.get(k);
        if (it.bnds && it.row == bndsRow) { rel = k; break; }
      }
      if (rel < 0) { clearMarkers(); return; } // the boundary row is gone (RESET) or scrolled out
      x = markerCol * cw; base = cursorRowToY(rel, ch, win.showTop);
      mvsedit.model.Profile p = buf.getProfile();
      int fileCol = buf.getLeftCol() + (markerCol - ScreenGrid.DATA_X0);
      if (ScreenGrid.isPrefix(markerCol)) glyph = String.valueOf(bndsFieldChar(bndsRow, markerCol));
      else glyph = String.valueOf((fileCol + 1 == p.leftBound) ? BoundsRow.LEFT
          : (fileCol + 1 == p.rightBound) ? BoundsRow.RIGHT : ' ');
    } else if (onTabs) {
      int rel = -1;
      for (int k = 0; k < win.items.size(); k++) {
        VisibleLines.Item it = win.items.get(k);
        if (it.tabs && it.row == tabsRow) { rel = k; break; }
      }
      if (rel < 0) { clearMarkers(); return; } // the tab row is gone (D/RESET) or scrolled out
      x = markerCol * cw; base = cursorRowToY(rel, ch, win.showTop);
      if (ScreenGrid.isPrefix(markerCol)) glyph = String.valueOf(tabsFieldChar(tabsRow, markerCol));
      else glyph = String.valueOf(TabsRow.at(buf.getProfile().tabs, buf.getLeftCol(), visibleCols(), markerCol));
    } else if (onMask) {
      int rel = -1;
      for (int k = 0; k < win.items.size(); k++) {
        VisibleLines.Item it = win.items.get(k);
        if (it.mask && it.row == maskRow) { rel = k; break; }
      }
      if (rel < 0) { clearMarkers(); return; } // the mask row is gone (D/RESET) or scrolled out
      x = markerCol * cw; base = cursorRowToY(rel, ch, win.showTop);
      if (ScreenGrid.isPrefix(markerCol)) glyph = String.valueOf(maskFieldChar(maskRow, markerCol));
      else glyph = String.valueOf(MaskRow.at(buf.getProfile().mask, buf.getLeftCol(), visibleCols(), markerCol));
    } else if (onPlace) {
      int rel = -1;
      for (int k = 0; k < win.items.size(); k++) {
        VisibleLines.Item it = win.items.get(k);
        if (it.gap && it.row == placeRow) { rel = k; break; }
      }
      if (rel < 0) { clearMarkers(); return; } // run gone (RESET/undo) or scrolled out
      x = markerCol * cw; base = cursorRowToY(rel, ch, win.showTop);
      String ps = placeShow(placeRow);
      glyph = String.valueOf(markerCol >= 0 && markerCol < ps.length() ? ps.charAt(markerCol) : ' ');
    } else if (onHex) {
      // a nibble row of HEX RW: the block sits on the cell of its file column
      if (focus != Focus.GRID) return;
      int rel = -1;
      for (int k = 0; k < win.items.size(); k++) {
        VisibleLines.Item it = win.items.get(k);
        if (it.isHexPart() && it.row == gridRow && it.part == hexPart) { rel = k; break; }
      }
      if (rel < 0 || !isHexEditable(gridRow)) { clearMarkers(); return; } // HEX RO/OFF or scrolled out
      String ht = rowText(gridRow);
      int hexCell = TextColumns.cellOfColumn(ht, gridCol)
          - TextColumns.cellOfColumn(ht, buf.getLeftCol());
      if (hexCell < 0 || hexCell >= visibleCols()) return;
      x = ScreenGrid.screenCol(hexCell) * cw;
      base = cursorRowToY(rel, ch, win.showTop);
      byte[] raw = hexBytes(gridRow);
      if (raw != null) {
        glyph = String.valueOf(HexView.nibbleAt(raw, gridCol, hexPart == 1, buf.spaceByte(),
            buf.getLrecl()));
      } else if (buf.isFixedEdit() && gridCol >= ht.length()) {
        if (HexView.isBeyondRecord(gridCol, buf.getLrecl())) {
          glyph = " "; // oltre il record non c'e' padding da mostrare
        } else {
          glyph = String.valueOf(HexView.nibbleAt(0, hexPart == 1)); // padding fixed 0x00
        }
      } else {
        glyph = String.valueOf(HexView.nibbleAt(ht, gridCol, hexPart == 1, hexCharset,
            isNullsOn() ? ht.length() : Integer.MAX_VALUE, buf.getLrecl()));
      }
    } else if (onTopMarker) {
      if (!win.showTop) { clearMarkers(); return; }
      x = markerCol * cw; base = ch;
      glyph = String.valueOf(markerChar(topMarkEdit, MarkerLine.TOP, markerCol));
    } else if (onBottomMarker) {
      if (!win.showBottom) { clearMarkers(); return; }
      int yBase = (win.items.size() + MarkerRules.cursorBaseOffset(win.showTop)) * ch;
      x = markerCol * cw; base = yBase;
      glyph = String.valueOf(markerChar(botMarkEdit, MarkerLine.BOTTOM, markerCol));
    } else if (belowBottom > 0) {
      if (!win.showBottom) { clearMarkers(); return; }
      int yBase = (win.items.size() + MarkerRules.cursorBaseOffset(win.showTop)) * ch;
      x = markerCol * cw; base = yBase + belowBottom * ch;
      glyph = " ";
    } else {
      // screen rel counts every item (placeholders/virtual rows included); the
      // caret belongs to the DATA row, never to a virtual =COLS>/=BNDS> row
      int rel = VisibleLines.dataRowIndex(win, gridRow);
      if (!(focus == Focus.GRID && rel >= 0)) return;
      int yBase = cursorRowToY(rel, ch, win.showTop);
      if (inPrefix) {
        // the prefix cursor sits on one of the 6 cells, or on the separator
        x = ScreenGrid.prefixCursorCol(prefixCol) * cw; base = yBase;
        glyph = String.valueOf(prefixCharAt(gridRow, prefixCol));
      } else {
        String full = rowText(gridRow);
        int dataCell = TextColumns.cellOfColumn(full, gridCol)
            - TextColumns.cellOfColumn(full, buf.getLeftCol());
        if (dataCell < 0 || dataCell >= visibleCols()) return;
        x = ScreenGrid.screenCol(dataCell) * cw; base = yBase;
        if (gridCol >= full.length() && isNullsOn() && gridCol < buf.getLrecl()) {
          glyph = String.valueOf(FormalPadding.GLYPH); // the cell paints a bullet: match it
        } else if (gridCol < full.length()) {
          int n = Character.charCount(full.codePointAt(gridCol));
          glyph = CtrlGlyphs.display(full.substring(gridCol, Math.min(full.length(), gridCol + n)));
        } else {
          glyph = " ";
        }
      }
    }
    // fixed block: white cell, dark-gray glyph (never blinks)
    g.setColor(Color.WHITE);
    g.fillRect(x, base - ch + 5, cw, ch - 2);
    g.setColor(Color.DARK_GRAY);
    g.drawString(glyph, x, base);
  }

  /** Character of the =COLS> row at screen column {@code col} (0-based). */
  private char rulerChar(int row, int col) {
    if (col < 0) return ' ';
    if (ScreenGrid.isTapp(col)) return ' ';
    if (ScreenGrid.isPrefix(col)) {
      String show = rulerShow(row);
      int i = ScreenGrid.prefixIndex(col);
      return i >= 0 && i < show.length() ? show.charAt(i) : ' ';
    }
    if (ScreenGrid.isSeparator(col)) return ' ';
    int dataCol = ScreenGrid.textCol(col);
    if (dataCol < 0 || dataCol >= visibleCols()) return ' ';
    return ColsRuler.at(buf.getLeftCol() + dataCol + 1);
  }

  /** Character of the =BNDS> line-command field at screen column {@code col}. */
  private char bndsFieldChar(int row, int col) {
    String s = bndsShow(row);
    int i = ScreenGrid.prefixIndex(col);
    return i >= 0 && i < s.length() ? s.charAt(i) : ' ';
  }

  /** Character of the =TABS> line-command field at screen column {@code col}. */
  private char tabsFieldChar(int row, int col) {
    String s = tabsShow(row);
    int i = ScreenGrid.prefixIndex(col);
    return i >= 0 && i < s.length() ? s.charAt(i) : ' ';
  }

  /** Character of the =MASK> line-command field at screen column {@code col}. */
  private char maskFieldChar(int row, int col) {
    String s = maskShow(row);
    int i = ScreenGrid.prefixIndex(col);
    return i >= 0 && i < s.length() ? s.charAt(i) : ' ';
  }

  /** Painted marker cell (same text as paintMarker: edited 6-cell field, then stars). */
  private char markerChar(String edit, String label, int col) {
    if (ScreenGrid.isTapp(col)) return ' ';
    if (ScreenGrid.isPrefix(col)) {
      String pref = markerPrefixShow(edit);
      int i = ScreenGrid.prefixIndex(col);
      return i >= 0 && i < pref.length() ? pref.charAt(i) : ' ';
    }
    String rest = markerRest(label);
    int i = col - ScreenGrid.DATA_X0;
    return i >= 0 && i < rest.length() ? rest.charAt(i) : ' ';
  }
}
