package mvsedit.view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;

/**
 * Pannello di aiuto (F1 e voci <i>Help</i>): il testo in un {@link JTextArea}
 * monospaziato, in sola lettura ma selezionabile e copiabile, largo quanto la
 * riga piu' lunga della pagina (entro {@link HelpSize#COLUMNS}) e alto al
 * massimo {@link HelpSize#MAX_ROWS} righe; le pagine piu' lunghe scorrono.
 *
 * <p>Sostituisce il {@link JLabel} di {@link JOptionPane}, che si allargava
 * solo quanto la riga piu' lunga e cresceva in altezza con la pagina: la
 * pagina {@code Primary extensions} diventava una colonna alta quanto lo
 * schermo. Il font e' monospaziato alla dimensione dei popup ({@link
 * Fonts#help()}), non quello scelto per la griglia; il pannello resta dentro
 * l'icona-finestra di {@link AppIcon}, modale come prima.
 */
public final class HelpWindow {
  private HelpWindow() {}

  /** L'area di testo del pannello (headless-safe: nessuna finestra). */
  public static JTextArea area(String body) {
    final String text = body == null ? "" : body;
    JTextArea area = new JTextArea(text,
        HelpSize.rows(text), HelpSize.columns(text)) {
      @Override public String getToolTipText(MouseEvent e) {
        int pos = viewToModel2D(e.getPoint());
        return pos < 0 ? null : HelpTooltips.textAt(getText(), pos);
      }
    };
    area.setEditable(false);
    area.setLineWrap(false);
    area.setWrapStyleWord(false);
    area.setFont(Fonts.help());
    area.setForeground(Color.BLACK);
    area.setBackground(Color.WHITE);
    area.setCaretPosition(0);
    area.setToolTipText(" "); // abilita i tooltip sulla sintassi SORT
    if (!GraphicsEnvironment.isHeadless())
      ToolTipManager.sharedInstance().registerComponent(area);
    return area;
  }

  /** Il contenuto scorrevole del pannello (senza finestra). */
  public static JScrollPane content(String body) {
    JScrollPane sp = new JScrollPane(area(body));
    sp.setBorder(BorderFactory.createEmptyBorder());
    sp.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
    sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
    return sp;
  }

  /** Mostra il pannello, modale, con l'icona dell'applicazione. */
  public static void show(Component owner, String title, String body) {
    AppIcon.message(owner, title, content(body), JOptionPane.INFORMATION_MESSAGE);
  }
}
