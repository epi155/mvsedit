package mvsedit.view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Barra dei tab: sostituisce la riga titolo e vive <b>fuori</b> dall'area 3270
 * contata (la riga di comando resta l'unica riga di chrome). A destra mostra
 * l'indicatore {@code Columns} fisso; lo strip dei tab occupa il resto e, in
 * overflow, scorre: la cella virtuale {@code +} resta ancorata al bordo destro
 * visibile e il tab sul confine viene tagliato.
 *
 * <p>Lo stile e' quello <b>classico del look and feel</b> (Metal): sfondo, font e
 * bordi presi da {@link UIManager} ({@code MenuBar}, {@code TabbedPane},
 * {@code Button}), font del menu (famiglia e dimensione). Il tab attivo si
 * distingue per lo sfondo azzurro {@link #ACTIVE_BACKGROUND} contro il grigio
 * chiaro {@link #INACTIVE_BACKGROUND} degli altri; non e' una riga 3270: solo
 * la griglia sotto resta bianco-su-nero.
 *
 * <p>La disposizione e' delegata agli helper puri {@link TabStripLayout} e
 * {@link TabModel}; qui c'e' solo il disegno e il mouse. Il componente non
 * prende mai il focus: dopo un click il controller riporta il focus sulla
 * griglia. La cella {@code +} non e' un tab del modello: non si visita con
 * F9/Shift+F9, non ha la {@code x} e non e' chiudibile.
 *
 * <p>Il costo del refresh e' basso: {@link #updateTab(int, TabModel.TabItem)}
 * cambia un solo elemento (usato a ogni movimento del cursore) e
 * {@code repaint()} ridisegna lo strip, non ricostruisce componenti.
 */
public class TabBar extends JPanel {
  /** Spazio orizzontale dentro un tab, prima e dopo il contenuto. */
  private static final int PAD = 6;
  /** Spazio fra il nome e l'icona di chiusura. */
  private static final int GAP = 4;
  /** Margine verticale dell'icona: la tiene dentro il tab, mai a filo. */
  private static final int ICON_INSET = 4;

  /** Sfondo del tab attivo: azzurro tenue, distinto dal grigio degli altri. */
  static final Color ACTIVE_BACKGROUND = new Color(0xC8DDF2);
  /** Sfondo dei tab non attivi: grigio chiaro, piu' chiaro della barra. */
  static final Color INACTIVE_BACKGROUND = new Color(0xEEEEEE);
  /** Nome del file con modifiche non salvate (nessuna icona: solo il colore). */
  static final Color DIRTY_FOREGROUND = new Color(0xC00000);

  private List<TabModel.TabItem> tabs = Collections.emptyList();
  private int active = -1;
  private String columns = "";
  private boolean plusEnabled = true;
  private int offset;
  private boolean revealActive = true;

  private IntConsumer onSelect = i -> {};
  private IntConsumer onClose = i -> {};
  private Runnable onNew = () -> {};

  public TabBar() {
    setOpaque(true);
    setBackground(ui("MenuBar.background", new Color(214, 217, 223)));
    setForeground(ui("Menu.foreground", Color.BLACK));
    setFocusable(false);
    setRequestFocusEnabled(false);
    ToolTipManager.sharedInstance().registerComponent(this);
    setToolTipText(" "); // abilita i tooltip per tab (path completo)
    MouseAdapter mouse = new MouseAdapter() {
      @Override public void mousePressed(MouseEvent e) {
        if (e.getButton() != MouseEvent.BUTTON1) return;
        click(e.getX(), e.getY());
      }
      @Override public void mouseWheelMoved(MouseWheelEvent e) {
        scrollBy(e.getWheelRotation() > 0 ? 1 : -1);
      }
    };
    addMouseListener(mouse);
    addMouseWheelListener(mouse);
  }

  /** Callback del tab cliccato (indice logico). */
  public void setOnSelect(IntConsumer c) { onSelect = c == null ? i -> {} : c; }
  /** Callback della {@code x} (la barra non chiude da sola). */
  public void setOnClose(IntConsumer c) { onClose = c == null ? i -> {} : c; }
  /** Callback della cella {@code +}. */
  public void setOnNew(Runnable r) { onNew = r == null ? () -> {} : r; }

  /**
   * Sostituisce tab e tab attivo. La {@code +} non e' nella lista: la barra la
   * disegna da sola in coda.
   */
  public void setTabs(List<TabModel.TabItem> items, int activeIndex) {
    tabs = items == null ? Collections.emptyList() : new ArrayList<>(items);
    active = activeIndex;
    revealActive = true;
    repaint();
  }

  /**
   * Aggiorna un solo tab (nome, path, stato modificato) senza ricostruire lo strip:
   * e' la chiamata di {@code refreshHeader}, che gira a ogni movimento del
   * cursore.
   */
  public void updateTab(int index, TabModel.TabItem item) {
    if (item == null || index < 0 || index >= tabs.size()) return;
    if (item == tabs.get(index)) return;
    tabs = new ArrayList<>(tabs);
    tabs.set(index, item);
    repaint();
  }

  /** Testo gia' formattato dell'indicatore {@code Columns}, allineato a destra. */
  public void setColumns(String text) {
    String t = text == null ? "" : text;
    if (t.equals(columns)) return;
    columns = t;
    repaint();
  }

  /**
   * Abilita la cella {@code +}. In fase 2 e' disegnata ma inerte; il click
   * viene ignorato finche' resta spenta.
   */
  public void setPlusEnabled(boolean enabled) {
    if (enabled == plusEnabled) return;
    plusEnabled = enabled;
    repaint();
  }

  public boolean isPlusEnabled() { return plusEnabled; }

  /** Porta il tab attivo in vista (dopo F9/Shift+F9 o un click). */
  public void scrollToActive() {
    revealActive = true;
    repaint();
  }

  /** Tab della barra (sola lettura), per i test e per il controller. */
  public List<TabModel.TabItem> getTabs() { return Collections.unmodifiableList(tabs); }

  public int getActive() { return active; }

  private void scrollBy(int steps) {
    FontMetrics fm = getFontMetrics(getFont());
    offset += steps * Math.max(1, fm.charWidth('M') * 4);
    revealActive = false;
    repaint();
  }

  private void click(int x, int y) {
    FontMetrics fm = getFontMetrics(getFont());
    TabStripLayout.Layout l = layout(fm, viewportWidth(fm));
    if (plusEnabled && x >= l.plusX && x < l.plusX + l.plusWidth) {
      onNew.run();
      return;
    }
    for (TabStripLayout.Slot s : l.visible) {
      Rectangle close = closeRect(s, fm);
      if (close != null && close.contains(x, y)) {
        onClose.accept(s.index);
        return;
      }
      if (x >= s.x && x < s.x + s.width) {
        onSelect.accept(s.index);
        return;
      }
    }
  }

  @Override public String getToolTipText(MouseEvent e) {
    FontMetrics fm = getFontMetrics(getFont());
    TabStripLayout.Layout l = layout(fm, viewportWidth(fm));
    if (plusEnabled && e.getX() >= l.plusX && e.getX() < l.plusX + l.plusWidth)
      return "New Tab (Ctrl+T)";
    for (TabStripLayout.Slot s : l.visible)
      if (e.getX() >= s.x && e.getX() < s.x + s.width) {
        TabModel.TabItem it = tabs.get(s.index);
        return it.path == null || it.path.isEmpty() ? null : it.path;
      }
    return null;
  }

  @Override protected void paintComponent(Graphics g0) {
    super.paintComponent(g0);
    Graphics2D g = (Graphics2D) g0.create();
    try {
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
          RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      // sfondo del menu, non il nero del terminale
      g.setColor(ui("MenuBar.background", new Color(214, 217, 223)));
      g.fillRect(0, 0, getWidth(), getHeight());

      FontMetrics fm = g.getFontMetrics();
      int vp = viewportWidth(fm);
      TabStripLayout.Layout l = layout(fm, vp);
      if (revealActive && active >= 0) {
        int[] w = widths(fm);
        offset = TabStripLayout.offsetToReveal(w, vp, plusWidth(fm), offset, active);
        revealActive = false;
        l = layout(fm, vp);
      }
      paintTabs(g, l, fm);
      paintPlus(g, l, fm);
      paintColumns(g, fm);
      // filo scuro in fondo, come la barra del menu
      g.setColor(ui("MenuBar.shadow", new Color(128, 128, 128)));
      g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
    } finally {
      g.dispose();
    }
  }

  private void paintTabs(Graphics2D g, TabStripLayout.Layout l, FontMetrics fm) {
    java.awt.Shape old = g.getClip();
    // i tab non entrano mai sotto la cella +: in overflow il confine e' tabsWidth
    g.clipRect(0, 0, l.tabsWidth, getHeight());
    try {
      for (TabStripLayout.Slot s : l.visible) {
        TabModel.TabItem it = tabs.get(s.index);
        boolean sel = s.index == active;
        paintTab(g, it, s, fm, sel);
      }
    } finally {
      g.setClip(old);
    }
  }

  /** Un tab classico: rilievo per gli inattivi, sfondo azzurro per l'attivo. */
  private void paintTab(Graphics2D g, TabModel.TabItem it, TabStripLayout.Slot s,
      FontMetrics fm, boolean selected) {
    int h = getHeight();
    int x = s.x, y = 0, w = Math.max(1, s.width - 1);
    Color face = selected ? ACTIVE_BACKGROUND : INACTIVE_BACKGROUND;
    g.setColor(face);
    g.fillRect(x, y, w, h - 1);
    if (selected) {
      // bordo blu del tab selezionato, come il JTabbedPane Metal
      g.setColor(ui("TabbedPane.focus", new Color(99, 130, 191)));
      g.drawRect(x, y, w, h - 2);
    } else {
      // rilievo: chiaro in alto a sinistra, scuro in basso a destra
      g.setColor(ui("Button.highlight", Color.WHITE));
      g.drawLine(x, y, x + w - 1, y);
      g.drawLine(x, y, x, y + h - 2);
      g.setColor(ui("Button.shadow", new Color(128, 128, 128)));
      g.drawLine(x + w, y, x + w, y + h - 1);
      g.drawLine(x, y + h - 1, x + w, y + h - 1);
    }

    int tx = x + PAD;
    g.setFont(getFont());
    g.setColor(it.dirty ? DIRTY_FOREGROUND
        : ui("TabbedPane.foreground", ui("Menu.foreground", Color.BLACK)));
    int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
    g.drawString(TabLabel.of(it.name), tx, ty);

    if (canClose(s.index)) {
      Rectangle close = closeRect(s, fm);
      ImageIcon xIcon = TabIcons.get(TabIcons.CLOSE, iconHeight(fm));
      if (close != null && xIcon != null) {
        xIcon.paintIcon(this, g, close.x,
            Math.max(0, (h - xIcon.getIconHeight()) / 2));
      } else if (close != null) {
        g.setColor(ui("Label.foreground", Color.BLACK));
        g.drawString("\u00d7", close.x, ty);
      }
    }
  }

  /** La cella {@code +}: un piccolo bottone Metal in rilievo. */
  private void paintPlus(Graphics2D g, TabStripLayout.Layout l, FontMetrics fm) {
    int h = getHeight();
    int pw = l.plusWidth;
    int px = l.plusX;
    if (pw <= 0) return;
    int y = 1;
    int w = Math.max(1, pw - 2);
    int hh = Math.max(1, h - 3);
    g.setColor(plusEnabled
        ? ui("Button.background", new Color(214, 217, 223))
        : ui("MenuBar.background", new Color(214, 217, 223)));
    g.fillRect(px + 1, y, w, hh);
    g.setColor(ui("Button.highlight", Color.WHITE));
    g.drawLine(px + 1, y, px + w, y);
    g.drawLine(px + 1, y, px + 1, y + hh - 1);
    g.setColor(ui("Button.shadow", new Color(128, 128, 128)));
    g.drawLine(px + w + 1, y, px + w + 1, y + hh);
    g.drawLine(px + 1, y + hh, px + w + 1, y + hh);
    g.setColor(ui("Button.darkShadow", new Color(64, 64, 64)));
    g.drawLine(px + w + 2, y + 1, px + w + 2, y + hh + 1);
    g.drawLine(px + 2, y + hh + 1, px + w + 1, y + hh + 1);

    ImageIcon plus = TabIcons.get(TabIcons.NEW_TAB, iconHeight(fm));
    if (plus != null) {
      int x = px + (pw - plus.getIconWidth()) / 2;
      int yy = Math.max(0, (h - plus.getIconHeight()) / 2);
      plus.paintIcon(this, g, x, yy);
    } else {
      g.setColor(plusEnabled ? ui("Button.foreground", Color.BLACK)
          : ui("Button.disabledText", new Color(120, 120, 120)));
      String t = "+";
      int x = px + (pw - fm.stringWidth(t)) / 2;
      int yy = (h - fm.getHeight()) / 2 + fm.getAscent();
      g.drawString(t, x, yy);
    }
  }

  private void paintColumns(Graphics2D g, FontMetrics fm) {
    if (columns.isEmpty()) return;
    int cw = fm.stringWidth(columns);
    int margin = Math.max(2, fm.charWidth('M'));
    g.setFont(getFont());
    g.setColor(ui("TabbedPane.foreground", ui("Menu.foreground", Color.BLACK)));
    int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
    g.drawString(columns, Math.max(0, getWidth() - margin - cw), y);
  }

  private int[] widths(FontMetrics fm) {
    int[] w = new int[tabs.size()];
    for (int i = 0; i < tabs.size(); i++) w[i] = tabWidth(tabs.get(i), i, fm);
    return w;
  }

  private int tabWidth(TabModel.TabItem it, int index, FontMetrics fm) {
    int inner = PAD * 2 + fm.stringWidth(TabLabel.of(it.name));
    ImageIcon close = TabIcons.get(TabIcons.CLOSE, iconHeight(fm));
    if (canClose(index)) inner += (close == null ? fm.stringWidth("\u00d7") : close.getIconWidth()) + GAP;
    return Math.max(plusWidth(fm), inner);
  }

  /** Rettangolo della crocetta di chiusura (null se il tab non e' chiudibile). */
  private Rectangle closeRect(TabStripLayout.Slot s, FontMetrics fm) {
    if (!canClose(s.index)) return null;
    ImageIcon close = TabIcons.get(TabIcons.CLOSE, iconHeight(fm));
    int w = close == null ? fm.stringWidth("\u00d7") : close.getIconWidth();
    int h = close == null ? fm.getHeight() : close.getIconHeight();
    return new Rectangle(s.x + s.width - PAD - w, (getHeight() - h) / 2, w, h);
  }

  private boolean canClose(int index) {
    return tabs.size() > 1 && index >= 0 && index < tabs.size();
  }

  /** Lato quadrato della cella {@code +}: una cella di griglia. */
  private int plusWidth(FontMetrics fm) {
    int h = getHeight();
    if (h > 2) return h; // barra alta esattamente una cella di griglia
    return fm == null ? ButtonIcons.DEFAULT : Math.max(1, fm.getHeight());
  }

  /**
   * Altezza delle icone: quella del testo del menu, ma sempre contenuta nel
   * tab (margine {@link #ICON_INSET} sopra e sotto).
   */
  private int iconHeight(FontMetrics fm) {
    int h = ButtonIcons.height(fm);
    int bar = getHeight();
    if (bar > ICON_INSET * 2) h = Math.min(h, bar - ICON_INSET);
    return Math.max(ButtonIcons.MIN, Math.min(ButtonIcons.MAX, h));
  }

  private int columnsWidth(FontMetrics fm) {
    if (columns.isEmpty()) return 0;
    return fm.stringWidth(columns) + Math.max(2, fm.charWidth('M'));
  }

  /** Zona in cui vivono i tab: tutto, meno l'indicatore Columns a destra. */
  private int viewportWidth(FontMetrics fm) {
    return Math.max(0, getWidth() - columnsWidth(fm));
  }

  private TabStripLayout.Layout layout(FontMetrics fm, int viewport) {
    return TabStripLayout.compute(widths(fm), viewport, plusWidth(fm), offset);
  }

  private static Color ui(String key, Color fallback) {
    Color c = UIManager.getColor(key);
    return c == null ? fallback : c;
  }

  @Override public Dimension getPreferredSize() {
    Dimension d = super.getPreferredSize();
    int ch = Math.max(1, getFontMetrics(getFont()).getHeight());
    return new Dimension(Math.max(d.width, ch * 20), ch);
  }
}
