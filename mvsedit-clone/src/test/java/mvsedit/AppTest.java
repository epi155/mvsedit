package mvsedit;

import mvsedit.model.Buffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** L'avvio senza argomenti e il buffer vuoto (la riga di comando sta in AppCliTest). */
public class AppTest {
  @Test public void noArgBufferIsTotallyEmpty() {
    Buffer b = App.newBuffer("noname.txt");
    assertEquals("noname.txt", b.getDatasetName());
    assertEquals(0, b.size());          // no data rows: only Top/Bottom markers
    assertFalse(b.isDirty());           // nothing to save yet
  }
}
