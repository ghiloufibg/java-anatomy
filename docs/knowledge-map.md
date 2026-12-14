# Knowledge map

Concept → where it is demonstrated → primary source → how to observe it. Every class link is
checked by `DocsLinksTest`. "Observe" commands are `mvn` commands that work in any shell
(prefix with `./mvnw` or `mvn`).

## Phase 1 — Concurrency and the Java Memory Model

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| Store-buffering litmus; what sequential consistency forbids | [`StoreBuffering`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/StoreBuffering.java) | JLS §17.4 | `-pl concurrency-jmm compile exec:exec -Dexec.mainClass=dev.sevenrungs.concurrency.StoreBuffering` |
| Access modes: plain / opaque / release-acquire / volatile; atomic RMW vs. get-then-set | [`AccessModes`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/AccessModes.java), plus [`jcstress` tests](../concurrency-jmm-jcstress/src/main/java/dev/sevenrungs/concurrency/jcstress/SBTest.java) | JEP 193, `VarHandle` javadoc | `-pl concurrency-jmm compile exec:exec -Dexec.mainClass=dev.sevenrungs.concurrency.AccessModes`; [concept card](concepts/varhandle-access-modes.md) |
| AQS-based synchronizer | [`PhaseGate`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/PhaseGate.java) | `AbstractQueuedSynchronizer`, Lea's AQS paper | `…exec:exec -Dexec.mainClass=dev.sevenrungs.concurrency.PhaseGate` |
| Structured concurrency, scoped values (preview) | [`QuorumRead`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/QuorumRead.java) | JEP 505, JEP 506 | needs `--enable-preview`; wired in the module pom |
| Virtual-thread pinning and what JEP 491 changed | [`PinDemo`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/PinDemo.java) | JEP 444, JEP 491 | `…-Dexec.mainClass=dev.sevenrungs.concurrency.PinDemo` |
| Virtual-thread scheduler: carriers, mounting/unmounting | [`VirtualThreadScheduler`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/VirtualThreadScheduler.java) | JEP 444, JEP 491 | `VirtualThreadSchedulerTest` (forks a one-carrier JVM); [card](concepts/virtual-thread-scheduler.md) |
| False sharing: adjacent vs. padded slots | [`FalseSharing`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/FalseSharing.java) | cache coherence; `@Contended` in `Striped64` | `…-Dexec.mainClass=dev.sevenrungs.concurrency.FalseSharing` (printed ratio only); [card](concepts/false-sharing.md) |
| Writer-preferring read/write lock | [`WriterPreferringReadWriteLock`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/WriterPreferringReadWriteLock.java) | JLS §17 | module tests and jcstress |
| Non-blocking FIFO queue with helping; the ABA problem and the stamp fix | [`MichaelScottQueue`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/MichaelScottQueue.java), [`AbaDemo`](../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/AbaDemo.java) | Michael & Scott, PODC 1996; `AtomicStampedReference` | `…-Dexec.mainClass=dev.sevenrungs.concurrency.AbaDemo`; [concept card](concepts/lock-free-and-aba.md) |

