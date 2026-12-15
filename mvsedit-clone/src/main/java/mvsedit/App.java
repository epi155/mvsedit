package mvsedit;

import mvsedit.charset.CharsetContext;
import mvsedit.charset.CharsetRules;
import mvsedit.charset.FixedCharsets;
import mvsedit.control.EditController;
import mvsedit.control.OpenPrompt;
import mvsedit.control.OpenSpecialOptions;
import mvsedit.control.StartupPolicy;
import mvsedit.io.FixedPolicy;
import mvsedit.io.disk.SwapLocation;
import mvsedit.model.Buffer;
import mvsedit.view.ScreenGeometry;

import javax.swing.*;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Entry point: {@code java -jar mvsedit-clone.jar [file] [--view]
 * [--at x y] [--charset NAME] [--lrecl N] [--model N|CxR] [--swap-dir DIR]}.
 *
 * <p>{@code --lrecl N} apre il file come sequenza di record fissi di N byte.
 * Senza {@code --view} il charset decide: biunivoco &rarr; EDIT (con la variante
 * {@code -B} per gli EBCDIC del gruppo A, es. {@code IBM037-B}), altrimenti
 * VIEW; {@code --view} forza la sola lettura. Un file troppo grande apre in
 * VIEW con il charset originale. Il charset deve essere single-byte.
 *
 * <p>{@code --model} forza il formato dello schermo: un numero di modello 3270
 * (2 = 80x24, 3 = 80x32, 4 = 80x43, 5 = 132x27) oppure una dimensione
 * {@code CxR} (40..255 colonne, 12..64 righe). Vale per questa finestra: la
 * geometria salvata non viene riscritta (si salva scegliendo una voce del menu
 * Screen), ma la spunta del menu mostra subito quella forzata.
 */
public class App {
  /**
   * Command line, parsed once and testable without a display: the file, the
   * read charset, the fixed record length (0 = text lines), the window spot,
   * the forced screen model and the usage error (if any).
   */
  static final class Cli {
    static final String USAGE =
        "usage: mvsedit-clone [file] [--view] [--edit-large] [--at x y] [--charset NAME]\n"
        + "                     [--lrecl N] [--model N|CxR] [--swap-dir DIR]\n"
        + "  --charset  text: any Charset File charset (UTF-8 included), used for reading\n"
        + "             and writing that tab; fixed (--lrecl): a single-byte charset,\n"
        + "             with an EBCDIC base mapped to its -B variant (IBM037 -> IBM037-B)\n"
        + "  --lrecl    fixed-length records of N bytes; without --charset the charset\n"
        + "             is ISO-8859-1; a non-one-to-one charset opens in VIEW with a\n"
        + "             notice; --view forces read-only\n"
        + "  --model    screen model: 2 = 80x24, 3 = 80x32, 4 = 80x43, 5 = 132x27,\n"
        + "             or CxR with 40 <= C <= 255 and 12 <= R <= 64 (e.g. 100x40)\n"
        + "  --swap-dir  existing writable directory for the edit journal (default:\n"
        + "             $MVSEDIT_SWAP_DIR, else the system temp dir, or ~/.mvsedit/swap\n"
        + "             when that is a RAM disk); put it on a real disk\n"
        + "  --view     force VIEW (read-only) even when EDIT on disk would be possible\n"
        + "  --edit-large  edit a file too large for memory from disk (swap journal),\n"
        + "             without asking; FIND, CHANGE and SAVE are slower";

    Path file;
    boolean view;
    /** --edit-large: choose EDIT on disk without the prompt. */
    boolean editLarge;
    boolean atSet;
    int atX, atY;
    /** Read/write charset from --charset; null = the Charset File setting. */
    Charset charset;
    /** Nome grezzo di --charset, validato dopo il parsing (dipende da --lrecl). */
    String charsetName;
    /** Fixed record length in bytes from --lrecl; 0 = text lines. */
    int lrecl;
    /** Charset policy for --lrecl (null without --lrecl). */
    FixedPolicy.Plan fixedPlan;
    /** Screen geometry forced by --model; null = the stored one. */
    ScreenGeometry model;
    /** Journal directory from --swap-dir; null = env var or the default. */
    Path swapDir;
    /** Non-null when the command line is wrong (the program exits with it). */
    String error;

