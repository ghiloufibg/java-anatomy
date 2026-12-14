# Library internals — what the standard library really does

A side-module (no phase number) that reads the JDK's own private state to turn folklore into
something you can check. Everything is observed by reflection with the add-opens flags this
module's pom wires into both `exec` and Surefire; nothing depends on the OS.

Run the tour:

```
mvn -q -pl jdk-library-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.libinternals.LibraryInternals
```

| What | Observed on JDK 25 |
|---|---|
| `HashMap` with all-colliding `Comparable` keys | table 16 → 32 → 64 while adding keys 9–10; first tree bin (`TreeNode`) at the 11th key |
| `ConcurrentHashMap`, same keys | table jumps 16 → **128** at the 9th key; first `TreeBin` at the 10th |
| `ArrayList` | backing array allocated at 10 on the first add, then 15, 22, 33, 49 |
| `String` | `"abc"`: coder 0, 3 bytes; `"Ābc"`: coder 1, 6 bytes |
| `LongAdder`, 8 contending threads | sum exact; 8 striped cells appeared (timing dependent) |

Also asserted by the tests: `Integer` cache covers −128..127; string literals and constant
expressions are interned while `new String` is not; `List.of` rejects `null` and mutation;
`List.copyOf` of an immutable list returns the same instance.

**What the tests assert, and what they do not.** They assert invariants the JDK's own source states
— a tree bin never exists in a table smaller than 64; growth is old + old/2 — not the exact insertion
at which a tree appears, because that differs between the two maps (see
[the concept card](../docs/concepts/collection-internals.md)). Private field names are
implementation details; if a JDK renames one, the matching test fails with a message naming it.