## Phase 2 — JVM internals

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| Class-loader identity and loader constraints | [`LoaderIdentity`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/LoaderIdentity.java) | JVMS §5.3–5.5 | `-pl jvm-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.LoaderIdentity` |
| Escape analysis / scalar replacement | [`EscapeProbe`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/EscapeProbe.java) | `src/hotspot/share/opto/escape.cpp` | `…exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.EscapeProbe` (allocation trend is JIT-timing dependent; printed, not asserted) |
| Tiered compilation, OSR, deoptimization — observed through typed JFR events | [`JitWatch`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/JitWatch.java) | `compilationPolicy.cpp`; `jdk.Compilation`, `jdk.Deoptimization` | `-pl jvm-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.JitWatch`; [concept card](concepts/jit-tiers-via-jfr.md) |
| Object header and field layout, compact headers | [`LayoutProbe`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/LayoutProbe.java) | JOL, JEP 519 | `exec:exec@layout-probe-compact` for the 8-byte header |
| Class initialization order and the `<clinit>` deadlock | [`ClassInitProbe`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/ClassInitProbe.java) | JLS §12.4, JVMS §5.5 | `…-Dexec.mainClass=dev.sevenrungs.jvminternals.ClassInitProbe`; [card](concepts/class-initialization.md) |
| TLAB refills vs. allocations outside a TLAB | [`TlabWatch`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/TlabWatch.java) | `jdk.ObjectAllocationInNewTLAB` / `OutsideTLAB` | `…-Dexec.mainClass=dev.sevenrungs.jvminternals.TlabWatch`; [card](concepts/tlab.md) |
| Dynamic CDS archive: jar vs. directory classpath | [`CdsProbe`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/CdsProbe.java) | `-XX:ArchiveClassesAtExit`, `-XX:SharedArchiveFile` | `-pl jvm-internals test -Dtest=CdsProbeTest`; [card](concepts/class-data-sharing.md) |
| Weak / phantom references, reference queues, `Cleaner` | [`ReferenceKinds`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/ReferenceKinds.java) | `java.lang.ref` | `…-Dexec.mainClass=dev.sevenrungs.jvminternals.ReferenceKinds`; [card](concepts/reference-kinds.md) |
| Metaspace growth; Native Memory Tracking | [`NativeMemoryProbe`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/NativeMemoryProbe.java) | JEP 371 (hidden classes), NMT / `DiagnosticCommand` MBean | `…-Dexec.mainClass=dev.sevenrungs.jvminternals.NativeMemoryProbe`; [card](concepts/native-memory-and-metaspace.md) |
| Pauses from any collector's log | [`CollectorAwareGcLog`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/exercise/CollectorAwareGcLog.java) | unified logging, JEP 474 | `CollectorAwareGcLogTest`; [card](concepts/gc-log-grammars.md) |
| GC log grammar per collector; pause/phase catalog | [`GcLogParser`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/exercise/GcLogParser.java), [`GcPhraseCatalog`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/exercise/GcPhraseCatalog.java), [`GcAutopsyReport`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/exercise/GcAutopsyReport.java) | JEP 248, JEP 307, JEP 439 | `exec:exec@gc-g1` then `exec:exec@gc-autopsy` |
| Allocation-heavy workload under G1 / ZGC / Shenandoah | [`AllocationWorkload`](../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/exercise/AllocationWorkload.java) | — | `exec:exec@gc-zgc`, `exec:exec@gc-shenandoah` (needs a JVM build that has it) |

## Phase 3 — FFM and native interop

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| Downcall: symbol, descriptor, method handle; arena lifetime | [`Strlen`](../native-interop/src/main/java/dev/sevenrungs/nativeinterop/Strlen.java) | JEP 454 | `-pl native-interop compile exec:exec -Dexec.mainClass=dev.sevenrungs.nativeinterop.Strlen` |
| Struct layouts, layout-path VarHandles, upcalls | [`QsortStructs`](../native-interop/src/main/java/dev/sevenrungs/nativeinterop/QsortStructs.java) | JEP 454 | `…-Dexec.mainClass=dev.sevenrungs.nativeinterop.QsortStructs` |
| Release/acquire on mapped memory shared by two processes | [`MappedRing`](../native-interop/src/main/java/dev/sevenrungs/nativeinterop/MappedRing.java) | JEP 454, JLS §17 | see module README (two terminals) |
| Out-pointers, variadics, `errno`, arena safety | [`CRuntime`](../native-interop/src/main/java/dev/sevenrungs/nativeinterop/exercise/CRuntime.java) | JEP 454 | `CRuntimeTest` |
| Cost of the native boundary; `Linker.Option.critical` | [`BoundaryCopiers`](../native-interop-bench/src/main/java/dev/sevenrungs/nativeinterop/bench/BoundaryCopiers.java), [`BoundaryBenchmarks`](../native-interop-bench/src/main/java/dev/sevenrungs/nativeinterop/bench/BoundaryBenchmarks.java) | JEP 454 | module README (JMH jar) |

