# Collection and String internals

**Phase:** library · **Runnable:** [`LibraryInternals`](../../jdk-library-internals/src/main/java/dev/sevenrungs/libinternals/LibraryInternals.java)

1. **Mental model** — the standard library's behaviour is defined by private state you can read:
   a bin's node class, an array's length, a string's coder. Reading it turns folklore ("HashMap
   treeifies at 8") into something you can check.
2. **Where it lives** — `java.util.HashMap` (`TREEIFY_THRESHOLD=8`, `MIN_TREEIFY_CAPACITY=64`,
   `treeifyBin`), `java.util.concurrent.ConcurrentHashMap` (`TreeBin`, `tryPresize`),
   `ArrayList.grow`, `String.coder`/`value`, `java.util.concurrent.atomic.Striped64`/`LongAdder`.
3. **Observe it** — `mvn -q -pl jdk-library-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.libinternals.LibraryInternals`
   (needs the add-opens flags the module wires in). Observed on JDK 25 with keys that all collide:

   | | table length as keys are added | first tree bin |
   |---|---|---|
   | `HashMap` | 16 until 8 keys, 32 at 9, 64 at 10 | 11th key (`TreeNode`) |
   | `ConcurrentHashMap` | 16 until 8 keys, **128** at 9 | 10th key (`TreeBin`) |

   `ArrayList` backing array: allocated at 10 on the first add, then 15, 22, 33, 49 (old + old/2).
   `"abc"`: coder 0 (Latin-1), 3 bytes. `"Ābc"`: coder 1 (UTF-16), 6 bytes. `LongAdder` with 8
   threads hammering it grew 8 cells.
4. **Break it** — colliding keys are the point: a bin is treeified only when the table is already
   ≥ 64, otherwise the map *resizes first* (that is why 8 collisions do not immediately make a
   tree). Make the key not `Comparable` and the tree degrades to ordering by identity hash.
5. **Version notes** — the two maps differ here by design, not by accident: `ConcurrentHashMap`
   presizes more aggressively. Private field names are implementation details; if a JDK renames one,
   the matching test fails with a clear message instead of silently passing.
6. **Pitfalls** — `Integer` caches −128..127 (`==` works for 127, not 128); string literals and
   compile-time constants are interned, `new String` is not; `List.of` rejects `null` and is
   immutable, and `List.copyOf` of an immutable list returns the same instance. `Set.of`/`Map.of`
   iteration order is randomised per JVM run: never depend on it.
7. **Portability** — pure JDK reflection (`--add-opens` is JVM-level, identical on every OS). Tests
   assert source-stated invariants (never a tree below capacity 64; growth is old + old/2) and not
   the exact insertion at which a tree appears, which differs between the two maps.