    static Cli parse(String[] args) {
      Cli c = new Cli();
      for (int i = 0; i < (args == null ? 0 : args.length); i++) {
        String a = args[i];
        if ("--view".equals(a)) {
          c.view = true;
        } else if ("--edit-large".equals(a)) {
          c.editLarge = true;
        } else if ("--at".equals(a)) {
          if (i + 2 >= args.length) return c.fail("--at needs two numbers");
          try {
            c.atX = Integer.parseInt(args[i + 1]);
            c.atY = Integer.parseInt(args[i + 2]);
            c.atSet = true;
          } catch (NumberFormatException e) {
            return c.fail("--at needs two numbers");
          }
          i += 2;
        } else if ("--charset".equals(a)) {
          if (i + 1 >= args.length) return c.fail("--charset needs a name");
          c.charsetName = args[++i]; // validato dopo: dipende da --lrecl
        } else if ("--lrecl".equals(a)) {
          if (i + 1 >= args.length) return c.fail("--lrecl needs a number");
          String v = args[++i].trim();
          int n;
          try {
            n = Integer.parseInt(v);
          } catch (NumberFormatException e) {
            return c.fail("--lrecl must be an integer in 1.." + Buffer.MAX_FIXED_LRECL + ": " + v);
          }
          if (n < 1 || n > Buffer.MAX_FIXED_LRECL)
            return c.fail("--lrecl must be an integer in 1.." + Buffer.MAX_FIXED_LRECL + ": " + v);
          c.lrecl = n;
        } else if ("--model".equals(a)) {
          if (i + 1 >= args.length) return c.fail("--model needs a value");
          ScreenGeometry g = ScreenGeometry.parse(args[++i]);
          if (g == null) return c.fail("invalid --model '" + args[i] + "': use a 3270 model"
              + " 2-5 (2=80x24, 3=80x32, 4=80x43, 5=132x27) or CxR with "
              + ScreenGeometry.MIN_COLS + "<=C<=" + ScreenGeometry.MAX_COLS + " and "
              + ScreenGeometry.MIN_ROWS + "<=R<=" + ScreenGeometry.MAX_ROWS);
          c.model = g;
        } else if ("--swap-dir".equals(a)) {
          if (i + 1 >= args.length) return c.fail("--swap-dir needs a directory");
          c.swapDir = Paths.get(args[++i]);
          if (!SwapLocation.usable(c.swapDir)) {
            return c.fail("--swap-dir: not an existing writable directory: " + c.swapDir);
          }
        } else if (a.startsWith("--")) {
          return c.fail("unknown option: " + a);
        } else if (c.file == null) {
          c.file = Paths.get(a);
        } else {
          return c.fail("only one file can be opened: " + a);
        }
      }
      if (c.lrecl > 0 && c.file == null) return c.fail("--lrecl needs a file to open");
      if (c.charsetName != null) {
        if (c.lrecl > 0) {
          Charset cs = FixedCharsets.fromName(c.charsetName);
          if (cs == null) return c.fail("unsupported charset: " + c.charsetName
              + " (fixed records require a single-byte charset, e.g. ISO-8859-1/latin1,"
              + " IBM037, IBM280, IBM1047, IBM037-B)");
          c.charset = cs;
        } else {
          Charset cs = FixedCharsets.anyFromName(c.charsetName);
          if (cs == null || !CharsetRules.selectable(CharsetContext.FILE, cs))
            return c.fail("unsupported --charset for a text file: " + c.charsetName
                + " (a Charset File charset is required, e.g. UTF-8, ISO-8859-1)");
          c.charset = cs;
        }
      }
      if (c.lrecl > 0) c.fixedPlan = FixedPolicy.choose(c.charset, c.view);
      return c;
    }

    private Cli fail(String message) {
      error = message;
      return this;
    }
  }

