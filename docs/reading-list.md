# Reading list (primary sources the phases cite)

Compiled from the phase READMEs. Titles are given where the README names them; verify a JEP's
current status at <https://openjdk.org/jeps/> before relying on it, since several are preview or
incubating in JDK 25.

| Phase | Source | Used for |
|---|---|---|
| 1 | JLS §17.4 (memory model), §17.4.5 (happens-before) | `StoreBuffering` |
| 1 | JEP 193 — VarHandle access modes | plain/opaque/acquire-release/volatile |
| 1 | Doug Lea, "The java.util.concurrent Synchronizer Framework"; `AbstractQueuedSynchronizer.java` | `PhaseGate` |
| 1 | JEP 444 (virtual threads), JEP 491 (monitors no longer pin) | `PinDemo` |
| 1 | JEP 505 (structured concurrency, preview), JEP 506 (scoped values) | `QuorumRead` |
| 2 | JVMS §5.3–5.5 (loading, linking, initialization); §4.10 (verification) | `LoaderIdentity` |
| 2 | HotSpot: `systemDictionary.cpp`, `compilationPolicy.cpp`, `opto/escape.cpp` | loaders, tiers, escape analysis |
| 2 | JEP 248 (G1 default), JEP 307 (parallel full GC for G1), JEP 439 (generational ZGC), Shenandoah wiki | GC autopsy |
| 2 | JEP 519 (compact object headers); OpenJDK JOL | `LayoutProbe` |
| 3 | JEP 454 (Foreign Function & Memory API), JEP 472 (prepare to restrict native access) | all of Phase 3 |
| 3 | `java.lang.foreign.Linker`, `Linker.Option`, `MemoryLayout` javadoc | `CRuntime`, bench |
| 4 | JLS §14.11.1.1 (switch exhaustiveness), JEP 441 (pattern matching for switch) | `Algebra` |
| 4 | JEP 401 (value classes, preview), Project Valhalla pages | `IdentityToday` |
| 4 | JEP 508 (Vector API, incubating) | `Cosine`, `VectorEvaluator` |
| 5 | JSR 269 (annotation processing); `javax.tools.JavaCompiler` | `BuilderProcessor` |
| 5 | JEP 484 (ClassFile API) | `TimingAgent`, `ClassFileApiInstrumenter` |
| 5 | JVMS §6.5 `invokedynamic`; `MethodHandles.Lookup#defineHiddenClass` | `IndyForge` |
| 6 | JEP 328 (Flight Recorder), JEP 349 (JFR event streaming) | `OrderService`, `FlightDeck` |
| 6 | HotSpot: `os/linux/cgroupSubsystem_linux.cpp`; JDK-8146115, JDK-8230305 | container detection |
| 6 | Linux kernel `kernel/sched/fair.c`, cgroup `cpu.stat` documentation | CFS throttling |
| 1 | Michael & Scott, "Simple, Fast, and Practical Non-Blocking and Blocking Concurrent Queue Algorithms" (PODC 1996) | `MichaelScottQueue`, `AbaDemo` |
| 2 | JLS §12.4 (initialization), JVMS §5.5 | `ClassInitProbe` |
| 2 | `java.lang.ref` package documentation; `java.lang.ref.Cleaner` | `ReferenceKinds` |
| 2 | JEP 371 (hidden classes); HotSpot Native Memory Tracking documentation | `NativeMemoryProbe` |
| 2 | JEP 350 (dynamic CDS archives) and the HotSpot class-data sharing documentation — version numbers not verified here | `CdsProbe` |
| 2 | HotSpot `threadLocalAllocBuffer.cpp`; JFR `jdk.ObjectAllocationInNewTLAB` | `TlabWatch` |
| 1 | cache-coherence background (any computer-architecture text); `Striped64.Cell` `@Contended` | `FalseSharing` |
| 2 | JEP 474 (generational ZGC by default); unified logging (`-Xlog`) | `CollectorAwareGcLog` |
| lib | `HashMap.java`, `ConcurrentHashMap.java`, `ArrayList.java`, `String.java`, `Striped64.java` in `src/java.base` | `LibraryInternals` |
| lang | JLS §14.11.1.1, §15.7, §15.12.2, §15.29, ch. 16; JVMS §4.7, §4.10.1; JEP 181 (nestmates) | `language-spec-lab` |
| 6 | `java.lang.management.ThreadMXBean`; `com.sun.tools.attach`; `jdk.SafepointBegin` JFR event | `production-jvm-engineering` diagnostics |
| field | Intel SDM vol. 3 §8.2; Arm Architecture Reference Manual (memory model) | [field note](field-notes/memory-model-by-architecture.md) |
| field | OpenJDK Developers' Guide <https://openjdk.org/guide/> | [Phase 7 note](field-notes/openjdk-contributing.md) |
