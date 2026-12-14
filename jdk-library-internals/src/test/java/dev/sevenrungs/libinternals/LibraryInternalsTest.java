package dev.sevenrungs.libinternals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sevenrungs.libinternals.LibraryInternals.Snapshot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Asserts the invariants OpenJDK's own source states (HashMap/ConcurrentHashMap:
 * MIN_TREEIFY_CAPACITY = 64; ArrayList: grow by half), not incidental numbers such as exactly which
 * insertion treeifies - that differs between HashMap and ConcurrentHashMap and is printed by {@code
 * main}.
 */
class LibraryInternalsTest {

  private static void assertTreesOnlyInLargeTables(Map<LibraryInternals.CollidingKey, Integer> m) {
    List<Snapshot> history = LibraryInternals.collide(m, 20);
    boolean sawTree = false;
    for (Snapshot s : history) {
      if (s.hasTreeBin()) {
        sawTree = true;
        assertTrue(s.tableLength() >= 64, "a tree bin in a table of " + s.tableLength() + ": " + s);
      }
    }
    assertTrue(sawTree, "20 colliding Comparable keys must eventually form a tree bin");
    assertFalse(history.get(0).hasTreeBin(), "one key is never a tree");
    // Table length never shrinks while inserting.
    for (int i = 1; i < history.size(); i++) {
      assertTrue(history.get(i).tableLength() >= history.get(i - 1).tableLength());
    }
  }

  @Test
  void hashMapTreeifiesACollidingBinOnlyOnceTheTableIsAtLeast64() {
    assertTreesOnlyInLargeTables(new HashMap<>());
    var last = LibraryInternals.collide(new HashMap<>(), 20).getLast();
    assertTrue(last.binClasses().contains("TreeNode"), last.toString());
  }

  @Test
  void concurrentHashMapUsesATreeBinWithTheSameMinimumTable() {
    assertTreesOnlyInLargeTables(new ConcurrentHashMap<>());
    var last = LibraryInternals.collide(new ConcurrentHashMap<>(), 20).getLast();
    assertTrue(last.binClasses().contains("TreeBin"), last.toString());
  }

  @Test
  void arrayListStartsEmptyThenAllocatesTenThenGrowsByHalf() {
    var steps = LibraryInternals.arrayListGrowth(60);
    assertEquals(1, steps.getFirst()[0], "the backing array is allocated by the first add");
    assertEquals(10, steps.getFirst()[1], "default capacity");
    for (int i = 1; i < steps.size(); i++) {
      int prev = steps.get(i - 1)[1];
      assertEquals(prev + (prev >> 1), steps.get(i)[1], "new = old + old/2 (ArrayList.grow)");
      assertEquals(prev + 1, steps.get(i)[0], "it grows exactly when the array was full");
    }
  }

  @Test
  void latin1StringsUseOneBytePerCharAndOthersTwo() {
    assertEquals(0, LibraryInternals.coder("abc"));
    assertEquals(3, LibraryInternals.valueBytes("abc"));
    assertEquals(1, LibraryInternals.coder("Ābc"));
    assertEquals(6, LibraryInternals.valueBytes("Ābc"));
  }

  @Test
  void integerCacheCoversMinus128To127() {
    Integer a = 127, b = 127, c = 128, d = 128;
    assertSame(a, b);
    assertNotSame(c, d);
    assertEquals(c, d); // equal, just not identical: why == on boxed values is a bug
  }

  @Test
  void stringIdentityLiteralsAndIntern() {
    String literal = "sevenrungs";
    String built = new String("sevenrungs");
    assertNotSame(literal, built);
    assertSame(literal, built.intern());
    assertSame("seven" + "rungs", literal); // compile-time constant folding (JLS 15.29)
  }

  @Test
  void immutableCollectionsRejectNullAndMutation() {
    assertThrows(NullPointerException.class, () -> List.of("a", null));
    assertThrows(UnsupportedOperationException.class, () -> List.of(1, 2).add(3));
    List<Integer> small = List.of(1, 2);
    assertSame(small, List.copyOf(small), "copyOf of an immutable list is the same instance");
    assertNotSame(List.of(1, 2).getClass(), List.of(1, 2, 3).getClass(), "specialised small lists");
  }

  @Test
  @Timeout(60)
  void longAdderSumIsExactWhateverTheContention() throws InterruptedException {
    var r = LibraryInternals.longAdder(8, 100_000);
    assertEquals(800_000L, r.sum());
    assertTrue(r.cells() >= 0, "cell count is timing dependent: printed, never asserted");
  }
}
