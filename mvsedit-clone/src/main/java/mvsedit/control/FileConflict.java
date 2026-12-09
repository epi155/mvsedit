package mvsedit.control;

import mvsedit.i18n.Messages;
import mvsedit.io.FileStamp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Scelte del conflitto fra la copia in editor e il file su disco, senza UI:
 * quali bottoni mostrare, in che ordine, e il testo localizzato del popup.
 *
 * <p>Il primo bottone e' anche il default (Enter). Un buffer pulito propone
 * <i>Reload</i> per primo; un buffer modificato propone <i>Keep</i> (sovrascrive
 * al salvataggio), perche' ricaricare perderebbe le modifiche non salvate.
 * Un file cancellato o illeggibile non offre Reload.
 *
 * <p>Le etichette e i messaggi vivono nel bundle {@code mvsedit}; la classe e'
 * headless-testabile.
 */
public final class FileConflict {
  /** Azione scelta dall'utente. */
  public enum Action { RELOAD, COMPARE, KEEP, SAVE_AS, CANCEL }

  private FileConflict() {}

  /** Titolo del popup (localizzato). */
  public static String title() { return Messages.get("file.conflict.title"); }

  /** Titolo del popup per una locale esplicita (test). */
  public static String title(Locale locale) { return Messages.get("file.conflict.title", locale); }

  /**
   * Bottoni per lo stato dato, nell'ordine in cui vanno mostrati.
   *
   * @param state stato del file su disco rispetto all'impronta nota
   * @param dirty true quando il buffer ha modifiche non salvate
   */
  public static List<Action> options(FileStamp.State state, boolean dirty) {
    return options(state, dirty, false);
  }

  /**
   * Bottoni per lo stato dato; in una VIEW non si puo' salvare, quindi niente
   * <i>Keep</i> ne' <i>Save As</i>: restano <i>Reload</i> e <i>Compare</i>.
   *
   * @param view true quando il tab e' in sola lettura
   */
  public static List<Action> options(FileStamp.State state, boolean dirty, boolean view) {
    List<Action> out = new ArrayList<>();
    if (state == null || state == FileStamp.State.UNCHANGED) return out;
    if (view) {
      if (state == FileStamp.State.MODIFIED) {
        out.add(Action.RELOAD);
        out.add(Action.COMPARE);
      }
      out.add(Action.CANCEL);
      return out;
    }
    if (state == FileStamp.State.MODIFIED) {
      if (dirty) {
        out.add(Action.KEEP);
        out.add(Action.COMPARE);
        out.add(Action.RELOAD);
      } else {
        out.add(Action.RELOAD);
        out.add(Action.COMPARE);
        out.add(Action.KEEP);
      }
      out.add(Action.SAVE_AS);
      out.add(Action.CANCEL);
      return out;
    }
    // cancellato o illeggibile: ricaricare non e' possibile
    out.add(Action.KEEP);
    out.add(Action.SAVE_AS);
    out.add(Action.CANCEL);
    return out;
  }

  /** Etichetta localizzata di un'azione. */
  public static String label(Action a) {
    return label(a, Locale.getDefault());
  }

  /** Etichetta localizzata di un'azione, per una locale esplicita (test). */
  public static String label(Action a, Locale locale) {
    if (a == null) return "";
    switch (a) {
      case RELOAD: return Messages.get("file.conflict.reload", locale);
      case COMPARE: return Messages.get("file.conflict.compare", locale);
      case KEEP: return Messages.get("file.conflict.keep", locale);
      case SAVE_AS: return Messages.get("file.conflict.saveAs", locale);
      default: return Messages.get("file.conflict.cancel", locale);
    }
  }

  /** Etichette di tutti i bottoni, nello stesso ordine di {@link #options}. */
  public static String[] labels(List<Action> options) {
    return labels(options, false, Locale.getDefault());
  }

  /** Etichette per una locale esplicita (test). */
  public static String[] labels(List<Action> options, Locale locale) {
    return labels(options, false, locale);
  }

  /**
   * Etichette per un buffer modificato: <i>Reload</i> diventa esplicito
   * (<i>Reload (discard changes)</i>) per non perdere le modifiche con un
   * click. Le altre azioni non cambiano.
   */
  public static String[] labels(List<Action> options, boolean dirty) {
    return labels(options, dirty, Locale.getDefault());
  }

  /** Etichette per una locale esplicita, con l'avvertenza sul Reload. */
  public static String[] labels(List<Action> options, boolean dirty, Locale locale) {
    String[] out = new String[options.size()];
    for (int i = 0; i < out.length; i++) {
      Action a = options.get(i);
      out[i] = a == Action.RELOAD && dirty
          ? Messages.get("file.conflict.reloadDirty", locale)
          : label(a, locale);
    }
    return out;
  }

  /** Traduce l'indice restituito da {@code AppIcon.choose} in un'azione. */
  public static Action action(List<Action> options, int index) {
    if (options == null || index < 0 || index >= options.size()) return Action.CANCEL;
    return options.get(index);
  }

  /**
   * Messaggio del popup, con il nome del file e l'avvertenza sulle modifiche
   * non salvate quando servono.
   */
  public static String message(String name, FileStamp.State state, boolean dirty) {
    return message(name, state, dirty, Locale.getDefault());
  }

  /** Messaggio per una locale esplicita (test). */
  public static String message(String name, FileStamp.State state, boolean dirty,
                               Locale locale) {
    String n = name == null || name.trim().isEmpty() ? "noname" : name;
    String key;
    if (state == FileStamp.State.DELETED) key = "file.conflict.deleted";
    else if (state == FileStamp.State.UNREADABLE) key = "file.conflict.unreadable";
    else if (dirty) key = "file.conflict.modifiedDirty";
    else key = "file.conflict.modified";
    return Messages.format(key, locale, n);
  }
}
