# VarHandle access modes

**Phase:** 1 · **Runnable:** [`AccessModes`](../../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/AccessModes.java) (extends [`StoreBuffering`](../../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/StoreBuffering.java))

1. **Mental model** — each access mode buys one more guarantee, and you pay for exactly what you
   use: *plain* (none) → *opaque* (this variable is coherent and writes eventually become visible)
   → *release/acquire* (a release store publishes everything the thread did before it to whoever
   acquire-loads that value) → *volatile* (all of that, plus one total order over volatile accesses).
2. **Where it lives** — JEP 193 and the `java.lang.invoke.VarHandle` class documentation (access
   mode table); JLS §17.4 for the model the modes are defined against.
3. **Observe it** — `mvn -q -pl concurrency-jmm compile exec:exec -Dexec.mainClass=dev.sevenrungs.concurrency.AccessModes`
   prints stale-read counts for the message-passing test in both modes and exact vs. lost counts for
   the two counters.
4. **Break it** — message passing with opaque instead of release/acquire is *allowed* to show the
   flag but stale data. Sample run on the machine this was written on (12 logical processors, x86-64
   Windows, JDK 25): `RELEASE_ACQUIRE` 0 and `OPAQUE` 0 stale reads in 100,000 trials. The `OPAQUE`
   zero is **not** evidence it is safe: x86-64 is strongly ordered, and the JIT may also keep the
   order. Weaker hardware may show a non-zero count. The same run: `getAndAdd` 2,400,000 / 2,400,000
   (exact) vs. get-then-set 1,345,345 / 2,400,000 (about 44% of updates lost; the figure varies per
   run).
5. **Version notes** — `VarHandle` since JDK 9; the access-mode semantics have been stable since.
6. **Pitfalls** — "I never saw it fail" is not a proof; only the guarantee is. The tests therefore
   assert release/acquire = 0 violations and `getAndAdd` exactness, and *only* check that the
   opaque and plain-counter variants terminate and stay in range.
7. **Portability** — the guaranteed outcomes hold on every CPU and OS. The *allowed-but-rare*
   outcomes depend on hardware and JIT, so they are printed, never asserted.
