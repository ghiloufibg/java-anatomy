# Where JVM memory goes besides the heap

**Phase:** 2 · **Runnable:** [`NativeMemoryProbe`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/NativeMemoryProbe.java)

1. **Mental model** — a JVM's footprint is heap **plus** class metadata (Metaspace), JIT code,
   thread stacks, GC data structures and direct buffers. "Heap is 512 MB" does not mean the process
   uses 512 MB — which is how containers get OOM-killed with a healthy heap.
2. **Where it lives** — `MemoryPoolMXBean` named `Metaspace`; Native Memory Tracking (NMT),
   enabled with `-XX:NativeMemoryTracking=summary`, read in-process through the
   `com.sun.management:type=DiagnosticCommand` MBean (the data behind `jcmd <pid> VM.native_memory`).
3. **Observe it** — `mvn -q -pl jvm-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.NativeMemoryProbe`
   (without the NMT flag it says so). With tracking on, one run on this machine reported
   `Total: reserved=9905517KB, committed=646113KB` — reserved address space (≈9.4 GB) is not memory
   in use; committed is.
4. **Break it** — define 2,000 hidden classes and keep them: Metaspace *used* grows. Drop them and
   it can shrink only after the classes (their loader) become unreachable and are collected.
5. **Version notes** — Metaspace replaced PermGen in JDK 8; hidden classes are JEP 371.
6. **Pitfalls** — NMT must be on at JVM start (it is off by default and reports "not enabled"), and
   costs a little to run. Reserved ≠ committed ≠ resident.
7. **Portability** — all via standard JDK MBeans, so the same code runs on every OS; only the
   numbers differ. The test asserts growth and that NMT reports a positive committed total when
   enabled in a forked child, never specific sizes.
