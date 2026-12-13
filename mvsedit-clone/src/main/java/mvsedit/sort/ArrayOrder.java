package mvsedit.sort;

import java.io.IOException;
import java.util.Arrays;

/** Permutazione in memoria: un {@code int} per riga (4 byte). */
public final class ArrayOrder implements Order {
  private int[] data;

  private ArrayOrder(int[] data) { this.data = data; }

  @Override public int size() { return data == null ? 0 : data.length; }

  @Override public int get(int index) {
    if (data == null || index < 0 || index >= data.length) return -1;
    return data[index];
  }

  @Override public int indexOf(int value) {
    if (data == null) return -1;
    for (int i = 0; i < data.length; i++) if (data[i] == value) return i;
    return -1;
  }

  @Override public long memoryBytes() { return data == null ? 0 : 4L * data.length; }

  @Override public boolean isStored() { return false; }

  @Override public void close() { data = null; }

  /** Scrittore che riempie l'array e lo pubblica. */
  static final class Writer implements Order.Writer {
    private int[] data;
    private int next;
    private boolean done;

    Writer(int size) { data = new int[Math.max(0, size)]; }

    @Override public void set(int index, int value) {
      if (done || data == null) throw new IllegalStateException("order writer closed");
      if (index != next) throw new IllegalStateException(
          "order writer expects " + next + ", got " + index);
      data[next++] = value;
    }

    @Override public Order finish() throws IOException {
      return finish(data == null ? 0 : data.length);
    }

    @Override public Order finish(int actualSize) throws IOException {
      if (done) throw new IllegalStateException("order writer already finished");
      if (actualSize != next) throw new IOException(
          "order incomplete: " + next + " of " + actualSize);
      done = true;
      int[] out = actualSize == data.length ? data : Arrays.copyOf(data, actualSize);
      data = null;
      return new ArrayOrder(out);
    }

    @Override public void abort() { done = true; data = null; }

    @Override public void close() { if (!done) abort(); }
  }
}
