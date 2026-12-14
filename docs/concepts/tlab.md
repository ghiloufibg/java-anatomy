# Thread-local allocation buffers (TLABs)

**Phase:** 2 · **Runnable:** [`TlabWatch`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/TlabWatch.java)

1. **Mental model** — `new` is fast because each thread owns a private slice of eden: allocating
   is bumping a pointer inside it, with no lock and no atomic instruction. Only when the slice is
   full does the thread ask the heap for another one. An object too big for a slice skips the
   mechanism and is allocated in the shared heap, which is slower and contended.
2. **Where it lives** — HotSpot `threadLocalAllocBuffer.cpp`; JFR events
   `jdk.ObjectAllocationInNewTLAB` (fields `objectClass`, `allocationSize`, `tlabSize`) and
   `jdk.ObjectAllocationOutsideTLAB` (no `tlabSize`).
3. **Observe it** — `mvn -q -pl jvm-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.TlabWatch`.
   Sample from this machine (G1, default heap):
   ```
   new-TLAB events (refills): 35     e.g. objectClass=java.lang.Class, allocationSize=120, tlabSize=1006752
   outside-TLAB events: 4            e.g. objectClass=[B, allocationSize=16777232
   ```
   The same probe earlier showed a 234,296-byte TLAB: sizes are chosen **adaptively per thread**.
4. **Break it** — allocate 4 arrays of 16 MB and every one lands outside any TLAB. Allocate 300,000
   small arrays and the thread only has to refill a few dozen times.
5. **Version notes** — the two JFR events are *sampled/throttled*, so event counts are not allocation
   counts; do not divide one by the other.
6. **Pitfalls** — a workload dominated by huge or very frequent large allocations pays the slow path
   every time (a reason to pool or chunk large buffers). TLAB size, and how much of a TLAB is wasted
   at refill, depends on collector, heap size and thread count.
7. **Portability** — JFR events are identical on every OS. The test asserts the qualitative split
   (small objects refill TLABs and fit the TLAB that triggered them; a 16 MB array is outside) and no
   sizes or counts.
