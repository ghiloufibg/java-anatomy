# False sharing

**Phase:** 1 · **Runnable:** [`FalseSharing`](../../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/FalseSharing.java)

1. **Mental model** — CPUs move memory in cache lines (usually 64 bytes), not variables. Two
   threads writing two *different* variables in the *same* line fight over that line's ownership, so
   each one's write invalidates the other's cached copy, even though no data is shared.
2. **Where it lives** — the CPU's cache-coherence protocol (MESI and relatives), not the JMM: the
   JMM says nothing about it, which is why it is a performance bug, never a correctness bug.
   Java's own remedy is `@jdk.internal.vm.annotation.Contended` (JDK-internal; used inside
   `Striped64.Cell`, `Thread`, and `ForkJoinPool`), or manual padding.
3. **Observe it** — `mvn -q -pl concurrency-jmm compile exec:exec -Dexec.mainClass=dev.sevenrungs.concurrency.FalseSharing`
   (identical opaque increments; only the distance between the threads' slots differs: 8 bytes vs 128).
   Measured on this machine (Windows 10 / amd64, 12 logical processors), adjacent ÷ padded time:

   | threads | one run | another run |
   |---|---|---|
   | 2 | 1.66x | about 1.0–1.4x |
   | 4 | 1.76x | about 1.4x |
   | 8 | 3.12x | 2.2x |

4. **Break it** — the first version of this demo used exactly two threads and showed **no clear
   effect** (0.97x, 1.16x, 1.09x in three runs), so it was not claimed. More threads sharing the line
   made it visible. Whether two threads contend also depends on whether the OS happens to put them on
   cores that share a cache.
5. **Version notes** — `@Contended` needs `--add-exports java.base/jdk.internal.vm.annotation` and
   `-XX:-RestrictContended` to work outside the JDK, so it is not used here.
6. **Pitfalls** — the cure costs memory and is usually premature. Look for it where each thread owns
   a hot counter in a shared array or adjacent fields (which is exactly why `LongAdder` pads its
   cells).
7. **Portability** — correctness is identical everywhere and is what the test asserts (every
   thread's count is exact in both layouts). The ratio is hardware- and scheduler-dependent, so it
   is printed, never asserted; on a one-core machine it would be about 1.
