# Diagnosing a running JVM with only the JDK

**Phase:** 6 · **Runnable:** [`DeadlockDiagnostics`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/DeadlockDiagnostics.java), [`LeakDiagnostics`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/LeakDiagnostics.java), [`SafepointWatch`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/SafepointWatch.java), [`AttachDiagnostics`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/AttachDiagnostics.java)

1. **Mental model** — every tool you reach for in an incident (`jstack`, `jmap`, `jcmd`) is a thin
   client over APIs inside the JDK. Calling those APIs yourself gives the same answers on every OS,
   with no external binary on `PATH`.
2. **Where it lives** — `ThreadMXBean`; the `DiagnosticCommand` MBean (`gcClassHistogram`,
   `vmNativeMemory`); `HotSpotDiagnosticMXBean.dumpHeap`; JFR events `jdk.SafepointBegin` and
   friends; the Attach API (`com.sun.tools.attach`, module `jdk.attach`) plus JMX.
3. **Observe it** — `mvn -q -pl production-jvm-engineering test -Dtest=DiagnosticsTest`.

   | Question | Tool here | What the test proves |
   |---|---|---|
   | which threads are deadlocked, on what, held by whom? | `findDeadlockedThreads` | both named threads reported, with "held by" |
   | is something leaking? | class histogram, twice | 5,000 live instances while the registry holds them; fewer after the fix |
   | what holds them? | heap dump (HPROF) + [`HprofReader`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/HprofReader.java) | the dump starts `JAVA PROFILE 1.0…`; our own reader finds ≥2,000 `Leaked` instances, live Strings and `byte[]` arrays from the file alone — then open it in MAT/VisualVM for *who holds them* |
   | are there non-GC pauses? | JFR safepoint events | `System.gc()` yields ≥1 safepoint with a positive thread count |
   | what is *that other* JVM doing? | attach by pid, then JMX | child's `-Dmarker` and launch flags read back remotely |

4. **Break it** — a class-initialization deadlock is invisible to `findDeadlockedThreads` (see
   [class initialization](class-initialization.md)); a deadlock through native locks would be too.
5. **Version notes** — `startLocalManagementAgent` lets a JVM be inspected without having been
   started with `-Dcom.sun.management.jmxremote`.
6. **Pitfalls** — `HprofReader` counts instances and shallow bytes per class; it does not build the
   reference graph, so it cannot answer "what retains these?" (that needs a dominator-tree tool).
   Primitive arrays carry no class id in HPROF, so they are reported as `byte[]`, `int[]`, and so
   on. `gcClassHistogram` runs a full GC first (it reports *live* objects; that also pauses the
   target). `dumpHeap` refuses to overwrite an existing file, so use a fresh name. Heap
   dumps contain your data: treat them as sensitive.
7. **Portability** — Attach uses a different transport per OS inside the JDK (documented, not
   exercised here beyond Windows); this repo's code is identical everywhere. Verified on Windows
   x64 only.
