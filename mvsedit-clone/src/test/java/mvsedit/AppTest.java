package mvsedit;

import mvsedit.model.Buffer;
import mvsedit.view.ScreenGeometry;
import mvsedit.view.TabLabel;
import mvsedit.view.WindowTitle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** L'avvio senza argomenti e il buffer vuoto (la riga di comando sta in AppCliTest). */
public class AppTest {
  @Test public void noArgBufferIsTotallyEmpty() {
    // avvio senza file: nessun dataset name, come un nuovo tab
    Buffer b = App.newBuffer("");
    assertEquals("", b.getDatasetName());
    assertEquals("noname", TabLabel.of(b.getDatasetName()));
    assertEquals("noname \u2014 ISPF/PDF Editor 80x24",
        WindowTitle.of(b.getDatasetName(), ScreenGeometry.MODEL_80x24));
    assertEquals(0, b.size());          // no data rows: only Top/Bottom markers
    assertFalse(b.isDirty());           // nothing to save yet
  }
}
