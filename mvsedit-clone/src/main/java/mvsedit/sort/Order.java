package mvsedit.sort;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Permutazione prodotta dal merge esterno: {@code order.get(o)} e' la posizione
 * (locale al range ordinato) della riga il cui tratto entro i BOUNDS finisce
 * nella riga di output {@code o}.
 *
 * <p>Per un range piccolo l'ordine vive in un {@code int[]} ({@link ArrayOrder});
 * oltre il budget di memoria la permutazione resta su disco cifrata
 * ({@link StoreOrder}) e viene letta a pagine con una cache limitata. In
 * entrambi i casi e' una permutazione di {@code 0..size()-1}.
 */
public interface Order extends AutoCloseable {
  int size();

  int get(int index);

  /** Posizione di {@code value}, oppure -1. Costo O(size). */
  int indexOf(int value);

  /** Memoria heap stimata (byte) usata dall'ordine. */
  long memoryBytes();

  /** True quando l'ordine vive su disco invece che in un {@code int[]}. */
  boolean isStored();

  @Override void close();

  /**
   * Scrittore sequenziale dell'ordine: {@link #set} va chiamato con indici
   * crescenti. {@link #finish()} restituisce l'{@link Order} pronto in lettura;
   * {@link #abort()} cancella il file temporaneo.
   *
   * <p>{@link #finish(int)} chiude con una dimensione piu' corta della
   * capienza: il filtro dei duplicati del SORT non sa in
   * anticipo quante righe terra', quindi lo scrittore viene creato con il
   * numero di righe del range e pubblicato con quelle davvero scritte.
   */
  interface Writer extends AutoCloseable {
    void set(int index, int value) throws IOException;

    Order finish() throws IOException;

    Order finish(int actualSize) throws IOException;

    void abort();

    @Override void close();
  }

  /**
   * True quando la permutazione finira' su disco invece che in un
   * {@code int[]}: serve a {@code SortSpace} per contare (o no) i byte
   * dell'ordine nello spazio di swap richiesto.
   */
  public static boolean storedOnDisk(int size, long memoryBudget) {
    if (size <= 0) return false;
    return 4L * size > Math.max(0, memoryBudget);
  }

  /**
   * Crea lo scrittore: in memoria quando il budget lo consente, altrimenti su
   * disco nella cartella indicata.
   */
  static Writer writer(Path dir, int size, long memoryBudget) throws IOException {
    if (size <= 0) return new ArrayOrder.Writer(0);
    if (!storedOnDisk(size, memoryBudget)) return new ArrayOrder.Writer(size);
    return new StoreOrder.Writer(dir, size);
  }
}
