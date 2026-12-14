# What runs a virtual thread

**Phase:** 1 · **Runnable:** [`VirtualThreadScheduler`](../../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/VirtualThreadScheduler.java) (pinning side: [`PinDemo`](../../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/PinDemo.java))

1. **Mental model** — virtual threads are not scheduled by the OS. A small `ForkJoinPool` of ordinary
   *carrier* threads runs them: a virtual thread is **mounted** on a carrier while it runs and
   **unmounted** when it blocks, so one carrier can serve thousands of them.
2. **Where it lives** — JEP 444; the scheduler is configured at JVM start by
   `jdk.virtualThreadScheduler.parallelism` and `jdk.virtualThreadScheduler.maxPoolSize`.
3. **Observe it** — start the JVM with both properties set to 1 and run the class (the test does
   exactly this in a child JVM). Output:
   ```
   dependent finished=true, virtual threads=52, distinct carriers=1 [ForkJoinPool-1-worker-1]
   ```
4. **Break it** — with one carrier, virtual thread A blocks waiting for B. The program can only
   finish if A **unmounted**, freeing the only carrier for B. No timing is involved: it either
   finishes or deadlocks. Before JDK 24, blocking inside `synchronized` *pinned* the carrier and this
   shape could hang; JEP 491 removed that for monitors.
5. **Version notes** — pinning inside `synchronized` was fixed in JDK 24 (JEP 491); some blocking
   inside native frames still pins (see `PinDemo`).
6. **Pitfalls** — a thread's `toString()` shows its carrier as `…@ForkJoinPool-1-worker-1` only while
   mounted; the class parses that, so it is a demonstration, not an API. CPU-bound virtual threads
   never unmount and starve each other: virtual threads help I/O-style blocking, not computation.
7. **Portability** — scheduler behaviour is identical on every OS; the one-carrier configuration is
   a JVM flag, so the experiment runs in a forked JVM via `ForkedJvm`.
