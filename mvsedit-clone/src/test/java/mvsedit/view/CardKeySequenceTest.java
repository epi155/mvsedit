package mvsedit.view;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Le chiavi del CardLayout non devono mai ripetersi dopo una chiusura. */
public class CardKeySequenceTest {

  @Test public void keysAreUniqueAndNeverReused() {
    CardKeySequence seq = new CardKeySequence();
    Set<String> seen = new HashSet<>();
    for (int i = 0; i < 100; i++) {
      String key = seq.next();
      assertTrue(seen.add(key), "chiave riusata: " + key);
    }
  }

  @Test public void keysAreStableAcrossSimulatedClosures() {
    CardKeySequence seq = new CardKeySequence();
    String a = seq.next();
    String b = seq.next();
    String c = seq.next();
    // chiusura di a: le chiavi ancora in uso restano intatte
    String d = seq.next();
    assertNotEquals(a, b);
    assertNotEquals(b, c);
    assertNotEquals(c, d);
    assertNotEquals(a, d);
  }
}