## Phase 4 — Language evolution

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| Sealed types, exhaustive pattern switch | [`Algebra`](../language-evolution/src/main/java/dev/sevenrungs/languageevolution/Algebra.java) | JLS §14.11.1.1, JEP 441 | `-pl language-evolution compile exec:exec -Dexec.mainClass=dev.sevenrungs.languageevolution.Algebra` |
| Vector API (SIMD) | [`Cosine`](../language-evolution/src/main/java/dev/sevenrungs/languageevolution/Cosine.java) | JEP 508 | `…-Dexec.mainClass=dev.sevenrungs.languageevolution.Cosine` |
| Object identity today, vs. Valhalla value classes | [`IdentityToday`](../language-evolution/src/main/java/dev/sevenrungs/languageevolution/IdentityToday.java) | JEP 401 | `…-Dexec.mainClass=dev.sevenrungs.languageevolution.IdentityToday` |
| Typed interpreter, scalar vs. vector evaluation | [`TypeChecker`](../language-evolution/src/main/java/dev/sevenrungs/languageevolution/exercise/TypeChecker.java), [`VectorEvaluator`](../language-evolution/src/main/java/dev/sevenrungs/languageevolution/exercise/VectorEvaluator.java), [`EvaluatorBenchmarks`](../language-evolution-bench/src/main/java/dev/sevenrungs/languageevolution/bench/EvaluatorBenchmarks.java) | JEP 508 | module README |
| SIMD width of this machine | [`SpeciesProbe`](../language-evolution/src/main/java/dev/sevenrungs/languageevolution/SpeciesProbe.java) | JEP 508 | `…-Dexec.mainClass=dev.sevenrungs.languageevolution.SpeciesProbe`; [card](concepts/simd-width.md) |

## Phase 5 — Compiler and tooling craft

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| Annotation processing (generate a builder during `javac`) | [`BuilderProcessor`](../compiler-tooling/src/main/java/dev/sevenrungs/compilertooling/BuilderProcessor.java) | JSR 269 | `BuilderProcessorTest` |
| Java agent rewriting bytecode with the ClassFile API | [`TimingAgent`](../compiler-tooling/src/main/java/dev/sevenrungs/compilertooling/TimingAgent.java) | JEP 484 | `TimingAgentTest` (forks a real child JVM) |
| `invokedynamic` and hidden classes | [`IndyForge`](../compiler-tooling/src/main/java/dev/sevenrungs/compilertooling/IndyForge.java) | JVMS §6.5 `invokedynamic`, `Lookup.defineHiddenClass` | `IndyForgeTest` |
| Same profiler, three bytecode libraries | [`ClassFileApiInstrumenter`](../compiler-tooling-profilers/src/main/java/dev/sevenrungs/compilertooling/profiler/ClassFileApiInstrumenter.java), [`AsmInstrumenter`](../compiler-tooling-profilers/src/main/java/dev/sevenrungs/compilertooling/profiler/AsmInstrumenter.java), [`ByteBuddyInstrumenter`](../compiler-tooling-profilers/src/main/java/dev/sevenrungs/compilertooling/profiler/ByteBuddyInstrumenter.java) | JEP 484 | module README |

