package mvsedit.highlight;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The highlight cache compares the highlighter states to share the instances
 * of the unchanged ones: {@code sameAs} must therefore cover EVERY field of
 * {@link BlockState}, or a new flag would be ignored.
 */
public class BlockStateSameAsTest {
  @Test public void sameAsCoversEveryField() {
    for (Field f : BlockState.class.getDeclaredFields()) {
      if (Modifier.isStatic(f.getModifiers())) continue;
      assertTrue(f.getType().isPrimitive(), "the state fields must stay primitive: " + f.getName());
    }
  }

  @Test public void twoFreshStatesAreTheSame() {
    assertTrue(new BlockState().sameAs(new BlockState()));
  }

  @Test public void everyFlagIsCompared() throws Exception {
    BlockState a = new BlockState();
    BlockState b = new BlockState();
    for (Field f : BlockState.class.getDeclaredFields()) {
      if (Modifier.isStatic(f.getModifiers())) continue;
      f.setAccessible(true);
      Object cur = f.get(a);
      if (cur instanceof Boolean) f.set(b, !((Boolean) cur));
      else if (cur instanceof Integer) f.set(b, ((Integer) cur) + 1); // LaTeX mathMode
      else fail("unsupported state field: " + f.getName());
      assertFalse(a.sameAs(b), "the field " + f.getName() + " is not compared by sameAs");
      f.set(b, cur);
    }
  }

  @Test public void theCopyKeepsEveryField() throws Exception {
    BlockState a = new BlockState();
    for (Field f : BlockState.class.getDeclaredFields()) {
      if (Modifier.isStatic(f.getModifiers())) continue;
      f.setAccessible(true);
      if (f.get(a) instanceof Boolean) f.set(a, true);
      else if (f.get(a) instanceof Integer) f.set(a, 2); // un valore diverso da zero
    }
    BlockState c = a.copy();
    for (Field f : BlockState.class.getDeclaredFields()) {
      if (Modifier.isStatic(f.getModifiers())) continue;
      f.setAccessible(true);
      assertEquals(f.get(a), f.get(c), "the field " + f.getName() + " is not copied");
    }
  }
}
