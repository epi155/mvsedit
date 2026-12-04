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
   */
  interface Writer extends AutoCloseable {
    void set(int index, int value) throws IOException;

    Order finish() throws IOException;

    void abort();

    @Override void close();
  }

  /**
   * Crea lo scrittore: in memoria quando il budget lo consente, altrimenti su
   * disco nella cartella indicata.
   */
  static Writer writer(Path dir, int size, long memoryBudget) throws IOException {
    if (size <= 0) return new ArrayOrder.Writer(0);
    long bytes = 4L * size;
    if (bytes <= Math.max(0, memoryBudget)) return new ArrayOrder.Writer(size);
    return new StoreOrder.Writer(dir, size);
  }
}