## Phase 6 — Production JVM engineering

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| Custom JFR event | [`OrderService`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/OrderService.java) | JEP 328 | `OrderServiceTest` |
| Live signals via JFR event streaming | [`LiveGcWatch`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/LiveGcWatch.java), [`FlightDeck`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/FlightDeck.java) | JEP 349 | `LiveGcWatchTest`, `FlightDeckSmokeTest` |
| p99 from a histogram | [`GcPauseHistogram`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/GcPauseHistogram.java) | — | `GcPauseHistogramTest` |
| Predict GC and heap from container limits | [`ContainerProfile`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/ContainerProfile.java), [`GcSelectionModel`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/GcSelectionModel.java) | `os::is_server_class_machine()` | [concept card](concepts/container-ergonomics.md) |
| CFS throttling evidence | [`CpuStatParser`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/CpuStatParser.java) | Linux cgroup `cpu.stat` | `CpuStatParserTest` (recorded run) |
| A service to observe under each collector | [`OrderHttpService`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/OrderHttpService.java) | — | module README |
| Deadlock detection, leak histogram, heap dump | [`DeadlockDiagnostics`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/DeadlockDiagnostics.java), [`LeakDiagnostics`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/LeakDiagnostics.java) | `ThreadMXBean`, `DiagnosticCommand`, `HotSpotDiagnosticMXBean` | `DiagnosticsTest`; [card](concepts/production-diagnostics.md) |
| Reading a heap dump (HPROF) without a tool | [`HprofReader`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/HprofReader.java) | HPROF format (`heapDumper.cpp`) | `DiagnosticsTest`; [card](concepts/production-diagnostics.md) |
| Safepoints from JFR | [`SafepointWatch`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/SafepointWatch.java) | `jdk.SafepointBegin` | `DiagnosticsTest` |
| Inspecting another JVM by pid (Attach + JMX) | [`AttachDiagnostics`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/AttachDiagnostics.java) | `com.sun.tools.attach` | `DiagnosticsTest` |

## Library internals (module `jdk-library-internals`)

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| HashMap / ConcurrentHashMap tree bins; ArrayList growth; String coder; LongAdder cells; boxing cache; interning; immutable collections | [`LibraryInternals`](../jdk-library-internals/src/main/java/dev/sevenrungs/libinternals/LibraryInternals.java) | `HashMap.java`, `ConcurrentHashMap.java`, `ArrayList.java`, `String.java`, `Striped64.java` | `-pl jdk-library-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.libinternals.LibraryInternals`; [card](concepts/collection-internals.md) |

## Language spec lab (module `language-spec-lab`)

| Concept | Class | Primary source | Observe |
|---|---|---|---|
| javac diagnostics as evidence; class-file structure of records, enums, sealed types, lambdas, string `+`, pattern `switch`, nests, `StackMapTable`, erasure | [`InMemoryCompiler`](../language-spec-lab/src/main/java/dev/sevenrungs/speclab/InMemoryCompiler.java), [`ClassFileEvidence`](../language-spec-lab/src/main/java/dev/sevenrungs/speclab/ClassFileEvidence.java) | JLS chapters 14, 16; JVMS §4.7, §4.10; JEP 181, JEP 484 | `-pl language-spec-lab test`; [card](concepts/jls-evidence.md) |
| Overload resolution, evaluation order, constant folding, integer division | [`JlsPuzzlesTest`](../language-spec-lab/src/test/java/dev/sevenrungs/speclab/JlsPuzzlesTest.java) | JLS §15.12.2, §15.7, §15.29, §15.17 | `-pl language-spec-lab test` |

## Build support

| Concept | Class | Notes |
|---|---|---|
| Portable child JVMs with a real timeout | [`ForkedJvm`](../jvm-testkit/src/main/java/dev/sevenrungs/testkit/ForkedJvm.java) | [ADR 0004](adr/0004-shared-child-jvm-helper.md) |
| Platform-dependence guard | [`PlatformScan`](../build-guards/src/main/java/dev/sevenrungs/guards/PlatformScan.java) | [portability](portability.md) |

## Reading only (cannot run portably)

[Memory model by CPU architecture](field-notes/memory-model-by-architecture.md) ·
[Linux kernel features](field-notes/linux-kernel-features.md) ·
[Contributing to OpenJDK (Phase 7)](field-notes/openjdk-contributing.md)

## Cross-cutting

| Concept | Where |
|---|---|
| Why code here never depends on the host | [portability.md](portability.md), [ADR 0001](adr/0001-one-portable-tier.md) |
| Locale/charset hazards | [concept card](concepts/locale-and-charset.md) |
| C integer widths | [concept card](concepts/size-t-is-not-long.md) |
