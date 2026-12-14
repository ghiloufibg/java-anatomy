package dev.sevenrungs.libinternals;

// Observing the standard library's private state. Every method reads a private field of a java.base
// class by reflection (needs --add-opens, wired into this module's pom). The field names are
// implementation details of OpenJDK, which is the point: they are the "internals". If a future JDK
// renames one, the corresponding test fails loudly with NoSuchFieldException, not silently.
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

public final class LibraryInternals {

  private LibraryInternals() {}

  /** A key whose hash always collides, but which is Comparable so a tree bin can order it. */
  public record CollidingKey(int id) implements Comparable<CollidingKey> {
    @Override
    public int hashCode() {
      return 1;
    }

    @Override
    public int compareTo(CollidingKey o) {
      return Integer.compare(id, o.id);
    }
  }

  /** The map's state after one insertion. */
  public record Snapshot(int size, int tableLength, Set<String> binClasses) {
    public boolean hasTreeBin() {
      return binClasses.contains("TreeNode") || binClasses.contains("TreeBin");
    }
  }

  static Object read(Object target, Class<?> declaring, String field) {
    try {
      Field f = declaring.getDeclaredField(field);
      f.setAccessible(true);
      return f.get(target);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("JDK internals changed: " + declaring + "." + field, e);
    }
  }

  /** Table length and the simple class names of the non-empty bins ("Node", "TreeNode", ...). */
  public static Snapshot snapshot(Map<?, ?> map) {
    Object[] table = (Object[]) read(map, map.getClass(), "table");
    Set<String> kinds = new LinkedHashSet<>();
    for (Object bin : table) if (bin != null) kinds.add(bin.getClass().getSimpleName());
    return new Snapshot(map.size(), table.length, kinds);
  }

  /** Inserts {@code n} colliding keys one at a time, snapshotting after each insertion. */
  public static List<Snapshot> collide(Map<CollidingKey, Integer> map, int n) {
    List<Snapshot> out = new ArrayList<>();
    for (int i = 1; i <= n; i++) {
      map.put(new CollidingKey(i), i);
      out.add(snapshot(map));
    }
    return out;
  }

  /** The backing array length of an ArrayList after each add, collapsed to the growth steps. */
  public static List<int[]> arrayListGrowth(int adds) {
    ArrayList<Integer> list = new ArrayList<>();
    List<int[]> steps = new ArrayList<>(); // {sizeWhenChanged, capacity}
    int last = -1;
    for (int i = 1; i <= adds; i++) {
      list.add(i);
      int cap = ((Object[]) read(list, ArrayList.class, "elementData")).length;
      if (cap != last) {
        steps.add(new int[] {i, cap});
        last = cap;
      }
    }
    return steps;
  }

  /** String.coder: 0 = LATIN1 (1 byte/char), 1 = UTF16 (2 bytes/char). */
  public static int coder(String s) {
    return ((Number) read(s, String.class, "coder")).intValue();
  }

  /** Length of String's backing byte[]. */
  public static int valueBytes(String s) {
    return ((byte[]) read(s, String.class, "value")).length;
  }

  /** Result of a LongAdder run: the exact sum, and how many striped cells contention created. */
  public record AdderResult(long sum, int cells) {}

  /**
   * {@code threads} threads each add 1, {@code perThread} times. {@code LongAdder} keeps a base
   * value and, when a CAS on it fails, spills into a table of per-thread-hashed {@code Cell}s
   * (Striped64). The sum is always exact; how many cells appear depends on contention and timing.
   */
  public static AdderResult longAdder(int threads, int perThread) throws InterruptedException {
    LongAdder adder = new LongAdder();
    Thread[] ts = new Thread[threads];
    for (int i = 0; i < threads; i++) {
      ts[i] =
          Thread.ofPlatform()
              .start(
                  () -> {
                    for (int j = 0; j < perThread; j++) adder.increment();
                  });
    }
    for (Thread t : ts) t.join();
    Object cells = read(adder, striped64(), "cells");
    return new AdderResult(adder.sum(), cells == null ? 0 : ((Object[]) cells).length);
  }

  /** Striped64 is package-private, so it can only be named, not imported. */
  private static Class<?> striped64() {
    try {
      return Class.forName("java.util.concurrent.atomic.Striped64");
    } catch (ClassNotFoundException e) {
      throw new IllegalStateException("JDK internals changed: Striped64", e);
    }
  }

  public static void main(String[] args) throws InterruptedException {
    System.out.println("-- HashMap, colliding keys (JDK treeifies a bin only when table >= 64)");
    for (Snapshot s : collide(new java.util.HashMap<>(), 14)) {
      System.out.printf(
          Locale.ROOT, "n=%-2d table=%-3d bins=%s%n", s.size(), s.tableLength(), s.binClasses());
    }
    System.out.println("-- ConcurrentHashMap, same keys");
    for (Snapshot s : collide(new ConcurrentHashMap<>(), 14)) {
      System.out.printf(
          Locale.ROOT, "n=%-2d table=%-3d bins=%s%n", s.size(), s.tableLength(), s.binClasses());
    }
    System.out.println("-- ArrayList capacity steps (size -> capacity)");
    for (int[] step : arrayListGrowth(40)) {
      System.out.printf(Locale.ROOT, "size=%-2d capacity=%d%n", step[0], step[1]);
    }
    System.out.printf(
        Locale.ROOT,
        "-- String: \"abc\" coder=%d bytes=%d; \"\\u0100bc\" coder=%d bytes=%d%n",
        coder("abc"),
        valueBytes("abc"),
        coder("\u0100bc"),
        valueBytes("\u0100bc"));
    AdderResult r = longAdder(8, 200_000);
    System.out.printf(
        Locale.ROOT,
        "-- LongAdder: sum=%d cells=%d (cells depend on contention)%n",
        r.sum(),
        r.cells());
  }
}
