package mvsedit.primary;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The {@code UNIQUE}/{@code DUPS} filter of SORT: it walks the rows in key
 * order and keeps the ones the six behaviours select, with a one-row lookahead.
 */
class SortFilterTest {

  private static int[][] key(String s) {
    return new int[][] {SortKey.of(s, 1, Math.max(1, s.length()), StandardCharsets.ISO_8859_1)};
  }

  private static List<Integer> keep(String[] keys, SortSpec.Filter f, SortSpec.Policy p) {
    SortFilter.Stream st = new SortFilter.Stream(f, p);
    List<Integer> out = new ArrayList<>();
    for (int i = 0; i < keys.length; i++) st.accept(i, key(keys[i]), out::add);
    st.finish(out::add);
    assertEquals(out.size(), st.kept(), "kept counter");
    return out;
  }

  private static final String[] MIXED = {"a", "a", "b", "b", "b", "c"};

  @Test void uniqueFirstKeepsTheFirstOfEachKey() {
    assertEquals(List.of(0, 2, 5),
        keep(MIXED, SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST));
  }

  @Test void uniqueLastKeepsTheLastOfEachKey() {
    assertEquals(List.of(1, 4, 5),
        keep(MIXED, SortSpec.Filter.UNIQUE, SortSpec.Policy.LAST));
  }

  @Test void dupsFirstKeepsTheFirstOfTheDuplicatedKeysOnly() {
    assertEquals(List.of(0, 2), keep(MIXED, SortSpec.Filter.DUPS, SortSpec.Policy.FIRST));
  }

  @Test void dupsLastKeepsTheLastOfTheDuplicatedKeysOnly() {
    assertEquals(List.of(1, 4), keep(MIXED, SortSpec.Filter.DUPS, SortSpec.Policy.LAST));
  }

  @Test void dupsAllKeepsTheWholeDuplicatedBlocks() {
    assertEquals(List.of(0, 1, 2, 3, 4),
        keep(MIXED, SortSpec.Filter.DUPS, SortSpec.Policy.ALL));
  }

  @Test void nodupsKeepsOnlyTheKeysThatOccurOnce() {
    assertEquals(List.of(5), keep(MIXED, SortSpec.Filter.DUPS, SortSpec.Policy.DROP));
  }

  @Test void nodupsRemovesWholeDuplicatedGroups() {
    assertEquals(List.of(), keep(new String[] {"a", "a", "b", "b", "b"},
        SortSpec.Filter.DUPS, SortSpec.Policy.DROP));
  }

  @Test void nodupsKeepsEveryRowWhenAllTheKeysAreUnique() {
    assertEquals(List.of(0, 1, 2), keep(new String[] {"a", "b", "c"},
        SortSpec.Filter.DUPS, SortSpec.Policy.DROP));
  }

  @Test void aSingleRowSurvivesNodups() {
    assertEquals(List.of(0), keep(new String[] {"a"},
        SortSpec.Filter.DUPS, SortSpec.Policy.DROP));
  }

  @Test void anEmptySequenceSurvivesNodups() {
    assertEquals(List.of(), keep(new String[0], SortSpec.Filter.DUPS, SortSpec.Policy.DROP));
  }

  @Test void nodupsHasOnlySingletonGroups() {
    assertEquals(List.of(2), keep(new String[] {"a", "a", "b", "c", "c"},
        SortSpec.Filter.DUPS, SortSpec.Policy.DROP));
  }

  @Test void uniqueKeepsEverythingWhenThereAreNoDuplicates() {
    assertEquals(List.of(0, 1), keep(new String[] {"a", "b"},
        SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST));
  }

  @Test void dupsKeepsNothingWhenThereAreNoDuplicates() {
    assertEquals(List.of(), keep(new String[] {"a", "b"},
        SortSpec.Filter.DUPS, SortSpec.Policy.FIRST));
    assertEquals(List.of(), keep(new String[] {"a", "b"},
        SortSpec.Filter.DUPS, SortSpec.Policy.ALL));
  }

  @Test void aSingleRowIsKeptByUniqueAndDroppedByDups() {
    assertEquals(List.of(0), keep(new String[] {"a"},
        SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST));
    assertEquals(List.of(), keep(new String[] {"a"},
        SortSpec.Filter.DUPS, SortSpec.Policy.FIRST));
  }

  @Test void anEmptySequenceKeepsNothing() {
    assertEquals(List.of(), keep(new String[0], SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST));
    assertEquals(List.of(), keep(new String[0], SortSpec.Filter.DUPS, SortSpec.Policy.LAST));
  }

  @Test void allTheRowsOfOneKeyFormOneGroup() {
    assertEquals(List.of(0), keep(new String[] {"a", "a", "a"},
        SortSpec.Filter.UNIQUE, SortSpec.Policy.FIRST));
    assertEquals(List.of(2), keep(new String[] {"a", "a", "a"},
        SortSpec.Filter.UNIQUE, SortSpec.Policy.LAST));
    assertEquals(List.of(0, 1, 2), keep(new String[] {"a", "a", "a"},
        SortSpec.Filter.DUPS, SortSpec.Policy.ALL));
  }

  @Test void keysCompareEveryField() {
    int[][] first = {SortKey.of("AB", 1, 1, StandardCharsets.ISO_8859_1),
                     SortKey.of("XY", 2, 2, StandardCharsets.ISO_8859_1)};
    int[][] second = {SortKey.of("AB", 1, 1, StandardCharsets.ISO_8859_1),
                      SortKey.of("XY", 2, 2, StandardCharsets.ISO_8859_1)};
    int[][] other = {SortKey.of("AB", 1, 1, StandardCharsets.ISO_8859_1),
                     SortKey.of("ZZ", 2, 2, StandardCharsets.ISO_8859_1)};
    assertTrue(SortFilter.same(first, second));
    assertFalse(SortFilter.same(first, other));
    assertFalse(SortFilter.same(first, new int[][] {first[0]}));
  }

  @Test void aStreamWithoutAFilterIsRefused() {
    assertThrows(IllegalArgumentException.class,
        () -> new SortFilter.Stream(SortSpec.Filter.NONE, SortSpec.Policy.FIRST));
    assertThrows(IllegalArgumentException.class,
        () -> new SortFilter.Stream(null, SortSpec.Policy.FIRST));
  }

  @Test void uniqueRejectsTheDupsOnlyPolicies() {
    assertThrows(IllegalArgumentException.class,
        () -> new SortFilter.Stream(SortSpec.Filter.UNIQUE, SortSpec.Policy.ALL));
    assertThrows(IllegalArgumentException.class,
        () -> new SortFilter.Stream(SortSpec.Filter.UNIQUE, SortSpec.Policy.DROP));
  }
}
