package mvsedit.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** SAVE is recognised through the same tokenizer the engine uses: it gates doSave,
 *  so a typo or a look-alike command must never trigger a file write. */
public class SaveCmdTest {
  @Test public void plainSaveInAnySpacingAndCase() {
    assertTrue(EditController.isSaveCmd("SAVE"));
    assertTrue(EditController.isSaveCmd("save"));
    assertTrue(EditController.isSaveCmd("   SAVE   "));
    assertTrue(EditController.isSaveCmd("SAVE\t")); // any whitespace after the verb
  }

  @Test public void otherCommandsNeverTriggerAWrite() {
    assertFalse(EditController.isSaveCmd(null));
    assertFalse(EditController.isSaveCmd(""));
    assertFalse(EditController.isSaveCmd("  "));
    assertFalse(EditController.isSaveCmd("SAVEALL")); // look-alike: invalid command
    assertFalse(EditController.isSaveCmd("SAV"));
    assertFalse(EditController.isSaveCmd("END"));
    assertFalse(EditController.isSaveCmd("CANCEL"));
  }
}