  public static void main(String[] args) throws Exception {
    Cli cli = Cli.parse(args);
    if (cli.error != null) {
      System.err.println(cli.error);
      System.err.println(Cli.USAGE);
      System.exit(2);
      return;
    }
    Path file = cli.file;
    SwapLocation.setCli(cli.swapDir);
    String swapWarning = SwapLocation.warning();
    if (swapWarning != null) System.err.println(swapWarning);
    Buffer buf;
    if (file != null) {
      Path requested = file;
      // Se il file esiste gia' e l'apertura fallisce, il buffer di ripiego NON
      // deve restare legato al percorso: SAVE lo troncherebbe. Un file che
      // ancora non esiste e' invece nuovo e puo' restare legato (SAVE lo crea).
      boolean existedBefore = Files.exists(requested);
      try {
        // GUI: la decisione EDIT/VIEW e' immediata; in VIEW l'indice si costruisce
        // in background e la finestra si apre subito (barra di stato = avanzamento).
        // Con --lrecl il modo dipende dal charset (biunivoco = EDIT) e dalla
        // dimensione: la lettura EDIT e' sincrona, la VIEW fixed e' immediata.
        if (cli.lrecl > 0) {
          buf = OpenPrompt.openFixed(file, cli.charset, cli.lrecl, cli.view,
              cli.editLarge, null);
        } else {
          buf = OpenPrompt.open(file, cli.charset, cli.view, cli.editLarge, null);
        }
        if (buf == null) return; // Cancel nel popup: nessuna finestra
      } catch (Exception e) {
        boolean existsAfter = Files.exists(requested);
        Path fallback = StartupPolicy.fallbackPath(requested, existedBefore, existsAfter);
        String why = e.getMessage() == null ? e.toString() : e.getMessage();
        buf = emptyBuffer(fallback == null ? ""
            : (requested.getFileName() == null ? ""
                : requested.getFileName().toString()));
        if (fallback == null) {
          file = null; // nessun SAVE puo' sovrascrivere il file che non si e' letto
          buf.setOpenNote("Cannot load " + requested + ": " + why
              + " - opened an empty buffer not bound to the file");
        } else {
          buf.setOpenNote("Cannot load " + requested + ": " + why
              + " - opened an empty buffer");
        }
        System.err.println(buf.getOpenNote());
      }
      // Testo: un charset single-byte non biunivoco puo' riscrivere i byte al
      // salvataggio. EBCDIC e multibyte non arrivano qui: --charset li rifiuta.
      if (cli.lrecl == 0 && cli.charset != null) {
        String warning = OpenSpecialOptions.textWarning(cli.charset);
        if (!warning.isEmpty()) buf.setOpenNote(warning);
      }
    } else {
      // No argument: a truly empty new file (no data lines, so the panel shows only
      // Top and Bottom of Data). file=null and no dataset name, like a new tab, so
      // the tab and the window title say "noname" and SAVE behaves as Save As.
      buf = newBuffer("");
    }
    final Buffer fbuf = buf;
    final Path ffile = file;
    final int[] at = cli.atSet ? new int[] { cli.atX, cli.atY } : null;
    // --model vince sulla geometria salvata, ma non la riscrive: la finestra usa
    // quella forzata e il menu Screen mostra la spunta giusta (un CxR fuori dai
    // quattro modelli compare come voce in piu').
    final ScreenGeometry model = cli.model;
    // --charset: testo = charset di Charset File (lettura e scrittura), senza
    // toccare Hex; fixed = charset effettivo dei record, allineato anche in Hex.
    final Charset openingFileCharset = cli.lrecl > 0
        ? (cli.fixedPlan != null ? cli.fixedPlan.readCharset : cli.charset)
        : cli.charset;
    final Charset openingHexCharset = cli.lrecl > 0 ? openingFileCharset : null;
    // Sessione clipboard: registro dell'istanza, pulizia delle clipboard orfane
    // all'avvio e hook di uscita. Se non e' disponibile (home in sola lettura)
    // le clipboard funzionano lo stesso, senza garbage collector.
    mvsedit.edit.ClipSession.get();
    SwingUtilities.invokeLater(() -> {
      EditController c = model != null
          ? new EditController(fbuf, ffile, model, openingFileCharset, openingHexCharset)
          : new EditController(fbuf, ffile, openingFileCharset, openingHexCharset);
      if (at != null) c.showAt(at[0], at[1]);
      else c.show();
    });
  }

  /** Truly empty buffer (no data lines): the panel shows only the Top/Bottom of
   *  Data markers. Used by the argument-less launch; file stays null, so SAVE
   *  opens Save As. Insert the first line with I on the Top of Data marker. */
  static Buffer newBuffer(String name) {
    Buffer b = new Buffer();
    b.setDatasetName(name);
    return b;
  }

  /** Single blank line with a dataset name, for the startup fallback. */
  private static Buffer emptyBuffer(String name) {
    Buffer b = new Buffer();
    b.setDatasetName(name);
    b.getLines().add(new mvsedit.model.Line(""));
    return b;
  }
}
