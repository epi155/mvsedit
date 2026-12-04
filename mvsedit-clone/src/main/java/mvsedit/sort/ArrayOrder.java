package mvsedit.sort;

import java.io.IOException;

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
      if (done) throw new IllegalStateException("order writer already finished");
      if (next != data.length) throw new IOException(
          "order incomplete: " + next + " of " + data.length);
      done = true;
      ArrayOrder o = new ArrayOrder(data);
      data = null;
      return o;
    }

    @Override public void abort() { done = true; data = null; }

    @Override public void close() { if (!done) abort(); }
  }
}
